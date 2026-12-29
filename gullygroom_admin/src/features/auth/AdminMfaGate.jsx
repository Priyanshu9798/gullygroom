import { useEffect, useState } from "react";
import QRCode from "qrcode";
import { ShieldCheck, KeyRound, RefreshCw, AlertTriangle, LogOut, Copy, Check } from "lucide-react";
import { Button } from "../../components/ui/button";

export function AdminMfaGate({
  apiRequest,
  onTokenUpdated,
  onVerified,
  onLogout,
  children,
  dataMode = "http",
}) {
  const [status, setStatus] = useState(null);
  const [loading, setLoading] = useState(dataMode === "http");
  const [error, setError] = useState("");
  const [mfaVerified, _setMfaVerified] = useState(dataMode !== "http");

  // Enrollment state
  const [enrollData, setEnrollData] = useState(null);
  const [qrDataUrl, setQrDataUrl] = useState("");
  const [recoveryCodes, setRecoveryCodes] = useState(null);
  const [copiedSecret, setCopiedSecret] = useState(false);

  // Verification state
  const [code, setCode] = useState("");
  const [recoveryMode, setRecoveryMode] = useState(false);
  const [recoveryCode, setRecoveryCode] = useState("");
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    if (dataMode !== "http") return;
    let active = true;
    (async () => {
      try {
        setLoading(true);
        const res = await apiRequest("/admin/mfa/status");
        if (!active) return;
        setStatus(res);
      } catch (err) {
        if (!active) return;
        setError(err?.message || "Unable to verify administrator MFA status.");
      } finally {
        if (active) setLoading(false);
      }
    })();
    return () => {
      active = false;
    };
  }, [apiRequest, dataMode]);

  useEffect(() => {
    if (!enrollData?.otpauthUri) return;
    QRCode.toDataURL(enrollData.otpauthUri, { width: 200, margin: 1 })
      .then(setQrDataUrl)
      .catch(() => setQrDataUrl(""));
  }, [enrollData]);

  if (mfaVerified) {
    return children;
  }

  if (loading) {
    return (
      <div className="min-h-[60vh] flex items-center justify-center p-6">
        <div className="text-sm text-muted-foreground">
          Verifying administrator security status…
        </div>
      </div>
    );
  }

  if (status && !status.allowlisted) {
    return (
      <div className="min-h-[60vh] flex items-center justify-center p-6">
        <div className="max-w-md w-full rounded-2xl border border-destructive/30 bg-card p-6 space-y-4">
          <div className="flex items-center gap-2 text-destructive">
            <AlertTriangle className="h-5 w-5" />
            <h1 className="text-lg font-semibold">Administrator Access Forbidden</h1>
          </div>
          <p className="text-sm text-muted-foreground">
            Your account is not on the active administrator allowlist. Contact the system owner.
          </p>
          <Button variant="outline" onClick={onLogout} className="w-full">
            <LogOut className="h-4 w-4 mr-2" /> Sign out
          </Button>
        </div>
      </div>
    );
  }

  const handleStartEnroll = async () => {
    setError("");
    setSubmitting(true);
    try {
      const setup = await apiRequest("/admin/mfa/enroll", { method: "POST" });
      setEnrollData(setup);
    } catch (err) {
      setError(err?.message || "Failed to start MFA enrollment.");
    } finally {
      setSubmitting(false);
    }
  };

  const handleConfirmEnroll = async (e) => {
    e.preventDefault();
    setError("");
    setSubmitting(true);
    try {
      const res = await apiRequest("/admin/mfa/enroll/confirm", {
        method: "POST",
        body: JSON.stringify({ code: code.trim() }),
      });
      if (!res?.token?.accessToken) {
        throw new Error("Enrollment session token is missing.");
      }
      onTokenUpdated(res.token.accessToken);
      setRecoveryCodes(res?.recoveryCodes || []);
    } catch (err) {
      setError(err?.message || "Invalid authenticator code.");
    } finally {
      setSubmitting(false);
    }
  };

  const handleVerify = async (e) => {
    e.preventDefault();
    setError("");
    setSubmitting(true);
    try {
      const endpoint = recoveryMode ? "/admin/mfa/recovery" : "/admin/mfa/verify";
      const payload = recoveryMode ? { recoveryCode: recoveryCode.trim() } : { code: code.trim() };
      const res = await apiRequest(endpoint, {
        method: "POST",
        body: JSON.stringify(payload),
      });
      if (!res?.accessToken) {
        throw new Error("Verified session token is missing.");
      }
      onTokenUpdated(res.accessToken);
      await onVerified();
    } catch (err) {
      setError(err?.message || "Verification failed. Check your code and try again.");
    } finally {
      setSubmitting(false);
    }
  };

  if (recoveryCodes) {
    return (
      <div className="min-h-[60vh] flex items-center justify-center p-6">
        <div className="max-w-md w-full rounded-2xl border bg-card p-6 space-y-4">
          <div className="flex items-center gap-2 text-primary">
            <KeyRound className="h-5 w-5" />
            <h1 className="text-lg font-semibold">Save Your Recovery Codes</h1>
          </div>
          <p className="text-sm text-muted-foreground">
            Store these single-use recovery codes in a secure password manager. Each code can only
            be used once.
          </p>
          <div className="grid grid-cols-2 gap-2 rounded-lg bg-muted p-3 font-mono text-xs">
            {recoveryCodes.map((c) => (
              <div key={c} className="py-1 px-2 rounded bg-background text-center">
                {c}
              </div>
            ))}
          </div>
          <Button
            onClick={async () => {
              setError("");
              try {
                await onVerified();
              } catch (err) {
                setError(err?.message || "Unable to load workspace.");
              }
            }}
            className="w-full"
          >
            I have saved these codes — Continue
          </Button>
        </div>
      </div>
    );
  }

  return (
    <div className="min-h-[60vh] flex items-center justify-center p-6">
      <div className="max-w-md w-full rounded-2xl border bg-card p-6 space-y-5">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <ShieldCheck className="h-5 w-5 text-primary" />
            <h1 className="text-lg font-semibold">
              {status?.enrolled ? "Administrator MFA Verification" : "Enroll Administrator MFA"}
            </h1>
          </div>
          <Button variant="ghost" size="sm" onClick={onLogout} aria-label="Sign out">
            <LogOut className="h-4 w-4" />
          </Button>
        </div>

        {error && (
          <div
            role="alert"
            className="rounded-lg border border-destructive/40 bg-destructive/10 p-3 text-sm text-destructive"
          >
            {error}
          </div>
        )}

        {!status?.enrolled ? (
          !enrollData ? (
            <div className="space-y-4">
              <p className="text-sm text-muted-foreground">
                Administrator accounts require TOTP multi-factor authentication (Google
                Authenticator or compatible app).
              </p>
              <Button onClick={handleStartEnroll} disabled={submitting} className="w-full">
                {submitting ? "Generating secret…" : "Set up Authenticator App"}
              </Button>
            </div>
          ) : (
            <form onSubmit={handleConfirmEnroll} className="space-y-4">
              {qrDataUrl && (
                <div className="flex justify-center p-3 bg-white rounded-xl border">
                  <img src={qrDataUrl} alt="Authenticator QR Code" className="w-44 h-44" />
                </div>
              )}
              <div className="rounded-lg bg-muted p-3 text-xs space-y-1">
                <div className="text-muted-foreground">Manual setup key:</div>
                <div className="flex items-center justify-between gap-2 font-mono break-all">
                  <span>{enrollData.secret}</span>
                  <Button
                    type="button"
                    variant="ghost"
                    size="sm"
                    onClick={() => {
                      navigator.clipboard?.writeText(enrollData.secret);
                      setCopiedSecret(true);
                      setTimeout(() => setCopiedSecret(false), 1500);
                    }}
                    aria-label="Copy setup key"
                  >
                    {copiedSecret ? (
                      <Check className="h-3.5 w-3.5" />
                    ) : (
                      <Copy className="h-3.5 w-3.5" />
                    )}
                  </Button>
                </div>
              </div>
              <div className="space-y-1.5">
                <label htmlFor="mfa-enroll-code" className="text-sm font-medium">
                  6-digit authenticator code
                </label>
                <input
                  id="mfa-enroll-code"
                  type="text"
                  inputMode="numeric"
                  autoComplete="one-time-code"
                  maxLength={6}
                  required
                  value={code}
                  onChange={(e) => setCode(e.target.value)}
                  className="w-full rounded-lg border bg-background px-3 py-2 text-sm tracking-widest font-mono"
                  placeholder="000000"
                />
              </div>
              <Button type="submit" disabled={submitting} className="w-full">
                {submitting ? "Verifying…" : "Confirm & Enable MFA"}
              </Button>
            </form>
          )
        ) : (
          <form onSubmit={handleVerify} className="space-y-4">
            {!recoveryMode ? (
              <div className="space-y-1.5">
                <label htmlFor="mfa-verify-code" className="text-sm font-medium">
                  Authenticator code
                </label>
                <input
                  id="mfa-verify-code"
                  type="text"
                  inputMode="numeric"
                  autoComplete="one-time-code"
                  maxLength={6}
                  required
                  value={code}
                  onChange={(e) => setCode(e.target.value)}
                  className="w-full rounded-lg border bg-background px-3 py-2 text-sm tracking-widest font-mono"
                  placeholder="000000"
                />
              </div>
            ) : (
              <div className="space-y-1.5">
                <label htmlFor="mfa-recovery-code" className="text-sm font-medium">
                  Single-use recovery code
                </label>
                <input
                  id="mfa-recovery-code"
                  type="text"
                  required
                  value={recoveryCode}
                  onChange={(e) => setRecoveryCode(e.target.value)}
                  className="w-full rounded-lg border bg-background px-3 py-2 text-sm font-mono uppercase"
                  placeholder="XXXX-XXXX"
                />
              </div>
            )}

            <Button type="submit" disabled={submitting} className="w-full">
              {submitting ? "Verifying…" : "Verify & Continue"}
            </Button>

            <button
              type="button"
              onClick={() => {
                setRecoveryMode((v) => !v);
                setError("");
              }}
              className="w-full text-xs text-muted-foreground hover:text-foreground underline"
            >
              {recoveryMode ? "Use authenticator app instead" : "Use a single-use recovery code"}
            </button>
          </form>
        )}
      </div>
    </div>
  );
}

