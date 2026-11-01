# Operator workspace design

A quiet audit workspace for following one event from reception to its committed effect. The central visual is the selected event's four-step receipt strip; tables and inspector carry the evidence. This is an engineering demonstration, so inbox/outbox terminology is explained where it helps diagnose delivery.

Palette: paper #f7f4ec, forest #153f36, ink #263c35, rust #c4552d, gold #d8ac58, rule #dcd6c9. Georgia headings give the ledger a recognizable voice; system sans-serif is used for controls and readable data. No downloaded fonts, promotional hero, gradient or decorative illustration.

Desktop: compact simulator on the left, a wide event activity table in the center, and a selected-event receipt/inspector on the right. Keep event/requested state separate from stored subscription state, and broker-confirmed publication separate from committed consumer effect. Mobile: simulator first, then receipt, then a bounded recent-events list; tables scroll inside their region without widening the page.

Revision after self-review: remove generic statistic cards and use a simple count band aligned to the event ledger. Keep one memorable visual—the receipt strip—rather than adding a dashboard chart that conveys no real series. Unknown/unavailable data uses a dash and explicit error; real empty data invites running a scenario. Actions have literal labels; terminal failure offers authenticated recovery. Respect keyboard focus and reduced motion.
