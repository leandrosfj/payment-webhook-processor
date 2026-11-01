package dev.webhookledger;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.WebApplicationException;
import java.sql.*;
import java.util.*;

@ApplicationScoped
public class Store {
  @Inject AgroalDataSource data;
  @Inject ObjectMapper json;

  public static class Unavailable extends RuntimeException {
    public Unavailable(Exception cause) {
      super("Required storage unavailable", cause);
    }
  }

  static java.sql.PreparedStatement statement(Connection c, String sql, Object... args)
      throws SQLException {
    var p = c.prepareStatement(sql);
    for (int i = 0; i < args.length; i++) p.setObject(i + 1, args[i]);
    return p;
  }

  static int update(Connection c, String sql, Object... args) throws SQLException {
    try (var p = statement(c, sql, args)) {
      return p.executeUpdate();
    }
  }

  static List<Map<String, Object>> query(Connection c, String sql, Object... args)
      throws SQLException {
    try (var p = statement(c, sql, args);
        var rs = p.executeQuery()) {
      var rows = new ArrayList<Map<String, Object>>();
      var meta = rs.getMetaData();
      while (rs.next()) {
        var row = new LinkedHashMap<String, Object>();
        for (int i = 1; i <= meta.getColumnCount(); i++)
          row.put(meta.getColumnLabel(i), rs.getObject(i));
        rows.add(row);
      }
      return rows;
    }
  }

  @Transactional
  public boolean ingest(Event event, byte[] body) {
    try (var c = data.getConnection()) {
      if (query(
              c,
              "SELECT id FROM subscriptions WHERE id=? AND customer_id=?",
              event.subscriptionId(),
              event.customerId())
          .isEmpty()) throw new WebApplicationException("Unknown subscription/customer pair", 404);
      String hash = Signature.hash(body);
      int inserted =
          update(
              c,
              "INSERT INTO webhook_events(event_id,customer_id,subscription_id,revision,state,body_hash,raw_body,payload) VALUES(?,?,?,?,?,?,?,?::jsonb) ON CONFLICT(event_id) DO NOTHING",
              event.eventId(),
              event.customerId(),
              event.subscriptionId(),
              event.revision(),
              event.state().name(),
              hash,
              body,
              new String(body, java.nio.charset.StandardCharsets.UTF_8));
      if (inserted == 1) return true;
      var found =
          query(c, "SELECT body_hash FROM webhook_events WHERE event_id=?", event.eventId())
              .getFirst();
      if (!hash.equals(found.get("body_hash")))
        throw new WebApplicationException("Event identifier already has different content", 409);
      return false;
    } catch (SQLException e) {
      throw new Unavailable(e);
    }
  }

  public boolean healthy() {
    try (var c = data.getConnection();
        var p = c.prepareStatement("SELECT 1")) {
      p.execute();
      return true;
    } catch (SQLException e) {
      return false;
    }
  }

  @org.eclipse.microprofile.config.inject.ConfigProperty(name = "engine.retry-scale")
  double retryScale;

  @Transactional
  public boolean processOne() {
    try (var c = data.getConnection()) {
      var rows =
          query(
              c,
              "SELECT event_id,subscription_id,revision,state,payload::text payload FROM webhook_events WHERE status='PENDING' ORDER BY received_at,event_id LIMIT 1 FOR UPDATE SKIP LOCKED");
      if (rows.isEmpty()) return false;
      var event = rows.getFirst();
      UUID id = (UUID) event.get("event_id");
      UUID sub = (UUID) event.get("subscription_id");
      long revision = ((Number) event.get("revision")).longValue();
      var current =
          query(c, "SELECT status,revision FROM subscriptions WHERE id=? FOR UPDATE", sub)
              .getFirst();
      var decision =
          Rules.decide(
              Rules.Status.valueOf(current.get("status").toString()),
              ((Number) current.get("revision")).longValue(),
              Rules.Status.valueOf(event.get("state").toString()),
              revision);
      if (decision == Rules.Decision.APPLIED) {
        update(
            c,
            "UPDATE subscriptions SET status=?,revision=?,updated_at=clock_timestamp() WHERE id=?",
            event.get("state"),
            revision,
            sub);
        String route =
            query(c, "SELECT route FROM demo_faults WHERE event_id=?", id).stream()
                .findFirst()
                .map(x -> x.get("route").toString())
                .orElse("subscription");
        update(
            c,
            "INSERT INTO outbox(event_id,subscription_id,revision,state,payload,route) VALUES(?,?,?,?,?::jsonb,?)",
            id,
            sub,
            revision,
            event.get("state"),
            event.get("payload"),
            route);
      }
      update(c, "UPDATE webhook_events SET status=? WHERE event_id=?", decision.name(), id);
      return true;
    } catch (SQLException e) {
      throw new Unavailable(e);
    }
  }

