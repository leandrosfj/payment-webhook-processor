# Security, provenance and exposure boundaries

This is a local independent demonstration, with fictional identities and no card/payment/provider account. The repository remains private pending owner review. Engineering checks do not constitute legal ownership advice or a security certification.

## Implemented controls

- Raw-byte HMAC-SHA256 with constant-time comparison, strict ten-digit timestamp and ±300-second window; startup rejects a signing secret shorter than 32 characters.
- 64 KiB bounded streaming ingestion, including chunked bodies; UTF-8-only JSON, unknown/duplicate fields and trailing tokens rejected, no fractional/string integer coercion or numeric enum ordinals.
- Database event uniqueness/hash collision checks, existing customer/subscription pairing and prepared SQL parameters.
- Canonical outbox payload verification before consumer identity/effect commit; malformed or uncommittable messages reject to a real DLQ.
- Local HTTP Basic operator identity, role checks, exact Origin plus JSON on mutations; replay actor/time stored atomically. HMAC key stays server-side; no browser signing endpoint returns it.
- Same-origin CSP, frame blocking, no-sniff, same-origin referrer policy and no-store across API and static workspace. UI escapes rendered values, has no third-party scripts/fonts and discards obsolete fetch results.
- App port bound to loopback; no published database/broker/management ports. Runtime is non-root with dropped capabilities. Local rate bound does not trust forwarded IP headers.
- No request bodies, authorization headers or signing secrets intentionally logged. Snapshot shows synthetic payloads; source and screenshots contain only public fictional fixtures.

## Deliberate local boundaries

The default credentials and HMAC fixture in configuration/.env.example are intentionally public demonstration values. They are not useful production secrets. HTTP Basic has a native browser credential lifecycle and this slice has no account administration/logout/rotation workflow. Do not deploy unchanged with public access; a public service needs real identity, TLS, service credentials, dedicated migration/runtime DB roles, distributed ingress limits and explicit data retention.

Flyway runs with the local database owner, and delivery metadata/payload retention is unbounded. One app instance and bounded read windows are assumed. No payment compliance, production hardening, dependency vulnerability-free status, load figure or independent penetration test is claimed.

## Dependencies and supply chain

Java/Quarkus BOM, Maven plugin/tool versions and Node dev tools are pinned in pom/lockfiles. PostgreSQL/RabbitMQ/JDK container tags follow the declared major/minor lines and are not digest-pinned; rebuilds can receive image patch updates. Maven wrapper is the Apache wrapper distributed with its original license notice. See [third-party notices](../THIRD_PARTY_NOTICES.md).

`npm audit --audit-level=low` is a CI gate for the locked Node development tools; it does not audit Maven artifacts, OS images or business behavior. Java integration tests and source review establish the specific described behavior, not absence of all vulnerabilities. Revisit advisories and container digests before a public deployment.

## Intellectual property and publication

Only general engineering patterns and independently authored synthetic examples belong here. Do not add commercial source, client names, real payloads, credentials, private architecture documents, employer-specific rules/metrics or screenshots of professional systems. Private provenance/exposure notes stay outside this Git repository. Automated secret/reference scans are supporting checks, not proof of ownership or contractual permission.

A public repository necessarily reveals its source and design choices. Keep commercial differentiation, integrations and business rules private; this slice is intended to reveal enough generic engineering to be reviewable. Before changing visibility, review code, complete Git history, documentation, image contents, license and origin of every artifact. MIT permits reuse of the independent material; the owner must approve public publication separately. Keeping a backup private does not authorize making it public later.
