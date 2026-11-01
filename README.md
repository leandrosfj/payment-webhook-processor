# Webhook Ledger

A Java event-processing portfolio project: receive a signed synthetic subscription snapshot, persist it before acknowledgement, update state with a transactional outbox, publish through real RabbitMQ, and commit an idempotent consumer effect before ACK.

**Review status:** private backup; owner review is required before any public release. This is an independently authored demonstration with fictional data. It does not charge money or connect to a real payment provider.

![Desktop delivery receipt](docs/screenshots/v0.1.0-healthy-delivery-desktop.png)

## Run locally

Requirements: Docker Engine/Desktop with Compose. Java 21 and Node 22 are only needed for local verification; Docker builds the runtime.

```sh
docker compose up --build -d --wait
```

Open <http://localhost:3002>. Demo identity: **operator / DemoEvents2026!**. The browser uses its native HTTP Basic sign-in. These are public fictional fixtures, not account credentials. Only the app port is published, on loopback; PostgreSQL and RabbitMQ stay on the Compose network.

1. Run **Healthy delivery** and inspect Received → State applied → Published → Effect recorded.
2. Run **Duplicate replay**: the webhook returns 202 then 200; only one distinct event/effect is persisted.
3. Try a delayed older event and a revision conflict; requested state remains separate from stored state.
4. Run **Unroutable delivery**. Four real publication attempts exhaust in roughly 40–60 seconds. Select **Restore route and retry** and observe the same event reach the consumer.

```sh
docker compose down
```

This stops the project and preserves its volumes. See [operations](docs/OPERATIONS.md) for configuration, diagnostics, recovery and backup.

## What the slice demonstrates

- HMAC-SHA256 over exact timestamp/body bytes, a ±300-second timestamp window, strict UTF-8 JSON and a streamed 64 KiB cap.
- Durable inbox with database uniqueness, raw payload/hash, exact-body duplicate acceptance and conflicting-ID rejection.
- Revision-aware subscription snapshots; state, inbox decision and outbox commit in one PostgreSQL transaction.
- Leased/fenced outbox claims, mandatory routing, publisher confirms, finite retries and audited same-ID replay.
- Real RabbitMQ consumption, canonical payload binding, unique consumer/event identity, version-aware projection and ACK after commit.
- A real DLQ for rejected messages and an operational desktop/mobile workspace with server-side signed scenarios.

Delivery is **at least once**. A lost confirm or ACK can cause redelivery. Database uniqueness makes this consumer's committed effects idempotent; this does not establish exactly-once transport or external financial settlement.

## Verification and evidence

Java 21 / Quarkus 3.39.5, PostgreSQL 16, RabbitMQ 4.1, explicit JDBC/JTA, Flyway, SmallRye messaging; native HTML/CSS/JavaScript and Playwright. The implementation avoids a second frontend application/framework.

```sh
./mvnw -B spotless:check verify
npm ci
npm audit --audit-level=low
npm run lint
npx playwright install chromium
# With Compose running:
python3 scripts/smoke.py --outages
npm run test:e2e
```

The Java suite contains 20 tests, with real PostgreSQL/RabbitMQ Testcontainers for integration. The HTTP smoke stops/restores the actual local broker and database. Four browser tests cover desktop/mobile and the recovery interface. See [test evidence and limits](docs/TESTING.md), [independent review](docs/REVIEW.md) and the [14 original screenshots](docs/screenshots/README.md). Hosted CI status is recorded only after a real run in the test guide.

## Documentation

| Guide                                                            | Purpose                                           |
| ---------------------------------------------------------------- | ------------------------------------------------- |
| [Visão geral em português](README.pt-BR.md)                      | Roteiro de revisão e limites da entrega           |
| [Full scope](docs/PROJECT_SCOPE.md) / [roadmap](docs/ROADMAP.md) | Delivered slice and complete future target        |
| [Architecture and data model](docs/ARCHITECTURE.md)              | Atomic boundaries, tables, failure behavior       |
| [API](docs/API.md)                                               | Signing, schema, status codes, operator endpoints |
| [Operations](docs/OPERATIONS.md)                                 | Run, configuration, recovery, backup and shutdown |
| [Security and provenance](docs/SECURITY.md)                      | Demo boundaries, exposure and publication rules   |
| [Decisions](docs/DECISIONS.md)                                   | Tradeoffs and omitted work                        |
| [Testing](docs/TESTING.md) / [review](docs/REVIEW.md)            | Reproduction, regressions and practical limits    |
| [Screenshot catalog](docs/screenshots/README.md)                 | Original reusable desktop/mobile evidence         |
| [Handoff](HANDOFF.md)                                            | Current verified state and next actions           |

Single application instance with serial scheduled inbox processing. Full per-customer concurrent FIFO, reconciliation, administration, a separate synthetic gateway, production identity and real provider adapters remain future work. Counts are persisted distinct events and delivery records, not payment volume or HTTP attempt totals. MIT covers this independent source; third-party notices are retained separately.
