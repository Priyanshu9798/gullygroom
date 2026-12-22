// Run from the frontend with playwright-core on NODE_PATH. No provider requests.
import { createServer, preview } from "vite";
import { readdirSync } from "node:fs";
import { createRequire } from "node:module";
import assert from "node:assert/strict";
const { chromium } = createRequire(import.meta.url)("playwright-core");
const server = await createServer({
  configFile: false,
  server: { host: "127.0.0.1", port: 5179, hmr: false },
  optimizeDeps: {
    noDiscovery: true,
    include: ["react", "react-dom/client", "react/jsx-runtime", "react/jsx-dev-runtime"],
  },
});
let browser;
try {
  await server.listen();
  const origin = server.resolvedUrls.local[0];
  browser = await chromium.launch({ channel: process.env.GG_BROWSER_CHANNEL || "msedge" });
  for (const width of process.env.GG_TRACE_ONLY ? [] : [390, 1366]) {
    const page = await browser.newPage({ viewport: { width, height: 800 } });
    page.on("pageerror", (err) => console.error(err.message));
    page.setDefaultTimeout(6000);
    const hits = [];
    let scenario;
    await page.route("**/*", async (route) => {
      const url = route.request().url();
      if (!url.startsWith(origin)) return route.abort();
      if (url === origin)
        return route.fulfill({
          contentType: "text/html",
          body: `<div id="root"></div><script type="module">
          import React from "/node_modules/.vite/deps/react.js";
          import ReactDOM from "/node_modules/.vite/deps/react-dom_client.js";
          import Image from "/src/features/media/OptimizedImage.jsx";
          window.React=React;
          ReactDOM.createRoot(document.getElementById("root")).render(React.createElement(Image,{
            priority:true,alt:"Cover",sizes:"640px",delivery:{jpeg:"/mock/jpeg",webp:{640:"/mock/webp"}}
          }));</script>`,
        });
      if (!url.includes("/mock/")) return route.continue();
      const jpeg = url.endsWith("/jpeg");
      hits.push(jpeg ? "jpeg" : "webp");
      if (scenario === "slow") await new Promise((resolve) => setTimeout(resolve, 350));
      if (scenario === "broken" || (!jpeg && scenario === "unsupported"))
        return route.fulfill({ contentType: "image/webp", body: "invalid" });
      if (!jpeg && typeof scenario === "number") return route.fulfill({ status: scenario });
      return route.fulfill({
        contentType: "image/png",
        body: Buffer.from(
          "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
          "base64",
        ),
      });
    });
    for (scenario of ["ok", 401, 403, 404, "unsupported", "slow", "broken"]) {
      hits.length = 0;
      await page.goto(origin);
      if (scenario === "broken") await page.getByText("Photo unavailable").waitFor();
      else await page.waitForFunction(() => document.querySelector("img")?.naturalWidth > 0);
      assert.deepEqual(hits, ["ok", "slow"].includes(scenario) ? ["webp"] : ["webp", "jpeg"]);
      console.log(width, scenario, hits.join(" -> "));
    }
    await page.close();
  }
} finally {
  await browser?.close();
  await server.close();
}

// Isolated lab run. Directory records are synthetic. Assets are real production build files.
if (process.env.GG_DIRECTORY_TRACE === "true") {
  const app = await preview({ preview: { host: "127.0.0.1", port: 5181 } });
  const origin = app.resolvedUrls.local[0];
  const files = readdirSync("dist/assets");
  const shops = Array.from({ length: 8 }, (_, i) => {
    const webp = Object.fromEntries(
      [320, 640, 1024].map((width) => {
        const name = files.find(
          (file) => file.startsWith("gents-" + width + "-") && file.endsWith(".webp"),
        );
        assert.ok(name);
        return [width, "/assets/" + name + "?fixture=" + i];
      }),
    );
    return {
      name: "Lab Salon " + i,
      slug: "lab-" + i,
      shopType: "GENTS",
      city: "Jabalpur",
      cover: webp,
      coverDelivery: { webp, version: 1 },
    };
  });
  try {
    browser = await chromium.launch({ channel: process.env.GG_BROWSER_CHANNEL || "msedge" });
    for (const width of [390, 1366]) {
      const page = await browser.newPage({
        viewport: { width, height: 800 },
        deviceScaleFactor: width === 390 ? 2 : 1,
      });
      await page.addInitScript(() => {
        window.lab = { cls: 0, shifts: [] };
        new PerformanceObserver((entries) => {
          for (const e of entries.getEntries())
            if (!e.hadRecentInput) {
              window.lab.cls += e.value;
              if (e.value > 0.01)
                window.lab.shifts.push([
                  e.startTime,
                  e.value,
                  e.sources.map((s) => [s.node?.className, s.previousRect.y, s.currentRect.y]),
                ]);
            }
        }).observe({ type: "layout-shift", buffered: true });
        new PerformanceObserver((entries) => {
          window.lab.lcp = entries.getEntries().at(-1).startTime;
        }).observe({ type: "largest-contentful-paint", buffered: true });
      });
      const errors = [];
      page.on("pageerror", (e) => errors.push(e.name));
      page.on("response", (r) => {
        if (r.request().resourceType() === "image" && !r.ok()) errors.push(r.status());
      });
      await page.route("**/*", async (route) => {
        const url = new URL(route.request().url());
        if (!url.href.startsWith(origin)) return route.abort();
        if (!url.pathname.startsWith("/api/")) return route.continue();
        if (url.pathname === "/api/v1/shops" && process.env.GG_LIST_DELAY)
          await new Promise((resolve) => setTimeout(resolve, Number(process.env.GG_LIST_DELAY)));
        return route.fulfill({
          json:
            url.pathname === "/api/v1/shops"
              ? { items: shops, page: 0, totalPages: 1, totalElements: shops.length, last: true }
              : {},
        });
      });
      await page.goto(origin + "shops");
      await page.waitForFunction(
        () =>
          Array.from(document.images).some(
            (i) => i.currentSrc.includes("fixture=") && i.naturalWidth > 0,
          ),
        null,
        { timeout: 10000 },
      );
      await page.waitForTimeout(1500);
      const result = await page.evaluate(() => ({
        ...window.lab,
        images: performance
          .getEntriesByType("resource")
          .filter((r) => r.initiatorType === "img" || r.name.includes(".webp"))
          .map((r) => [
            new URL(r.name).pathname + new URL(r.name).search,
            Math.round(r.startTime),
            r.encodedBodySize,
          ]),
      }));
      const duplicates = result.images.length - new Set(result.images.map((i) => i[0])).size;
      console.log(
        JSON.stringify({
          width,
          ...result,
          bytes: result.images.reduce((n, r) => n + r[2], 0),
          duplicates,
          errors,
        }),
      );
      assert.deepEqual(errors, []);
      assert.equal(duplicates, 0);
      await page.close();
    }
  } finally {
    await browser?.close();
    await app.close();
  }
}
