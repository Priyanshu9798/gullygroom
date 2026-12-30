const fs = require("node:fs");
const path = require("node:path");
const assert = require("node:assert/strict");

module.exports = async function sweep(page, origin, role, routes) {
  const output = path.resolve("target/phase07-browser/route-sweep");
  fs.mkdirSync(output, { recursive: true });
  await page.addInitScript({ path: require.resolve("axe-core/axe.min.js") });
  await page.addInitScript(() => {
    window.__ggPerf = { lcpMs: null, cls: 0, shifts: [] };
    try {
      new PerformanceObserver((list) => {
        for (const entry of list.getEntries()) window.__ggPerf.lcpMs = Math.round(entry.startTime);
      }).observe({ type: "largest-contentful-paint", buffered: true });
      new PerformanceObserver((list) => {
        for (const entry of list.getEntries()) if (!entry.hadRecentInput) {
          window.__ggPerf.cls += entry.value;
          window.__ggPerf.shifts.push({
            value: entry.value,
            sources: entry.sources.map(({ node, previousRect, currentRect }) => ({
              tag: node?.tagName,
              id: node?.id,
              classes: typeof node?.className === "string" ? node.className.slice(0, 120) : "",
              before: [previousRect.x, previousRect.y, previousRect.width, previousRect.height],
              after: [currentRect.x, currentRect.y, currentRect.width, currentRect.height],
            })),
          });
        }
      }).observe({ type: "layout-shift", buffered: true });
    } catch { /* Browser support varies. */ }
  });
  const observations = [];
  for (const width of [390, 1366]) {
    await page.setViewportSize({ width, height: 850 });
    for (const route of routes) {
      const errors = [];
      const onError = (error) => errors.push(error.message);
      page.on("pageerror", onError);
      await page.goto(origin + route, { waitUntil: "domcontentloaded" });
      await page.waitForFunction(() => !document.querySelector(".skeleton-card"), null, { timeout: 15000 });
      await page.waitForLoadState("networkidle", { timeout: 15000 }).catch(() => {});
      await page.waitForTimeout(200);
      const result = await page.evaluate(() => {
        const visible = (element) => !!(element.getClientRects().length);
        const unnamedButtons = [...document.querySelectorAll("button")]
          .filter(visible)
          .filter((button) => !(
            button.getAttribute("aria-label") ||
            button.getAttribute("title") ||
            button.textContent.trim() ||
            button.querySelector("img[alt]")?.getAttribute("alt")
          )).length;
        const unlabeledInputs = [...document.querySelectorAll("input,select,textarea")]
          .filter(visible)
          .filter((field) => field.type !== "hidden" && !(
            field.getAttribute("aria-label") || field.getAttribute("aria-labelledby") ||
            field.labels?.length || field.getAttribute("title")
          )).length;
        return {
          overflowPx: Math.max(0, document.documentElement.scrollWidth - innerWidth),
          unnamedButtons,
          unlabeledInputs,
          imagesMissingAlt: document.querySelectorAll("img:not([alt])").length,
          headingCount: document.querySelectorAll("h1").length,
          loadingSkeleton: !!document.querySelector(".skeleton-card"),
          navigationMs: Math.round(performance.getEntriesByType("navigation")[0]?.duration ?? 0),
          resourceCount: performance.getEntriesByType("resource").length,
          transferBytes: performance.getEntriesByType("resource").reduce((sum, entry) => sum + (entry.transferSize || 0), 0),
          lcpMs: window.__ggPerf?.lcpMs ?? null,
          cls: window.__ggPerf?.cls ?? null,
          shifts: window.__ggPerf?.shifts ?? [],
        };
      });
      if (width === 390 && ["/account/bookings", "/owner/calendar", "/owner/walk-ins"].includes(route)) {
        assert(result.cls <= 0.10, `${route} first-load CLS ${result.cls}`);
        await page.reload({ waitUntil: "domcontentloaded" });
        await page.waitForFunction(() => !document.querySelector(".skeleton-card"), null, { timeout: 15000 });
        await page.waitForLoadState("networkidle", { timeout: 15000 });
        await page.waitForTimeout(200);
        result.repeatCls = await page.evaluate(() => window.__ggPerf?.cls ?? null);
        assert(result.repeatCls <= 0.10, `${route} repeat-load CLS ${result.repeatCls}`);
        await page.keyboard.press("Tab");
        result.firstKeyboardTarget = await page.evaluate(() => document.activeElement?.tagName || "");
        assert.notEqual(result.firstKeyboardTarget, "BODY", `${route} keyboard focus`);
        result.text200OverflowPx = await page.evaluate(() => {
          document.documentElement.style.fontSize = "200%";
          const overflow = Math.max(0, document.documentElement.scrollWidth - innerWidth);
          document.documentElement.style.fontSize = "";
          return overflow;
        });
      }
      const axe = await page.evaluate(async () => {
        const report = await window.axe.run(document, {
          runOnly: { type: "tag", values: ["wcag2a", "wcag2aa", "wcag21aa"] },
        });
        return report.violations.map((violation) => ({
          id: violation.id,
          impact: violation.impact,
          nodes: violation.nodes.map((node) => node.target.join(" ")).slice(0, 5),
        }));
      });
      page.off("pageerror", onError);
      const label = `${role}-${width}-${route.replaceAll("/", "_")}`;
      await page.screenshot({ path: path.join(output, label + ".png"), fullPage: true,
        animations: "disabled", timeout: 30000 }).catch((error) => {
        console.warn(`Route sweep screenshot unavailable: ${role} ${route} ${width}: ${error.message.split("\n")[0]}`);
      });
      observations.push({ role, width, route, ...result, axe, errors });
      if (result.loadingSkeleton) throw Error(`Route still loading: ${role} ${route} ${width}`);
    }
  }
  fs.writeFileSync(path.join(output, role + ".json"), JSON.stringify(observations, null, 2));
  console.log("Route sweep", role, observations.length, "pages", "issues", observations.filter((x) =>
    x.overflowPx > 1 || x.unnamedButtons || x.unlabeledInputs || x.imagesMissingAlt || x.axe.length || x.errors.length).length);
  return observations;
};
