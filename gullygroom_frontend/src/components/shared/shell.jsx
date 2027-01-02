import { useInbox } from "@/lib/api/useInbox";
// The frame around every page: top bar, demo-mode bar, mobile menu and footer.

import { useState } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import {
  Scissors,
  MapPin,
  ChevronDown,
  ArrowRight,
  Home,
  Search,
  CalendarDays,
  User,
  LogOut,
  FlaskConical,
  RotateCcw,
  Bell,
  Heart,
  Users,
} from "lucide-react";
import { Button } from "@/components/ui/button";
import { Modal, Confirm } from "./ui";
import { useStore, useCommand } from "@/lib/api/hooks";
import { refreshHttpWorkspace } from "@/lib/api/client";
import { useFavorites } from "@/lib/favourites";
import { currentUser } from "@/mocks/engine";
import { brand, dataMode } from "@/config/brand";
import { roleHome } from "@/features/auth/destinations";

// Wraps every page with the header and footer.
export function Shell({ children }) {
  const state = useStore();
  const user = state ? currentUser(state) : null;
  const path = useLocation().pathname;
  const nav = useNavigate();
  const cmd = useCommand();
  const { favorites, count = favorites.length } = useFavorites();

  const [roles, setRoles] = useState(false);
  const [city, setCity] = useState(false);

  // True on signed-in areas, which use their own side menu.
  const workspace = /^\/(owner|staff|admin|account)\//.test(path);

  // Live unread notification count for the signed-in user.
  const canNotify =
    user?.role === "CUSTOMER" || (dataMode === "http" && ["OWNER", "STAFF"].includes(user?.role));
  const liveCount = useInbox(dataMode === "http" && canNotify ? user.id : null);
  const unreadCount =
    dataMode === "http"
      ? liveCount
      : state && user
        ? state.notices.filter((n) => n.userId === user.id && !n.read).length
        : 0;

  const favoritesPath = user?.role === "CUSTOMER" ? "/account/favorites" : "/shops?saved=true";

  async function switchRole(role) {
    await cmd.mutateAsync({ kind: "demoLogin", role });
    setRoles(false);
    nav(roleHome[role]);
  }

  return (
    <>
      <header className={`site-header ${/^\/booking\//.test(path) ? "booking-header" : ""}`}>
        <div className="container-page header-inner">
          <Link to="/" className="wordmark" aria-label={`${brand.name} home`}>
            <span className="brand-symbol">
              <Scissors size={22} />
            </span>
            <span>{brand.name}</span>
          </Link>
          <Button variant="ghost" className="header-location" onClick={() => setCity(true)}>
            <MapPin size={16} />
            <span>
              <span className="location-caption text-[9px] text-muted-foreground font-normal mb-1">
                YOUR CITY
              </span>
              {brand.city}
            </span>
            <ChevronDown size={12} />
          </Button>
          <div className="mobile-header-actions">
            {(!user || user.role === "CUSTOMER") && (
              <Link
                to={favoritesPath}
                className="mobile-icon-btn"
                aria-label="Saved Favorites"
                title="Saved Favorites"
              >
                <Heart size={18} />
                {count > 0 && <span className="live-count">{count}</span>}
              </Link>
            )}
            {canNotify && (
              <Link
                to="/account/notifications"
                className="mobile-icon-btn"
                aria-label="Notifications"
              >
                <Bell size={18} />
                {unreadCount > 0 && <span className="live-count">{unreadCount}</span>}
              </Link>
            )}
            {user ? (
              <button
                type="button"
                className="mobile-icon-btn"
                aria-label="Sign out"
                title="Sign out"
                onClick={async () => {
                  await cmd.mutateAsync({ kind: "logout" });
                  nav("/login", { replace: true });
                }}
              >
                <LogOut size={18} />
              </button>
            ) : (
              <Button asChild variant="outline" size="sm" className="min-h-[38px] px-3 text-xs">
                <Link to="/login">Sign in</Link>
              </Button>
            )}
          </div>
          <nav className="header-links" aria-label="Main navigation">
            <Link to="/shops" className={path.startsWith("/shops") ? "nav-active" : ""}>
              Explore salons
            </Link>
            {(!user || user.role === "CUSTOMER") && (
              <Link
                to={favoritesPath}
                className={`inline-flex items-center gap-1.5 whitespace-nowrap shrink-0 ${
                  path === "/account/favorites" ? "nav-active" : ""
                }`}
              >
                <Heart size={14} />
                Saved Favorites
                {count > 0 && <span className="live-count">{count}</span>}
              </Link>
            )}
            <Link to="/register/owner">
              List your salon <ArrowRight size={12} className="inline ml-1" />
            </Link>
            {user ? (
              <>
                {canNotify && (
                  <Button
                    asChild
                    variant="ghost"
                    size="sm"
                    className="relative px-2"
                    aria-label="Notifications"
                  >
                    <Link to="/account/notifications">
                      <Bell size={16} />
                      {unreadCount > 0 && <span className="live-count">{unreadCount}</span>}
                    </Link>
                  </Button>
                )}
                <Button asChild variant="outline" size="sm">
                  <Link to={roleHome[user.role]}>
                    <User />
                    {user.name.split(" ")[0]}
                  </Link>
                </Button>
                <Button
                  variant="ghost"
                  size="icon"
                  aria-label="Sign out"
                  title="Sign out"
                  onClick={async () => {
                    await cmd.mutateAsync({ kind: "logout" });
                    nav("/login", { replace: true });
                  }}
                >
                  <LogOut />
                </Button>
              </>
            ) : (
              <Button asChild variant="outline" size="sm">
                <Link to="/login">
                  Sign in <ArrowRight />
                </Link>
              </Button>
            )}
          </nav>
        </div>
      </header>
      {dataMode === "mock" ? (
        <div className="demo-bar">
          <div className="container-page demo-inner">
            <span>
              <span className="demo-indicator">
                <span className="demo-dot" />
                DEMO MODE
              </span>
              <span className="demo-copy ml-3">
                Fictional salons. Local browser data. No real appointments.
              </span>
            </span>
            <div className="flex items-center gap-2">
              <span className="hidden sm:inline text-[10px]">
                {user ? `${user.role.toLowerCase()} workspace` : "Take a look around"}
              </span>
              <Button
                variant="ghost"
                size="sm"
                className="h-7 text-[10px]"
                onClick={() => setRoles(true)}
              >
                <FlaskConical size={12} />
                {user ? "Switch role" : "Try the demo"}
                <ChevronDown size={10} />
              </Button>
            </div>
          </div>
        </div>
      ) : (
        <div className="demo-bar">
          <div className="container-page demo-inner">
            <span>
              <span className="demo-indicator">
                <span className="demo-dot" />
                LIVE API MODE
              </span>
              <span className="demo-copy ml-3">
                {state?.workspaceStatus === "loading"
                  ? "Connecting to backend API…"
                  : state?.workspaceStatus === "unavailable"
                    ? "Backend API is unavailable."
                    : "Connected to the GullyGroom API."}
              </span>
              {state?.workspaceStatus === "unavailable" && (
                <Button
                  type="button"
                  variant="ghost"
                  size="sm"
                  disabled={cmd.isPending}
                  onClick={() => void refreshHttpWorkspace().catch(() => undefined)}
                >
                  Retry
                </Button>
              )}
            </span>
          </div>
        </div>
      )}
      <div className={workspace ? "workspace-content" : undefined}>
        {/^\/shops\/[^/]+\/?$/.test(path) ? (
          <div className="min-h-screen">{children}</div>
        ) : (
          children
        )}
      </div>
      {!workspace && (
        <footer className="site-footer">
          <div className="container-page">
            <div className="footer-top">
              <div>
                <div className="wordmark text-base">
                  <Scissors className="text-primary" size={20} />
                  {brand.name}
                </div>
                <p className="mt-2">Good grooming. Your time.</p>
              </div>
              <nav className="footer-links">
                <Link to="/shops">Explore salons</Link>
                <Link to="/register/owner">For salon owners</Link>
                <Link to="/account/support">Get in touch</Link>
                <Button variant="link" size="sm" onClick={() => setCity(true)}>
                  Demo &amp; legal notice
                </Button>
              </nav>
            </div>
            <div className="footer-bottom">
              <p>
                © {new Date().getFullYear()} {brand.name} · Made for {brand.city}
              </p>
              <p>
                {dataMode === "http"
                  ? "Connected booking · Online advance may apply"
                  : "Fictional demo · Pay at shop only · No real booking or payment"}
              </p>
            </div>
          </div>
        </footer>
      )}
      <nav
        className={`mobile-nav ${workspace && user?.role === "OWNER" ? "mobile-nav--three" : ""} ${workspace && user?.role === "STAFF" ? "mobile-nav--two" : ""}`}
        aria-label="Mobile navigation"
        hidden={workspace || /^\/shops\/[^/]+\/?$/.test(path) || /^\/booking\//.test(path)}
      >
        {workspace && user?.role === "CUSTOMER" ? (
          <>
            <Link
              to="/"
              className={path === "/" ? "active" : ""}
              aria-current={path === "/" ? "page" : undefined}
            >
              <Home />
              <span>Home</span>
            </Link>
            <Link
              to="/account/bookings"
              className={path.startsWith("/account/bookings") ? "active" : ""}
              aria-current={path.startsWith("/account/bookings") ? "page" : undefined}
            >
              <CalendarDays />
              <span>Bookings</span>
            </Link>
            <Link
              to="/account/favorites"
              className={path === "/account/favorites" ? "active" : ""}
              aria-current={path === "/account/favorites" ? "page" : undefined}
            >
              <Heart />
              <span>Saved</span>
            </Link>
            <Link
              to="/account/profile"
              className={path === "/account/profile" ? "active" : ""}
              aria-current={path === "/account/profile" ? "page" : undefined}
            >
              <User />
              <span>Profile</span>
            </Link>
          </>
        ) : workspace && user?.role === "OWNER" ? (
          <>
            <Link
              to="/owner/dashboard"
              className={path === "/owner/dashboard" ? "active" : ""}
              aria-current={path === "/owner/dashboard" ? "page" : undefined}
            >
              <Home />
              <span>Overview</span>
            </Link>
            <Link
              to="/owner/calendar"
              className={path === "/owner/calendar" ? "active" : ""}
              aria-current={path === "/owner/calendar" ? "page" : undefined}
            >
              <CalendarDays />
              <span>Bookings</span>
            </Link>
            <Link
              to="/owner/staff"
              className={path === "/owner/staff" ? "active" : ""}
              aria-current={path === "/owner/staff" ? "page" : undefined}
            >
              <Users />
              <span>Staff</span>
            </Link>
          </>
        ) : workspace && user?.role === "STAFF" ? (
          <>
            <Link
              to="/staff/dashboard"
              className={path === "/staff/dashboard" ? "active" : ""}
              aria-current={path === "/staff/dashboard" ? "page" : undefined}
            >
              <CalendarDays />
              <span>Today &amp; schedule</span>
            </Link>
            <Link
              to="/staff/profile"
              className={path === "/staff/profile" ? "active" : ""}
              aria-current={path === "/staff/profile" ? "page" : undefined}
            >
              <User />
              <span>Profile</span>
            </Link>
          </>
        ) : (
          <>
            <Link to="/" className={path === "/" ? "active" : ""}>
              <Home />
              <span>Home</span>
            </Link>
            <Link to="/shops" className={path.startsWith("/shops") ? "active" : ""}>
              <Search />
              <span>Explore</span>
            </Link>
            <Link
              to={user ? roleHome[user.role] : "/account/bookings"}
              className={workspace && !path.startsWith("/account/profile") ? "active" : ""}
            >
              <CalendarDays />
              <span>{user && user.role !== "CUSTOMER" ? "Workspace" : "Bookings"}</span>
            </Link>
            <Link
              to={
                user?.role === "CUSTOMER"
                  ? "/account/profile"
                  : user
                    ? roleHome[user.role]
                    : "/login"
              }
              className={
                path === "/login" || path === "/register" || path === "/account/profile"
                  ? "active"
                  : ""
              }
            >
              <User />
              <span>{user ? user.name.split(" ")[0] : "Sign in"}</span>
            </Link>
          </>
        )}
      </nav>
      <Modal
        title="Explore the demo"
        description="Changes are shared across roles in this browser only, not between separate phones or devices."
        open={roles}
        onClose={() => setRoles(false)}
      >
        <div className="role-grid">
          {["CUSTOMER", "OWNER", "STAFF"].map((r) => (
            <Button
              key={r}
              variant={user?.role === r ? "default" : "outline"}
              onClick={() => void switchRole(r)}
            >
              {r.charAt(0) + r.slice(1).toLowerCase()}
            </Button>
          ))}
        </div>
        <Confirm
          title="Reset local demo?"
          description="This removes synthetic bookings, profile edits and applications from this browser. This cannot be undone."
          onConfirm={async () => {
            await cmd.mutateAsync({ kind: "reset" });
            setRoles(false);
            nav("/");
          }}
        >
          <RotateCcw />
          Reset demo data
        </Confirm>
        {user && (
          <Button
            variant="ghost"
            onClick={async () => {
              await cmd.mutateAsync({ kind: "logout" });
              setRoles(false);
              nav("/login", { replace: true });
            }}
          >
            Sign out
          </Button>
        )}
      </Modal>
      <Modal
        title={`Explore ${brand.city}`}
        description="Jump straight to a neighborhood or review demo details."
        open={city}
        onClose={() => setCity(false)}
      >
        <div className="record-row">
          <MapPin className="text-primary" />
          <div>
            <h3>{brand.city}, Madhya Pradesh</h3>
            <p>India Standard Time · INR · Pay at shop</p>
          </div>
        </div>
        <div>
          <p className="text-xs font-semibold mb-2">Browse by neighborhood</p>
          <div className="flex flex-wrap gap-2">
            {[
              "All areas",
              "Wright Town",
              "Vijay Nagar",
              "Napier Town",
              "Civil Lines",
              "Gorakhpur",
            ].map((area) => (
              <Button
                key={area}
                type="button"
                variant="outline"
                size="sm"
                onClick={() => {
                  setCity(false);
                  nav(area === "All areas" ? "/shops" : `/shops?area=${encodeURIComponent(area)}`);
                }}
              >
                {area}
              </Button>
            ))}
          </div>
        </div>
        <p className="notice-box">
          These salons, photographs, reviews and profiles are synthetic. Do not enter sensitive
          personal information or real identity documents. The demo terms are not final legal
          policies.
        </p>
        <Button onClick={() => setCity(false)}>Continue in {brand.city}</Button>
      </Modal>
    </>
  );
}
