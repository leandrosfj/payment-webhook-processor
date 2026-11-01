# Architecture and data model

One Java 21/Quarkus 3.39.5 application serves the webhook, authenticated operator API, static workspace, scheduled inbox/outbox workers and SmallRye RabbitMQ consumer. PostgreSQL owns durable state; RabbitMQ carries at-least-once notifications. JDBC through Agroal participates in Narayana JTA transactions. Flyway creates schema and fictional fixtures.

```mermaid
flowchart LR
  S[Server-side synthetic signer] -->|raw HMAC HTTP| H[Webhook ingress]
  H -->|commit before 202| I[(PostgreSQL inbox)]
  I --> W[Serial inbox worker]
  W -->|one transaction| T[(Subscription + decision + outbox)]
  T --> P[Leased publisher]
  P -->|mandatory + confirms| R[RabbitMQ direct exchange]
  R --> C[Manual ACK consumer]
  C -->|one transaction| E[(Identity + projection + audit)]
  E -->|commit returns before ACK| C
  C -->|reject on failure| D[Dead-letter queue]
  O[Authenticated operator] -->|snapshot / audited replay| T
```

## Atomic boundaries

1. **Ingress:** validate bounded raw body/signature/schema and existing customer/subscription pair. INSERT inbox ON CONFLICT by event ID. A stored SHA-256 distinguishes identical raw bytes from collision. Return 202 for first persistence, 200 for identical replay, 409 for changed content. Database failure returns 503. A 202 acknowledges persistence, not completed state processing or delivery.
2. **Inbox:** lock one pending event and its subscription; compare revision/state. Subscription update, inbox APPLIED decision and outbox insert commit together. OBSOLETE/REDUNDANT/CONFLICT decisions do not create an outbox row. SQL failure rolls back the entire boundary.
3. **Publisher:** commit a claim before network I/O. Increment attempt and attach a UUID token with a 15-second lease. Publish persistent JSON with stable message ID and mandatory routing, wait for broker confirm and detect returned messages. Only then mark SENT using the matching token. This is not a DB/broker distributed transaction.
4. **Consumer:** verify parsed event equals the canonical outbox event. Insert unique `(consumer,event_id)`, update a subscription projection only for a higher revision, and insert delivery audit in one transaction. Return from the CDI transactional call before ACK. Duplicate identity is an acknowledged no-op; an older accepted projection is audited STALE.
5. **Replay:** change eligible outbox state to PENDING and record actor/time together. Preserve event ID and payload. Eligibility is DEAD, or SENT without an existing delivery audit. A concurrent completed delivery may render a stale UI action unavailable; the API checks eligibility again.

ACK loss after commit does not roll back the database. Redelivery finds the identity marker and does not repeat the effect. Confirm loss may publish the same event again. Fencing prevents stale DB completion after a newer claim; it cannot stop an already-sent network publication, so consumer idempotency remains necessary.

## Tables

| Table                | Identity and purpose                                                                                                         |
| -------------------- | ---------------------------------------------------------------------------------------------------------------------------- |
| `customers`, `plans` | Fictional seed identities; plan price is illustrative metadata, no billing calculation                                       |
| `subscriptions`      | UUID, customer/plan, current snapshot status and revision; composite `(id,customer_id)` pairing                              |
| `webhook_events`     | Unique event UUID, fixed provider demo-pay, raw bytes, hash, JSONB, revision, inbox decision and received time               |
| `demo_faults`        | Explicit simulator-only event/routing override; no arbitrary destination                                                     |
| `outbox`             | One row per applied inbox event, canonical payload, route, status, attempts, next attempt, lease/token and confirmation time |
| `processed_messages` | Unique consumer/event identity in the same transaction as its effect                                                         |
| `consumer_state`     | Highest committed delivered revision per subscription                                                                        |
| `delivery_audit`     | One committed consumer outcome per outbox event: APPLIED or STALE                                                            |
| `retry_audit`        | Operator replay actor/time for the same event                                                                                |

UUIDs and UTC instants are used throughout. Incoming revision is an integer 1..1,000,000,000. Partial indexes support pending inbox and due outbox selection. Payload retention is unbounded in this local slice; production retention/export remains a deliberate follow-up.

## State and retry rules

Subscription status is PENDING, ACTIVE, PAST_DUE or CANCELED. Lower revision → OBSOLETE. Equal revision + same state → REDUNDANT. Equal revision + different state → CONFLICT. A locally observed CANCELED subscription cannot reactivate. Other higher revisions are authoritative synthetic snapshots; these rules do not model every payment provider.

Outbox states: PENDING → SENDING → SENT, or PENDING again after an unsuccessful attempt. Four attempts total: initial then delayed retries after 1, 5 and 30 seconds. Timing also includes the one-second scheduler and bounded network calls. Exhaustion → DEAD. An expired lease at the final attempt has an unknown result and becomes DEAD for operator review. Manual replay starts a fresh four-attempt budget and records the request; it does not create another business event.

## Broker topology and failure behavior

Direct durable exchange `ledger.events`, queue `ledger.deliveries`, routing key `subscription`. SmallRye declares the queue/binding and a durable dead-letter queue `ledger.deliveries.dlq` via exchange `ledger.dlx`, key `dead`. Deliberate simulator route `missing.demo` has no binding. Publisher confirms alone would not prove routing; mandatory returns are checked too.

Malformed, unmatched or uncommittable messages are negatively acknowledged with reject-to-DLQ behavior. They do not spin in an unlimited requeue loop. A broker-confirmed event without consumer audit can be republished from the canonical outbox after storage/consumer recovery; inspect the DLQ separately. The DLQ is not automatically drained by the panel.

The health probe reports database availability for durable ingress, not broker delivery readiness. Broker downtime can coexist with healthy ingress and a growing outbox. Database downtime must never yield a successful persistence acknowledgement.

## Read model and scaling limits

The operator snapshot uses one SQL statement for a consistent database snapshot, with latest-100 windows per collection. Counts query full persisted tables. The UI shows latest eight inbox events and four updated subscriptions; an old selection may be outside the window. Unresolved means DEAD or SENT without delivery audit, including messages still in transit. Counts are not payment totals.

The scheduled inbox and publisher each skip overlapping invocations in one app instance. Serial inbox processing is intentional; multi-instance/per-customer FIFO and throughput claims are not part of this delivery. The publisher opens a bounded connection per attempt for simple failure isolation; pooling, batching, concurrency and capacity work need measurements before expansion.
