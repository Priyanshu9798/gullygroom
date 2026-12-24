import { currentUser } from "@/mocks/engine";
// The bookings visible to the signed-in customer, salon owner or assigned staff member.
export function visibleBookings(s) {
  const u = currentUser(s);
  return s.bookings.filter(
    (b) =>
      (u?.role === "CUSTOMER" && b.customerId === u.id) ||
      (u?.role === "OWNER" && u.shopIds.includes(b.shopId)) ||
      (u?.role === "STAFF" && b.staffId === u.staffId),
  );
}
