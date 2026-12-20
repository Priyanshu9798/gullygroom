// Day names, with Sunday first to match how hours are stored.
export const dayNames = [
  "Sunday",
  "Monday",
  "Tuesday",
  "Wednesday",
  "Thursday",
  "Friday",
  "Saturday",
];

// The order days are shown in: Monday first, Sunday last.
export const order = [1, 2, 3, 4, 5, 6, 0];

// Outer envelope of a week: earliest start and latest end across open days.
export function envelope(week, fallback) {
  const open = week.filter((d) => d.open);
  return open.length
    ? { start: Math.min(...open.map((d) => d.start)), end: Math.max(...open.map((d) => d.end)) }
    : fallback;
}
