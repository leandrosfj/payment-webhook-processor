# Full scope and first delivery

This independent portfolio demonstration uses a synthetic provider and fictional customers, plans, subscriptions and events. It does not charge money, capture card data, integrate a real gateway or copy commercial code/rules.

## Complete target retained

1. Customer/plan/subscription administration, cycles, synthetic discount/interest/late-fee examples, cancellation and plan changes.
2. A separate FakePay gateway contract, tokenization/charge/split simulation and an optional authorized official sandbox adapter.
3. Signed raw webhooks, durable inbox, event identity/hash collision handling and replay protection.
4. Ordered processing per customer/partition, explicit subscription state rules and out-of-order handling.
5. Transactional outbox, real messaging, bounded retries/backoff, dead letters and audited reprocessing.
6. Scheduled reconciliation against authoritative provider state, with explicit divergence handling.
7. Simulator, operational evidence, reproducible tests and comprehensive documentation.

## Implemented first slice

Java21/Quarkus, PostgreSQL/Flyway, explicit JDBC/JTA transactions, RabbitMQ publisher confirms/mandatory routing and a SmallRye consumer. The HTTP API persists a validated/HMAC-signed event before202, deduplicates identical raw payloads and rejects reuse with different bytes. Customer/subscription pairing must already exist. Operators authenticate through a local HTTP Basic demo identity; mutations also require exact Origin and JSON.

The inbox worker compares provider-authored snapshot revisions under row locks. Lower revision is OBSOLETE; equal revision/same state is REDUNDANT; equal revision/different state is CONFLICT. A locally observed CANCELED subscription cannot reactivate. Higher revisions for other states are authoritative snapshots, not a universal gateway's transition model. Updating subscription, inbox decision and outbox is one PostgreSQL transaction.

Publication is outside that transaction. A15-second lease and claim token fence stale completions. Broker acknowledgement plus valid routing precede SENT. Lost confirmations can cause redelivery, so a consumer commits its identity marker, version-aware projection and audit together beforeACK. It accepts only the canonical outbox payload. Delivery is at least once; effects are idempotent, without an exactly-once claim.

Four publication attempts (initial plus1/5/30-second retries) end in a visible DEAD state when exhausted. A lease exhausted with an unknown result also becomes terminal. Replay is authenticated/audited and preserves the event ID. Valid but uncommitted consumer messages are rejected to a real DLQ rather than requeued indefinitely; a canonical outbox event can be republished by an operator if its effect is unrecorded. Malformed/unmatched messages remain in the DLQ for inspection.

The simulator creates a fictional subscription and sends real loopback HTTP webhooks: normal, duplicate, stale, conflict and intentionally unroutable publication. The latter uses an actual missing routing key and supports explicit route restoration/retry. The browser never receives the signing secret. The UI follows received/processed/published/committed evidence and keeps requested versus stored state separate.

## Deliberate boundaries

One app instance with serial inbox scheduling; no per-customer concurrent FIFO guarantee, multi-tenant administration, reconciliation scheduler, live provider, billing or production identity management in this slice. PostgreSQL is the local source of truth and Flyway runs under the local app/database owner; production role separation is future hardening. Query/UI windows are bounded, not a complete audit export. Counts describe persisted distinct events/deliveries, not received HTTP attempts or real transactions.

## Delivery rules

Private GitHub backup only until the owner approves public release. Preserve full scope and matrix of current/future work. Use English docs/README with a Portuguese overview, API/model/decisions/operations/security/testing/review guides and real original desktop/mobile PNGs with reproducible catalog. No invented working states, load numbers, hosted CI results or legal/security certification. Stop local project processes/services after verification; preserve volumes. Private provenance/exposure notes stay outside the repository.
