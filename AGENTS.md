# Project instructions

- Preserve the full scope and roadmap in docs/; deliver behavior in small verified slices.
- State/inbox/outbox commit atomically; never confirm ingestion before persistence or ACK consumption before commit. At-least-once delivery with idempotent effects, never exactly-once claims.
- HMAC verifies raw bytes with timestamp bounds; operator mutations require authentication, exact Origin and JSON. No real money, cards, provider credentials or personal data.
- Keep documentation, tests and the screenshot catalog in sync with behavior.
