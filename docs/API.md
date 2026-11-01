# HTTP API

Base URL: `http://localhost:3002`. JSON field names are case-sensitive. This is a synthetic demo-pay contract, not an adapter for a commercial gateway. No OpenAPI endpoint is implemented in this slice.

## Signed ingress

`POST /webhooks/demo-pay` uses HMAC instead of operator Basic auth.

```json
{
  "eventId": "55555555-5555-4555-8555-555555555555",
  "customerId": "11111111-1111-4111-8111-111111111111",
  "subscriptionId": "22222222-2222-4222-8222-222222222222",
  "revision": 1,
  "state": "ACTIVE",
  "occurredAt": "2026-10-31T12:00:00Z"
}
```

All fields are required. IDs are UUIDs and the subscription must belong to that customer. `revision` is a JSON integer from 1 through 1,000,000,000; numeric strings and fractions are rejected. `state` is exactly PENDING, ACTIVE, PAST_DUE or CANCELED; numeric enum ordinals are rejected. `occurredAt` is an ISO-8601 instant supplied by this synthetic provider; revision drives ordering, not this timestamp.

Unknown fields, duplicate field names, trailing JSON documents and invalid UTF-8 are rejected. Use `Content-Type: application/json` or `application/json; charset=utf-8`; quoted UTF-8 is accepted. Other charset parameters and any Content-Encoding are rejected. Body limit is 65,536 raw bytes, including requests without Content-Length. JSON/UUID/instant parsing is followed by the Event record's semantic checks.

Headers:

- `X-Event-Timestamp`: ten decimal digits, Unix seconds within ±300 seconds of the server clock.
- `X-Event-Signature`: 64 hexadecimal characters, the SHA-256 HMAC described below.

```text
signed_bytes = ASCII(timestamp) + ASCII(".") + exact_request_body_bytes
signature = hex(HMAC-SHA256(secret, signed_bytes))
```

Do not reserialize the body after signing. Whitespace/order changes count as different raw content even if JSON meaning is equivalent. Timestamp may be refreshed when replaying identical body bytes. The body hash, not the timestamp/signature, is persisted for identity collision checks. A 300/minute per-source-IP in-memory bound (up to 1,000 active buckets) protects this single local instance; forwarded IP headers are not trusted.

| Status | Meaning                                                                          |
| ------ | -------------------------------------------------------------------------------- |
| 202    | New inbox event committed; asynchronous processing/delivery may still be pending |
| 200    | Identical body for an already stored event ID; no second event                   |
| 400    | Invalid schema, state, revision, encoding bytes or JSON shape                    |
| 401    | Missing/invalid HMAC or timestamp outside the window                             |
| 404    | Unknown customer/subscription pair                                               |
| 409    | Event ID already used with different raw content                                 |
| 413    | Body exceeds 64 KiB                                                              |
| 415    | Unsupported media type, charset or content encoding                              |
| 429    | Local ingress bound reached                                                      |
| 503    | Required persistence unavailable; no successful acceptance is claimed            |

Success: `{ "eventId": "…", "persisted": true, "duplicate": false }`. Errors use bounded framework responses; clients should depend on status, not exception formatting. A timeout after sending is uncertain: replay the same event ID/body with a current signature instead of inventing another event.

## Operator API

All `/api/*` routes require HTTP Basic demo user `operator` with the configured DEMO_PASSWORD. Mutations require an exact Origin equal to PUBLIC_ORIGIN and JSON content type. Authenticated GET is read-only; cross-origin access is not enabled.

```sh
curl -u 'operator:DemoEvents2026!' http://localhost:3002/api/snapshot
curl -u 'operator:DemoEvents2026!' \
  -H 'Origin: http://localhost:3002' -H 'Content-Type: application/json' \
  -d '{}' http://localhost:3002/api/demo/scenarios/normal
```

| Route                                     | Behavior                                                                                                                                                                                    |
| ----------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `GET /api/snapshot`                       | One coherent SQL snapshot: subscriptions, inbox, outbox, deliveries and retries (latest 100 each), plus full-table counts                                                                   |
| `POST /api/outbox/{eventId}/retry`        | Audited same-ID replay for DEAD or SENT without delivery audit; 200 scheduled, 409 unavailable/stale action                                                                                 |
| `POST /api/demo/scenarios/{name}`         | New fictional subscription and real signed loopback HTTP; names normal, duplicate, stale, conflict, unroutable; 200 includes scenario, subscriptionId, selected eventId and webhookStatuses |
| `POST /api/demo/outbox/{eventId}/recover` | Restore the deliberate missing.demo route for an exhausted DEAD demo event, then audited retry; 409 for other states/routes                                                                 |
| `GET /health/live`                        | Public database availability check: 200 or 503; broker readiness is separate                                                                                                                |

Demo endpoints return 404 when DEMO_ENABLED=false. They never return the HMAC secret. Unknown scenarios return 400. A successful simulator response is evidence of actual HTTP ingestion; delivery still requires inspecting inbox/outbox/consumer state. `stale` and `conflict` wait for the first event's processing before the second; a stalled worker produces an error instead of an invented completed scenario.

Snapshot counts: `received` = distinct persisted inbox rows; `pending` = PENDING/SENDING outbox; `unresolved` = DEAD or SENT without delivery audit; `delivered` = committed audit rows. An unresolved delivery may still be in transit. Not every non-applied inbox event should produce a delivery. The recent UI windows are not an export API.
