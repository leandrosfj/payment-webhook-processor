package dev.webhookledger;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.WebApplicationException;
import java.sql.SQLException;
import java.util.*;

@ApplicationScoped
public class OperatorStore {
  @Inject AgroalDataSource data;
  @Inject ObjectMapper json;
  @Inject Store store;

  public JsonNode snapshot() {
    String sql =
        """
  SELECT jsonb_build_object(
   'subscriptions',(SELECT COALESCE(jsonb_agg(s),'[]') FROM (SELECT id,customer_id,name,status,revision,updated_at FROM subscriptions ORDER BY updated_at DESC,id LIMIT 100) s),
   'inbox',(SELECT COALESCE(jsonb_agg(e),'[]') FROM (SELECT event_id,subscription_id,revision,state,status,received_at,payload FROM webhook_events ORDER BY received_at DESC,event_id LIMIT 100) e),
   'outbox',(SELECT COALESCE(jsonb_agg(o),'[]') FROM (SELECT event_id,subscription_id,revision,state,status,attempts,route,last_error,next_attempt_at,sent_at,created_at FROM outbox ORDER BY created_at DESC,event_id LIMIT 100) o),
   'deliveries',(SELECT COALESCE(jsonb_agg(d),'[]') FROM (SELECT event_id,subscription_id,revision,state,outcome,processed_at FROM delivery_audit ORDER BY processed_at DESC,event_id LIMIT 100) d),
   'retries',(SELECT COALESCE(jsonb_agg(r),'[]') FROM (SELECT event_id,actor,requested_at FROM retry_audit ORDER BY requested_at DESC,id LIMIT 100) r),
   'counts',jsonb_build_object('received',(SELECT count(*) FROM webhook_events),'pending',(SELECT count(*) FROM outbox WHERE status IN ('PENDING','SENDING')),'unresolved',(SELECT count(*) FROM outbox o WHERE status='DEAD' OR (status='SENT' AND NOT EXISTS(SELECT 1 FROM delivery_audit d WHERE d.event_id=o.event_id))),'delivered',(SELECT count(*) FROM delivery_audit)))::text snapshot
  """;
    try (var c = data.getConnection()) {
      return json.readTree(Store.query(c, sql).getFirst().get("snapshot").toString());
    } catch (Exception e) {
      throw new Store.Unavailable(e);
    }
  }

  @Transactional
  public UUID createSubscription(String label) {
    UUID id = UUID.randomUUID();
    try (var c = data.getConnection()) {
      Store.update(
          c,
          "INSERT INTO subscriptions(id,customer_id,plan_id,name,status) VALUES(?,'11111111-1111-4111-8111-111111111111','33333333-3333-4333-8333-333333333333',?,'PENDING')",
          id,
          label + " #" + id.toString().substring(0, 6));
      return id;
    } catch (SQLException e) {
      throw new Store.Unavailable(e);
    }
  }

  @Transactional
  public void addUnroutableFault(UUID id) {
    try (var c = data.getConnection()) {
      Store.update(c, "INSERT INTO demo_faults(event_id,route) VALUES(?,'missing.demo')", id);
    } catch (SQLException e) {
      throw new Store.Unavailable(e);
    }
  }

  public boolean processed(UUID id) {
    try (var c = data.getConnection()) {
      var rows = Store.query(c, "SELECT status FROM webhook_events WHERE event_id=?", id);
      return !rows.isEmpty() && !rows.getFirst().get("status").equals("PENDING");
    } catch (SQLException e) {
      throw new Store.Unavailable(e);
    }
  }

  @Transactional
  public void restoreRouteAndRetry(UUID id, String actor) {
    try (var c = data.getConnection()) {
      if (Store.update(
              c,
              "UPDATE outbox SET route='subscription' WHERE event_id=? AND route='missing.demo' AND status='DEAD'",
              id)
          != 1)
        throw new WebApplicationException(
            "Only an exhausted demo routing failure can be recovered", 409);
      Store.update(c, "UPDATE demo_faults SET route='subscription' WHERE event_id=?", id);
      store.retry(id, actor);
    } catch (SQLException e) {
      throw new Store.Unavailable(e);
    }
  }
}
