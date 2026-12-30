import { Suspense, lazy, useState, type ReactNode } from "react";
import { BrowserRouter, Navigate, Route, Routes } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { Toaster } from "@/components/ui/sonner";
import { RequireRole } from "@/features/auth/RequireRole";
import { StatusPage } from "@/features/public/status";
import { usePageTitle } from "@/config/head";

const Admin = lazy(() =>
  import("@/features/workspace/admin").then((module) => ({ default: module.Admin })),
);
const Login = lazy(() =>
  import("@/features/auth/auth").then((module) => ({ default: module.AuthPage })),
);
const FinanceDashboard = lazy(() => import("@/features/workspace/FinanceDashboard"));
const CampaignDashboard = lazy(() => import("@/features/workspace/CampaignDashboard"));
const SecuritySettings = lazy(() => import("@/features/workspace/SecuritySettings"));
const PlatformSettings = lazy(() => import("@/features/workspace/PlatformSettings"));

type TitledRouteProps = {
  title: string;
  children: ReactNode;
};

function TitledRoute({ title, children }: TitledRouteProps) {
  usePageTitle(title);
  return children;
}

const adminViews: Array<[string, string]> = [
  ["dashboard", "Overview"],
  ["approvals", "Salon approvals"],
  ["shops", "Salons"],
  ["users", "Users"],
  ["operations", "Operations"],
];

export function AdminRoutes() {
  return (
    <Suspense
      fallback={
        <div className="container-page section">
          <div className="skeleton-card" />
        </div>
      }
    >
      <Routes>
        <Route path="/" element={<Navigate to="/admin/dashboard" replace />} />
        <Route
          path="/login"
          element={
            <TitledRoute title="Super Admin sign in">
              <Login mode="login" />
            </TitledRoute>
          }
        />
        <Route
          path="/forgot-password"
          element={
            <TitledRoute title="Admin password recovery">
              <Login key="forgot" mode="forgot" />
            </TitledRoute>
          }
        />
        <Route
          path="/reset-password"
          element={
            <TitledRoute title="Reset admin password">
              <Login key="reset" mode="reset" />
            </TitledRoute>
          }
        />
{adminViews.map(([view, title]) => (
          <Route
            key={view}
            path={`/admin/${view}`}
            element={
              <RequireRole role="ADMIN">
                <TitledRoute title={title}>
                  <Admin view={view} shopId={undefined} />
                </TitledRoute>
              </RequireRole>
            }
          />
        ))}
        <Route
          path="/admin/finance"
          element={
            <RequireRole role="ADMIN">
              <TitledRoute title="Finance & settlement">
                <FinanceDashboard />
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route path="/admin/security" element={<RequireRole role="ADMIN"><TitledRoute title="Account & security"><SecuritySettings /></TitledRoute></RequireRole>} />
        <Route path="/admin/platform-settings" element={<RequireRole role="ADMIN"><TitledRoute title="Platform settings"><PlatformSettings /></TitledRoute></RequireRole>} />
        <Route
          path="/admin/campaigns"
          element={
            <RequireRole role="ADMIN">
              <TitledRoute title="Offers & referrals">
                <CampaignDashboard />
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route
          path="/admin/approvals/:shopId"
          element={
            <RequireRole role="ADMIN">
              <TitledRoute title="Review salon application">
                <Admin view="application" shopId={undefined} />
              </TitledRoute>
            </RequireRole>
          }
        />
        <Route path="/403" element={<StatusPage kind="403" />} />
        <Route path="/session-expired" element={<StatusPage kind="session-expired" />} />
        <Route path="*" element={<Navigate to="/admin/dashboard" replace />} />
      </Routes>
    </Suspense>
  );
}

export default function App() {
  const [queryClient] = useState(
    () =>
      new QueryClient({
        defaultOptions: {
          queries: { retry: false, staleTime: 30000, refetchOnWindowFocus: false },
        },
      }),
  );

  return (
    <QueryClientProvider client={queryClient}>
      <BrowserRouter>
        <AdminRoutes />
        <Toaster position="top-right" />
      </BrowserRouter>
    </QueryClientProvider>
  );
}