  @Transactional
  public boolean recordDelivery(Event event) {
    try (var c = data.getConnection()) {
      var expected =
          query(c, "SELECT payload::text payload FROM outbox WHERE event_id=?", event.eventId());
      if (expected.isEmpty()
          || !json.readValue(expected.getFirst().get("payload").toString(), Event.class)
              .equals(event))
        throw new IllegalArgumentException("Unknown or mismatched outbox event");
      if (update(
              c,
              "INSERT INTO processed_messages(consumer,event_id) VALUES('demo-projection',?) ON CONFLICT DO NOTHING",
              event.eventId())
          == 0) return false;
      int changed =
          update(
              c,
              "INSERT INTO consumer_state(subscription_id,revision,state) VALUES(?,?,?) ON CONFLICT(subscription_id) DO UPDATE SET revision=EXCLUDED.revision,state=EXCLUDED.state,updated_at=clock_timestamp() WHERE consumer_state.revision<EXCLUDED.revision",
              event.subscriptionId(),
              event.revision(),
              event.state().name());
      update(
          c,
          "INSERT INTO delivery_audit(event_id,subscription_id,revision,state,outcome) VALUES(?,?,?,?,?)",
          event.eventId(),
          event.subscriptionId(),
          event.revision(),
          event.state().name(),
          changed == 1 ? "APPLIED" : "STALE");
      return true;
    } catch (SQLException | com.fasterxml.jackson.core.JsonProcessingException e) {
      throw new Unavailable(e);
    }
  }

  public record Claim(UUID id, UUID token, String payload, String route, int attempts) {}

  @Transactional
  public Claim claim() {
    try (var c = data.getConnection()) {
      var rows =
          query(
              c,
              "SELECT event_id,payload::text payload,route,attempts FROM outbox WHERE status IN ('PENDING','SENDING') AND next_attempt_at<=clock_timestamp() AND (lease_until IS NULL OR lease_until<clock_timestamp()) ORDER BY created_at,event_id LIMIT 1 FOR UPDATE SKIP LOCKED");
      if (rows.isEmpty()) return null;
      var row = rows.getFirst();
      UUID id = (UUID) row.get("event_id");
      int attempts = ((Number) row.get("attempts")).intValue();
      if (attempts >= 4) {
        update(
            c,
            "UPDATE outbox SET status='DEAD',claim_token=NULL,lease_until=NULL,last_error='Uncertain publication after exhausted lease; manual retry required' WHERE event_id=?",
            id);
        return null;
      }
      UUID token = UUID.randomUUID();
      update(
          c,
          "UPDATE outbox SET status='SENDING',attempts=attempts+1,claim_token=?,lease_until=clock_timestamp()+interval '15 seconds' WHERE event_id=?",
          token,
          id);
      return new Claim(
          id, token, row.get("payload").toString(), row.get("route").toString(), attempts + 1);
    } catch (SQLException e) {
      throw new Unavailable(e);
    }
  }

  @Transactional
  public boolean markSent(Claim claim) {
    try (var c = data.getConnection()) {
      return update(
              c,
              "UPDATE outbox SET status='SENT',sent_at=clock_timestamp(),lease_until=NULL,claim_token=NULL,last_error=NULL WHERE event_id=? AND claim_token=? AND status='SENDING'",
              claim.id(),
              claim.token())
          == 1;
    } catch (SQLException e) {
      throw new Unavailable(e);
    }
  }

  @Transactional
  public void markFailed(Claim claim) {
    int delay = Rules.retrySeconds(claim.attempts());
    try (var c = data.getConnection()) {
      update(
          c,
          "UPDATE outbox SET status=?,next_attempt_at=clock_timestamp()+(? * interval '1 second'),lease_until=NULL,claim_token=NULL,last_error='Publication not confirmed or unroutable' WHERE event_id=? AND claim_token=? AND status='SENDING'",
          delay < 0 ? "DEAD" : "PENDING",
          Math.max(0, delay) * retryScale,
          claim.id(),
          claim.token());
    } catch (SQLException e) {
      throw new Unavailable(e);
    }
  }

  @Transactional
  public void retry(UUID id, String actor) {
    if (actor == null || actor.length() > 80)
      throw new IllegalArgumentException("Invalid operator");
    try (var c = data.getConnection()) {
      int changed =
          update(
              c,
              "UPDATE outbox SET status='PENDING',attempts=0,next_attempt_at=clock_timestamp(),lease_until=NULL,claim_token=NULL,last_error=NULL,sent_at=NULL WHERE event_id=? AND (status='DEAD' OR (status='SENT' AND NOT EXISTS(SELECT 1 FROM delivery_audit d WHERE d.event_id=outbox.event_id)))",
              id);
      if (changed != 1)
        throw new WebApplicationException(
            "No failed or undelivered event available for replay", 409);
      update(c, "INSERT INTO retry_audit(event_id,actor) VALUES(?,?)", id, actor);
    } catch (SQLException e) {
      throw new Unavailable(e);
    }
  }
}
