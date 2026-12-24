// Sign in, sign up, forgot password, reset password and email verification screens.

import { useState } from "react";
import { Link, Navigate, useLocation, useNavigate, useSearchParams } from "react-router-dom";
import { useForm } from "react-hook-form";
import { z } from "zod";
import { zodResolver } from "@hookform/resolvers/zod";
import { ArrowRight, User, Store, Scissors, Eye, EyeOff } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Field } from "@/components/shared/ui";
import { useCommand, useStore } from "@/lib/api/hooks";
import { refreshHttpWorkspace } from "@/lib/api/client";
import { currentUser } from "@/mocks/engine";
import { dataMode } from "@/config/brand";

// Where each kind of user lands after signing in.
import { roleHome, safeNext } from "./destinations";
// React Router role guard: not signed in -> sign-in page; wrong role -> 'not allowed' page.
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

  return children;
}

// What counts as a valid sign-in / sign-up form.
const schema = z.object({
  name: z.string().optional(),
  email: z.email("Enter a valid email."),
  password: z.string().min(12, "Use at least 12 characters."),
  consent: z.boolean().optional(),
});

// One component for all the sign-in related screens; `mode` picks which one.
export function AuthPage({ mode = "login", owner = false, staff = false }) {
  const workspace = useStore();
  const nav = useNavigate();
  const location = useLocation();
  const [searchParams] = useSearchParams();
  const next = searchParams.get("next") || undefined;
  const cmd = useCommand();

  const [done, setDone] = useState(false);
  const [expired] = useState(false);
  const [resent, setResent] = useState(false);
  const [showPw, setShowPw] = useState(false);
  const [email, setEmail] = useState(
    typeof location.state?.email === "string" ? location.state.email : "",
  );
  const [pw, setPw] = useState("");
  const [otp, setOtp] = useState("");
  const [resetToken, setResetToken] = useState("");

  const form = useForm({
    resolver: zodResolver(schema),
    defaultValues: { email: "", password: "", name: "", consent: false },
  });

  // One-click demo sign-in, then go to that role's home.
  const signIn = async (role) => {
    await cmd.mutateAsync({ kind: "demoLogin", role });
    const destination = role === "CUSTOMER" ? safeNext(next) : undefined;
    nav(destination || roleHome[role]);
  };

  // Screen: email verification (simulated in mock mode).
  if (dataMode === "http" && mode !== "login" && workspace?.workspaceStatus !== "ready") {
    return (
      <div className="container-page section" role="status">
        {workspace?.workspaceStatus === "loading" ? (
          "Server is starting. Please wait a moment."
        ) : (
          <>
            <p>Could not initialize your session.</p>
            <Button onClick={() => void refreshHttpWorkspace().catch(() => {})}>
              Retry connection
            </Button>
          </>
        )}
      </div>
    );
  }

  if (mode === "verify") {
    return (
      <div className="auth-page">
        <div className="eyebrow">Email verification</div>
        <h1>{expired ? "This link has expired" : "One more step"}</h1>
        <p className="intro">
          {expired
            ? "Verification links stop working after a while. Ask for a fresh one below."
            : dataMode === "http"
              ? "Enter the 6-digit code sent to your email."
              : "No email was sent. This is a local demo, so your profile is ready to use straight away."}
        </p>
        {dataMode === "http" ? (
          <form
            className="form-grid"
            onSubmit={async (event) => {
              event.preventDefault();
              try {
                await cmd.mutateAsync({ kind: "verifyEmail", email: email.trim(), otp });
                nav("/login");
              } catch {
                /* Mutation presents error. */
              }
            }}
          >
            <Field label="Email address">
              <input
                className="form-input"
                type="email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                required
              />
            </Field>
            <Field label="6-digit verification code">
              <input
                className="form-input"
                inputMode="numeric"
                pattern="[0-9]{6}"
                maxLength={6}
                value={otp}
                onChange={(e) => setOtp(e.target.value)}
                required
              />
            </Field>
            <Button disabled={cmd.isPending}>Verify email</Button>
            <Button
              type="button"
              variant="outline"
              disabled={cmd.isPending || !email.trim()}
              onClick={async () => {
                try {
                  await cmd.mutateAsync({ kind: "resendEmail", email: email.trim() });
                  setResent(true);
                } catch {
                  /* Mutation presents error. */
                }
              }}
            >
              Resend verification
            </Button>
          </form>
        ) : (
          <div className="form-grid">
            <Button asChild>
              <Link to="/login">
                Continue to sign in <ArrowRight />
              </Link>
            </Button>
          </div>
        )}
        {dataMode === "http" && resent && (
          <p className="notice-box" role="status">
            If an unverified account exists, a fresh verification code was sent.
          </p>
        )}
      </div>
    );
  }

  // Screen: forgot password.
  if (mode === "forgot") {
    return (
      <div className="auth-page">
        <h1>Forgot your password?</h1>
        <p className="intro">Enter your email and we’ll point you to the next step.</p>
        <form
          className="form-grid"
          onSubmit={async (e) => {
            e.preventDefault();
            if (dataMode === "http") {
              try {
                await cmd.mutateAsync({ kind: "forgotPassword", email });
                setDone(true);
              } catch {
                /* Mutation presents error. */
              }
            } else {
              setDone(true);
            }
          }}
        >
          <Field label="Email address">
            <input
              className="form-input"
              type="email"
              required
              placeholder="you@example.com"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
            />
          </Field>
          <Button disabled={cmd.isPending}>Send reset instructions</Button>
          {done && (
            <div className="notice-box" role="status">
              If an account exists for that address, reset instructions are on their way —{" "}
              <Link className="text-primary font-semibold" to="/reset-password">
                open the reset password page
              </Link>
              .
            </div>
          )}
          <Button asChild variant="link">
            <Link to="/login">Back to sign in</Link>
          </Button>
        </form>
      </div>
    );
  }

  // Screen: choose a new password.
  if (mode === "reset") {
    return (
      <div className="auth-page">
        <div className="eyebrow">Password reset</div>
        <h1>Reset your password</h1>
        <p className="intro">
          {dataMode === "http"
            ? "Enter the reset token emailed to you and choose a new password."
            : "This local demo uses synthetic accounts only without requiring a reset token."}
        </p>
        <form
          className="form-grid"
          onSubmit={async (e) => {
            e.preventDefault();
            try {
              await cmd.mutateAsync({
                kind: "resetPassword",
                token: resetToken,
                password: pw,
              });
              setDone(true);
              setPw("");
            } catch {
              /* Mutation presents error. */
            }
          }}
        >
          {dataMode === "http" ? (
            <Field label="Password reset token">
              <input
                className="form-input"
                required
                value={resetToken}
                onChange={(e) => setResetToken(e.target.value)}
              />
            </Field>
          ) : (
            <Field label="Email address">
              <input
                className="form-input"
                type="email"
                required
                autoComplete="email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
              />
            </Field>
          )}
          <Field label="New password" hint="At least 12 characters.">
            <input
              className="form-input"
              type="password"
              required
              minLength={12}
              autoComplete="new-password"
              value={pw}
              onChange={(e) => setPw(e.target.value)}
            />
          </Field>
          <Button disabled={cmd.isPending}>
            {cmd.isPending ? "Updating…" : "Set new password"}
          </Button>
          {done && (
            <p className="notice-box" role="status">
              If an account exists for that address, its password has been updated. You can sign in
              now.
            </p>
          )}
          <Button asChild variant="link">
            <Link to="/login">Back to sign in</Link>
          </Button>
        </form>
      </div>
    );
  }

  return (
    <div className="auth-page">
      <div className="eyebrow">
        {mode === "register" ? "Make a little time for yourself" : "Welcome back"}
      </div>
      <h1>
        {staff
          ? "Create a staff account"
          : mode === "register"
            ? owner
              ? "Your salon, online"
              : "Find your next fresh start"
            : "Good to see you again"}
      </h1>
      <p className="intro">
        {staff
          ? "Verify the address your salon invited. Staff accounts are for work only."
          : mode === "register"
            ? owner
              ? "Create an owner profile and submit your salon."
              : "Create an account to book your next appointment."
            : "Sign in to book, manage your appointments, or look after your salon."}
      </p>
      {dataMode === "http" && !staff && !owner && (
        <Link className="font-semibold text-primary" to="/register/staff">
          Register as staff
        </Link>
      )}
      {dataMode === "mock" && mode === "login" && (
        <div className="demo-accounts-top">
          <div className="flex items-center justify-between gap-2 mb-3">
            <h2 className="m-0">One-tap quick sign-in</h2>
            <span className="text-[11px] text-muted-foreground">Instant demo access</span>
          </div>
          <div className="role-grid">
            {[
              { role: "CUSTOMER", label: "Customer", icon: User },
              { role: "OWNER", label: "Salon owner", icon: Store },
              { role: "STAFF", label: "Staff member", icon: Scissors },
            ].map((r) => (
              <Button
                key={r.role}
                type="button"
                variant="outline"
                className="min-h-[46px] justify-start px-3"
                disabled={cmd.isPending}
                onClick={() => void signIn(r.role)}
              >
                <r.icon size={16} />
                {r.label}
              </Button>
            ))}
          </div>
        </div>
      )}
      <form
        className="form-grid"
        onSubmit={form.handleSubmit(async (value) => {
          try {
            if (mode === "register") {
              if (!value.name?.trim() || !value.consent) {
                form.setError("name", { message: "Enter your name and accept the terms." });
                return;
              }
              const email = value.email.trim();
              await cmd.mutateAsync({
                kind: "register",
                name: value.name,
                email,
                password: value.password,
                role: staff ? "STAFF" : owner ? "OWNER" : "CUSTOMER",
                referralCode: !staff && !owner ? value.referralCode?.trim() || null : null,
              });
              nav("/verify-email", { state: { email } });
            } else {
              const state = await cmd.mutateAsync({
                kind: "login",
                email: value.email,
                password: value.password,
              });
              const user = state ? currentUser(state) : null;
              if (user) {
                const dest = user.role === "STAFF" ? null : safeNext(next);
                nav(dest || roleHome[user.role]);
              }
            }
          } catch {
            /* Mutation presents error. */
          }
        })}
      >
        {mode === "register" && (
          <Field label="Full name">
            <input
              className="form-input"
              autoComplete="name"
              enterKeyHint="next"
              {...form.register("name")}
            />
            {form.formState.errors.name && (
              <span className="text-xs text-destructive">{form.formState.errors.name.message}</span>
            )}
          </Field>
        )}
        {mode === "register" && dataMode === "http" && !staff && !owner && (
          <Field label="Referral code (optional)">
            <input
              className="form-input"
              autoCapitalize="characters"
              autoComplete="off"
              maxLength={24}
              aria-describedby="referral-code-help"
              {...form.register("referralCode")}
            />
            <span id="referral-code-help" className="text-xs text-muted-foreground">
              A friend’s code links your first completed booking.
            </span>
          </Field>
        )}
        <Field label="Email address">
          <input
            className="form-input"
            type="email"
            inputMode="email"
            autoCapitalize="none"
            autoCorrect="off"
            autoComplete="email"
            enterKeyHint="next"
            placeholder="you@example.com"
            {...form.register("email")}
          />
          {form.formState.errors.email && (
            <span className="text-xs text-destructive">{form.formState.errors.email.message}</span>
          )}
        </Field>
        <Field label="Password">
          <div className="password-input-wrap">
            <input
              className="form-input"
              type={showPw ? "text" : "password"}
              autoComplete={mode === "login" ? "current-password" : "new-password"}
              enterKeyHint="go"
              placeholder="At least 12 characters"
              {...form.register("password")}
            />
            <button
              type="button"
              className="password-toggle-btn"
              aria-label={showPw ? "Hide password" : "Show password"}
              onClick={() => setShowPw((v) => !v)}
            >
              {showPw ? <EyeOff size={16} /> : <Eye size={16} />}
            </button>
          </div>
          {form.formState.errors.password && (
            <span className="text-xs text-destructive">
              {form.formState.errors.password.message}
            </span>
          )}
        </Field>
        {mode === "login" ? (
          <div className="flex items-center justify-between text-xs">
            <span className="text-muted-foreground">Pay at shop · No card saved</span>
            <Link to="/forgot-password" className="text-primary font-semibold py-1">
              Forgot password?
            </Link>
          </div>
        ) : (
          <label className="filter-option">
            <input type="checkbox" {...form.register("consent")} />I agree to the terms of service
            and pay-at-shop policy.
          </label>
        )}
        <Button type="submit" className="min-h-[46px]" disabled={cmd.isPending}>
          {cmd.isPending ? "Please wait…" : mode === "login" ? "Sign in" : "Create account"}
          <ArrowRight />
        </Button>
        <p className="text-xs text-muted-foreground text-center">
          {mode === "login" ? (
            <>
              New here?{" "}
              <Link className="text-primary font-semibold" to="/register">
                Create an account
              </Link>
            </>
          ) : (
            <>
              Already have an account?{" "}
              <Link className="text-primary font-semibold" to="/login">
                Sign in
              </Link>
            </>
          )}
        </p>
      </form>
      {dataMode === "mock" && mode !== "login" && (
        <div className="demo-accounts">
          <h2>Take the demo for a spin</h2>
          <div className="role-grid">
            {[
              { role: "CUSTOMER", label: "Customer", icon: User },
              { role: "OWNER", label: "Salon owner", icon: Store },
              { role: "STAFF", label: "Staff member", icon: Scissors },
            ].map((r) => (
              <Button
                key={r.role}
                type="button"
                variant="outline"
                className="min-h-[46px] justify-start px-3"
                disabled={cmd.isPending}
                onClick={() => void signIn(r.role)}
              >
                <r.icon size={16} />
                {r.label}
              </Button>
            ))}
          </div>
          <p className="text-[11px] text-muted-foreground mt-3 leading-5">
            Simulated login. All changes stay in this browser. No real credentials needed.
          </p>
        </div>
      )}
    </div>
  );
}
