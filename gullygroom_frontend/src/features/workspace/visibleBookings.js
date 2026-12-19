import { currentUser } from "@/mocks/engine";
// The bookings the signed-in user may see: own for customers, own salons for owners, own chair for staff, all for admin.
export function visibleBookings(s) {
  const u = currentUser(s);
  return s.bookings.filter(
    (b) =>
      u?.role === "ADMIN" ||
      (u?.role === "CUSTOMER" && b.customerId === u.id) ||
      (u?.role === "OWNER" && u.shopIds.includes(b.shopId)) ||
      (u?.role === "STAFF" && b.staffId === u.staffId),
  );
}
