const assert = require("node:assert/strict");

// Only the synthetic, freshly onboarded Testcontainers salon.
module.exports = async ({ login, origin, owner, staff, customer, id, second, visit, date, sessions }) => {
  const pages = {
    customer: ["bookings", "bookings/" + visit.id, "profile", "favorites", "notifications", "support"],
    owner: ["dashboard", "calendar", "walk-ins", "services", "staff", "staff/" + second.id + "/schedule",
      "holidays", "reviews", "settings", "bookings/" + visit.id, "profile", "support", "chairs", "readiness", "schedule", "barber"],
    staff: ["dashboard", "leave", "profile"],
  };
  if (sessions.admin) pages.admin = ["dashboard", "approvals", "shops", "users", "operations"];
  const ticket = { kind: "COVER", shop: id, target: id, bytes: 90, format: "png" };
  for (const denied of [customer, staff]) await denied("/media","POST",ticket,[403,404]);
  await staff("/visits/walk-menu/" + id, "GET", undefined, 403);
  await owner("/visits/reception/" + id + "/" + second.id + "/true", "POST", {});
  try {
    for (const [role, routes] of Object.entries(pages)) {
      const p = sessions[role] || await login(role, 1366);
      // Use real SPA navigation between views, with an explicit reload per viewport.
      const navigate = async (path) => {
        await p.evaluate((next) => {
          history.pushState({}, "", next);
          dispatchEvent(new PopStateEvent("popstate"));
        }, path);
        await p.waitForTimeout(250);
        await p.waitForLoadState("networkidle");
      };
      const errors = [];
      p.on("pageerror", (e) => errors.push(e.name));
      p.on("response", (r) => {
        if (r.status() >= 500) errors.push(r.status());
      });
      try {
        for (const width of [1366,390]) {
          await p.setViewportSize({ width, height: 850 });
          for (const view of routes) {
            const path = "/" + (role === "customer" ? "account" : role) + "/" + view;
            await navigate(path);
            await p.waitForLoadState("networkidle");
            assert.equal(new URL(p.url()).pathname, path, role + " " + view);
            const body = await p.locator("body").innerText();
            assert(body.trim().length > 20, path);
            assert.doesNotMatch(body, /Workspace unavailable|Unexpected error|Page not found|Server is starting/i);
            if (role === "admin") assert((await p.locator("h1").first().innerText()).length > 3);
            if (role === "staff" && view === "dashboard") {
              await p.reload();
              const summary = p.getByText(/Register walk-in/).first();
              await summary.click();
              const form = p.locator("form").filter({has: p.locator('[name="guest"]')}).first();
              await form.locator('[name="guest"]').fill("Synthetic walk");
              await form.locator('[name="time"]').fill(date + "T14:00");
              const response = p.waitForResponse(r => r.url().endsWith("/visits/walk"));
              await form.getByRole("button", {name:"Register",exact:true}).click();
              const result = await response;
              if (width === 1366) assert(result.ok(), "walk HTTP " + result.status());
              else assert.equal(result.status(),409);
            }
          }
          await p.reload();
          await p.waitForLoadState("networkidle");
          assert(new URL(p.url()).pathname.endsWith("/" + routes.at(-1)));
          if (role !== "admin") {
            await navigate("/admin/users");
            await p.waitForURL("**/404");
            await ({customer,owner,staff}[role])("/users/lookup?prefix=another","GET",undefined,403);
          }
          assert.deepEqual(errors, []);
          console.log("Role routes passed", role, width, routes.length);
        }
        if (role !== "customer") continue;
        await p.context().clearCookies();
        await p.goto(origin + "/account/profile");
        await p.waitForURL(/\/login\?next=/);
      } finally {
        await p.close();
      }
    }
  } finally {
    await owner("/visits/reception/" + id + "/" + second.id + "/false", "POST", {});
  }
  await staff("/visits/walk-menu/" + id, "GET", undefined, 403);
};
