# Verification and evidence

Client/session date: 2026-10-31. Some captured UTC times cross midnight; UUIDs, totals and timestamps vary on each run. Fixtures are fictional; no commercial service is contacted.

## Local acceptance

| Gate                                     | Verified result                                                                                   |
| ---------------------------------------- | ------------------------------------------------------------------------------------------------- |
| Java21 `./mvnw -B spotless:check verify` | 20 tests, zero failures/errors; real PG16/Rabbit4.1 Testcontainers for integration                |
| Clean Docker image / Compose             | Application, PostgreSQL and RabbitMQ healthy; only loopback app port published                    |
| Node audit                               | Zero reported Node-tooling vulnerabilities for this lockfile; Maven/OS not covered by npm         |
| HTTP `scripts/smoke.py --outages`        | HMAC/body limits, persisted identity, revision rules, Origin, broker/DB outages and safe recovery |
| Playwright                               | Four tests across desktop 1440×1080 and mobile 390×844, real HTTP/DB/broker scenarios             |
| Visual evidence                          | 14 original full-page PNGs, device scale2; catalog records scenario and dimensions                |
| Independent source review                | Parser strictness and missing UI replay addressed; static header gap also corrected               |

These local gates completed successfully. The last signed-null fix was followed by another full20-test Java run, formatting check, rebuilt healthy Compose image and real HTTP smoke including null400. Earlier final outage smoke and4 browser tests passed with the same delivered UI. This is not a load benchmark.

## Java suite

```sh
./mvnw -B spotless:check verify
```

Requires Java21 and accessible Docker. Testcontainers starts isolated PostgreSQL/RabbitMQ, declares the real direct topology, then cleans them. No tests silently skip a missing Docker prerequisite. Scheduler is disabled in the test profile so state transitions can be exercised deterministically; retry delay scale is zero in tests, with production delay arithmetic separately checked.

`ContractTest` (3): exact-byte HMAC/window/tamper, revision decisions/terminal cancellation, retry boundaries.

`PipelineTest` (17): signed HTTP persistence/replay; invalid HMAC/schema; 12 concurrent duplicate requests (one202, eleven200, one raw row/hash); collision/scope checks; revision/outbox rules; injected SQL failure rolls back state/inbox/outbox; lease token fencing; consumer dedup; real mandatory-routing/confirm and duplicate publish; four attempts/exhaustion/audited replay; post-commit ACK failure and redelivery; real malformed-message DLQ; canonical payload mismatch; operator Origin/auth; strict JSON/UTF-8; static response headers; SENT-without-effect replay and rejection after a committed effect.

Inspect `target/surefire-reports` for actual test counts and zero failure/error totals. Raw local logs are temporary and are not committed because they contain host-specific noise; the tests are the reproducible evidence.

## HTTP and browser checks

```sh
npm ci
npm audit --audit-level=low
npm run lint
npx playwright install chromium
docker compose up --build -d --wait
python3 scripts/smoke.py --outages
npm run test:e2e
```

Run the HTTP outage smoke and browser tests serially; they append real fictional data and intentionally exercise local services. The smoke restores broker/DB in finally blocks. It verifies no false202 during database failure, persisted-but-not-delivered during broker failure, subsequent recovery, raw signature expiry, chunked 65,537-byte rejection, coercion/trailing/UTF-16 rejection and encoded-path Origin guards. It never deletes volumes/data.

Each viewport has two browser tests:

1. Actual normal/duplicate/stale/conflict/unroutable/recovery flow, waits for real persisted states; no page errors and no whole-page horizontal overflow. Four route failures use real broker returns, then real route restoration.
2. A focused UI regression hides an already committed effect in a test-only intercepted snapshot, exposing a stale SENT/no-effect view. The button issues the real replay API; the backend returns409 because the real effect exists. The test restores the real snapshot and sees APPLIED. Separate Java coverage proves actual SENT/no-effect replay eligibility. This intercepted state is **not** captured as portfolio evidence.

## Screenshots

```sh
CAPTURE_SCREENSHOTS=1 npm run test:e2e
```

Only the actual first flow captures the 14 catalog PNGs. Existing data is preserved. Seed IDs and scenarios are fixed, while event IDs/times/totals are naturally different. See [catalog](screenshots/README.md). Screenshots prove the shown UI state; integration tests establish the transaction/ACK claims.

## Known limits

No load/capacity numbers, financial correctness certification, external gateway interaction, reconciliation, multi-instance/per-customer FIFO proof, full accessibility audit, cross-browser matrix, disaster-recovery drill or Maven/container vulnerability scan is claimed. A green run verifies this slice under these conditions, not every production scenario.

## Hosted CI and final record

The first private GitHub CI run [41269671710](https://github.com/leandrosfj/payment-webhook-processor/actions/runs/41269671710) completed successfully against source snapshot `f508d39a76ec828fb37421499d150099eb7386b0` (2026-11-01 UTC; checked on client date2026-11-01).

The fresh runner passed Java formatting plus all20 Java tests, clean Node installation/audit/format, rebuilt Compose, HTTP outage smoke and all4 desktop/mobile browser tests. Its always-run Compose shutdown also succeeded. Later documentation-only status commits do not change the validated application, tests or workflow.

Private backup verification compared the complete Git history, every source/asset Git blob and14 original PNGs with GitHub; all matched. Final local shutdown was checked separately: no running project containers, host processes or listeners on3002; ledger/broker volumes retained. Link Tracker and Funnel were also confirmed private and stopped, with their own volume data preserved. Private detailed verification/provenance records remain outside this repository.
