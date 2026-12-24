export const roleHome = {
  CUSTOMER: "/account/bookings",
  OWNER: "/owner/dashboard",
  STAFF: "/staff/dashboard",
  ADMIN: "/admin/dashboard",
};

// Only allow returning to a page inside this site after sign-in.
export function safeNext(next) {
  return next?.startsWith("/") &&
    !next.startsWith("//") &&
    !next.includes("\\") &&
    !next.startsWith("/login")
    ? next
    : undefined;
}
