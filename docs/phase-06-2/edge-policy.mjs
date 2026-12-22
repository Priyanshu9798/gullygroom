// Pure policy helpers for the existing gullygroom-proxy. No deployment entry point.
const probes = new Set(["/actuator/health", "/actuator/health/readiness", "/actuator/health/liveness"]);
export function route(path, method) {
  const read = method === "GET" || method === "HEAD";
  if (path.startsWith("//") || /%(2f|5c|25|2e)|;/i.test(path)) return "deny";
  if (/^\/actuator(?:\/|$)/i.test(path)) return read && probes.has(path) ? "backend" : "deny";
  if (path.startsWith("/api/")) return "backend";
  return read ? "frontend" : "deny";
}

export function cachePolicy(url, response, api) {
  const headers = response.headers;
  const policy = headers.get("Cache-Control") || "";
  if (api || !response.ok || /no-store|private/i.test(policy) ||
      /authorization|cookie|\*/i.test(headers.get("Vary") || "")) return "no-store";
  const cookie = headers.has("Set-Cookie");
  if (/text\/html/i.test(headers.get("Content-Type") || "")) return cookie ? "private, no-cache" : "no-cache";
  const hashed = /^\/assets\/[\w.-]+-[\w-]{8,}\.(js|css|woff2|webp|png|jpg|svg)$/.test(url.pathname);
  if (hashed && !url.search && response.status === 200 && /\bpublic\b/i.test(policy) &&
      /\bmax-age=31536000\b/i.test(policy) && !/no-cache|must-revalidate/i.test(policy))
    return (cookie ? "private" : "public") + ", max-age=31536000, immutable";
  return cookie ? "no-store" : policy || "no-cache";
}

export function locationFor(location, target, publicOrigin) {
  const dest = new URL(location, target);
  if (dest.origin !== target.origin || dest.username || dest.password || dest.pathname.startsWith("//"))
    throw Error("Unsupported redirect");
  return publicOrigin + dest.pathname + dest.search + dest.hash;
}

export function responsePolicy(incoming, target, response, api) {
  const headers = new Headers(response.headers);
  headers.set("Cache-Control", cachePolicy(incoming, response, api));
  for (const name of ["Cloudflare-CDN-Cache-Control", "CDN-Cache-Control", "Surrogate-Control"]) headers.delete(name);
  if (!api) headers.delete("Set-Cookie");
  if (headers.has("Location")) headers.set("Location",locationFor(headers.get("Location"),target,incoming.origin));
  headers.set("X-Content-Type-Options","nosniff");
  if (!headers.has("Referrer-Policy")) headers.set("Referrer-Policy","strict-origin-when-cross-origin");
  return headers;
}

export function upstreamDeadline(milliseconds = 30000) {
  return AbortSignal.timeout(milliseconds);
}
