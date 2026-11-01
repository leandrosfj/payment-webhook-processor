(() => {
  const $ = (id) => document.getElementById(id);
  const escape = (value) =>
    String(value ?? "").replace(
      /[&<>"']/g,
      (c) =>
        ({
          "&": "&amp;",
          "<": "&lt;",
          ">": "&gt;",
          '"': "&quot;",
          "'": "&#39;",
        })[c],
    );
  const short = (id) => (id ? id.slice(0, 8) : "—");
  const time = (value) =>
    value
      ? new Intl.DateTimeFormat("en-US", {
          hour: "2-digit",
          minute: "2-digit",
          second: "2-digit",
          timeZone: "UTC",
          hour12: false,
        }).format(new Date(value)) + " UTC"
      : "—";
  const classes = {
    APPLIED: "good",
    SENT: "good",
    ACTIVE: "good",
    OBSOLETE: "muted",
    REDUNDANT: "muted",
    PENDING: "pending",
    SENDING: "pending",
    DEAD: "bad",
    CONFLICT: "bad",
    PAST_DUE: "pending",
    CANCELED: "muted",
    STALE: "muted",
  };
  const badge = (state) =>
    `<span class="badge ${Object.hasOwn(classes, state) ? classes[state] : "muted"}">${escape(state)}</span>`;
  const help = {
    normal:
      "A new revision updates the subscription and is delivered through the outbox.",
    duplicate:
      "The exact same signed payload is sent twice. Only one event is persisted.",
    stale:
      "Revision 2 is processed first. A delayed revision 1 must not replace it.",
    conflict:
      "Two different states claim revision 2. The second event requires review.",
    unroutable:
      "A real broker route is deliberately absent. Four attempts end in a visible failure; restore the route to recover.",
  };
  let data = null,
    selected = "",
    busy = false,
    requestVersion = 0,
    controller,
    timer,
    stopped = false;
  let tableVersion = "",
    subscriptionVersion = "",
    inspectorVersion = "",
    renderedSelection = "";
  async function request(path, options = {}) {
    const response = await fetch(path, {
      credentials: "same-origin",
      ...options,
      headers: { "Content-Type": "application/json", ...options.headers },
    });
    let value;
    try {
      value = await response.json();
    } catch {
      value = {};
    }
    if (!response.ok)
      throw new Error(
        {
          401: "Authentication is required. Reload the page to sign in.",
          403: "The action requires the configured workspace origin.",
          409: "The event is no longer available for this action. Refresh its receipt.",
          503: "Required storage is unavailable. Try again after it recovers.",
        }[response.status] || `Request failed (${response.status}).`,
      );
    return value;
  }
  function render() {
    for (const key of ["received", "pending", "unresolved", "delivered"])
      $(key).textContent = data
        ? new Intl.NumberFormat("en-US").format(data.counts[key])
        : "—";
    $("run").disabled = busy || !data;
    const events = data?.inbox.slice(0, 8) ?? [];
    const nextTable = JSON.stringify(events) + String(data === null);
    if (nextTable !== tableVersion) {
      const focused = document.activeElement?.dataset?.selectEvent;
      $("events").innerHTML = events.length
        ? `<table><thead><tr><th scope="col">Event</th><th scope="col">Requested state</th><th scope="col">Revision</th><th scope="col">Processing</th></tr></thead><tbody>${events.map((e) => `<tr data-event-row="${escape(e.event_id)}"><td><button class="event-link" data-select-event="${escape(e.event_id)}" title="${escape(e.event_id)}">${escape(short(e.event_id))}</button><small>${escape(time(e.received_at))}</small></td><td>${escape(e.state)}</td><td>${escape(e.revision)}</td><td>${badge(e.status)}</td></tr>`).join("")}</tbody></table>`
        : `<div class="empty-state"><span class="empty-symbol" aria-hidden="true">≡</span><h3>${data ? "No events received yet" : "Workspace data unavailable"}</h3><p>${data ? "Choose a scenario to trace your first delivery." : "Refresh after storage and authentication recover."}</p></div>`;
      tableVersion = nextTable;
      if (focused)
        $("events")
          .querySelector(`[data-select-event="${CSS.escape(focused)}"]`)
          ?.focus();
    }
    for (const row of $("events").querySelectorAll("[data-event-row]"))
      row.classList.toggle("selected", row.dataset.eventRow === selected);
    for (const button of $("events").querySelectorAll("[data-select-event]"))
      button.setAttribute(
        "aria-pressed",
        String(button.dataset.selectEvent === selected),
      );
    const subs = data?.subscriptions.slice(0, 4) ?? [];
    const nextSubs = JSON.stringify(subs);
    if (nextSubs !== subscriptionVersion) {
      $("subscriptions").innerHTML = subs
        .map(
          (s) =>
            `<div class="subscription-row"><div><strong>${escape(s.name)}</strong><small>Revision ${escape(s.revision)}</small></div>${badge(s.status)}</div>`,
        )
        .join("");
      subscriptionVersion = nextSubs;
    }
    renderInspector();
  }
  function renderInspector() {
    const event = data?.inbox.find((e) => e.event_id === selected);
    const outbox = data?.outbox.find((e) => e.event_id === selected);
    const delivery = data?.deliveries.find((e) => e.event_id === selected);
    const sub = data?.subscriptions.find(
      (e) => e.id === event?.subscription_id,
    );
    const next = JSON.stringify({
      event,
      outbox,
      delivery,
      sub,
      busy,
      selected,
      available: data !== null,
    });
    if (next === inspectorVersion) return;
    const opened = renderedSelection === selected && $("payload")?.open;
    inspectorVersion = next;
    renderedSelection = selected;
    $("inspector").dataset.eventId = event ? event.event_id : "";
    if (!event) {
      $("inspector").innerHTML =
        '<div class="section-number">03 <span>Inspect</span></div><h2>Event receipt</h2><p class="empty">' +
        (selected
          ? "The selected event is outside the current data window. Refresh or select a recent event."
          : "Select a received event to follow its delivery.") +
        "</p>";
      return;
    }
    const processed = event.status === "APPLIED";
    const steps = [
      ["Received", true],
      ["State applied", processed],
      ["Published", outbox?.status === "SENT"],
      ["Effect recorded", !!delivery],
    ];
    let explanation =
      {
        OBSOLETE:
          "This event is older than the stored revision. No new delivery is created.",
        REDUNDANT:
          "The same revision and state already exist. No new effect is needed.",
        CONFLICT:
          "The event conflicts with the stored revision or a terminal cancellation. Inspect it before changing anything.",
        PENDING: "The event is persisted and waiting for processing.",
      }[event.status] ||
      "The state change and outbox entry were committed together.";
    if (outbox?.status === "DEAD")
      explanation =
        "Automatic publication attempts are exhausted. Inspect the route and schedule an audited retry. An unconfirmed publication may still have reached the broker.";
    if (outbox?.status === "SENT" && !delivery)
      explanation =
        "Publication was confirmed, but no consumer effect is visible in this snapshot. It may still be in transit. Refresh before scheduling an audited replay.";
    const replayable =
      outbox?.status === "DEAD" || (outbox?.status === "SENT" && !delivery);
    $("inspector").innerHTML =
      `<div class="section-number">03 <span>Inspect</span></div><div class="section-title"><h2>Event receipt</h2><span class="event-id" title="${escape(event.event_id)}">${escape(short(event.event_id))}</span></div><div class="receipt-track">${steps.map(([name, complete], i) => `<div class="receipt-step ${complete ? "complete" : ""}"><span>${complete ? "✓" : i + 1}</span><small>${escape(name)}</small></div>`).join("")}</div><p class="receipt-explanation">${escape(explanation)}</p><dl class="details"><div><dt>Inbox decision</dt><dd data-testid="inbox-state">${escape(event.status)}</dd></div><div><dt>Requested state</dt><dd>${escape(event.state)} <small>revision ${escape(event.revision)}</small></dd></div><div><dt>Stored subscription</dt><dd data-testid="stored-state">${escape(sub?.status ?? "OUTSIDE WINDOW")} <small>revision ${escape(sub?.revision ?? "—")}</small></dd></div><div><dt>Publication</dt><dd data-testid="outbox-state">${escape(outbox?.status ?? (processed ? "OUTSIDE WINDOW" : "NOT_CREATED"))}</dd></div><div><dt>Publish attempts</dt><dd><span data-testid="attempt-count">${escape(outbox?.attempts ?? 0)}</span> <small>of 4</small></dd></div><div><dt>Consumer effect</dt><dd data-testid="delivery-state">${escape(delivery?.outcome ?? "NOT_RECORDED")}</dd></div></dl>${outbox?.last_error ? `<div class="delivery-warning">${escape(outbox.last_error)}</div>` : ""}${replayable ? `<button class="primary recovery" id="recover" ${busy ? "disabled" : ""}>${outbox.status === "DEAD" && outbox.route === "missing.demo" ? "Restore route and retry" : outbox.status === "SENT" ? "Replay undelivered event" : "Replay delivery"}</button>` : ""}<details id="payload" ${opened ? "open" : ""}><summary>View event payload</summary><pre>${escape(JSON.stringify(event.payload, null, 2))}</pre></details><p class="fine-print">Delivered at least once. Effects are deduplicated by event identity; newer revisions win.</p>`;
    const button = $("recover");
    if (button)
      button.onclick = () =>
        mutation(
          event.event_id,
          outbox.status === "DEAD" && outbox.route === "missing.demo"
            ? `/api/demo/outbox/${encodeURIComponent(event.event_id)}/recover`
            : `/api/outbox/${encodeURIComponent(event.event_id)}/retry`,
        );
  }
  async function refresh() {
    const version = ++requestVersion;
    controller?.abort();
    controller = new AbortController();
    try {
      const result = await request("/api/snapshot", {
        signal: controller.signal,
      });
      if (version !== requestVersion) return;
      data = result;
      $("error").textContent = "";
      $("sync").textContent = "Refreshed " + time(new Date().toISOString());
      render();
    } catch (failure) {
      if (version !== requestVersion || failure.name === "AbortError") return;
      data = null;
      $("error").textContent = failure.message;
      $("sync").textContent = "Data unavailable";
      render();
    }
  }
  async function mutation(id, path) {
    busy = true;
    $("notice").textContent = "";
    render();
    try {
      await request(path, { method: "POST", body: "{}" });
      $("notice").textContent =
        "Recovery scheduled for event " + short(id) + ".";
      await refresh();
    } catch (failure) {
      $("error").textContent = failure.message;
    } finally {
      busy = false;
      render();
    }
  }
  $("scenario").onchange = () => {
    $("scenario-help").textContent = help[$("scenario").value];
  };
  $("scenario").onchange();
  $("scenario-form").onsubmit = async (event) => {
    event.preventDefault();
    if (busy) return;
    busy = true;
    $("notice").textContent = "";
    $("error").textContent = "";
    render();
    try {
      const result = await request(
        "/api/demo/scenarios/" + encodeURIComponent($("scenario").value),
        { method: "POST", body: "{}" },
      );
      selected = result.eventId;
      $("notice").textContent =
        "Webhook responses: " +
        result.webhookStatuses.join(", ") +
        ". Event " +
        short(selected) +
        " selected.";
      await refresh();
    } catch (failure) {
      $("error").textContent = failure.message;
    } finally {
      busy = false;
      render();
    }
  };
  $("events").onclick = (event) => {
    const button = event.target.closest("[data-select-event]");
    if (button) {
      selected = button.dataset.selectEvent;
      render();
    }
  };
  $("refresh").onclick = () => refresh();
  async function poll() {
    await refresh();
    if (!stopped) timer = setTimeout(poll, 1200);
  }
  window.addEventListener("pagehide", () => {
    stopped = true;
    clearTimeout(timer);
    controller?.abort();
  });
  poll();
})();
