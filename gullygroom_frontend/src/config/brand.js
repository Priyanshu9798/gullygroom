// Brand settings and small helpers for money, dates and times.
// Change the name or city here and the whole site follows.

// The name, city and tagline shown across the site.
export const brand = {
  name: "GullyGroom",
  city: "Jabalpur",
  tagline: "Good grooming. Your time.",
};

// 'mock' = demo data in this browser, 'http' = real Spring Boot server.
export const dataMode = import.meta.env.VITE_DATA_MODE === "mock" ? "mock" : "http";

// Where the real Spring Boot server lives (only used in http mode).
export const apiBaseUrl = import.meta.env.VITE_API_BASE_URL || "/api/v1";

// Prices are stored in paise (1 rupee = 100 paise). This turns 25000 into "₹250".
export const money = (paise) =>
  new Intl.NumberFormat("en-IN", {
    style: "currency",
    currency: "INR",
    maximumFractionDigits: 0,
  }).format(paise / 100);

// Published catalogue prices retain paise; the existing whole-rupee helper remains unchanged.
export const moneyExact = (paise) =>
  new Intl.NumberFormat("en-IN", {
    style: "currency",
    currency: "INR",
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  }).format(paise / 100);

// Today's date in India, written as 2026-12-11.
export const indiaDate = (date = new Date()) =>
  new Intl.DateTimeFormat("en-CA", {
    timeZone: "Asia/Kolkata",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).format(date);

// Shows a saved moment as an India clock time, e.g. "4:30 pm".
export const formatTime = (iso) =>
  new Intl.DateTimeFormat("en-IN", {
    timeZone: "Asia/Kolkata",
    hour: "numeric",
    minute: "2-digit",
  }).format(new Date(iso));

// Shows a saved moment as an India date, e.g. "11 Dec 2026".
export const formatDate = (iso) =>
  new Intl.DateTimeFormat("en-IN", {
    timeZone: "Asia/Kolkata",
    day: "numeric",
    month: "short",
    year: "numeric",
  }).format(new Date(iso));

// The date `offset` days from today (0 = today, 1 = tomorrow).
export function nextDate(offset, base = new Date()) {
  const d = new Date(base);
  d.setDate(d.getDate() + offset);
  return indiaDate(d);
}
