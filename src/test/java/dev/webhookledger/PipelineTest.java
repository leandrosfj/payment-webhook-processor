package dev.webhookledger;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.*;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

@QuarkusTest
@QuarkusTestResource(Services.class)
class PipelineTest {
  @jakarta.inject.Inject Store store;
  @jakarta.inject.Inject DeliveryConsumer consumer;
  @jakarta.inject.Inject RabbitPublisher publisher;

  @org.junit.jupiter.api.BeforeEach
  void clearDeliveryFixtures() throws Exception {
    try (var connection = Services.factory().newConnection();
        var channel = connection.createChannel()) {
      channel.queuePurge("ledger.deliveries");
      channel.queuePurge("ledger.deliveries.dlq");
    }
    try (var c = data.getConnection()) {
      Store.update(
          c,
          "TRUNCATE retry_audit,delivery_audit,consumer_state,processed_messages,outbox,demo_faults,webhook_events CASCADE");
    }
  }

  void drain() {
    for (int i = 0; i < 50; i++) if (!store.processOne()) return;
    fail("Inbox did not drain");
  }

  String value(String table, String field, String key, UUID id) throws Exception {
    try (var c = data.getConnection()) {
      return String.valueOf(
          Store.query(c, "SELECT " + field + " value FROM " + table + " WHERE " + key + "=?", id)
              .getFirst()
              .get("value"));
    }
  }

  long count(String table, UUID id) throws Exception {
    try (var c = data.getConnection()) {
      return ((Number)
              Store.query(c, "SELECT count(*) n FROM " + table + " WHERE event_id=?", id)
                  .getFirst()
                  .get("n"))
          .longValue();
    }
  }

  @jakarta.inject.Inject io.agroal.api.AgroalDataSource data;
  @jakarta.inject.Inject com.fasterxml.jackson.databind.ObjectMapper json;

  record Fixture(UUID customer, UUID subscription) {}

  Fixture fixture() throws Exception {
    var f = new Fixture(UUID.randomUUID(), UUID.randomUUID());
    try (var c = data.getConnection()) {
      Store.update(c, "INSERT INTO customers VALUES(?,?)", f.customer(), "Synthetic test customer");
      Store.update(
          c,
          "INSERT INTO subscriptions(id,customer_id,plan_id,name,status) VALUES(?,?,'33333333-3333-4333-8333-333333333333','Test subscription','PENDING')",
          f.subscription(),
          f.customer());
    }
    return f;
  }

  String body(Fixture f, UUID id, long revision, Rules.Status state) throws Exception {
    return json.writeValueAsString(
        new Event(id, f.customer(), f.subscription(), revision, state, Instant.now()));
  }

  io.restassured.response.Response send(String body) {
    String time = Long.toString(Instant.now().getEpochSecond());
    return given()
        .contentType("application/json")
        .header("X-Event-Timestamp", time)
        .header(
            "X-Event-Signature",
            new Signature(SECRET, Clock.systemUTC())
                .sign(body.getBytes(StandardCharsets.UTF_8), time))
        .body(body)
        .post("/webhooks/demo-pay");
  }

  static final String SECRET = "fictional-local-hmac-secret-at-least-32-characters";

  @Test
  void signedIngressAcknowledgesOnlyPersistedIdempotentInput() {
    String body =
        "{\"eventId\":\""
            + UUID.randomUUID()
            + "\",\"customerId\":\"11111111-1111-4111-8111-111111111111\",\"subscriptionId\":\"22222222-2222-4222-8222-222222222222\",\"revision\":1,\"state\":\"ACTIVE\",\"occurredAt\":\"2026-10-31T00:00:00Z\"}";
    String time = Long.toString(Instant.now().getEpochSecond());
    String sig =
        new Signature(SECRET, Clock.systemUTC()).sign(body.getBytes(StandardCharsets.UTF_8), time);
    given()
        .contentType("application/json")
        .header("X-Event-Timestamp", time)
        .header("X-Event-Signature", sig)
        .body(body)
        .post("/webhooks/demo-pay")
        .then()
        .statusCode(202);
    given()
        .contentType("application/json")
        .header("X-Event-Timestamp", time)
        .header("X-Event-Signature", sig)
        .body(body)
        .post("/webhooks/demo-pay")
        .then()
        .statusCode(200);
  }