export function AdminReauthDialog({ open, onClose, apiRequest, onReauthenticated }) {
  const [code, setCode] = useState("");
  const [error, setError] = useState("");
  const [submitting, setSubmitting] = useState(false);

  if (!open) return null;

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError("");
    setSubmitting(true);
    try {
      const res = await apiRequest("/admin/mfa/reauth", {
        method: "POST",
        body: JSON.stringify({ code: code.trim() }),
      });
      setCode("");
      onReauthenticated?.(res?.accessToken);
      onClose?.();
    } catch (err) {
      setError(err?.message || "Invalid authenticator code.");
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4"
      role="dialog"
      aria-modal="true"
      aria-labelledby="reauth-title"
    >
      <div className="max-w-sm w-full rounded-2xl border bg-card p-6 space-y-4">
        <div className="flex items-center gap-2">
          <RefreshCw className="h-5 w-5 text-primary" />
          <h2 id="reauth-title" className="text-base font-semibold">
            Confirm Sensitive Action
          </h2>
        </div>
        <p className="text-sm text-muted-foreground">
          Enter a fresh 6-digit authenticator code to authorize this financial or security
          operation.
        </p>
        {error && (
          <div
            role="alert"
            className="rounded-lg border border-destructive/40 bg-destructive/10 p-2.5 text-xs text-destructive"
          >
            {error}
          </div>
        )}
        <form onSubmit={handleSubmit} className="space-y-3">
          <input
            type="text"
            inputMode="numeric"
            autoComplete="one-time-code"
            maxLength={6}
            required
            aria-label="Fresh authenticator code"
            value={code}
            onChange={(e) => setCode(e.target.value)}
            className="w-full rounded-lg border bg-background px-3 py-2 text-sm tracking-widest font-mono"
            placeholder="000000"
          />
          <div className="flex gap-2 justify-end">
            <Button type="button" variant="outline" onClick={onClose}>
              Cancel
            </Button>
            <Button type="submit" disabled={submitting}>
              {submitting ? "Confirming…" : "Confirm"}
            </Button>
          </div>
        </form>
      </div>
    </div>
  );
}
