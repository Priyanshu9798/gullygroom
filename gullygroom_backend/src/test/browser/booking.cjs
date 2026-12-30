const { chromium } = require("playwright-core");
const fs = require("node:fs"),
  path = require("node:path"),
  http = require("node:http"),
  crypto = require("node:crypto");
const root = path.resolve("../gullygroom_frontend/dist");
const proxy = http.createServer((req, res) => {
  if (req.url.startsWith("/api/")) {
    const outgoing = http.request(
      {
        hostname: "127.0.0.1",
        port: Number(process.env.TEST_PORT),
        path: req.url,
        method: req.method,
        headers: req.headers,
      },
      (reply) => {
        res.writeHead(reply.statusCode, reply.headers);
        reply.pipe(res);
      },
    );
    outgoing.on("error", () => {
      res.writeHead(502);
      res.end();
    });
    req.pipe(outgoing);
    return;
  }
  let file = path.join(root, req.url.split("?")[0]);
  if (
    !file.startsWith(root + path.sep) ||
    !fs.existsSync(file) ||
    !fs.statSync(file).isFile()
  )
    file = path.join(root, "index.html");
  res.setHeader(
    "Content-Type",
    {
      ".js": "application/javascript",
      ".css": "text/css",
      ".jpg": "image/jpeg",
    }[path.extname(file)] || "text/html",
  );
  fs.createReadStream(file).pipe(res);
});
async function checkout(page, origin) {
  await page.route("**/*", (route) =>
    route
      .request()
      .url()
      .startsWith(origin + "/")
      ? route.continue()
      : route.abort(),
  );
  await page.exposeFunction("fakeCapture", (order) => {
    if (
      order.amount <= 0 ||
      order.currency !== "INR" ||
      order.key !== "rzp_test_fixture"
    )
      throw Error("Invalid order");
    const pid = order.order_id.replace("order_", "pay_");
    return {
      razorpay_order_id: order.order_id,
      razorpay_payment_id: pid,
      razorpay_signature: crypto
        .createHmac("sha256", process.env.TEST_SIGN)
        .update(order.order_id + "|" + pid)
        .digest("hex"),
    };
  });
  await page.addInitScript(() => {
    window.Razorpay = class {
      constructor(o) {
        this.o = o;
      }
      async open() {
        this.o.handler(
          await window.fakeCapture({
            amount: this.o.amount,
            order_id: this.o.order_id,
            key: this.o.key,
            currency: this.o.currency,
          }),
        );
      }
    };
  });
}
proxy.listen(0, "127.0.0.1", async () => {
  const origin = "http://127.0.0.1:" + proxy.address().port;
  const evidence = path.resolve("target/phase07-browser");
  fs.mkdirSync(evidence, { recursive: true });
  let browser, page;
  try {
    browser = await chromium.launch({ channel: "msedge", headless: true });
    if (process.env.TEST_COMPLETED) {
      await require("./reputation.cjs")(browser,origin,process.env.TEST_COMPLETED);
      return;
    }
    if (process.env.TEST_MAILBOX) {
      await require("./onboarding.cjs")(browser, origin, checkout);
      return;
    }
    for (const [index, width] of [1366, 390].entries()) {
      page = await browser.newPage({ viewport: { width, height: 850 } });
      page.setDefaultTimeout(10000);
      page.on("pageerror", (e) =>
        console.log("Browser error", e.name, e.message.slice(0, 100)),
      );
      page.on("response", (r) => {
        if (r.status() >= 400)
          console.log("Browser HTTP", r.status(), new URL(r.url()).pathname);
      });
      await checkout(page, origin);
      const go = (route) => page.goto(origin + route);
      const click = (name) =>
        page.getByRole("button", { name }).first().click();
      await go("/login");
      await page.getByLabel("Email address", { exact: true }).fill("gg05-customer" + (index + 1) + "@example.invalid");
      await page.getByLabel("Password", { exact: true }).fill(process.env.TEST_LOGIN);
      await click("Sign in");
      await page.waitForURL("**/account/bookings");
      await go("/shops");
      await page.getByText("Example Studio 1", { exact: true }).first().click();
      await page
        .getByText("Choose this service", { exact: true })
        .first()
        .click();
      const services = page.getByRole("checkbox");
      await services.nth(1).waitFor();
      for (let i = 0; i < 2; i++)
        if (!(await services.nth(i).isChecked())) await services.nth(i).check();
      await page.getByLabel("Barber preference").selectOption({ index: 3 });
      await click("Find available times");
      await page.getByLabel("Date in India").fill(process.env.TEST_DATE);
      await page.getByLabel("Salon offer code", { exact: true }).waitFor();
      await click("Find times");
      await click(/IST.*₹/);
      if (
        await page.evaluate(
          () => document.documentElement.scrollWidth > innerWidth + 1,
        )
      )
        throw Error("Booking overflow");
      await click("Hold & continue");
      const pay=page.getByRole("button",{name:/Pay ₹/}).first();
      if(await pay.count()) await pay.click();
      await page
        .getByText(/Example Studio 1.*Confirmed/)
        .first()
        .waitFor();
      await page.screenshot({ path: path.join(evidence, `customer-${width}.png`), fullPage: true });
      await go("/account/notifications");
      await page
        .getByText("Appointment confirmed", { exact: true })
        .first()
        .waitFor();
      await click("Mark all as read");
      await page
        .getByText(/^Read ·/)
        .first()
        .waitFor();
      await page.getByText("View appointment", { exact: true }).first().click();
      await page
        .getByText(/Example Studio 1.*Confirmed/)
        .first()
        .waitFor();
      console.log("Browser verified", width);
      if (process.env.GG_ROLE_SWEEP === "true" && index === 0)
        await require("./route-sweep.cjs")(page, origin, "customer", [
          "/account/bookings", "/account/profile", "/account/favorites",
          "/account/notifications", "/account/support", "/shops",
        ]);
      await page.close();
    }
    for (const role of ["owner", "staff"]) {
      page = await browser.newPage({
        viewport: { width: role === "staff" ? 390 : 1366, height: 850 },
      });
      page.setDefaultTimeout(12000);
      await page.route("**/*", (route) =>
        route
          .request()
          .url()
          .startsWith(origin + "/")
          ? route.continue()
          : route.abort(),
      );
      await page.goto(origin + "/login");
      await page.getByLabel("Email address", { exact: true }).fill("gg05-" + role + "1@example.invalid");
      await page.getByLabel("Password", { exact: true }).fill(process.env.TEST_LOGIN);
      await page.getByRole("button", { name: "Sign in", exact: true }).click();
      await page.waitForURL("**/" + role + "/dashboard");
      await page
        .getByText(/Example Studio 1.*Confirmed/)
        .first()
        .waitFor();
      await page.screenshot({ path: path.join(evidence, `${role}-${role === "staff" ? 390 : 1366}.png`), fullPage: true });
      await page
        .getByRole("link", { name: "Notifications", exact: true })
        .filter({ visible: true })
        .first()
        .click();
      await page
        .getByText("Appointment confirmed", { exact: true })
        .first()
        .waitFor();
      await page.getByText("View appointment", { exact: true }).first().click();
      await page.waitForURL("**/" + role + "/bookings/*");
      await page
        .getByText(/Example Studio 1.*Confirmed/)
        .first()
        .waitFor();
      if (process.env.GG_ROLE_SWEEP === "true")
        await require("./route-sweep.cjs")(page, origin, role, role === "owner" ? [
          "/owner/dashboard", "/owner/calendar", "/owner/walk-ins", "/owner/services",
          "/owner/staff", "/owner/holidays", "/owner/reviews", "/owner/referrals",
          "/owner/offers", "/owner/settings", "/owner/approval", "/owner/onboarding",
          "/owner/profile", "/owner/support", "/owner/chairs", "/owner/readiness",
          "/owner/schedule", "/owner/barber",
        ] : ["/staff/dashboard", "/staff/leave", "/staff/profile"]);
      await page.close();
    }
  } catch (e) {
    console.error("Browser failed", page?.url(), e.message.slice(0, 300));
    if (page && !page.isClosed())
      console.log((await page.locator("body").innerText()).slice(0, 650));
    process.exitCode = 1;
  } finally {
    await browser?.close();
    proxy.close();
  }
});
