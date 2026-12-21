// Run from the frontend with playwright-core on NODE_PATH. No provider requests.
import { createServer } from "vite";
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
  for (const width of [390, 1366]) {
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
            priority:true,alt:"Cover",sizes:"640px",sources:{320:"/mock/,f_jpg,w_320/v1/photo",640:"/mock/,f_webp,w_640/v1/photo"}
          }));</script>`,
        });
      if (!url.includes("/mock/")) return route.continue();
      const jpeg = url.includes("f_jpg");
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