  @Test
  void authenticationAndRawValidationAreEnforced() {
    given()
        .contentType("application/json")
        .body("{}")
        .post("/webhooks/demo-pay")
        .then()
        .statusCode(401);
    String time = Long.toString(Instant.now().getEpochSecond());
    String invalid = "{}";
    String sig =
        new Signature(SECRET, Clock.systemUTC())
            .sign(invalid.getBytes(StandardCharsets.UTF_8), time);
    given()
        .contentType("application/json")
        .header("X-Event-Timestamp", time)
        .header("X-Event-Signature", sig)
        .body(invalid)
        .post("/webhooks/demo-pay")
        .then()
        .statusCode(400);
    given().get("/api/snapshot").then().statusCode(401);
  }

  @Test
  void concurrentReplaysCreateOnlyOnePersistedEvent() throws Exception {
    var f = fixture();
    var id = UUID.randomUUID();
    String raw = body(f, id, 1, Rules.Status.ACTIVE);
    try (var pool = java.util.concurrent.Executors.newFixedThreadPool(8)) {
      var jobs = new java.util.ArrayList<java.util.concurrent.Future<Integer>>();
      for (int i = 0; i < 12; i++) jobs.add(pool.submit(() -> send(raw).statusCode()));
      int created = 0;
      for (var job : jobs) {
        int status = job.get(10, java.util.concurrent.TimeUnit.SECONDS);
        assertTrue(status == 200 || status == 202);
        if (status == 202) created++;
      }
      assertEquals(1, created);
    }
    try (var c = data.getConnection()) {
      var rows =
          Store.query(c, "SELECT body_hash,raw_body FROM webhook_events WHERE event_id=?", id);
      assertEquals(1, rows.size());
      assertEquals(
          Signature.hash(raw.getBytes(StandardCharsets.UTF_8)), rows.getFirst().get("body_hash"));
      assertArrayEquals(
          raw.getBytes(StandardCharsets.UTF_8), (byte[]) rows.getFirst().get("raw_body"));
    }
  }

  @Test
  void identifierCollisionAndForeignCustomerPairAreRejected() throws Exception {
    var f = fixture();
    var id = UUID.randomUUID();
    String first = body(f, id, 1, Rules.Status.ACTIVE);
    send(first).then().statusCode(202);
    send(first.replace("\"revision\":1", "\"revision\":2")).then().statusCode(409);
    send(body(
            new Fixture(UUID.randomUUID(), f.subscription()),
            UUID.randomUUID(),
            1,
            Rules.Status.ACTIVE))
        .then()
        .statusCode(404);
    send(first.substring(0, first.length() - 1) + ",\"unexpected\":true}").then().statusCode(400);
  }

  @Test
  void processingAppliesOnlyAuthoritativeRevisionsAndCreatesOneOutboxPerEffect() throws Exception {
    var f = fixture();
    var first = UUID.randomUUID();
    send(body(f, first, 2, Rules.Status.ACTIVE)).then().statusCode(202);
    drain();
    assertEquals("ACTIVE", value("subscriptions", "status", "id", f.subscription()));
    assertEquals(1, count("outbox", first));
    var stale = UUID.randomUUID();
    send(body(f, stale, 1, Rules.Status.PAST_DUE));
    drain();
    assertEquals("OBSOLETE", value("webhook_events", "status", "event_id", stale));
    var duplicate = UUID.randomUUID();
    send(body(f, duplicate, 2, Rules.Status.ACTIVE));
    drain();
    assertEquals("REDUNDANT", value("webhook_events", "status", "event_id", duplicate));
    assertEquals(0, count("outbox", duplicate));
    var conflict = UUID.randomUUID();
    send(body(f, conflict, 2, Rules.Status.CANCELED));
    drain();
    assertEquals("CONFLICT", value("webhook_events", "status", "event_id", conflict));
    var cancel = UUID.randomUUID();
    send(body(f, cancel, 3, Rules.Status.CANCELED));
    drain();
    assertEquals(1, count("outbox", cancel));
    var forbidden = UUID.randomUUID();
    send(body(f, forbidden, 4, Rules.Status.ACTIVE));
    drain();
    assertEquals("CONFLICT", value("webhook_events", "status", "event_id", forbidden));
    assertEquals("CANCELED", value("subscriptions", "status", "id", f.subscription()));
    assertEquals("3", value("subscriptions", "revision", "id", f.subscription()));
  }

