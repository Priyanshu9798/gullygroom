const assert = require("node:assert/strict");
const fs = require("node:fs");
const crypto = require("node:crypto");
const { request } = require("playwright-core");

const origin = `http://127.0.0.1:${process.env.TEST_PORT}`;
const mappings = fs.readFileSync("target/be8-current-api-mappings.csv", "utf8").trim().split(/\r?\n/).slice(1)
  .map(line => {
    const [method, route] = line.split(",", 3);
    return { method, route };
  });
const publicGet = [/^\/api\/v1\/status$/, /^\/api\/v1\/auth\/csrf$/, /^\/api\/v1\/shops(?:\/.*)?$/,
  /^\/api\/v1\/amenities$/, /^\/api\/v1\/promotions\/unsubscribe$/];
const publicPost = new Set(["/api/v1/visits/webhook", ...[
  "register", "verify-email", "resend-email-otp", "login", "refresh", "logout", "forgot-password", "reset-password",
].map(name => `/api/v1/auth/${name}`), "/api/v1/promotions/unsubscribe"]);
const isPublic = ({ method, route }) => method === "GET"
  ? publicGet.some(pattern => pattern.test(route))
  : method === "POST" && publicPost.has(route);
const pathFor = route => route.replace(/\{([^}]+)\}/g, (_, name) =>
  /scope:owner\|admin/i.test(name) ? "owner" :
  /slug/i.test(name) ? "gg05-demo-1" :
  /uuid|holiday|block|invitation|visit|payment|review|document/i.test(name)
    ? "00000000-0000-0000-0000-000000000001" : "1")
  + (["/api/v1/visits/options", "/api/v1/visits/cancellation-policy", "/api/v1/visits/menu",
      "/api/v1/favourites/membership"].includes(route) ? "?slug=gg05-demo-1" : "");
const status = async (context, csrf, method, route, token) => {
  const pathname = pathFor(route);
  const headers = token ? { Authorization: `Bearer ${token}` } : {};
  if (method !== "GET") {
    headers[csrf.headerName] = csrf.token;
    headers["Content-Type"] = "application/json";
  }
  const response = await context.fetch(origin + pathname, {
    method, headers, data: method === "GET" ? undefined : "{}", timeout: 12000,
  });
  return response.status();
};
function totp(secret) {
  const alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
  let bits = 0, value = 0;
  const bytes = [];
  for (const letter of secret.replace(/=+$/, "")) {
    value = (value << 5) | alphabet.indexOf(letter);
    bits += 5;
    if (bits >= 8) { bits -= 8; bytes.push((value >>> bits) & 255); }
  }
  const counter = Buffer.alloc(8);
  counter.writeBigUInt64BE(BigInt(Math.floor(Date.now() / 30000)));
  const digest = crypto.createHmac("sha1", Buffer.from(bytes)).update(counter).digest();
  const offset = digest[digest.length - 1] & 15;
  return String((digest.readUInt32BE(offset) & 0x7fffffff) % 1000000).padStart(6, "0");
}
async function actor(role) {
  const context = await request.newContext({ baseURL: origin });
  const csrf = await (await context.get("/api/v1/auth/csrf")).json();
  if (!role) return { context, csrf, token: null };
  const response = await context.post("/api/v1/auth/login", {
    headers: { [csrf.headerName]: csrf.token },
    data: { identifier: `gg05-${role === "owner2" ? "owner2" : role + "1"}@example.invalid`, password: process.env.TEST_LOGIN },
  });
  assert.equal(response.status(), 200, `${role} login status`);
  let token = (await response.json()).accessToken;
  if (role === "admin") {
    const setup = await context.post("/api/v1/admin/mfa/enroll", {
      headers: { [csrf.headerName]: csrf.token, Authorization: `Bearer ${token}` }, data: {},
    });
    assert.equal(setup.status(), 200, "admin MFA setup status");
    const secret = (await setup.json()).secret;
    const confirmed = await context.post("/api/v1/admin/mfa/enroll/confirm", {
      headers: { [csrf.headerName]: csrf.token, Authorization: `Bearer ${token}` }, data: { code: totp(secret) },
    });
    assert.equal(confirmed.status(), 200, "admin MFA confirmation status");
    token = (await confirmed.json()).token.accessToken;
  }
  return { context, csrf, token };
}
const csv = value => `"${String(value ?? "").replaceAll('"', '""')}"`;

