const fs = require("node:fs");
const path = require("node:path");

module.exports = async function sweep(page, origin, role, routes) {
  const output = path.resolve("target/phase07-browser/route-sweep");
  fs.mkdirSync(output, { recursive: true });
  await page.addInitScript({ path: require.resolve("axe-core/axe.min.js") });
  const observations = [];
  for (const width of [390, 1366]) {
    await page.setViewportSize({ width, height: 850 });
    for (const route of routes) {
      const errors = [];
      const onError = (error) => errors.push(error.message);
      page.on("pageerror", onError);
      await page.goto(origin + route, { waitUntil: "domcontentloaded" });
      await page.locator(".skeleton-card").waitFor({ state: "hidden", timeout: 15000 });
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
        };
      });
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
      await page.screenshot({ path: path.join(output, label + ".png"), fullPage: true });
      observations.push({ role, width, route, ...result, axe, errors });
      if (result.loadingSkeleton) throw Error(`Route still loading: ${role} ${route} ${width}`);
    }
  }
  fs.writeFileSync(path.join(output, role + ".json"), JSON.stringify(observations, null, 2));
  console.log("Route sweep", role, observations.length, "pages", "issues", observations.filter((x) =>
    x.overflowPx > 1 || x.unnamedButtons || x.unlabeledInputs || x.imagesMissingAlt || x.axe.length || x.errors.length).length);
  return observations;
};
