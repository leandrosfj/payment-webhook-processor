import { defineConfig } from "@playwright/test";
export default defineConfig({
  testDir: "./tests/browser",
  workers: 1,
  timeout: 120000,
  use: {
    baseURL: process.env.BASE_URL || "http://localhost:3002",
    httpCredentials: {
      username: "operator",
      password: process.env.DEMO_PASSWORD || "DemoEvents2026!",
    },
    locale: "en-US",
    timezoneId: "UTC",
    deviceScaleFactor: 2,
    screenshot: "only-on-failure",
  },
  projects: [
    { name: "desktop", use: { viewport: { width: 1440, height: 1080 } } },
    {
      name: "mobile",
      use: {
        viewport: { width: 390, height: 844 },
        isMobile: true,
        hasTouch: true,
      },
    },
  ],
});
