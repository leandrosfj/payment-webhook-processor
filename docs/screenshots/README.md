# Original screenshot catalog

14 full-page PNGs captured from the actual running local application with fictional data. No mocked success, generated interface, external product or private account is shown. English UI is intentional for the portfolio. Reuse these originals for README, portfolio and presentation crops; retain the unedited source here.

Capture context: client/session2026-10-31; UTC times can cross midnight. Chromium via Playwright; desktop CSS viewport1440×1080, mobile390×844, device scale2. PNG dimensions include the full document. All catalog states were visually inspected for clipping, legibility, state consistency and exposure. The page has no whole-document horizontal overflow. Mobile places the selected receipt before the recent event list.

## Reproduce

```sh
npm ci
npx playwright install chromium
docker compose up --build -d --wait
npm run screenshots
docker compose down
```

The first browser flow runs real signed server-side scenarios, broker routing failure, four bounded attempts and recovery, once per viewport. Existing demo data/volumes are preserved; event UUIDs, timestamps and counts vary naturally. The initial workspace image may already contain previous fictional events, not a fabricated empty database. Failure capture waits for real DEAD; recovery capture waits for real SENT and APPLIED. The separate stale-snapshot UI regression does not capture portfolio images.

## Catalog

| Scenario / evidence                                                                | Desktop original                                   | Mobile original                                  |
| ---------------------------------------------------------------------------------- | -------------------------------------------------- | ------------------------------------------------ |
| **workspace** — Initial authenticated workspace; no selected event                 | [2880×2884](v0.1.0-workspace-desktop.png)          | [780×4020](v0.1.0-workspace-mobile.png)          |
| **healthy-delivery** — Inbox APPLIED, publication SENT, consumer APPLIED           | [2880×3020](v0.1.0-healthy-delivery-desktop.png)   | [780×5156](v0.1.0-healthy-delivery-mobile.png)   |
| **duplicate-replay** — Actual 202 then 200; same identity, one committed effect    | [2880×3020](v0.1.0-duplicate-replay-desktop.png)   | [780×5192](v0.1.0-duplicate-replay-mobile.png)   |
| **stale-event** — Older revision OBSOLETE; stored state remains newer              | [2880×3020](v0.1.0-stale-event-desktop.png)        | [780×5156](v0.1.0-stale-event-mobile.png)        |
| **revision-conflict** — Same revision with different state CONFLICT; no new outbox | [2880×3020](v0.1.0-revision-conflict-desktop.png)  | [780×5232](v0.1.0-revision-conflict-mobile.png)  |
| **failed-route** — Actual absent broker route: DEAD after four attempts            | [2880×3020](v0.1.0-failed-route-desktop.png)       | [780×5460](v0.1.0-failed-route-mobile.png)       |
| **recovered-delivery** — Route restored; same event SENT and consumer APPLIED      | [2880×3020](v0.1.0-recovered-delivery-desktop.png) | [780×5156](v0.1.0-recovered-delivery-mobile.png) |

## Representative originals

![Healthy desktop delivery](v0.1.0-healthy-delivery-desktop.png)

![Real exhausted routing failure](v0.1.0-failed-route-desktop.png)

![Recovered mobile receipt](v0.1.0-recovered-delivery-mobile.png)

Screenshots establish only the states shown. Transaction rollback, HMAC enforcement, ACK timing, lease ownership and real service outages are verified by the Java/HTTP tests described in [testing](../TESTING.md).
