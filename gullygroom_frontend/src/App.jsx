// Root React Router application with all public, booking, auth, workspace, and status routes.

import { Component, Suspense, lazy, useEffect, useState } from "react";
import { BrowserRouter, Navigate, Route, Routes, useLocation } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { Toaster } from "@/components/ui/sonner";
import { Shell } from "@/components/shared/shell";
import { usePageTitle } from "@/config/head";
import { Home } from "@/features/public/home";
import { Discovery, ShopDetail } from "@/features/public/catalog";
import { StatusPage } from "@/features/public/status";
import { RequireRole } from "@/features/auth/RequireRole";
const AuthPage = lazy(() => import("@/features/auth/auth").then((m) => ({ default: m.AuthPage })));
const Notifications = lazy(() => import("./Notifications"));
const PromotionDetail = lazy(() =>
  import("./Promotions").then((m) => ({ default: m.PromotionDetail })),
);
const Unsubscribe = lazy(() => import("./Promotions").then((m) => ({ default: m.Unsubscribe })));
const Visits = lazy(() => import("./Visits"));
const Wizard = lazy(() => import("@/features/booking/wizard").then((m) => ({ default: m.Wizard })));
const Confirmation = lazy(() =>
  import("@/features/booking/wizard").then((m) => ({ default: m.Confirmation })),
);
const Appointment = lazy(() =>
  import("@/features/workspace/appointment").then((m) => ({ default: m.Appointment })),
);
import { dataMode } from "@/config/brand";

const StaffPage = lazy(() =>
  import("@/features/workspace/staff").then((m) => ({ default: m.StaffPage })),
);
const MyTeam = lazy(() =>
  import("@/features/operations/panels").then((m) => ({ default: m.MyTeam })),
);

const Account = lazy(() =>
  import("@/features/workspace/customer").then((m) => ({ default: m.Account })),
);
const Owner = lazy(() => import("@/features/workspace/owner").then((m) => ({ default: m.Owner })));

function TitledRoute({ title, description, children }) {
  usePageTitle(title, description);
  return children;
}

function ScrollToTop() {
  const { pathname } = useLocation();
  useEffect(() => {
    window.scrollTo(0, 0);
  }, [pathname]);
  return null;
}

function PrivateRouteIndexing() {
  const { pathname } = useLocation();
  useEffect(() => {
    let robots = document.querySelector('meta[name="robots"]');
    if (!robots) {
      robots = document.createElement("meta");
      robots.name = "robots";
      document.head.appendChild(robots);
    }
    // Salon detail stays noindex until its ACTIVE public record has loaded.
    const publicSalonLoaded =
      /^\/shops\/[^/]+$/.test(pathname) && document.getElementById("public-salon-structured-data");
    robots.content =
      pathname === "/" || pathname === "/shops" || publicSalonLoaded
        ? "index, follow"
        : "noindex, nofollow";
  }, [pathname]);
  return null;
}

class AppErrorBoundary extends Component {
  constructor(props) {
    super(props);
    this.state = { hasError: false };
  }

  static getDerivedStateFromError() {
    return { hasError: true };
  }

  render() {
    if (this.state.hasError) {
      return <StatusPage kind="unexpected-error" />;
    }
    return this.props.children;
  }
}

