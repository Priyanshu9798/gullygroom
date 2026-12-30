import { useEffect, useState } from "react";
import { Workspace } from "./layout";
import { AdminReauthDialog } from "@/features/auth/AdminMfaGate";
import { request, setAccessToken } from "@/lib/api/client";

const numericPricing = [
  ["customerFeePaise", "Customer fee (paise)", 100000000],
  ["commissionMinimumPaise", "Minimum commission (paise)", 100000000],
  ["commissionRateBps", "Commission rate (basis points)", 10000],
  ["combinedMinimumPaise", "Combined minimum (paise)", 100000000],
  ["customerAllocationBps", "Customer allocation (basis points)", 10000],
  ["minimumServicePaise", "Minimum service amount (paise)", 2000000000],
];

export default function PlatformSettings() {
  const [booking, setBooking] = useState(null);
  const [pricing, setPricing] = useState(null);
  const [bookingHistory, setBookingHistory] = useState([]);
  const [bookingDraft, setBookingDraft] = useState(null);
  const [pricingDraft, setPricingDraft] = useState(null);
  const [pending, setPending] = useState(null);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const [busy, setBusy] = useState(false);

  async function load() {
    const [b, policies, history] = await Promise.all([
      request("/admin/platform-settings"),
      request("/admin/pricing"),
      request("/admin/platform-settings/history"),
    ]);
    const global = policies.find((p) => p.shopId == null);
    if (!global) throw new Error("Global pricing policy is unavailable.");
    setBooking(b);
    setBookingDraft({
      paymentMinutes: b.paymentMinutes,
      approvalMinutes: b.approvalMinutes,
      reason: "",
    });
    setPricing(global);
    setPricingDraft({ ...global, reason: "" });
    setBookingHistory(history);
  }

  useEffect(() => {
    let active = true;
    load().catch((cause) => {
      if (active) setError(cause.message);
    });
    return () => {
      active = false;
    };
  }, []);

  function review(kind, event) {
    event.preventDefault();
    setError("");
    setMessage("");
    const draft = kind === "booking" ? bookingDraft : pricingDraft;
    if (!draft?.reason?.trim()) {
      setError("Enter a change reason.");
      return;
    }
    const body =
      kind === "booking"
        ? {
            expectedRevision: booking.revision,
            paymentMinutes: Number(draft.paymentMinutes),
            approvalMinutes: Number(draft.approvalMinutes),
            reason: draft.reason.trim(),
          }
        : {
            expectedRevision: pricing.revision,
            model: draft.model,
            paymentMode: draft.paymentMode,
            reason: draft.reason.trim(),
            ...Object.fromEntries(numericPricing.map(([name]) => [name, Number(draft[name])])),
          };
    setPending({ kind, body });
  }

  async function save(token) {
    if (!pending) return;
    setBusy(true);
    setError("");
    try {
      setAccessToken(token);
      await request(
        pending.kind === "booking" ? "/admin/platform-settings" : "/admin/pricing/global",
        {
          method: "PUT",
          body: JSON.stringify(pending.body),
        },
      );
      await load();
      setMessage("Settings saved and audit history updated.");
    } catch (cause) {
      setError(cause.message || "Settings were not saved. Refresh and retry.");
    } finally {
      setBusy(false);
      setPending(null);
    }
  }

  return (
    <Workspace>
      <main className="space-y-6">
        <header>
          <h1>Platform settings</h1>
          <p>
            Booking deadlines and global pricing. Each change requires fresh administrator MFA and
            an audit reason.
          </p>
        </header>
        {error && (
          <p role="alert" className="notice-box">
            {error}
          </p>
        )}
        {message && (
          <p role="status" className="notice-box">
            {message}
          </p>
        )}
        {!bookingDraft || !pricingDraft ? (
          <button onClick={() => void load().catch((cause) => setError(cause.message))}>
            Retry loading settings
          </button>
        ) : (
          <>
            <form
              onSubmit={(event) => review("booking", event)}
              className="rounded-xl border p-5 space-y-3"
            >
              <h2>Booking deadlines</h2>
              <p>Revision {booking.revision}. Existing bookings keep their recorded deadline.</p>
              <label className="block">
                Payment deadline (minutes)
                <input
                  className="form-input block"
                  type="number"
                  min="1"
                  max="60"
                  required
                  value={bookingDraft.paymentMinutes}
                  onChange={(event) =>
                    setBookingDraft({ ...bookingDraft, paymentMinutes: event.target.value })
                  }
                />
              </label>
              <label className="block">
                Owner approval deadline (minutes)
                <input
                  className="form-input block"
                  type="number"
                  min="1"
                  max="60"
                  required
                  value={bookingDraft.approvalMinutes}
                  onChange={(event) =>
                    setBookingDraft({ ...bookingDraft, approvalMinutes: event.target.value })
                  }
                />
              </label>
              <label className="block">
                Reason
                <input
                  className="form-input block"
                  maxLength="300"
                  required
                  value={bookingDraft.reason}
                  onChange={(event) =>
                    setBookingDraft({ ...bookingDraft, reason: event.target.value })
                  }
                />
              </label>
              <button disabled={busy} type="submit">
                Review booking change with MFA
              </button>
            </form>
            <form
              onSubmit={(event) => review("pricing", event)}
              className="rounded-xl border p-5 space-y-3"
            >
              <h2>Global pricing policy</h2>
              <p>
                Revision {pricing.revision}. Salon overrides remain in the existing pricing policy
                API.
              </p>
              <label className="block">
                Pricing model
                <select
                  className="form-input block"
                  value={pricingDraft.model}
                  onChange={(event) =>
                    setPricingDraft({ ...pricingDraft, model: event.target.value })
                  }
                >
                  <option value="CUSTOMER_PLUS_COMMISSION">Customer plus commission</option>
                  <option value="COMBINED_MINIMUM">Combined minimum</option>
                </select>
              </label>
              <label className="block">
                Payment mode
                <select
                  className="form-input block"
                  value={pricingDraft.paymentMode}
                  onChange={(event) =>
                    setPricingDraft({ ...pricingDraft, paymentMode: event.target.value })
                  }
                >
                  <option value="SPLIT">Split</option>
                  <option value="FULL_ONLINE">Full online</option>
                </select>
              </label>
              {numericPricing.map(([name, label, max]) => (
                <label className="block" key={name}>
                  {label}
                  <input
                    className="form-input block"
                    type="number"
                    min="0"
                    max={max}
                    required
                    value={pricingDraft[name]}
                    onChange={(event) =>
                      setPricingDraft({ ...pricingDraft, [name]: event.target.value })
                    }
                  />
                </label>
              ))}
              <label className="block">
                Reason
                <input
                  className="form-input block"
                  maxLength="300"
                  required
                  value={pricingDraft.reason}
                  onChange={(event) =>
                    setPricingDraft({ ...pricingDraft, reason: event.target.value })
                  }
                />
              </label>
              <button disabled={busy} type="submit">
                Review pricing change with MFA
              </button>
            </form>
            <section>
              <h2>Booking setting history</h2>
              {bookingHistory.length === 0 ? (
                <p>No changes recorded.</p>
              ) : (
                <ul>
                  {bookingHistory.map((item) => (
                    <li key={item.revision}>
                      Revision {item.revision}: {item.reason} ({item.paymentMinutes}/
                      {item.approvalMinutes} minutes)
                    </li>
                  ))}
                </ul>
              )}
            </section>
          </>
        )}
        <AdminReauthDialog
          open={Boolean(pending)}
          onClose={() => setPending(null)}
          apiRequest={request}
          onReauthenticated={(token) => void save(token)}
        />
      </main>
    </Workspace>
  );
}
