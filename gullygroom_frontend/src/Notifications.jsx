import { useState } from "react";
import { Link } from "react-router-dom";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { Bell, Clock, CalendarCheck, CalendarX, Wallet, CalendarSync } from "lucide-react";
import { request } from "@/lib/api/client";
import { useStore } from "@/lib/api/hooks";
import { currentUser } from "@/mocks/engine";

const icons = {
  CONFIRMED: CalendarCheck,
  CANCELLED: CalendarX,
  DECLINED: CalendarX,
  EXPIRED: Clock,
  REMINDER: Clock,
  PROPOSED: CalendarSync,
  RESCHEDULED: CalendarSync,
  REASSIGNED: CalendarSync,
  PAYMENT_REQUIRED: Wallet,
  PAYMENT_FAILED: Wallet,
  PAYMENT_VERIFIED: CalendarCheck,
  PAYMENT_PENDING: Clock,
  REFUND_QUEUED: Clock,
  REFUND_PENDING: Clock,
  REFUND_PROCESSED: Wallet,
  REFUND_REVIEW: Clock,
  REFUND_FAILED: CalendarX,
  SETTLEMENT_FAILED: CalendarX,
  SETTLEMENT_REVERSED: CalendarX,
  DISPUTE_OPEN: Wallet,
  DISPUTE_ACTION_REQUIRED: Wallet,
  DISPUTE_WON: Wallet,
  DISPUTE_LOST: Wallet,
  DISPUTE_CLOSED: Wallet,
  DISPUTE_UNDER_REVIEW: Wallet,
};
export default function Notifications() {
  const state = useStore();
  const user = state ? currentUser(state) : null;
  const [pages, setPages] = useState([0]);
  const [offerPages, setOfferPages] = useState([0]);
  const cursor = pages.at(-1);
  const client = useQueryClient();
  const history = useQuery({
    queryKey: ["inbox", user?.id, "history", cursor],
    enabled: !!user,
    queryFn: ({ signal }) =>
      request("/notifications?before=" + cursor, { signal, cache: "no-store" }),
    refetchOnWindowFocus: "always",
    staleTime: 0,
  });
  const offers = useQuery({
    queryKey: ["promotional-inbox", user?.id, offerPages.at(-1)],
    enabled: user?.role === "CUSTOMER",
    queryFn: ({ signal }) =>
      request(`/notifications/offers?before=${offerPages.at(-1)}`, { signal, cache: "no-store" }),
    staleTime: 0,
  });
  const settlementDigests = useQuery({
    queryKey: ["settlement-digests", user?.id],
    enabled: user?.role === "OWNER",
    queryFn: ({ signal }) =>
      request("/notifications/settlement-digests", { signal, cache: "no-store" }),
    staleTime: 0,
  });
  const readDigest = useMutation({
    mutationFn: (id) => request(`/notifications/settlement-digests/${id}/read`, { method: "POST" }),
    onSuccess: () => client.invalidateQueries({ queryKey: ["settlement-digests", user?.id] }),
  });
  const readOffer = useMutation({
    mutationFn: (id) => request(`/notifications/offers/${id}/read`, { method: "POST" }),
    onSuccess: () => client.invalidateQueries({ queryKey: ["promotional-inbox", user?.id] }),
  });
  const update = useMutation({
    mutationFn: (path) => request("/notifications/" + path, { method: "POST" }),
    retry: false,
    onSuccess: () => client.invalidateQueries({ queryKey: ["inbox", user.id] }),
  });
  return (
    <main className="mx-auto max-w-3xl px-4 py-8">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-3xl font-bold">Notifications</h1>
        <button
          className="rounded-xl border px-4 py-2"
          disabled={update.isPending || !history.data?.rows.length}
          onClick={() => update.mutate("read-all")}
        >
          Mark all as read
        </button>
      </div>
      {history.isPending && <p role="status">Loading notifications…</p>}
      {history.isError && (
        <p role="alert">
          Could not load notifications. <button onClick={() => history.refetch()}>Retry</button>
        </p>
      )}
      {update.isError && <p role="alert">Update failed. Please try again.</p>}
      {offers.isError && (
        <p role="alert">
          Could not load offers. <button onClick={() => offers.refetch()}>Retry</button>
        </p>
      )}
      {settlementDigests.isError && (
        <p role="alert">
          Could not load settlement summaries.{" "}
          <button onClick={() => settlementDigests.refetch()}>Retry</button>
        </p>
      )}
      {settlementDigests.data?.rows?.length > 0 && (
        <section className="mt-6" aria-labelledby="settlement-digests-title">
          <h2 id="settlement-digests-title" className="text-xl font-semibold">
            Daily settlement summaries
          </h2>
          <ul className="mt-3 grid gap-3">
            {settlementDigests.data.rows.map((digest) => (
              <li key={digest.id} className="rounded-2xl border bg-white p-4">
                <h3 className="font-semibold">
                  {digest.salon} · {digest.report_day}
                </h3>
                <p>
                  Completed: {digest.completed_count} ·{" "}
                  {new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR" }).format(
                    digest.completed_paise / 100,
                  )}
                </p>
                <p>
                  Processing: {digest.processing_count} ·{" "}
                  {new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR" }).format(
                    digest.processing_paise / 100,
                  )}
                </p>
                <p>Failed: {digest.failed_count}</p>
                <p>Reversed: {digest.reversed_count}</p>
                <p className="text-sm text-stone-600">
                  Snapshot of records updated during this day. Processing is excluded from completed
                  totals.
                </p>
                <Link className="text-orange-800 underline" to="/owner/dashboard">
                  Open owner dashboard
                </Link>
                {!digest.read_at && (
                  <button
                    className="ml-4 underline"
                    disabled={readDigest.isPending}
                    onClick={() => readDigest.mutate(digest.id)}
                  >
                    Mark summary as read
                  </button>
                )}
              </li>
            ))}
          </ul>
        </section>
      )}
      {offers.data?.rows?.length > 0 && (
        <section className="mt-6" aria-labelledby="offer-notice-title">
          <h2 id="offer-notice-title" className="text-xl font-semibold">
            Offers
          </h2>
          <ul className="mt-3 grid gap-3">
            {offers.data.rows.map((offer) => (
              <li key={offer.id} className="rounded-2xl border bg-white p-4">
                <h3 className="font-semibold">{offer.title}</h3>
                <p>{offer.source}</p>
                {!offer.available && (
                  <p className="text-sm text-stone-600">Offer no longer available</p>
                )}
                <p className="text-sm text-stone-600">
                  {new Date(offer.created).toLocaleString("en-IN", { timeZone: "Asia/Kolkata" })}{" "}
                  IST
                </p>
                <div className="mt-2 flex gap-4">
                  <Link to={offer.link} className="text-orange-800 underline">
                    View offer
                  </Link>
                  {!offer.read_at && (
                    <button
                      disabled={readOffer.isPending}
                      onClick={() => readOffer.mutate(offer.id)}
                      className="underline"
                    >
                      Mark as read
                    </button>
                  )}
                </div>
              </li>
            ))}
          </ul>
          <nav className="mt-3 flex gap-4" aria-label="Offer notification pages">
            <button
              disabled={offerPages.length === 1}
              onClick={() => setOfferPages(offerPages.slice(0, -1))}
            >
              Newer offers
            </button>
            <button
              disabled={!offers.data.more}
              onClick={() => setOfferPages([...offerPages, offers.data.rows.at(-1).id])}
            >
              Older offers
            </button>
          </nav>
        </section>
      )}
      {history.data && (
        <>
          <label className="my-5 block">
            <input
              type="checkbox"
              checked={history.data.reminders}
              disabled={update.isPending}
              onChange={(e) => update.mutate("reminders/" + e.target.checked)}
            />{" "}
            Email appointment reminders
          </label>
          {user?.role === "CUSTOMER" && history.data.optional && (
            <fieldset className="my-4" disabled={update.isPending}>
              <legend>Optional in-app reminders</legend>
              {["review", "rebook"].map((kind) => (
                <label key={kind} className="block py-2">
                  <input
                    type="checkbox"
                    checked={history.data.optional[kind] === true}
                    onChange={(e) =>
                      update.mutate("optional/" + kind.toUpperCase() + "/" + e.target.checked)
                    }
                  />{" "}
                  {kind === "review" ? "Review a verified visit" : "Book again after 30 days"}
                </label>
              ))}
            </fieldset>
          )}
          {!history.data.rows.length && <p>No notifications yet.</p>}
          <ul className="grid gap-3">
            {history.data.rows.map((n) => {
              const Icon = icons[n.event] || Bell;
              return (
                <li
                  key={n.id}
                  className={
                    "flex gap-3 rounded-2xl border p-4 " + (n.read_at ? "bg-white" : "bg-orange-50")
                  }
                >
                  <Icon aria-hidden className="shrink-0 text-orange-800" />
                  <div className="min-w-0">
                    <h2 className="font-bold">{n.title}</h2>
                    <p>{n.message}</p>
                    {n.amount_paise != null && user?.role !== "STAFF" && (
                      <p className="font-medium">
                        {n.event === "PAYMENT_VERIFIED" ? "Verified payment" : "Refund amount"}:{" "}
                        {new Intl.NumberFormat("en-IN", {
                          style: "currency",
                          currency: "INR",
                        }).format(n.amount_paise / 100)}
                      </p>
                    )}
                    <p className="text-sm text-stone-600">
                      {n.read_at ? "Read" : "Unread"} ·{" "}
                      {new Date(n.created).toLocaleString("en-IN", { timeZone: "Asia/Kolkata" })}{" "}
                      IST
                    </p>
                    <div className="flex flex-wrap gap-x-5 py-2 font-semibold">
                      {n.link && (
                        <Link className="underline" to={n.link}>
                          View appointment
                        </Link>
                      )}
                      {n.admin_link && user?.role === "ADMIN" && (
                        <Link className="underline" to={n.admin_link}>
                          Investigate in finance
                        </Link>
                      )}
                      {!n.read_at && (
                        <button
                          disabled={update.isPending}
                          onClick={() => update.mutate(n.id + "/read")}
                        >
                          Mark as read
                        </button>
                      )}
                    </div>
                  </div>
                </li>
              );
            })}
          </ul>
          <nav className="mt-5 flex justify-between" aria-label="Notification pages">
            <button disabled={pages.length === 1} onClick={() => setPages(pages.slice(0, -1))}>
              Newer
            </button>
            <button
              disabled={!history.data.more}
              onClick={() => setPages([...pages, history.data.rows.at(-1).id])}
            >
              Older
            </button>
          </nav>
        </>
      )}
    </main>
  );
}
