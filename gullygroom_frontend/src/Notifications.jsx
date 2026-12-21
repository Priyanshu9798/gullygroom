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
  REFUND_PROCESSED: Wallet,
};
export default function Notifications() {
  const state = useStore();
  const user = state ? currentUser(state) : null;
  const [pages, setPages] = useState([0]);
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
