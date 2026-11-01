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
- Earlier Java checkpoint:17 tests passed before UI/Compose/final review. The final evidence follows below.

## Final local review and evidence — 2026-10-31

- Compose bootstrap exposed imported Rabbit definitions bypassing default-user creation and the connector defaulting to a topic exchange. Removed the unnecessary definitions import and configured direct exchange declaration explicitly. Clean Testcontainers and Compose start with the intended topology.
- Authenticated native workspace, server-side signed simulator and real route-failure recovery implemented. Browser flow validates actual HTTP statuses, persisted decisions, four real failed publication attempts and committed recovery on desktop/mobile.
- Fresh read-only review found permissive Jackson coercion/trailing documents and a missing SENT-without-effect replay action. Both fixed with real failing regressions. Strict UTF-8 and duplicate-field rejection bound the contract further. Static HTML lacked the JAX-RS-only response headers; moved headers to global HTTP configuration and verified them on the actual root response.
- Final review found signed JSON null returning500. Reproduced via actual HTTP before adding explicit non-null Event validation; Java and HTTP smoke now require400.
- Java final run:20 tests (3 contract,17 integration), zero failures/errors. Formatting checked separately. Integration uses real PostgreSQL/RabbitMQ and exercises concurrent duplicates, rollback, leases, confirmation/routing, DLQ, canonical identity, ACK gap and replay.
- Four final browser tests passed in1.9 minutes.14 original real-scenario PNGs recaptured and visually inspected. The focused stale-snapshot test is explicitly separate and produces no portfolio screenshot.
- Final outage smoke passed: strict inputs/body/HMAC/idempotency/revisions; broker down preserves event without false delivery, then recovers; PostgreSQL down returns503 without false202, then recovers. Both services restored. Node audit reports zero for its tooling lockfile.
- Independent final review reports no remaining blocker. Complete neutral documentation and private provenance/exposure note prepared; no commercial source/data or private reference list added to Git.
- Initial remote/shutdown checkpoint was pending; the final2026-11-01 verification below supersedes it.

## Private delivery closure — 2026-11-01

- Private repository created at https://github.com/leandrosfj/payment-webhook-processor; branch feat/first-delivery. All4 initial commits,75 files/Git blob hashes and14 original PNGs match the remote. After this documentation-only closure, verify the final status commit too.
- Hosted CI41269671710 completed successfully against f508d39: Java20, Node install/audit/format, Compose build/start, real HTTP broker/database outages, browser4 and runner teardown. No hosted result was inferred from local success.
- Local Compose stopped/removed without deleting volumes. No project host processes/listeners remain; database and broker named volumes retained. Link Tracker/Funnel also private and stopped.
- Owner review is the remaining product/publication step. Do not publish or expand automatically; complete scope/future choices remain intact.
