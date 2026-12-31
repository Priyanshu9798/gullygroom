import { useEffect, useState } from "react";
import QRCode from "qrcode";
import { request, setAccessToken } from "@/lib/api/client";

export default function SecuritySettings() {
  const [profile, setProfile] = useState(null);
  const [form, setForm] = useState({ currentPassword: "", currentCode: "", recoveryCode: "" });
  const [challenge, setChallenge] = useState(null);
  const [qrDataUrl, setQrDataUrl] = useState("");
  const [code, setCode] = useState("");
  const [recoveryCodes, setRecoveryCodes] = useState(null);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [mfa, setMfa] = useState(null);
  const [sessions, setSessions] = useState([]);
  useEffect(() => {
    if (!challenge?.otpauthUri) {
      setQrDataUrl("");
      return;
    }
    let active = true;
    QRCode.toDataURL(challenge.otpauthUri, { width: 200, margin: 1 })
      .then((url) => {
        if (active) setQrDataUrl(url);
      })
      .catch(() => {
        if (active) setQrDataUrl("");
      });
    return () => {
      active = false;
    };
  }, [challenge]);
  useEffect(() => {
    Promise.all([
      request("/users/me"),
      request("/admin/mfa/status"),
      request("/users/me/sessions", { cache: "no-store" }),
    ])
      .then(([p, m, s]) => {
        setProfile(p);
        setMfa(m);
        setSessions(s);
      })
      .catch((e) => setError(e.message));
  }, []);
  async function start(e) {
    e.preventDefault();
    setBusy(true);
    setError("");
    try {
      setChallenge(
        await request("/admin/mfa/replacement/start", {
          method: "POST",
          body: JSON.stringify(form),
        }),
      );
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  }
  async function confirm(e) {
    e.preventDefault();
    setBusy(true);
    setError("");
    try {
      const result = await request("/admin/mfa/replacement/confirm", {
        method: "POST",
        body: JSON.stringify({ challengeId: challenge.challengeId, code }),
      });
      setAccessToken(result.token.accessToken);
      setRecoveryCodes(result.recoveryCodes);
      setChallenge(null);
      setForm({ currentPassword: "", currentCode: "", recoveryCode: "" });
      setCode("");
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  }
  async function cancel() {
    if (!challenge) return;
    await request("/admin/mfa/replacement/cancel", {
      method: "POST",
      body: JSON.stringify({ challengeId: challenge.challengeId }),
    });
    setChallenge(null);
    setCode("");
  }
  async function revoke(id) {
    await request("/users/me/sessions/" + id, { method: "DELETE" });
    setSessions(sessions.filter((x) => x.id !== id));
  }
  async function revokeAll() {
    await request("/auth/logout-all", { method: "POST", body: "{}" });
    setSessions([]);
  }
  return (
    <main className="container-page section">
      <h1>Account & security</h1>
      {profile && (
        <p>
          {profile.fullName || profile.name} · {profile.email} · {profile.role}
        </p>
      )}
      {mfa && (
        <p>
          MFA: {mfa.enrolled ? "enabled" : "not enrolled"} · recovery codes remaining:{" "}
          {mfa.remainingRecoveryCodes}
        </p>
      )}
      {error && <p role="alert">{error}</p>}
      {recoveryCodes && (
        <section aria-live="polite">
          <h2>New recovery codes</h2>
          <p>Store these once. They will not be shown again.</p>
          <pre>{recoveryCodes.join("\n")}</pre>
        </section>
      )}
      {!challenge && !recoveryCodes && (
        <form onSubmit={start}>
          <h2>Replace authenticator</h2>
          <label>
            Current password
            <input
              type="password"
              autoComplete="current-password"
              value={form.currentPassword}
              onChange={(e) => setForm({ ...form, currentPassword: e.target.value })}
              required
            />
          </label>
          <label>
            Current TOTP (or leave blank for recovery code)
            <input
              inputMode="numeric"
              value={form.currentCode}
              onChange={(e) => setForm({ ...form, currentCode: e.target.value })}
            />
          </label>
          <label>
            Recovery code
            <input
              value={form.recoveryCode}
              onChange={(e) => setForm({ ...form, recoveryCode: e.target.value })}
            />
          </label>
          <button disabled={busy}>Start replacement</button>
        </form>
      )}
      {challenge && (
        <form onSubmit={confirm}>
          <h2>Scan the new authenticator</h2>
          {qrDataUrl && (
            <img
              src={qrDataUrl}
              alt="Scan the new authenticator QR code"
              width="200"
              height="200"
            />
          )}
          <p>
            Scan this QR code with your authenticator app. If you cannot scan it, enter this manual
            setup key:
          </p>
          <code>{challenge.secret}</code>
          <label>
            New TOTP
            <input
              inputMode="numeric"
              autoComplete="one-time-code"
              maxLength={6}
              value={code}
              onChange={(e) => setCode(e.target.value)}
              required
            />
          </label>
          <button disabled={busy}>Confirm replacement</button>
          <button type="button" onClick={cancel}>
            Cancel
          </button>
        </form>
      )}
      <section>
        <h2>Active sessions</h2>
        {sessions.map((s) => (
          <p key={s.id}>
            {s.deviceLabel || "Session"} <button onClick={() => revoke(s.id)}>Revoke</button>
          </p>
        ))}
        <button onClick={revokeAll}>Sign out all devices</button>
      </section>
    </main>
  );
}
