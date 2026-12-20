const ttl = 24 * 60 * 60 * 1000;
const prefix = "visitQueue.";
const methods = ["UNPAID", "CASH", "CARD", "UPI"];
export function draft(row, shop) {
  const p = row?.pick;
  if (
    !p ||
    p.shop !== shop ||
    !Number.isSafeInteger(shop) ||
    shop < 1 ||
    ![p.staff, p.chair, p.services?.[0]].every((x) => Number.isSafeInteger(x) && x > 0) ||
    !Array.isArray(p.services) ||
    p.services.length !== 1 ||
    p.mode !== "SPECIFIC" ||
    typeof row.id !== "string" ||
    !/^[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}$/i.test(row.id) ||
    !methods.includes(row.method) ||
    typeof row.offline !== "boolean" ||
    typeof p.start !== "string" ||
    !Number.isFinite(Date.parse(p.start))
  )
    throw Error("Invalid draft");
  return {
    id: row.id,
    method: row.method,
    offline: row.offline,
    created:
      Number.isSafeInteger(row.created) && row.created <= Date.now() ? row.created : Date.now(),
    pick: {
      shop,
      staff: p.staff,
      chair: p.chair,
      services: [p.services[0]],
      mode: "SPECIFIC",
      start: new Date(p.start).toISOString(),
    },
  };
}

// Upgrade old device queues before mounting any account. Never retain arbitrary fields.
export function sanitizeQueues() {
  let warning = "";
  try {
    for (const key of Object.keys(localStorage).filter((k) => k.startsWith(prefix))) {
      const shop = Number(key.split(".").at(-1));
      const clean = [];
      try {
        const rows = JSON.parse(localStorage.getItem(key));
        if (!Array.isArray(rows)) throw Error();
        for (const row of rows) {
          try {
            const d = draft(row, shop);
            if (Date.now() - d.created < ttl) clean.push(d);
            else warning = "Expired drafts removed. Check appointment history.";
          } catch {
            warning = "Invalid draft removed. Check appointment history.";
          }
        }
      } catch {
        warning = "Damaged queue removed. Check appointment history.";
      }
      try {
        if (clean.length) localStorage.setItem(key, JSON.stringify(clean));
        else localStorage.removeItem(key);
      } catch {
        localStorage.removeItem(key);
        warning = "Storage unavailable. Check the calendar before re-entering drafts.";
      }
    }
  } catch {
    warning = "Storage unavailable. Keep this page open and check appointment history.";
  }
  return warning;
}
export const localStart = (instant) =>
  new Date(instant).toLocaleString("en-IN", { timeZone: "Asia/Kolkata", hour12: false }) + " IST";
