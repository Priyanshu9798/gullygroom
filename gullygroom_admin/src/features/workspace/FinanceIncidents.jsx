import { useState } from "react";
import { useInfiniteQuery, useQueryClient } from "@tanstack/react-query";
import { Button } from "@/components/ui/button";
import { request, setAccessToken } from "@/lib/api/client";
import { useStore } from "@/lib/api/hooks";
import { currentUser } from "@/mocks/engine";
import { AdminReauthDialog } from "@/features/auth/AdminMfaGate";

const formatDate = (value) =>
  value
    ? new Date(value).toLocaleString("en-IN", { timeZone: "Asia/Kolkata" }) + " IST"
    : "Unavailable";

export default function FinanceIncidents({ monitoring }) {
  const state = useStore();
  const user = state ? currentUser(state) : null;
  const client = useQueryClient();
  const [filter, setFilter] = useState("ALL");
  const [selected, setSelected] = useState(null);
  const [error, setError] = useState("");
  const [resolving, setResolving] = useState(false);
  const incidents = useInfiniteQuery({
    queryKey: ["admin-finance-incidents", user?.id],
    enabled: user?.role === "ADMIN",
    initialPageParam: 0,
    queryFn: ({ pageParam, signal }) =>
      request(`/admin/finance/reconciliation/incidents?limit=50&beforeId=${pageParam}`, { signal }),
    getNextPageParam: (lastPage, _pages, lastCursor) => {
      if (!Array.isArray(lastPage) || lastPage.length < 50) return undefined;
      const next = lastPage.at(-1)?.id;
      return Number.isSafeInteger(next) && next > 0 && (lastCursor === 0 || next < lastCursor)
        ? next
        : undefined;
    },
  });
  const seen = new Set();
  const loaded = (incidents.data?.pages ?? [])
    .flatMap((page) => (Array.isArray(page) ? page : []))
    .filter((row) => {
      if (!Number.isSafeInteger(row.id) || seen.has(row.id)) return false;
      seen.add(row.id);
      return true;
    });
  const visible = filter === "ALL" ? loaded : loaded.filter((row) => row.status === filter);

  async function resolve(token) {
    if (!selected) return;
    setResolving(true);
    setError("");
    try {
      setAccessToken(token);
      await request(`/admin/finance/reconciliation/incidents/${selected}/resolve`, {
        method: "POST",
      });
      await Promise.all([
        client.invalidateQueries({ queryKey: ["admin-finance-incidents", user?.id] }),
        client.invalidateQueries({ queryKey: ["admin-monitoring"] }),
        client.invalidateQueries({ queryKey: ["admin-finance-reconciliation"] }),
      ]);
    } catch (cause) {
      setError(cause?.message || "Resolution failed. Recheck the authoritative settlement record.");
    } finally {
      setResolving(false);
      setSelected(null);
    }
  }

  if (user?.role !== "ADMIN") return null;

  return (
    <section
      className="rounded-xl border bg-card p-5 shadow-sm"
      aria-label="Reconciliation incidents"
    >
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="font-semibold">Reconciliation incidents</h2>
          <p className="text-sm text-muted-foreground">
            Open incidents: {monitoring?.openReconciliationIncidents ?? "Unavailable"}{" "}
            (authoritative monitoring count).
          </p>
        </div>
        <label className="text-sm">
          Show loaded rows
          <select
            className="ml-2 rounded border p-2"
            value={filter}
            onChange={(event) => setFilter(event.target.value)}
          >
            <option value="ALL">All</option>
            <option value="OPEN">Open</option>
            <option value="RESOLVED">Resolved</option>
          </select>
        </label>
      </div>
      {incidents.isPending && <p role="status">Loading incidents…</p>}
      {incidents.isError && (
        <p role="alert">
          Could not load incidents.{" "}
          <button className="underline" onClick={() => void incidents.refetch()}>
            Retry
          </button>
        </p>
      )}
      {error && <p role="alert">{error}</p>}
      {incidents.isSuccess && !visible.length && (
        <p className="mt-3 text-sm">
          {filter === "ALL"
            ? "No incidents in loaded rows."
            : `No ${filter.toLowerCase()} incidents in loaded rows.`}
        </p>
      )}
      {!!visible.length && (
        <ul className="mt-4 grid gap-3 md:grid-cols-2">
          {visible.map((incident) => (
            <li key={incident.id} className="rounded-lg border p-4 text-sm">
              <div className="flex justify-between gap-2">
                <strong>Incident #{incident.id}</strong>
                <span>{incident.status}</span>
              </div>
              <p>
                Visit: <span className="font-mono break-all">{incident.visit}</span>
              </p>
              {incident.kind && <p>Kind: {incident.kind}</p>}
              {incident.payment && (
                <p>
                  Payment reference: <span className="font-mono break-all">{incident.payment}</span>
                </p>
              )}
              <p>Opened: {formatDate(incident.opened_at)}</p>
              <p>
                Age:{" "}
                {incident.status === "OPEN" && incident.opened_at
                  ? `${Math.max(0, Math.floor((Date.now() - Date.parse(incident.opened_at)) / 60000))} minutes at page load`
                  : "Closed"}
              </p>
              <p>Settlement record: {incident.settlement_recorded ? "Present" : "Missing"}</p>
              {incident.refund_blocks && <p>Pending refund blocks reconciliation.</p>}
              {incident.dispute_blocks && <p>Open dispute blocks reconciliation.</p>}
              {incident.resolved_at && <p>Resolved: {formatDate(incident.resolved_at)}</p>}
              {incident.resolved_by && <p>Resolved by administrator #{incident.resolved_by}</p>}
              {incident.status === "OPEN" && (
                <Button
                  variant="outline"
                  className="mt-2"
                  disabled={
                    resolving ||
                    !incident.settlement_recorded ||
                    incident.refund_blocks ||
                    incident.dispute_blocks
                  }
                  onClick={() => setSelected(incident.id)}
                >
                  Recheck and resolve
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}
      {incidents.hasNextPage && (
        <Button
          className="mt-4"
          variant="outline"
          disabled={incidents.isFetchingNextPage}
          onClick={() => void incidents.fetchNextPage()}
        >
          {incidents.isFetchingNextPage ? "Loading…" : "Load older incidents"}
        </Button>
      )}
      <AdminReauthDialog
        open={selected != null}
        onClose={() => setSelected(null)}
        apiRequest={request}
        onReauthenticated={(token) => void resolve(token)}
      />
    </section>
  );
}