  @Test
  void outboxFailureRollsBackStateAndInboxTogether() throws Exception {
    var f = fixture();
    var id = UUID.randomUUID();
    send(body(f, id, 9999, Rules.Status.ACTIVE));
    try (var c = data.getConnection()) {
      Store.update(
          c,
          "ALTER TABLE outbox ADD CONSTRAINT test_atomic_failure CHECK(revision<9999) NOT VALID");
    }
    try {
      assertThrows(Store.Unavailable.class, () -> store.processOne());
      assertEquals("PENDING", value("subscriptions", "status", "id", f.subscription()));
      assertEquals("0", value("subscriptions", "revision", "id", f.subscription()));
      assertEquals("PENDING", value("webhook_events", "status", "event_id", id));
      assertEquals(0, count("outbox", id));
    } finally {
      try (var c = data.getConnection()) {
        Store.update(c, "ALTER TABLE outbox DROP CONSTRAINT test_atomic_failure");
      }
    }
  }

  @Test
  void staleLeaseCannotCompleteAnotherPublishAttempt() throws Exception {
    var f = fixture();
    var id = UUID.randomUUID();
    send(body(f, id, 1, Rules.Status.ACTIVE));
    drain();
    var first = store.claim();
    assertNotNull(first);
    try (var c = data.getConnection()) {
      Store.update(
          c, "UPDATE outbox SET lease_until=now()-interval '1 second' WHERE event_id=?", id);
    }
    var next = store.claim();
    assertNotNull(next);
    assertNotEquals(first.token(), next.token());
    assertFalse(store.markSent(first));
    assertTrue(store.markSent(next));
    assertEquals("SENT", value("outbox", "status", "event_id", id));
  }

  @Test
  void consumerDeduplicatesCommittedEffects() throws Exception {
    var f = fixture();
    var id = UUID.randomUUID();
    String payload = body(f, id, 1, Rules.Status.ACTIVE);
    send(payload);
    drain();
    var event = json.readValue(payload, Event.class);
    assertTrue(store.recordDelivery(event));
    assertFalse(store.recordDelivery(event));
    assertEquals(1, count("delivery_audit", id));
    assertEquals(1, count("processed_messages", id));
  }

  @Test
  void brokerConfirmsValidRoutingAndRealDuplicateDeliveryIsIdempotent() throws Exception {
    var f = fixture();
    var id = UUID.randomUUID();
    String payload = body(f, id, 1, Rules.Status.ACTIVE);
    send(payload);
    drain();
    assertThrows(Exception.class, () -> publisher.publish(id, "missing.demo", payload));
    publisher.publish(id, "subscription", payload);
    publisher.publish(id, "subscription", payload);
    long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(6);
    while (System.nanoTime() < deadline && count("delivery_audit", id) < 1) Thread.sleep(25);
    assertEquals(1, count("delivery_audit", id));
    assertEquals(1, count("processed_messages", id));
  }

  @Test
  void exhaustedPublicationNeedsAnAuditedReplayWithSameIdentity() throws Exception {
    var f = fixture();
    var id = UUID.randomUUID();
    send(body(f, id, 1, Rules.Status.ACTIVE));
    drain();
    for (int attempt = 1; attempt <= 4; attempt++) {
      var claim = store.claim();
      assertNotNull(claim);
      assertEquals(attempt, claim.attempts());
      store.markFailed(claim);
    }
    assertNull(store.claim());
    assertEquals("DEAD", value("outbox", "status", "event_id", id));
    store.retry(id, "operator");
    assertEquals("PENDING", value("outbox", "status", "event_id", id));
    assertEquals("0", value("outbox", "attempts", "event_id", id));
    assertEquals(1, count("retry_audit", id));
    assertEquals(id, store.claim().id());
  }

  @Test
  void ackFailureAfterCommitDoesNotDuplicateAnEffectOnRedelivery() throws Exception {
    var f = fixture();
    var id = UUID.randomUUID();
    String raw = body(f, id, 1, Rules.Status.ACTIVE);
    send(raw);
    drain();
    var first =
        org.eclipse.microprofile.reactive.messaging.Message.of(
            io.vertx.core.buffer.Buffer.buffer(raw),
            () ->
                java.util.concurrent.CompletableFuture.<Void>failedFuture(
                    new IllegalStateException("Simulated lost ACK")));
    assertThrows(
        java.util.concurrent.CompletionException.class,
        () -> consumer.consume(first).toCompletableFuture().join());
    assertEquals(1, count("delivery_audit", id));
    var redelivery =
        org.eclipse.microprofile.reactive.messaging.Message.of(
            io.vertx.core.buffer.Buffer.buffer(raw));
    consumer.consume(redelivery).toCompletableFuture().join();
    assertEquals(1, count("delivery_audit", id));
  }