(async () => {
  const actors = {
    anonymous: await actor(null), customer: await actor("customer"),
    owner: await actor("owner"), ownerB: await actor("owner2"),
    staff: await actor("staff"), admin: await actor("admin"),
  };
  const rows = [];
  const failures = [];
  try {
    for (const mapping of mappings) {
      const first = await status(actors.anonymous.context, actors.anonymous.csrf, mapping.method, mapping.route);
      const row = { method: mapping.method, route: mapping.route, public: isPublic(mapping), anonymous: first,
        customer: "", owner: "", staff: "", authorized: "", foreignOwner: "" };
      if (!row.public && ![401, 403].includes(first))
        failures.push(`${mapping.method} ${mapping.route} anonymous status ${first}`);
      const privileged = mapping.route.startsWith("/api/v1/admin/") ? ["customer", "owner", "staff"]
        : mapping.route.startsWith("/api/v1/owner/") ? ["customer", "staff"]
        : mapping.route === "/api/v1/staff/memberships" ? ["customer"]
        : mapping.route.startsWith("/api/v1/staff/") ? ["customer", "owner"] : [];
      for (const role of privileged) {
        const current = actors[role];
        row[role] = await status(current.context, current.csrf, mapping.method, mapping.route, current.token);
        if (row[role] >= 200 && row[role] < 300)
          failures.push(`${mapping.method} ${mapping.route} unexpectedly accepted ${role}`);
      }
      if (mapping.method === "GET" && !row.public) {
        const role = mapping.route.startsWith("/api/v1/admin/") ? "admin"
          : mapping.route.startsWith("/api/v1/owner/") ? "owner"
          : mapping.route.startsWith("/api/v1/staff/") ? "staff"
          : /^\/api\/v1\/reviews\/(?:queue|eligibility\/.*\/restriction)/.test(mapping.route) ? "admin"
          : /^\/api\/v1\/reviews\/owner\//.test(mapping.route) ? "owner"
          : /^\/api\/v1\/visits\/(?:readiness|walk-menu)\//.test(mapping.route) ? "owner"
          : mapping.route === "/api/v1/reputation" ? "owner" : "customer";
        const current = actors[role];
        row.authorized = await status(current.context, current.csrf, mapping.method, mapping.route, current.token);
        if (role === "owner" && /\/shops\/\{(?:shop|shopId)\}/.test(mapping.route)) {
          const foreign = actors.ownerB;
          row.foreignOwner = await status(foreign.context, foreign.csrf, mapping.method, mapping.route, foreign.token);
          if (row.foreignOwner >= 200 && row.foreignOwner < 300)
            failures.push(`${mapping.method} ${mapping.route} unexpectedly accepted foreign owner`);
        }
      }
      rows.push(row);
    }
    fs.writeFileSync("target/be8-api-http-probes.csv", [
      "method,route,public,anonymous_status,customer_status,owner_status,staff_status,authorized_get_status,foreign_owner_get_status",
      ...rows.map(row => [row.method, row.route, row.public, row.anonymous, row.customer, row.owner, row.staff,
        row.authorized, row.foreignOwner].map(csv).join(",")),
    ].join("\n") + "\n");
    const denied = rows.flatMap(row => [row.customer, row.owner, row.staff]).filter(code => [401, 403].includes(code)).length;
    const inconclusive = rows.flatMap(row => [row.customer, row.owner, row.staff]).filter(code => code && ![401, 403].includes(code)).length;
    console.log(`BE8_API_HTTP_PROBES=${rows.length} WRONG_ROLE_DENIED=${denied} WRONG_ROLE_INCONCLUSIVE=${inconclusive}`
      + ` AUTHORIZED_GET_2XX=${rows.filter(row => row.authorized >= 200 && row.authorized < 300).length}`
      + ` FOREIGN_OWNER_DENIED=${rows.filter(row => [401,403].includes(row.foreignOwner)).length}`);
    assert.deepEqual(failures, []);
  } finally {
    await Promise.all(Object.values(actors).map(({ context }) => context.dispose()));
  }
})().catch(error => { console.error(error.message); process.exitCode = 1; });
