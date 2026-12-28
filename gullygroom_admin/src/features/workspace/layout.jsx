// The side menu and frame for signed-in areas (customer, owner, staff, admin).

import { dataMode } from "@/config/brand";
import { Armchair } from "lucide-react";
import { Link, useLocation } from "react-router-dom";
import {
  LayoutDashboard,
  CalendarDays,
  Users,
  Scissors,
  Settings,
  Star,
  Coffee,
  ShieldCheck,
  Store,
  Bell,
  LifeBuoy,
  User,
  CalendarOff,
  ClipboardList,
  Heart,
} from "lucide-react";
import { useStore } from "@/lib/api/hooks";
import { useFavorites } from "@/lib/favourites";
import { currentUser } from "@/mocks/engine";
import { Empty } from "@/components/shared/ui";

// The side-menu links for each kind of user.
const ownerLinks = [
  { to: "/owner/dashboard", name: "Overview", icon: LayoutDashboard },
  { to: "/owner/calendar", name: "Calendar", icon: CalendarDays },
  { to: "/owner/walk-ins", name: "Walk-ins", icon: Coffee },
  { to: "/owner/services", name: "Services", icon: Scissors },
  ...(dataMode === "http"
    ? [
        { to: "/owner/chairs", name: "Chairs", icon: Armchair },
        { to: "/owner/readiness", name: "Readiness", icon: ShieldCheck },
      ]
    : []),
  { to: "/owner/staff", name: "Staff", icon: Users },
  { to: "/owner/holidays", name: "Holidays & leave", icon: CalendarOff },
  { to: "/owner/reviews", name: "Reviews", icon: Star },
  { to: "/owner/settings", name: "Shop settings", icon: Settings },
  { to: "/owner/approval", name: "Approval", icon: ShieldCheck },
  { to: "/owner/onboarding", name: "Add a salon", icon: Store },
];

const customerLinks = [
  { to: "/account/bookings", name: "My appointments", icon: CalendarDays },
  { to: "/account/favorites", name: "Saved favorites", icon: Heart },
  { to: "/account/profile", name: "My profile", icon: User },
  { to: "/account/notifications", name: "Notifications", icon: Bell },
  { to: "/account/support", name: "Support", icon: LifeBuoy },
];

const staffLinks = [
  {
    to: "/staff/dashboard",
    name: dataMode === "http" ? "My workplace" : "My agenda",
    icon: CalendarDays,
  },
  { to: "/staff/leave", name: "Leave requests", icon: CalendarOff },
  { to: "/staff/profile", name: "My profile", icon: User },
];

const adminLinks = [
  { to: "/admin/dashboard", name: "Overview", icon: LayoutDashboard },
  { to: "/admin/approvals", name: "Approvals", icon: ShieldCheck },
  { to: "/admin/shops", name: "Salons", icon: Store },
  { to: "/admin/users", name: "Users", icon: Users },
  { to: "/admin/operations", name: "Operations", icon: ClipboardList },
  ...(dataMode === "http"
    ? [
        { to: "/admin/finance", name: "Finance & settlement", icon: ShieldCheck },
        { to: "/admin/campaigns", name: "Offers & referrals", icon: ClipboardList },
        { to: "/admin/security", name: "Security", icon: ShieldCheck },
      ]
    : []),
];

// Draws the side menu for the signed-in user's role, with live badge counts.
export function Workspace({ children }) {
  const s = useStore();
  const path = useLocation().pathname;
  const { favorites, count = favorites.length } = useFavorites();
  const u = s ? currentUser(s) : null;

  if (!u) {
    return (
      <div className="container-page section">
        <Empty title="Sign in to your workspace" description="Sign in to continue." />
      </div>
    );
  }

  const barber = path === "/owner/barber" && u.role === "OWNER";
  const links = barber
    ? [{ to: "/owner/dashboard", name: "Back to owner", icon: LayoutDashboard }]
    : u.role === "OWNER"
      ? ownerLinks
      : u.role === "STAFF"
        ? staffLinks
        : u.role === "ADMIN"
          ? adminLinks
          : customerLinks;

  // Compute live contextual badges for sidebar links.
  const badgeFor = (to) => {
    if (!s) return 0;
    if (to === "/account/favorites") {
      return count;
    }
    if (to === "/account/notifications") {
      return s.notices.filter((n) => n.userId === u.id && !n.read).length;
    }
    if (to === "/owner/dashboard") {
      return s.bookings.filter(
        (b) => u.shopIds.includes(b.shopId) && b.status === "AWAITING_APPROVAL",
      ).length;
    }
    if (to === "/owner/holidays") {
      return s.blocks.filter((b) => u.shopIds.includes(b.shopId) && b.status === "PENDING").length;
    }
    if (to === "/admin/approvals") {
      return s.shops.filter((x) => ["PENDING", "CHANGES_REQUESTED"].includes(x.approval)).length;
    }
    return 0;
  };
  const navigationLinks = (
    <>
      {dataMode === "http" && u.role === "OWNER" && !barber && (
        <Link to="/owner/barber">
          <Users />
          Switch to barber
        </Link>
      )}
      {links.map((x) => {
        const badge = badgeFor(x.to);
        return (
          <Link
            key={x.to}
            to={x.to}
            className={path === x.to ? "active" : ""}
            aria-current={path === x.to ? "page" : undefined}
          >
            <x.icon />
            <span className="flex-1">{x.name}</span>
            {badge > 0 && <span className="live-count">{badge}</span>}
          </Link>
        );
      })}
    </>
  );

  return (
    <div className="workspace">
      <aside className="workspace-sidebar">
        <p className="workspace-label">{barber ? "barber" : u.role.toLowerCase()} workspace</p>
        <nav className="workspace-links workspace-desktop-links" aria-label="Workspace navigation">
          {navigationLinks}
        </nav>
        <details className="workspace-mobile-menu">
          <summary>
            {u.role === "ADMIN" ? "Admin navigation" : `More ${u.role.toLowerCase()} options`}
          </summary>
          <nav className="workspace-links" aria-label="More workspace options">
            {navigationLinks}
          </nav>
        </details>
      </aside>
      <main className="workspace-main">{children}</main>
    </div>
  );
}
