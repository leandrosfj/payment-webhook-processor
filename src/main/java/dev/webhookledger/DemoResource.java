package dev.webhookledger;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import java.net.URI;
import java.net.http.*;
import java.time.*;
import java.util.*;
import org.eclipse.microprofile.config.inject.ConfigProperty;

@Path("/api/demo")
@RolesAllowed("operator")
@Produces(MediaType.APPLICATION_JSON)
@ApplicationScoped
public class DemoResource {
  @Inject OperatorStore queries;
  @Inject Signature signature;
  @Inject ObjectMapper json;
  @Inject Clock clock;
  @Inject SecurityIdentity identity;

  @ConfigProperty(name = "demo.enabled")
  boolean enabled;

  @ConfigProperty(name = "demo.loopback-url")
  String loopback;

  private final HttpClient http =
      HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

  void requireDemo() {
    if (!enabled) throw new WebApplicationException(404);
  }

  @POST
  @Path("/scenarios/{scenario}")
  public Map<String, Object> scenario(@PathParam("scenario") String scenario) throws Exception {
    requireDemo();
    if (!Set.of("normal", "duplicate", "stale", "conflict", "unroutable").contains(scenario))
      throw new WebApplicationException("Unknown demo scenario", 400);
    UUID sub =
        queries.createSubscription(
            switch (scenario) {
              case "duplicate" -> "Duplicate replay";
              case "stale" -> "Delayed event";
              case "conflict" -> "Revision conflict";
              case "unroutable" -> "Routing recovery";
              default -> "Healthy delivery";
            });
    UUID id = UUID.randomUUID();
    Event first =
        new Event(
            id,
            UUID.fromString("11111111-1111-4111-8111-111111111111"),
            sub,
            scenario.equals("stale") || scenario.equals("conflict") ? 2 : 1,
            Rules.Status.ACTIVE,
            clock.instant());
    if (scenario.equals("unroutable")) queries.addUnroutableFault(id);
    byte[] raw = json.writeValueAsBytes(first);
    var statuses = new ArrayList<Integer>();
    statuses.add(send(raw));
    if (scenario.equals("duplicate")) statuses.add(send(raw));
    if (scenario.equals("stale") || scenario.equals("conflict")) {
      long deadline = System.nanoTime() + Duration.ofSeconds(3).toNanos();
      while (!queries.processed(id) && System.nanoTime() < deadline) Thread.sleep(20);
      if (!queries.processed(id))
        throw new WebApplicationException(
            "Initial event is still pending; inspect it before simulating a delayed event", 503);
      id = UUID.randomUUID();
      var second =
          new Event(
              id,
              first.customerId(),
              sub,
              scenario.equals("stale") ? 1 : 2,
              scenario.equals("stale") ? Rules.Status.PAST_DUE : Rules.Status.CANCELED,
              clock.instant());
      statuses.add(send(json.writeValueAsBytes(second)));
    }
    return Map.of(
        "scenario", scenario, "subscriptionId", sub, "eventId", id, "webhookStatuses", statuses);
  }

  int send(byte[] raw) throws Exception {
    URI base = URI.create(loopback);
    if (!Set.of("localhost", "127.0.0.1").contains(base.getHost())
        || !base.getScheme().equals("http"))
      throw new IllegalStateException("Simulator requires a trusted loopback URL");
    String stamp = Long.toString(clock.instant().getEpochSecond());
    var request =
        HttpRequest.newBuilder(base.resolve("/webhooks/demo-pay"))
            .timeout(Duration.ofSeconds(5))
            .header("Content-Type", "application/json")
            .header("X-Event-Timestamp", stamp)
            .header("X-Event-Signature", signature.sign(raw, stamp))
            .POST(HttpRequest.BodyPublishers.ofByteArray(raw))
            .build();
    int status = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    if (status != 200 && status != 202)
      throw new WebApplicationException("Synthetic webhook was not accepted", 502);
    return status;
  }

  @POST
  @Path("/outbox/{id}/recover")
  public Map<String, Object> recover(@PathParam("id") UUID id) {
    requireDemo();
    queries.restoreRouteAndRetry(id, identity.getPrincipal().getName());
    return Map.of("eventId", id, "scheduled", true);
  }
}
