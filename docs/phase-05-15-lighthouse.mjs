import fs from "node:fs";
import http from "node:http";
import path from "node:path";
import z from "node:zlib";
import { launch } from "chrome-launcher";
import lighthouse from "lighthouse";
let dir = path.resolve(process.argv[2]);
const srv = http.createServer((req, res) => {
  let p = req.url.split("?")[0];
  if (p.startsWith("/api/")) {
    res.setHeader("Content-Type", "application/json");
    if (p.endsWith("/shops"))
      return res.end(
        JSON.stringify({
          items: ["GENTS", "LADIES", "UNISEX"].map((shopType, i) => ({
            slug: "fixture" + i,
            name: "Salon " + i,
            shopType,
            status: "ACTIVE",
          })),
          total: 3,
        }),
      );
    res.statusCode = 401;
    return res.end("{}");
  }
  let file = path.join(dir, p === "/" ? "/index.html" : p);
  if (!file.startsWith(dir + path.sep) || !fs.existsSync(file)) {
    res.statusCode = 404;
    return res.end();
  }
  let ext = file.split(".").pop();
  let data = fs.readFileSync(file);
  res.setHeader(
    "Content-Type",
    {
      html: "text/html",
      css: "text/css",
      js: "text/javascript",
      jpg: "image/jpeg",
      webp: "image/webp",
      svg: "image/svg+xml",
    }[ext] || "application/octet-stream",
  );
  if (["html", "css", "js"].includes(ext)) {
    data = z.gzipSync(data);
    res.setHeader("Content-Encoding", "gzip");
  }
  res.end(data);
});
srv.listen(4179, "127.0.0.1");
const chrome = await launch({
  chromePath: "C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe",
  chromeFlags: [
    "--headless=new",
    "--disable-extensions",
    "--disable-background-networking",
    "--host-resolver-rules=MAP * ~NOTFOUND, EXCLUDE 127.0.0.1",
  ],
});
try {
  for (let i = 0; i < 3; i++) {
    const { lhr } = await lighthouse("http://127.0.0.1:4179/", {
      port: chrome.port,
      onlyCategories: ["performance"],
      blockedUrlPatterns: ["*fonts.googleapis.com*", "*fonts.gstatic.com*"],
      logLevel: "error",
    });
    let a = lhr.audits,
      rows = a["network-requests"].details.items.filter((x) =>
        x.url.startsWith("http://127.0.0.1"),
      );
    const sum = (k) =>
      rows
        .filter((x) => !k || x.resourceType === k)
        .reduce((s, x) => s + x.transferSize, 0);
    console.log(
      JSON.stringify({
        score: lhr.categories.performance.score,
        lcp: a["largest-contentful-paint"].numericValue,
        cls: a["cumulative-layout-shift"].numericValue,
        count: rows.length,
        images: sum("Image"),
        js: sum("Script"),
        bytes: sum(),
        files: rows
          .filter((x) => x.resourceType === "Image")
          .map((x) => x.url.split("/").pop()),
      }),
    );
  }
} finally {
  await chrome.kill();
  srv.close();
}
