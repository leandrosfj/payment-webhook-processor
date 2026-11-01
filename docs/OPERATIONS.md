# Local operation and recovery

## Start, use, stop

Docker Engine/Desktop with Compose is required. Run from this repository:

```sh
docker compose up --build -d --wait
docker compose ps
```

Open <http://localhost:3002> and use `operator / DemoEvents2026!`. The app runs as UID/GID 10001 with dropped capabilities/no-new-privileges. Only loopback app port 3002 is published. PostgreSQL and RabbitMQ are on the private Compose network. Persistent volumes hold ledger and broker data; fixtures are inserted once by Flyway V1. The broker connector declares the direct exchange, queue, binding and DLQ; there is no imported definitions file with hidden bootstrap users.

```sh
docker compose down
```

Preserves volumes. Do not add `-v` for routine shutdown. Do not start the apps just to inspect source/screenshots. Testcontainers suites use separate temporary services and clean them after the test run.

## Configuration

Copy `.env.example` to `.env` only if overriding the public fictional defaults. `.env` is ignored.

| Variable          | Default / purpose                                                           |
| ----------------- | --------------------------------------------------------------------------- |
| PORT              | 3002, host loopback port; internal app remains 3002                         |
| PUBLIC_ORIGIN     | http://localhost:3002, exact operator browser origin; change with host port |
| DEMO_PASSWORD     | Public fictional local operator password                                    |
| SIGNING_SECRET    | Public fictional local HMAC fixture, minimum 32 characters                  |
| DB_PASSWORD       | Public fictional local PostgreSQL fixture                                   |
| RABBITMQ_PASSWORD | Public fictional local RabbitMQ fixture                                     |
| DEMO_ENABLED      | true, enable synthetic scenario/recovery endpoints                          |

For port 3003 set both PORT=3003 and PUBLIC_ORIGIN=http://localhost:3003; pass BASE_URL=http://localhost:3003 to browser/smoke tools. The simulator still calls trusted loopback port 3002 inside the container. Never point it at an external provider. Existing database/broker volumes retain their original passwords; changing only an environment value does not rotate credentials already stored in those services. Rotate deliberately, preserving data, rather than deleting volumes to fix authentication.

Outside Compose, Java21/Maven uses DATABASE_URL, DB_USER/DB_PASSWORD and RABBITMQ_HOST/PORT/USER/PASSWORD. Node22 is verification tooling only. No local Maven/node development daemon is needed for the delivered app.

## Inspect safely

```sh
docker compose logs --tail=100 app
docker compose exec -T postgres psql -U ledger -d ledger -c "SELECT status,count(*) FROM outbox GROUP BY status;"
docker compose exec -T rabbitmq rabbitmqctl list_queues name messages_ready messages_unacknowledged
```

Logs use JSON and stable event IDs without signing secrets or raw request bodies. The health endpoint verifies persistence availability; RabbitMQ can be down while ingress persists pending work. Inspect all four receipt stages before interpreting a successful send as a completed delivery.

## Recovery cases

| Observation                  | Response                                                                                                                                                     |
| ---------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| Inbox PENDING                | Inspect storage/worker logs. The original event is persisted; do not create a new ID to hide it                                                              |
| OBSOLETE / REDUNDANT         | Expected revision result; no new outbox is needed                                                                                                            |
| CONFLICT                     | Inspect current/requested revision and terminal cancellation; no automatic overwrite or reconciliation is implemented                                        |
| Outbox PENDING / SENDING     | Allow bounded retries/15-second lease recovery; do not treat it as delivered                                                                                 |
| DEAD with missing.demo       | Deliberate simulator fault; Restore route and retry records actor/time and preserves event identity                                                          |
| DEAD on normal route         | Restore storage/broker/topology first, then Replay delivery                                                                                                  |
| SENT without recorded effect | It may still be in transit. Refresh, inspect consumer logs and DLQ. After resolving the cause, request audited same-ID replay; a stale action can return 409 |
| Message in DLQ               | Inspect its identity/payload and reason. Unknown/malformed content has no canonical event to replay; do not blindly requeue it                               |
| Database down                | Health/ingress return 503. Restore DB; resend uncertain HTTP requests with original body/ID and a current HMAC timestamp                                     |
| Broker down                  | Inbox can commit; outbox waits/retries. After restore it either delivers automatically or needs explicit replay if attempts exhausted                        |

Manual replay does not remove DLQ entries. A canonical event can be republished while the old DLQ record remains for inspection; its consumer identity prevents duplicate committed effects. The demo does not implement bulk retries, DLQ deletion, arbitrary route editing or provider reconciliation.

## Backup and restore

A private GitHub backup protects source, history and screenshots; it does not contain runtime database/broker volumes. For a consistent demo database dump, stop the app first, keep PostgreSQL running, and store the dump outside the repository:

```sh
docker compose stop app
docker compose exec -T postgres pg_dump -U ledger -d ledger -Fc > /private/tmp/webhook-ledger-backup.dump
docker compose start app
```

The filename is a local example; choose an appropriate private backup location. Broker volume backup is separate and must follow the broker's offline backup procedure. A restore exercise is future work; no tested disaster-recovery time is claimed. Do not import a dump into an active populated demo and assume it is a safe restore.

## Verification and shutdown discipline

See [testing](TESTING.md). `scripts/smoke.py --outages` intentionally stops only this Compose project's broker/database and restores each in finally blocks. Run it serially with browser scenarios. After checks, run `docker compose down`, confirm no project containers or app listeners remain, and retain both named volumes. CI has an always-run teardown too.