  @Test
  void malformedMessagesAreDeadLetteredInsteadOfRequeuedForever() throws Exception {
    var id = UUID.randomUUID();
    publisher.publish(id, "subscription", "{}");
    com.rabbitmq.client.GetResponse found = null;
    try (var connection = Services.factory().newConnection();
        var channel = connection.createChannel()) {
      long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
      while (System.nanoTime() < deadline) {
        var result = channel.basicGet("ledger.deliveries.dlq", true);
        if (result != null && id.toString().equals(result.getProps().getMessageId())) {
          found = result;
          break;
        }
        Thread.sleep(25);
      }
    }
    assertNotNull(found);
    assertEquals(0, count("processed_messages", id));
  }

  @Test
  void brokerPayloadMustMatchItsCanonicalOutboxEvent() throws Exception {
    var f = fixture();
    var id = UUID.randomUUID();
    String raw = body(f, id, 1, Rules.Status.ACTIVE);
    send(raw);
    drain();
    assertThrows(
        IllegalArgumentException.class,
        () ->
            store.recordDelivery(
                new Event(
                    id, f.customer(), f.subscription(), 1, Rules.Status.CANCELED, Instant.now())));
    assertEquals(0, count("processed_messages", id));
  }

  @Test
  void operatorSnapshotAndMutationOriginAreGuarded() {
    given()
        .auth()
        .preemptive()
        .basic("operator", "DemoEvents2026!")
        .get("/api/snapshot")
        .then()
        .statusCode(200);
    given()
        .auth()
        .preemptive()
        .basic("operator", "DemoEvents2026!")
        .contentType("application/json")
        .body("{}")
        .post("/api/outbox/" + UUID.randomUUID() + "/retry")
        .then()
        .statusCode(403);
  }

  @Test
  void signedJsonIsStrictAndUtf8Only() throws Exception {
    var f = fixture();
    String valid = body(f, UUID.randomUUID(), 1, Rules.Status.ACTIVE);
    for (String invalid :
        new String[] {
          "null",
          valid.replace("\"revision\":1", "\"revision\":1.8"),
          valid.replace("\"revision\":1", "\"revision\":\"1\""),
          valid.replace("\"state\":\"ACTIVE\"", "\"state\":1"),
          valid.replace("\"revision\":1", "\"revision\":2,\"revision\":1"),
          valid + " {}"
        }) send(invalid).then().statusCode(400);
    byte[] utf16 = valid.getBytes(StandardCharsets.UTF_16);
    String stamp = Long.toString(Instant.now().getEpochSecond());
    given()
        .contentType("application/json; charset=utf-16")
        .header("X-Event-Timestamp", stamp)
        .header("X-Event-Signature", new Signature(SECRET, Clock.systemUTC()).sign(utf16, stamp))
        .body(utf16)
        .post("/webhooks/demo-pay")
        .then()
        .statusCode(415);
    given()
        .contentType("application/json")
        .header("X-Event-Timestamp", stamp)
        .header("X-Event-Signature", new Signature(SECRET, Clock.systemUTC()).sign(utf16, stamp))
        .body(utf16)
        .post("/webhooks/demo-pay")
        .then()
        .statusCode(400);
  }

  @Test
  void staticWorkspaceHasSecurityHeadersToo() {
    given()
        .auth()
        .preemptive()
        .basic("operator", "DemoEvents2026!")
        .get("/")
        .then()
        .statusCode(200)
        .header("X-Frame-Options", "DENY")
        .header("X-Content-Type-Options", "nosniff")
        .header("Cache-Control", "no-store");
  }

  @Test
  void confirmedButUnrecordedDeliveryCanBeReplayed() throws Exception {
    var f = fixture();
    var id = UUID.randomUUID();
    send(body(f, id, 1, Rules.Status.ACTIVE));
    drain();
    assertTrue(store.markSent(store.claim()));
    assertEquals(0, count("delivery_audit", id));
    store.retry(id, "operator");
    assertEquals("PENDING", value("outbox", "status", "event_id", id));
    assertEquals(1, count("retry_audit", id));
    var event = json.readValue(value("webhook_events", "payload", "event_id", id), Event.class);
    assertTrue(store.recordDelivery(event));
    assertTrue(store.markSent(store.claim()));
    assertThrows(jakarta.ws.rs.WebApplicationException.class, () -> store.retry(id, "operator"));
  }
}
