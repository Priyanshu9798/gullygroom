import { useQuery } from "@tanstack/react-query";
import { RefreshCw, AlertTriangle, CircleDollarSign, Database, ShieldCheck } from "lucide-react";
import { Button } from "@/components/ui/button";
import { request } from "@/lib/api/client";
import { useState } from "react";

const currency = (paise) =>
  new Intl.NumberFormat("en-IN", {
    style: "currency",
    currency: "INR",
    maximumFractionDigits: 2,
  }).format(Number(paise || 0) / 100);

function Metric({ label, value, hint, icon: Icon }) {
  return (
    <article className="rounded-xl border bg-card p-5 shadow-sm">
      <div className="flex items-center justify-between gap-3 text-sm text-muted-foreground">
        <span>{label}</span>
        {Icon ? <Icon aria-hidden="true" className="size-5" /> : null}
      </div>
      <p className="mt-3 text-2xl font-semibold tabular-nums">{value}</p>
      {hint && <p className="mt-1 text-sm text-muted-foreground">{hint}</p>}
    </article>
  );
}

export default function FinanceDashboard() {
  const [triageError, setTriageError] = useState("");
  const reconciliation = useQuery({
    queryKey: ["admin-finance-reconciliation"],
    queryFn: () => request("/admin/finance/reconciliation"),
  });
  const settlements = useQuery({
    queryKey: ["admin-finance-settlements"],
    queryFn: () => request("/admin/finance/settlements?limit=100"),
  });
  const disputes = useQuery({
    queryKey: ["admin-finance-disputes"],
    queryFn: () => request("/admin/finance/disputes?limit=100"),
  });
  const monitoring = useQuery({
    queryKey: ["admin-monitoring"],
    queryFn: () => request("/admin/monitoring"),
  });
  const ledger = useQuery({
    queryKey: ["admin-finance-ledger"],
    queryFn: () => request("/admin/finance/ledger"),
  });
  const failed = [reconciliation, settlements, disputes, monitoring, ledger].find(
    (query) => query.isError,
  );
  const retry = () =>
    Promise.all([
      reconciliation.refetch(),
      settlements.refetch(),
      disputes.refetch(),
      monitoring.refetch(),
      ledger.refetch(),
    ]);
  const runReconcile = async () => {
    await request("/admin/finance/settlements/reconcile", { method: "POST" });
    await Promise.all([reconciliation.refetch(), settlements.refetch()]);
  };
  const triage = async (id, actionRequired) => {
    setTriageError("");
    const note = window.prompt("Add an internal dispute triage note");
    if (!note?.trim()) return;
    try {
      await request(`/admin/finance/disputes/${encodeURIComponent(id)}/triage`, {
        method: "POST",
        body: JSON.stringify({ note, actionRequired }),
      });
      await Promise.all([disputes.refetch(), reconciliation.refetch()]);
    } catch (error) {
      setTriageError(error.message);
    }
  };
  const data = reconciliation.data;
  const infra = monitoring.data;
  const rows = settlements.data;

  return (
    <main className="container-page section space-y-7">
      <header className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <p className="eyebrow">Platform controls</p>
          <h1 className="mt-2 text-3xl font-semibold">Finance & settlement</h1>
          <p className="mt-2 max-w-2xl text-muted-foreground">
            Live booking ledger status, payout eligibility and operational failures.
          </p>
        </div>
        <Button onClick={() => void runReconcile()} disabled={settlements.isFetching || !data}>
          <RefreshCw aria-hidden="true" className="mr-2 size-4" /> Reconcile eligibility
        </Button>
      </header>
      {failed && (
        <section
          className="rounded-xl border border-destructive/40 bg-card p-5 shadow-sm"
          role="alert"
        >
          <h2 className="font-semibold">Finance data is unavailable</h2>
          <p className="mt-1 text-sm text-muted-foreground">
            {failed.error?.message || "Could not load live financial data."}
          </p>
          <Button className="mt-4" variant="outline" onClick={() => void retry()}>
            Retry
          </Button>
        </section>
      )}
      {!failed && (!data || !infra || !rows || !ledger.data) && (
        <p role="status" className="text-muted-foreground">
          Loading current financial data…
        </p>
      )}
      {data && infra && rows && ledger.data && (
        <>
          <section
            className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4"
            aria-label="Financial reconciliation summary"
          >
            <Metric
              label="Completed full-online captures"
              value={data.completed_captures}
              hint="Captured and service complete"
              icon={CircleDollarSign}
            />
            <Metric
              label="Open disputes"
              value={data.open_disputes}
              hint="Settlement held while unresolved"
              icon={AlertTriangle}
            />
            <Metric
              label="Payment failures / review"
              value={`${infra.failedPayments} / ${infra.paymentReviews}`}
              hint="Provider capture attempts"
              icon={AlertTriangle}
            />
            <Metric
              label="Settlement failures"
              value={infra.failedSettlements}
              hint="Requires operator review"
              icon={ShieldCheck}
            />
          </section>
          <section className="grid gap-4 lg:grid-cols-3">
            <Metric
              label="Pending refunds"
              value={data.pending_refunds}
              hint="Queued, pending or under review"
              icon={RefreshCw}
            />
            <Metric
              label="Database size"
              value={`${(Number(infra.databaseBytes) / 1024 ** 3).toFixed(2)} GB`}
              hint="PostgreSQL current database"
              icon={Database}
            />
            <Metric
              label="Stratus object storage"
              value={
                infra.stratusStorageMetricAvailable
                  ? `${(Number(infra.stratusStorageBytes) / 1024 ** 3).toFixed(2)} GB`
                  : "Metric unavailable"
              }
              hint={
                infra.stratusConfigured ? "Configured; usage metric not exposed" : "Not configured"
              }
              icon={Database}
            />
          </section>
          <section className="grid gap-4 sm:grid-cols-2">
            <Metric
              label="Tracked Stratus objects"
              value={infra.stratusObjectCount ?? "Unavailable"}
              hint="Application metadata count; excludes completed deletions"
              icon={Database}
            />
            <Metric
              label="Pending Stratus deletions"
              value={infra.stratusPendingDeletions ?? "Unavailable"}
              hint="Application purge queue"
              icon={RefreshCw}
            />
          </section>
          <section className="overflow-hidden rounded-xl border bg-card shadow-sm">
            <div className="border-b p-5">
              <h2 className="text-lg font-semibold">Financial ledger balances</h2>
              <p className="text-sm text-muted-foreground">
                Append-only journal totals by account, sourced from posted entries.
              </p>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full min-w-[560px] text-left text-sm">
                <thead>
                  <tr className="border-b bg-muted/30">
                    <th className="p-4">Account</th>
                    <th className="p-4">Debits</th>
                    <th className="p-4">Credits</th>
                    <th className="p-4">Net credit</th>
                  </tr>
                </thead>
                <tbody>
                  {ledger.data.map((row) => (
                    <tr className="border-b last:border-0" key={row.account}>
                      <td className="p-4 font-mono">{row.account}</td>
                      <td className="p-4">{currency(row.debits_paise)}</td>
                      <td className="p-4">{currency(row.credits_paise)}</td>
                      <td className="p-4">{currency(row.net_credit_paise)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </section>
          <section className="overflow-hidden rounded-xl border bg-card shadow-sm">
            <div className="flex flex-wrap items-center justify-between gap-3 border-b p-5">
              <div>
                <h2 className="text-lg font-semibold">Settlement records</h2>
                <p className="text-sm text-muted-foreground">
                  {infra.dependencyHealth} dependencies · payouts remain policy gated
                </p>
              </div>
              <p className="text-sm text-muted-foreground">{rows.length} shown</p>
            </div>
            {rows.length === 0 ? (
              <p className="p-6 text-muted-foreground">No settlement records are available.</p>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full min-w-[640px] text-left text-sm">
                  <thead>
                    <tr className="border-b bg-muted/30">
                      <th className="p-4">Visit</th>
                      <th className="p-4">Amount</th>
                      <th className="p-4">Status</th>
                      <th className="p-4">Transfer</th>
                      <th className="p-4">Updated</th>
                    </tr>
                  </thead>
                  <tbody>
                    {rows.map((row) => (
                      <tr className="border-b last:border-0" key={row.visit}>
                        <td className="p-4 font-mono text-xs">{row.visit}</td>
                        <td className="p-4 tabular-nums">{currency(row.amount_paise)}</td>
                        <td className="p-4">
                          <span className="inline-flex rounded-full bg-muted px-2.5 py-1 text-xs font-medium">
                            {row.status}
                          </span>
                        </td>
                        <td className="p-4 font-mono text-xs">{row.transfer_id || "—"}</td>
                        <td className="p-4">
                          {row.updated ? new Date(row.updated).toLocaleString() : "—"}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
          <section className="rounded-xl border bg-card p-5 shadow-sm">
            <h2 className="text-lg font-semibold">Dispute queue</h2>
            <p className="mt-1 text-sm text-muted-foreground">
              Admin triage is recorded in the audit history. Provider outcomes remain provider
              controlled.
            </p>
            {triageError && (
              <p className="mt-2 text-sm text-destructive" role="alert">
                {triageError}
              </p>
            )}
            {disputes.data.length === 0 ? (
              <p className="mt-2 text-sm text-muted-foreground">
                No provider disputes have been recorded.
              </p>
            ) : (
              <ul className="mt-3 divide-y">
                {disputes.data.map((dispute) => (
                  <li
                    key={dispute.provider_id}
                    className="flex flex-wrap items-center justify-between gap-3 py-3 text-sm"
                  >
                    <span>
                      <strong>{dispute.provider_id}</strong> · {dispute.status} ·{" "}
                      {currency(dispute.amount_paise)}
                      {dispute.respond_by && (
                        <span className="block text-muted-foreground">
                          Response due {new Date(dispute.respond_by).toLocaleString()}
                        </span>
                      )}
                    </span>
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="text-muted-foreground">Payment {dispute.payment}</span>
                      {!["WON", "LOST", "CLOSED"].includes(dispute.status) && (
                        <>
                          <Button
                            variant="outline"
                            size="sm"
                            onClick={() => void triage(dispute.provider_id, false)}
                          >
                            Review
                          </Button>
                          <Button
                            variant="outline"
                            size="sm"
                            onClick={() => void triage(dispute.provider_id, true)}
                          >
                            Action required
                          </Button>
                        </>
                      )}
                    </div>
                  </li>
                ))}
              </ul>
            )}
          </section>
        </>
      )}
    </main>
  );
}
