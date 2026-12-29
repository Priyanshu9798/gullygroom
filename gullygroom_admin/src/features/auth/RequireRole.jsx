import { useState } from "react";
import { Navigate, useLocation } from "react-router-dom";
import { Button } from "@/components/ui/button";
import { useStore } from "@/lib/api/hooks";
import {
  refreshHttpWorkspace,
  apiRequest,
  setAccessToken,
  logoutHttpSession,
} from "@/lib/api/client";
import { AdminMfaGate } from "@/features/auth/AdminMfaGate";
import { currentUser } from "@/mocks/engine";
import { dataMode } from "@/config/brand";

export function RequireRole({ role, children }) {
  const location = useLocation();
  const state = useStore();
  const [retrying, setRetrying] = useState(false);
  const activeState = state;
  const user = activeState ? currentUser(activeState) : null;

  if (dataMode === "http" && activeState?.workspaceStatus === "loading") {
    return (
      <div className="container-page section" role="status">
        <p className="notice-box">Server is starting. Please wait a moment.</p>
      </div>
    );
  }

  if (dataMode === "http" && activeState?.workspaceStatus === "unavailable") {
    return (
      <div className="container-page section">
        <h1>Workspace unavailable</h1>
        <p className="notice-box" role="alert">
          {activeState.workspaceError?.message ??
            "The backend could not restore your session. Your sign-in state has not been changed."}
        </p>
        <Button
          variant="outline"
          disabled={retrying}
          onClick={async () => {
            setRetrying(true);
            try {
              await refreshHttpWorkspace();
            } catch {
              // The workspace error is rendered from the shared state.
            } finally {
              setRetrying(false);
            }
          }}
        >
          {retrying ? "Retrying…" : "Retry connection"}
        </Button>
      </div>
    );
  }

  if (!user) {
    const nextHref = `${location.pathname}${location.search}`;
    return <Navigate to={`/login?next=${encodeURIComponent(nextHref)}`} replace />;
  }

  if (role !== "AUTHENTICATED" && user.role !== role) {
    return <Navigate to="/403" replace />;
  }

  if (role === "ADMIN" && dataMode === "http" && activeState?.mfaPending !== false) {
    return (
      <AdminMfaGate
        apiRequest={apiRequest}
        onTokenUpdated={(token) => setAccessToken(token)}
        onVerified={() => refreshHttpWorkspace()}
        onLogout={() => logoutHttpSession()}
        dataMode={dataMode}
      >
        {children}
      </AdminMfaGate>
    );
  }

  return children;
}
