# Delivery matrix and evolution

Status: first slice delivered for owner review on2026-11-01. Local and hosted Java/API/outage/browser verification passed; original screenshots inspected, private backup verified and local services stopped with volumes retained. Implementation does not claim the complete larger billing target.

| Capability     | First slice                                                                        | Later target                                                      |
| -------------- | ---------------------------------------------------------------------------------- | ----------------------------------------------------------------- |
| Provider       | Synthetic signed simulator                                                         | Separate FakePay API; optional approved official sandbox          |
| Ingress        | Raw HMAC/timestamp,64KiB limit, persisted idempotency and pairing validation       | More explicitly versioned public provider adapters                |
| State          | Authoritative revision comparison and terminal cancellation                        | Provider-specific transition/reconciliation rules                 |
| Processing     | One scheduled inbox worker with atomic state/inbox/outbox                          | Partition/FIFO per customer with cross-customer concurrency proof |
| Publication    | Mandatory routing, publisher confirms, leased/fenced attempts                      | Measured throughput/backpressure, deliberate scale-out            |
| Consumer       | Canonical payload binding, deduplicated version-aware projection, ACK after commit | Additional independent idempotent consumers                       |
| Recovery       | Four attempts, explicit terminal state, audited same-ID replay, real DLQ           | DLQ inspection/admin UX and retention policies                    |
| Administration | Seeded fictional customer/plan, scenario-created subscriptions                     | CRUD, cycles, synthetic discounts/fees/split                      |
| Frontend       | Operator ledger and scenario/recovery workspace                                    | Richer browsing/export and full accessibility audit               |
| Evidence       | Real PG/Rabbit tests, HTTP outages, browser and screenshots                        | Load figures only after actual benchmark                          |

## First slice acceptance

- [x] Contract tests initially fail, then HMAC/revision/retry rules pass.
- [x] Real concurrent duplicate ingress produces one persisted event.
- [x] SQL failure proves state/inbox/outbox rollback together.
- [x] Broker routing/confirm, duplicate delivery, ACK-gap, canonical-payload and DLQ checks pass.
- [x] Finite retries, fencing and audited same-ID replay pass.
- [x] Actual broker/database-outage HTTP smoke passes with safe restoration.
- [x] Browser desktop/mobile flow and inspected original image catalog.
- [x] Complete final docs, independent review and confidential-reference/history scan.
- [x] Private GitHub backup with verified source/asset hashes and hosted CI.
- [x] All local project services/processes stopped; volumes preserved.

## Future work

- [ ] Production identity, TLS, distributed limits and dedicated runtime/migration roles.
- [ ] Separate synthetic provider and scheduled reconciliation with divergence audit.
- [ ] Per-customer partitions/FIFO and failure isolation with measured concurrency.
- [ ] Full customer/plan/subscription administration and synthetic financial examples.
- [ ] Export/retention policy and more complete operations tooling.
- [ ] Measured load, full accessibility/browser matrix and restore-from-backup exercise.
- [ ] Owner review and explicit authorization before any public release/profile changes.
