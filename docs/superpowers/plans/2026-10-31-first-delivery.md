# Payment Webhook Processor Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans inline. The owner approved implementation after Funnel audit remediation. Do not pause between tasks; finish with a fresh whole-project review.

**Goal:** Deliver the approved first slice: durable HMAC inbox, authoritative subscription revisions, transactional outbox, real RabbitMQ delivery and an idempotent consumer, with a truthful demo UI.
**Architecture:** One Quarkus service with clear HTTP/store/worker/transport/consumer classes, PostgreSQL/Flyway and RabbitMQ. No distributed transaction: delivery is at least once; effects are deduplicated. Public provider is synthetic.
**Tech Stack:** Java21, published stable Quarkus3.39.5, QuarkusREST/Jackson, Agroal JDBC/JTA, Flyway, SmallRyeRabbitMQ messaging, RabbitMQJavaClient publisher confirms, JUnit/Testcontainers, static HTML/CSS/JS, Playwright, Compose.
**Spec:** payment-webhook-processor-proposal.md in this private planning directory; copy the neutral description into project docs, preserving full scope.

## Global Constraints

Private backup only. Independent synthetic domain, no cards/money/proprietary code. UTC dates, 64KiB streamed body limit, HMAC timestamp window300s. Stable event IDs, raw payload hash, persisted inbox before202. Same ID/different content409. Revision comparison, no canceled reactivation. State/inbox/outbox share a PostgreSQL transaction. Publisher outside transaction; confirms + mandatory routing. Consumer ACK only after commit. Three delayed retries1/5/30s plus initial attempt; after exhaustion, explicit terminal state/manual audited replay. Clear old states vs zeros, no exactly-once claim. Original real desktop/mobile PNGs and complete EN docs/PT overview. Stop services and preserve volumes at end.

## Rulings

- JDBC via Agroal/JTA instead of ORM entities: keep ON CONFLICT and row/lease locks explicit, avoid duplicate persistence mapping. This changes implementation mechanics only, not state/transaction guarantees. User chose Java/Quarkus; record the choice in public decisions.
- First slice serial inbox worker, no per-customer FIFO/concurrent-customer claim. Provider supplies monotonic authoritative snapshot revision. Full FIFO and reconciliation remain roadmap items.
- Four publish attempts total: initial plus three retries. Claim has lease+token; expired last attempt becomes terminal/uncertain and requires replay. Use same event ID on every replay.
- RabbitMQJavaClient does mandatory publish/confirm outside DB transaction; SmallRye handles inbound delivery/manualACK. This ensures a routing failure is not silently recorded as delivered.
- Basic demo auth uses Quarkus embedded demo users with password env. Exact Origin/JSON guard on operator mutations; webhook uses HMAC. Loopback bindings. Not production account management.

## Review Focus

1. Concurrent same event and same revision collision: one effect, no hidden rollback failure.
2. DB outage before commit: no false202; publish/ACK uncertainty: duplicate safe.
3. Wrong sourcecustomer/unknown IDs, stale/canceled revisions: explicit rejection/status.
4. Publisher leases and stale completion tokens: no overwrites by previous owner, finite retries/replay.
5. HMACrawbytes, timestamp boundary/overflow, unsigned/chunked oversized bodies, broker invalid payloads: bounded errors, no secrets, DLQnot infinite loop.

## Task 1 — bounded contracts and ingress

Files pom/mvnw/compose/config, migrations/V1__schema.sql, domain/Event.java, Signature.java, Store.java, WebhookResource.java, OperatorResource.java, SecurityFilter.java; tests/domain and @QuarkusTest integration resource.
- [ ] Write meaningful failing HMAC/state/retry tests, then implement contracts.
- [ ] Real PostgreSQL ingress test initially fails: duplicate/collision/unknown scope and persisted raw/inbox.
- [ ] Implement seed, strict bounded HTTP, demo auth/Origin, inbox; confirm tests/type/package.
- [ ] Commit durable ingress slice.

## Task 2 — processing and messaging

Files Store transaction methods, Engine.java, RabbitPublisher.java, DeliveryConsumer.java; tests real PG/RabbitMQ.
- [ ] Test stale/equal/conflicting/new/canceled snapshots and atomic outbox.
- [ ] Test confirmed routing, duplicate consumer delivery, malformed DLQ, broker outage and replay.
- [ ] Implement leases/four attempts/manual replay and commit-after-DB ACK.
- [ ] Commit verified delivery slice.

## Task 3 — simulator and visual evidence

Files static index/style/app.js; DemoResource.java; scripts/smoke.py; Playwright/config/package-lock; docs.
- [ ] Build small authenticated workspace with state/inbox/outbox/delivery and simulator normal/duplicate/stale/conflict/failure/replay.
- [ ] Exercise actual HTTP and browser desktop/mobile; real broker-outage smoke restores and shuts down safely.
- [ ] Capture real originals with deterministic fixtures and catalog; inspect them.
- [ ] Complete README/API/architecture/operations/security/testing/decisions/review/scope/roadmap/HANDOFF/CI.
- [ ] Fresh independent code review, fix significant findings with regressions, run final gates.
- [ ] Create and push private user-owned GitHub backup; verify remote hashes/privacy and hostedCI.
- [ ] Stop all project processes/services; preserve volumes; final status.