export function AppRoutes() {
  return (
    <Suspense
      fallback={
        <div className="container-page section">
          <div className="skeleton-card" />
        </div>
      }
    >
      <Routes>
        <Route
          path="/unsubscribe"
          element={
            <TitledRoute title="Unsubscribe">
              <Unsubscribe />
            </TitledRoute>
          }
        />
        <Route
          path="/promotions/:id"
          element={
            <RequireRole role="CUSTOMER">
              <TitledRoute title="Offer details">
                <PromotionDetail />
              </TitledRoute>
            </RequireRole>
          }
        />
        {/* Public pages */}
        <Route
          path="/"
          element={
            <TitledRoute
              title="Salon appointments in Jabalpur"
              description="Discover local salons in Jabalpur, compare services, and book online."
            >
              <Home />
            </TitledRoute>
          }
        />
        <Route
          path="/shops"
          element={
            <TitledRoute title="Explore salons">
              <Discovery />
            </TitledRoute>
          }
        />
        <Route
          path="/shops/:shopId"
          element={
            <TitledRoute title="Salon details">
              <ShopDetail />
            </TitledRoute>
          }
        />

        {/* Booking wizard & confirmation */}
        <Route
          path="/booking/:shopId/services"
          element={
            <TitledRoute title="Choose services">
              {dataMode === "http" ? (
                <RequireRole role="CUSTOMER">
                  <Visits book />
                </RequireRole>
              ) : (
                <Wizard step="services" />
              )}
            </TitledRoute>
          }
        />
        <Route
          path="/booking/:shopId/slot"
          element={
            <RequireRole role="CUSTOMER">
              <TitledRoute title="Pick a date & time">
                {dataMode === "http" ? (
                  <RequireRole role="CUSTOMER">
                    <Visits book />
                  </RequireRole>
                ) : (
                  <Wizard step="slot" />
                )}
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/booking/:shopId/review"
          element={
            <RequireRole role="CUSTOMER">
              <TitledRoute title="Review & confirm">
                {dataMode === "http" ? (
                  <RequireRole role="CUSTOMER">
                    <Visits book />
                  </RequireRole>
                ) : (
                  <Wizard step="review" />
                )}
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/booking/confirmation/:bookingId"
          element={
            <RequireRole role="CUSTOMER">
              <TitledRoute title="Appointment confirmed">
                {dataMode === "http" ? <Visits /> : <Confirmation />}
              </TitledRoute>
            </RequireRole>
          }
        />

        {/* Authentication */}
        <Route
          path="/login"
          element={
            <TitledRoute title="Sign in">
              <AuthPage mode="login" />
            </TitledRoute>
          }
        />
        <Route
          path="/register"
          element={
            <TitledRoute title="Create account">
              <AuthPage mode="register" />
            </TitledRoute>
          }
        />
        {dataMode === "http" && (
          <Route path="/register/staff" element={<AuthPage mode="register" staff />} />
        )}
        <Route
          path="/register/owner"
          element={
            <TitledRoute title="List your salon">
              <AuthPage mode="register" owner />
            </TitledRoute>
          }
        />
        <Route
          path="/verify-email"
          element={
            <TitledRoute title="Verify email">
              <AuthPage mode="verify" />
            </TitledRoute>
          }
        />
        <Route
          path="/forgot-password"
          element={
            <TitledRoute title="Forgot password">
              <AuthPage mode="forgot" />
            </TitledRoute>
          }
        />
        <Route
          path="/reset-password"
          element={
            <TitledRoute title="Reset password">
              <AuthPage mode="reset" />
            </TitledRoute>
          }
        />

        {/* Customer workspace */}
        <Route
          path="/account/bookings"
          element={
            <RequireRole role="CUSTOMER">
              <TitledRoute title="My appointments">
                {dataMode === "http" ? <Visits /> : <Account view="bookings" />}
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/account/bookings/:bookingId"
          element={
            <RequireRole role="CUSTOMER">
              <TitledRoute title="Appointment details">
                {dataMode === "http" ? <Visits /> : <Appointment />}
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/account/profile"
          element={
            <RequireRole role="CUSTOMER">
              <TitledRoute title="My profile">
                <Account view="profile" />
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/account/favorites"
          element={
            <RequireRole role="CUSTOMER">
              <TitledRoute title="Saved favorites">
                <Account view="favorites" />
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/account/notifications"
          element={
            <RequireRole role={dataMode === "http" ? "AUTHENTICATED" : "CUSTOMER"}>
              <TitledRoute title="Notifications">
                {dataMode === "http" ? <Notifications /> : <Account view="notifications" />}
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/account/support"
          element={
            <RequireRole role="CUSTOMER">
              <TitledRoute title="Support">
                <Account view="support" />
              </TitledRoute>
            </RequireRole>
          }
        />

        {/* Owner workspace */}
        <Route
          path="/owner/dashboard"
          element={
            <RequireRole role="OWNER">
              <TitledRoute title="Owner overview">
                <>
                  <Owner view="dashboard" />
                  {dataMode === "http" && <Visits owner />}
                </>
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/owner/calendar"
          element={
            <RequireRole role="OWNER">
              <TitledRoute title="Appointment book">
                {dataMode === "http" ? <Visits owner /> : <Owner view="calendar" />}
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/owner/walk-ins"
          element={
            <RequireRole role="OWNER">
              <TitledRoute title="Walk-in appointment">
                {dataMode === "http" ? <Visits owner /> : <Owner view="walk-ins" />}
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/owner/services"
          element={
            <RequireRole role="OWNER">
              <TitledRoute title="Service menu">
                <Owner view="services" />
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/owner/staff"
          element={
            <RequireRole role="OWNER">
              <TitledRoute title="Staff">
                <Owner view="staff" />
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/owner/staff/:staffId/schedule"
          element={
            <RequireRole role="OWNER">
              <TitledRoute title="Staff schedule">
                <Owner view="schedule" />
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/owner/holidays"
          element={
            <RequireRole role="OWNER">
              <TitledRoute title="Holidays & leave">
                <Owner view="holidays" />
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/owner/reviews"
          element={
            <RequireRole role="OWNER">
              <TitledRoute title="Salon reviews">
                <Owner view="reviews" />
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/owner/referrals"
          element={
            <RequireRole role="OWNER">
              <TitledRoute title="Salon referrals">
                <Owner view="referrals" />
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/owner/offers"
          element={
            <RequireRole role="OWNER">
              <Owner view="offers" />
            </RequireRole>
          }
        />
        <Route
          path="/owner/settings"
          element={
            <RequireRole role="OWNER">
              <TitledRoute title="Shop settings">
                <Owner view="settings" />
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/owner/approval"
          element={
            <RequireRole role="OWNER">
              <TitledRoute title="Salon approval">
                <Owner view="approval" />
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/owner/onboarding"
          element={
            <RequireRole role="OWNER">
              <TitledRoute title="Add a salon">
                <Owner view="onboarding" />
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/owner/bookings/:bookingId"
          element={
            <RequireRole role="OWNER">
              <TitledRoute title="Booking details">
                {dataMode === "http" ? <Visits owner /> : <Appointment />}
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/owner/profile"
          element={
            <RequireRole role="OWNER">
              <TitledRoute title="Owner profile">
                <Account view="profile" />
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/owner/support"
          element={
            <RequireRole role="OWNER">
              <TitledRoute title="Owner support">
                <Account view="support" />
              </TitledRoute>
            </RequireRole>
          }
        />

        {/* Staff workspace */}
        {dataMode === "http" && (
          <>
            <Route
              path="/owner/barber"
              element={
                <RequireRole role="OWNER">
                  <MyTeam barber />
                </RequireRole>
              }
            />
            {["chairs", "readiness", "schedule"].map((view) => (
              <Route
                key={view}
                path={"/owner/" + view}
                element={
                  <RequireRole role="OWNER">
                    <Owner view={view} />
                  </RequireRole>
                }
              />
            ))}
          </>
        )}
        <Route
          path="/staff/dashboard"
          element={
            <RequireRole role="STAFF">
              <TitledRoute title="My agenda">
                <>
                  <StaffPage view="dashboard" />
                  {dataMode === "http" && <Visits staff />}
                </>
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/staff/bookings/:bookingId"
          element={
            <RequireRole role="STAFF">
              <TitledRoute title="Appointment details">
                {dataMode === "http" ? <Visits staff /> : <Appointment />}
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/staff/leave"
          element={
            <RequireRole role="STAFF">
              <TitledRoute title="Leave requests">
                <StaffPage view="leave" />
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/staff/profile"
          element={
            <RequireRole role="STAFF">
              <TitledRoute title="Staff profile">
                <StaffPage view="profile" />
              </TitledRoute>
            </RequireRole>
          }
        />

        {/* Status pages */}
        <Route
          path="/403"
          element={
            <TitledRoute title="Access denied">
              <StatusPage kind="403" />
            </TitledRoute>
          }
        />
        <Route
          path="/404"
          element={
            <TitledRoute title="Page not found">
              <StatusPage kind="404" />
            </TitledRoute>
          }
        />
        <Route
          path="/session-expired"
          element={
            <TitledRoute title="Session expired">
              <StatusPage kind="session-expired" />
            </TitledRoute>
          }
        />
        <Route
          path="/unexpected-error"
          element={
            <TitledRoute title="Something went wrong">
              <StatusPage kind="unexpected-error" />
            </TitledRoute>
          }
        />
        <Route path="*" element={<Navigate to="/404" replace />} />
      </Routes>
    </Suspense>
  );
}

export default function App() {
  const [queryClient] = useState(
    () =>
      new QueryClient({
        defaultOptions: {
          queries: {
            retry: false,
            staleTime: 30000,
            refetchOnWindowFocus: false,
          },
        },
      }),
  );

  const routerBase =
    import.meta.env.BASE_URL && import.meta.env.BASE_URL !== "/"
      ? import.meta.env.BASE_URL.replace(/\/+$/, "")
      : "/";

  return (
    <QueryClientProvider client={queryClient}>
      <BrowserRouter basename={routerBase}>
        <ScrollToTop />
        <PrivateRouteIndexing />
        <AppErrorBoundary>
          <Shell>
            <Suspense
              fallback={
                <div className="container-page section">
                  <div className="skeleton-card" />
                </div>
              }
            >
              <AppRoutes />
            </Suspense>
          </Shell>
        </AppErrorBoundary>
        <Toaster position="top-right" />
      </BrowserRouter>
    </QueryClientProvider>
  );
}
