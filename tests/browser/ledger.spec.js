import { test, expect } from "@playwright/test";
import { mkdir } from "node:fs/promises";
async function shot(page, name, project) {
  if (process.env.CAPTURE_SCREENSHOTS !== "1") return;
  await mkdir("docs/screenshots", { recursive: true });
  await page.screenshot({
    path: `docs/screenshots/v0.1.0-${name}-${project}.png`,
    fullPage: true,
  });
}
test("durable events, duplicate and stale handling, bounded failure and recovery", async ({
  page,
}, info) => {
  const errors = [];
  page.on("pageerror", (e) => errors.push(e.message));
  await page.goto("/");
  await expect(
    page.getByRole("heading", { name: "Delivery workspace", exact: true }),
  ).toBeVisible();
  await expect(page.getByTestId("received-count")).not.toHaveText("—");
  await shot(page, "workspace", info.project.name);
  async function scenario(value) {
    await page.getByLabel("Scenario", { exact: true }).selectOption(value);
    const response = page.waitForResponse(
      (r) =>
        r.url().includes("/api/demo/scenarios/" + value) &&
        r.request().method() === "POST",
    );
    await page
      .getByRole("button", { name: "Run scenario", exact: true })
      .click();
    const result = await (await response).json();
    await expect(page.locator("#inspector")).toHaveAttribute(
      "data-event-id",
      result.eventId,
    );
    await expect(page.getByRole("status")).toContainText("Webhook responses:");
  }
  await scenario("normal");
  await expect(page.getByTestId("inbox-state")).toHaveText("APPLIED");
  await expect(page.getByTestId("delivery-state")).toHaveText("APPLIED");
  await expect(page.getByTestId("outbox-state")).toHaveText("SENT");
  await shot(page, "healthy-delivery", info.project.name);
  await scenario("duplicate");
  await expect(page.getByRole("status")).toContainText("202, 200");
  await expect(page.getByTestId("delivery-state")).toHaveText("APPLIED");
  await expect(page.getByTestId("outbox-state")).toHaveText("SENT");
  await shot(page, "duplicate-replay", info.project.name);
  await scenario("stale");
  await expect(page.getByTestId("inbox-state")).toHaveText("OBSOLETE");
  await expect(page.getByTestId("stored-state")).toContainText("ACTIVE");
  await shot(page, "stale-event", info.project.name);
  await scenario("conflict");
  await expect(page.getByTestId("inbox-state")).toHaveText("CONFLICT");
  await expect(page.getByTestId("stored-state")).toContainText("ACTIVE");
  await shot(page, "revision-conflict", info.project.name);
  await scenario("unroutable");
  await expect(page.getByTestId("outbox-state")).toHaveText("DEAD", {
    timeout: 75000,
  });
  await expect(page.getByTestId("attempt-count")).toHaveText("4");
  await shot(page, "failed-route", info.project.name);
  await page
    .getByRole("button", { name: "Restore route and retry", exact: true })
    .click();
  await expect(page.getByTestId("outbox-state")).toHaveText("SENT", {
    timeout: 15000,
  });
  await expect(page.getByTestId("delivery-state")).toHaveText("APPLIED");
  await shot(page, "recovered-delivery", info.project.name);
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= innerWidth,
    ),
  ).toBe(true);
  expect(errors).toEqual([]);
});

test("confirmed publication without a recorded effect exposes an explicit replay", async ({
  page,
}) => {
  await page.goto("/");
  await expect(page.getByTestId("received-count")).not.toHaveText("—");
  const origin = new URL(page.url()).origin;
  const authorization =
    "Basic " +
    Buffer.from(
      "operator:" + (process.env.DEMO_PASSWORD || "DemoEvents2026!"),
    ).toString("base64");
  const response = await page.request.post("/api/demo/scenarios/normal", {
    headers: { Origin: origin, Authorization: authorization },
    data: {},
  });
  expect(response.status()).toBe(200);
  const created = await response.json();
  await expect
    .poll(async () => {
      const snapshot = await (
        await page.request.get("/api/snapshot", {
          headers: { Authorization: authorization },
        })
      ).json();
      return snapshot.deliveries.some((d) => d.event_id === created.eventId);
    })
    .toBe(true);
  await page.route("**/api/snapshot", async (route) => {
    const response = await route.fetch({
      headers: { ...route.request().headers(), Authorization: authorization },
    });
    const data = await response.json();
    data.deliveries = data.deliveries.filter(
      (d) => d.event_id !== created.eventId,
    );
    const outbox = data.outbox.find((o) => o.event_id === created.eventId);
    if (outbox) outbox.status = "SENT";
    data.counts.unresolved = 1;
    await route.fulfill({ response, json: data });
  });
  await page.getByRole("button", { name: "Refresh", exact: true }).click();
  await page
    .getByRole("button", { name: created.eventId.slice(0, 8), exact: true })
    .click();
  await expect(page.getByTestId("outbox-state")).toHaveText("SENT");
  await expect(page.getByTestId("delivery-state")).toHaveText("NOT_RECORDED");
  const replay = page.getByRole("button", {
    name: "Replay undelivered event",
    exact: true,
  });
  await expect(replay).toBeVisible();
  const attempt = page.waitForResponse(
    (r) =>
      r.url().endsWith("/api/outbox/" + created.eventId + "/retry") &&
      r.request().method() === "POST",
  );
  await replay.click();
  expect((await attempt).status()).toBe(409);
  await page.unroute("**/api/snapshot");
  await page.getByRole("button", { name: "Refresh", exact: true }).click();
  await expect(page.getByTestId("delivery-state")).toHaveText("APPLIED");
});
