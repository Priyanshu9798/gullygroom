import { useState } from "react";
import { Link, useParams, useSearchParams } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { request } from "@/lib/api/client";

export function PromotionDetail() {
  const { id } = useParams();
  const offer = useQuery({
    queryKey: ["promotion", id],
    enabled: /^\d+$/.test(id || ""),
    retry: false,
    queryFn: ({ signal }) => request(`/notifications/offers/${id}`, { signal, cache: "no-store" }),
  });
  const data = offer.data;
  return (
    <main className="mx-auto max-w-2xl px-4 py-10">
      <Link to="/account/notifications" className="text-orange-800 underline">
        Back to notifications
      </Link>
      {offer.isPending && (
        <p role="status" className="mt-6">
          Loading offer...
        </p>
      )}
      {offer.isError && (
        <p role="alert" className="mt-6">
          This offer is unavailable.{" "}
          <button onClick={() => offer.refetch()} className="underline">
            Retry
          </button>
        </p>
      )}
      {data && (
        <article className="mt-6 rounded-2xl border bg-white p-6">
          <p className="text-sm uppercase text-orange-800">
            {data.kind === "SALON" ? "Favourite salon offer" : "GullyGroom offer"}
          </p>
          <h1 className="mt-2 text-3xl font-semibold">{data.title}</h1>
          <p className="mt-2 text-stone-600">{data.source}</p>
          {!data.available && (
            <p role="status" className="mt-4 rounded-lg bg-orange-50 p-3">
              This offer is no longer available. Its details are shown for reference.
            </p>
          )}
          <dl className="mt-6 grid grid-cols-1 gap-3 sm:grid-cols-2">
            <div>
              <dt className="text-sm text-stone-600">Code</dt>
              <dd className="font-semibold">{data.code}</dd>
            </div>
            <div>
              <dt className="text-sm text-stone-600">Valid until</dt>
              <dd>
                {new Date(data.ends_at).toLocaleString("en-IN", { timeZone: "Asia/Kolkata" })} IST
              </dd>
            </div>
            {data.kind === "SALON" ? (
              <>
                <div>
                  <dt className="text-sm text-stone-600">Discount</dt>
                  <dd>
                    {data.discount_bps > 0
                      ? `${data.discount_bps / 100}%`
                      : `₹${(data.discount_paise / 100).toFixed(2)}`}
                  </dd>
                </div>
                <div>
                  <dt className="text-sm text-stone-600">Offer type</dt>
                  <dd>{data.salon_kind?.replaceAll("_", " ")}</dd>
                </div>
                {data.minimum_service_paise > 0 && (
                  <div>
                    <dt className="text-sm text-stone-600">Minimum service value</dt>
                    <dd>₹{(data.minimum_service_paise / 100).toFixed(2)}</dd>
                  </div>
                )}
                {!!data.eligible_services && (
                  <p className="col-span-full text-sm">
                    Eligible services: {data.eligible_services}. Check the booking quote for final
                    eligibility.
                  </p>
                )}
                {data.weekday && (
                  <p className="col-span-full text-sm">
                    Day:{" "}
                    {
                      [
                        "Monday",
                        "Tuesday",
                        "Wednesday",
                        "Thursday",
                        "Friday",
                        "Saturday",
                        "Sunday",
                      ][data.weekday - 1]
                    }
                  </p>
                )}
                {data.local_start_minute != null && (
                  <p className="col-span-full text-sm">
                    Local appointment window:{" "}
                    {String(Math.floor(data.local_start_minute / 60)).padStart(2, "0")}:
                    {String(data.local_start_minute % 60).padStart(2, "0")}–
                    {String(Math.floor(data.local_end_minute / 60)).padStart(2, "0")}:
                    {String(data.local_end_minute % 60).padStart(2, "0")} {data.salon_timezone}
                  </p>
                )}
              </>
            ) : (
              <div>
                <dt className="text-sm text-stone-600">Benefit</dt>
                <dd>Customer fee waiver, subject to the booking quote</dd>
              </div>
            )}
          </dl>
          <p className="mt-6 text-sm text-stone-600">
            Final eligibility and savings are confirmed by the existing booking quote.
          </p>
          {data.available && data.salon_slug && (
            <Link
              to={`/shops/${data.salon_slug}`}
              className="mt-5 inline-block rounded-lg bg-orange-800 px-5 py-3 font-semibold text-white"
            >
              Explore salon
            </Link>
          )}
          {data.available && !data.salon_slug && (
            <Link
              to="/shops"
              className="mt-5 inline-block rounded-lg bg-orange-800 px-5 py-3 font-semibold text-white"
            >
              Explore salons
            </Link>
          )}
        </article>
      )}
    </main>
  );
}

export function Unsubscribe() {
  const [params] = useSearchParams();
  const token = params.get("token") || "";
  const [done, setDone] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(false);
  const preview = useQuery({
    queryKey: ["unsubscribe-preview", token],
    enabled: /^[A-Za-z0-9_-]{43}$/.test(token),
    retry: false,
    queryFn: ({ signal }) =>
      request(`/promotions/unsubscribe?token=${encodeURIComponent(token)}`, {
        signal,
        skipAuth: true,
      }),
  });
  async function confirm() {
    setBusy(true);
    setError(false);
    try {
      await request("/promotions/unsubscribe", {
        method: "POST",
        skipAuth: true,
        body: JSON.stringify({ token }),
      });
      setDone(true);
      window.history.replaceState({}, "", "/unsubscribe");
    } catch {
      setError(true);
    } finally {
      setBusy(false);
    }
  }
  return (
    <main className="mx-auto max-w-lg px-4 py-12">
      <h1 className="text-3xl font-semibold">Unsubscribe from promotional emails</h1>
      <p className="mt-3 text-stone-600">
        Booking and account security updates are separate from promotional email.
      </p>
      {done ? (
        <p role="status" className="mt-6">
          Your request was received. Promotional emails are disabled for a valid link.
        </p>
      ) : (
        <>
          {preview.isPending && /^[A-Za-z0-9_-]{43}$/.test(token) && (
            <p role="status" className="mt-5">
              Checking link...
            </p>
          )}
          {error && (
            <p role="alert" className="mt-5">
              Could not complete the request. Please retry.
            </p>
          )}
          {preview.data && (
            <button
              disabled={busy}
              onClick={confirm}
              className="mt-6 min-h-11 rounded-lg bg-orange-800 px-5 text-white disabled:opacity-50"
            >
              {busy ? "Saving..." : "Confirm unsubscribe"}
            </button>
          )}
          {!/^[A-Za-z0-9_-]{43}$/.test(token) && (
            <p role="alert" className="mt-5">
              This link is invalid or expired. Sign in to manage preferences.
            </p>
          )}
        </>
      )}
      <Link to="/account/profile" className="mt-6 block text-orange-800 underline">
        Manage notification preferences
      </Link>
    </main>
  );
}
