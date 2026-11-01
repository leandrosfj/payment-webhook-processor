# Implementation record

- The owner approved the proposed first slice after Funnel's dependency remediation. Full product scope remains in the specification/roadmap.
- Ruling: Quarkus 3.39.5 on Java21, JDBC via Agroal/JTA with explicit PostgreSQL locks/ON CONFLICT instead of ORM mapping. Preserve the same atomic boundaries with less duplicated persistence structure.
- Initial contract tests failed for HMAC/revision/retry stubs, then passed. HTTP integration initially returned404 for missing ingress; implemented persisted idempotency and strict signature/body validation, verified with real PostgreSQL.
- Twelve concurrent duplicates produce one202 and eleven200 responses, a single raw stored event and matching payload hash. Conflicting content and foreign customer/subscription pairs are rejected.
- State/inbox/outbox commit in one transaction. An injected PostgreSQL outbox constraint failure proves all three roll back. Revisions are provider-authored snapshots; this does not claim generic ordering for arbitrary payment providers.
- Ruling: initial plus three retries (1/5/30s), four attempts total; a15s claim lease and UUID owner token fence stale completion. Expired final uncertainty becomes DEAD/manual replay rather than guessing delivery outcome.
- RabbitPublisher uses mandatory routing and publisher confirms outside a DB transaction; SmallRye consumes with manualACK after the Store transaction returns. Real Rabbit test exposed that wildcard/native incoming payload is a Vert.x Buffer; parse its exact bytes rather than casting to String/JsonObject. Regression now passes.
- Tests demonstrate actual Rabbit duplicate delivery, post-commit ACK failure/redelivery, canonical payload binding, malformed-message DLQ and no duplicate committed projection.
- Quarkus REST supplies a leading slash in UriInfo.getPath; the initial Origin guard missed it. Observed the exact path and normalized the prefix; a real403 regression now passes.
- Basic demo identity, loopback-only Compose port, exact mutation Origin/JSON and server-only HMAC secret are local demo boundaries. No real provider/payment/card is implemented.
- Current Java checkpoint:17 tests pass. UI/Compose/browser/hosted CI completion remains pending.
