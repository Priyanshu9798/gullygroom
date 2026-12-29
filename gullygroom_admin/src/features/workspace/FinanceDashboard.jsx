import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { RefreshCw, AlertTriangle, CircleDollarSign, Database, ShieldCheck } from "lucide-react";
import { Button } from "@/components/ui/button";
import { request } from "@/lib/api/client";
import { useStore } from "@/lib/api/hooks";
import { currentUser } from "@/mocks/engine";
import FinanceIncidents from "@/features/workspace/FinanceIncidents";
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
  const queryClient = useQueryClient();
  const state = useStore();
  const user = state ? currentUser(state) : null;
  const [triageError, setTriageError] = useState("");
  const [providerMessage, setProviderMessage] = useState("");
  const [preview, setPreview] = useState(null);
  const [contest, setContest] = useState({ id: "", summary: "", billingProof: "" });
  const [linkedAccount, setLinkedAccount] = useState({ shop: "", accountId: "" });
  const routeAccounts = useQuery({
    queryKey: ["admin-route-accounts"],
    queryFn: () => request("/admin/finance/route-accounts"),
  });
  const providerActions = useQuery({
    queryKey: ["admin-provider-actions"],
    queryFn: () => request("/admin/finance/provider-actions/status"),
  });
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
  const exceptions = useInfiniteQuery({
    queryKey: ["admin-financial-notifications", user?.id],
    enabled: user?.role === "ADMIN",
    initialPageParam: 0,
    queryFn: ({ pageParam, signal }) => request(`/notifications?before=${pageParam}`, { signal }),
    getNextPageParam: (lastPage, _pages, lastCursor) => {
      const nextCursor = lastPage?.rows?.at(-1)?.id;
      return lastPage?.more &&
        Number.isSafeInteger(nextCursor) &&
        nextCursor > 0 &&
        (lastCursor === 0 || nextCursor < lastCursor)
        ? nextCursor
        : undefined;
    },
  });
  const readException = useMutation({
    mutationFn: (id) => request(`/notifications/${id}/read`, { method: "POST" }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["admin-financial-notifications"] }),
  });
  const monitoring = useQuery({
    queryKey: ["admin-monitoring"],
    queryFn: () => request("/admin/monitoring"),
  });
  const ledger = useQuery({
    queryKey: ["admin-finance-ledger"],
    queryFn: () => request("/admin/finance/ledger"),
  });
  const failed = [
    reconciliation,
    settlements,
    disputes,
    monitoring,
    ledger,
    providerActions,
    routeAccounts,
  ].find((query) => query.isError);
  const retry = () =>
    Promise.all([
      reconciliation.refetch(),
      settlements.refetch(),
      disputes.refetch(),
      monitoring.refetch(),
      ledger.refetch(),
      providerActions.refetch(),
      routeAccounts.refetch(),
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
  const previewSettlement = async (visit) => {
    setProviderMessage("");
    try {
      setPreview(await request(`/admin/finance/settlements/${visit}/preview`));
    } catch (error) {
      setProviderMessage(error.message);
    }
  };
  const submitContest = async (event) => {
    event.preventDefault();
    setProviderMessage("");
    try {
      await request(`/admin/finance/disputes/${encodeURIComponent(contest.id)}/contest-provider`, {
        method: "POST",
        body: JSON.stringify({
          summary: contest.summary,
          billingProof: contest.billingProof
            .split(",")
            .map((id) => id.trim())
            .filter(Boolean),
        }),
      });
      setContest({ id: "", summary: "", billingProof: "" });
      await disputes.refetch();
      setProviderMessage("Provider evidence submitted. Check for the signed provider update.");
    } catch (error) {
      setProviderMessage(error.message);
    }
  };
  const acceptDispute = async (id) => {
    if (
      !window.confirm(
        `Accept dispute ${id}? This tells Razorpay the chargeback is lost and cannot be undone.`,
      )
    )
      return;
    setProviderMessage("");
    try {
      await request(`/admin/finance/disputes/${encodeURIComponent(id)}/accept-provider`, {
        method: "POST",
        body: JSON.stringify({ confirmed: true }),
      });
      await disputes.refetch();
      setProviderMessage("Provider dispute accepted. Reconcile the financial outcome.");
    } catch (error) {
      setProviderMessage(error.message);
    }
  };
  const saveLinkedAccount = async (event) => {
    event.preventDefault();
    setProviderMessage("");
    try {
      await request(`/admin/finance/route-accounts/${Number(linkedAccount.shop)}`, {
        method: "PUT",
        body: JSON.stringify({ accountId: linkedAccount.accountId.trim() }),
      });
      await routeAccounts.refetch();
      setProviderMessage(
        "Linked account saved as unverified. Check its provider status before any transfer.",
      );
    } catch (error) {
      setProviderMessage(error.message);
    }
  };
  const verifyLinkedAccount = async (shop) => {
    setProviderMessage("");
    try {
      const result = await request(`/admin/finance/route-accounts/${shop}/verify`, {
        method: "POST",
      });
      await routeAccounts.refetch();
      setProviderMessage(
        result.verified
          ? "Linked account is activated in Razorpay test mode."
          : "Linked account is not activated in Razorpay test mode.",
      );
    } catch (error) {
      setProviderMessage(error.message);
    }
  };
  const data = reconciliation.data;
  const infra = monitoring.data;
  const rows = settlements.data;
  const seenExceptionIds = new Set();
  const exceptionRows = (exceptions.data?.pages ?? [])
    .flatMap((page) => (Array.isArray(page.rows) ? page.rows : []))
    .filter((notice) => {
      if (!Number.isSafeInteger(notice.id) || seenExceptionIds.has(notice.id)) return false;
      seenExceptionIds.add(notice.id);
      return true;
    });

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
      <section
        className="rounded-xl border bg-card p-5 shadow-sm"
        aria-label="Financial exception notifications"
      >
        <h2 className="font-semibold">Financial exception notifications</h2>
        {exceptions.isPending && <p role="status">Loading exception notifications…</p>}
        {exceptions.isError && (
          <p role="alert">
            Could not load exception notifications.{" "}
            {exceptionRows.length > 0 && "Loaded notices remain visible. "}
            <button className="underline" onClick={() => void exceptions.refetch()}>
              Retry
            </button>
          </p>
        )}
        {readException.isError && (
          <p role="alert">Could not mark the notification as read. Please retry.</p>
        )}
        {exceptions.isSuccess && exceptionRows.length === 0 && (
          <p className="text-sm text-muted-foreground">No current exception notifications.</p>
        )}
        {exceptionRows.length > 0 && (
          <ul className="mt-3 space-y-2">
            {exceptionRows.map((notice) => (
              <li key={notice.id} className="rounded-lg border p-3">
                <p className="font-medium">{notice.title}</p>
                <p className="text-sm text-muted-foreground">{notice.message}</p>
                <p className="text-xs text-muted-foreground">
                  {new Date(notice.created).toLocaleString("en-IN", { timeZone: "Asia/Kolkata" })}{" "}
                  IST · {notice.read_at ? "Read" : "Unread"}
                </p>
                {!notice.read_at && (
                  <button
                    className="text-sm underline"
                    disabled={readException.isPending}
                    onClick={() => readException.mutate(notice.id)}
                  >
                    Mark as read
                  </button>
                )}
              </li>
            ))}
          </ul>
        )}
        {exceptions.hasNextPage && (
          <Button
            className="mt-4"
            variant="outline"
            disabled={exceptions.isFetchingNextPage}
            onClick={() => void exceptions.fetchNextPage()}
          >
            {exceptions.isFetchingNextPage
              ? "Loading more notifications…"
              : "Load more notifications"}
          </Button>
        )}
      </section>
      <FinanceIncidents monitoring={infra} />
      {!failed && (!data || !infra || !rows || !ledger.data) && (
        <p role="status" className="text-muted-foreground">
          Loading current financial data…
        </p>
      )}
      {data && infra && rows && ledger.data && (
        <>
          {providerMessage && (
            <p role="status" className="rounded-lg border p-3">
              {providerMessage}
            </p>
          )}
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
            <div
              className="overflow-x-auto"
              role="region"
              aria-label="Ledger balances table"
              tabIndex={0}
            >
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
              <div
                className="overflow-x-auto"
                role="region"
                aria-label="Settlement records table"
                tabIndex={0}
              >
                <table className="w-full min-w-[640px] text-left text-sm">
                  <thead>
                    <tr className="border-b bg-muted/30">
                      <th className="p-4">Visit</th>
                      <th className="p-4">Amount</th>
                      <th className="p-4">Status</th>
                      <th className="p-4">Transfer</th>
                      <th className="p-4">Updated</th>
                      <th className="p-4">Action</th>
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
                        <td className="p-4">
                          <Button
                            size="sm"
                            variant="outline"
                            onClick={() => void previewSettlement(row.visit)}
                          >
                            Preview
                          </Button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
          {preview && (
            <section className="rounded-xl border bg-card p-5" aria-label="Settlement preview">
              <h2 className="text-lg font-semibold">Settlement preview</h2>
              <p className="mt-2">
                Visit {preview.visit} · {currency(preview.amountPaise)} · {preview.status}
              </p>
              <p className="text-sm text-muted-foreground">
                Linked account:{" "}
                {preview.linkedAccountConfigured
                  ? preview.linkedAccountVerified
                    ? "Verified"
                    : "Unverified"
                  : "Not configured"}
                . Provider execution:{" "}
                {preview.providerExecutionEnabled ? "Enabled by configuration" : "Disabled"}.
              </p>
              <Button
                className="mt-3"
                type="button"
                disabled={
                  !preview.providerExecutionEnabled ||
                  !preview.linkedAccountVerified ||
                  preview.status !== "ELIGIBLE"
                }
                onClick={async () => {
                  try {
                    await request(`/admin/finance/settlements/${preview.visit}/execute`, {
                      method: "POST",
                    });
                    await settlements.refetch();
                    setProviderMessage("Provider transfer requested; reconcile its status.");
                  } catch (error) {
                    setProviderMessage(error.message);
                  }
                }}
              >
                Request Route transfer
              </Button>
            </section>
          )}
          <section className="rounded-xl border bg-card p-5" aria-label="Route linked accounts">
            <h2 className="text-lg font-semibold">Route linked accounts</h2>
            <p className="mt-1 text-sm text-muted-foreground">
              Only activated provider accounts can receive a transfer. Saving an ID resets
              verification. Route execution remains disabled by policy.
            </p>
            <form
              onSubmit={saveLinkedAccount}
              className="provider-action-form mt-4 flex flex-wrap items-end gap-3"
            >
              <label className="grid gap-1 text-sm">
                Salon ID
                <input
                  required
                  type="number"
                  min="1"
                  value={linkedAccount.shop}
                  onChange={(event) =>
                    setLinkedAccount({ ...linkedAccount, shop: event.target.value })
                  }
                />
              </label>
              <label className="grid gap-1 text-sm">
                Razorpay linked account ID
                <input
                  required
                  pattern="acc_[A-Za-z0-9]{10,30}"
                  value={linkedAccount.accountId}
                  onChange={(event) =>
                    setLinkedAccount({ ...linkedAccount, accountId: event.target.value })
                  }
                />
              </label>
              <Button type="submit" variant="outline">
                Save linked account
              </Button>
            </form>
            {routeAccounts.data?.length ? (
              <ul className="mt-4 space-y-2">
                {routeAccounts.data.map((account) => (
                  <li
                    key={account.shop}
                    className="flex flex-wrap items-center justify-between gap-2 rounded-lg border p-3 text-sm"
                  >
                    <span>
                      Salon {account.shop} · {account.provider_account_id} ·{" "}
                      {account.verified ? "Verified" : "Unverified"}
                    </span>
                    <Button
                      size="sm"
                      variant="outline"
                      type="button"
                      onClick={() => void verifyLinkedAccount(account.shop)}
                    >
                      Verify with provider
                    </Button>
                  </li>
                ))}
              </ul>
            ) : (
              <p className="mt-3 text-sm text-muted-foreground">No linked accounts configured.</p>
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
                          {["OPEN", "UNDER_REVIEW", "ACTION_REQUIRED"].includes(dispute.status) && (
                            <Button
                              variant="outline"
                              size="sm"
                              disabled={!providerActions.data?.disputeActionsEnabled}
                              onClick={() => void acceptDispute(dispute.provider_id)}
                            >
                              Accept with provider
                            </Button>
                          )}
                        </>
                      )}
                    </div>
                  </li>
                ))}
              </ul>
            )}
            <form
              onSubmit={submitContest}
              className="provider-action-form mt-5 grid gap-3 rounded-lg border p-4"
            >
              <h3 className="font-semibold">Submit provider evidence</h3>
              <p className="text-sm text-muted-foreground">
                Requires an open dispute and Razorpay document IDs. Provider actions are{" "}
                {providerActions.data?.disputeActionsEnabled ? "enabled" : "disabled"} in this
                environment.
              </p>
              <label className="grid gap-1 text-sm">
                Dispute ID
                <input
                  required
                  value={contest.id}
                  onChange={(event) => setContest({ ...contest, id: event.target.value })}
                />
              </label>
              <label className="grid gap-1 text-sm">
                Evidence summary
                <textarea
                  required
                  maxLength={1000}
                  value={contest.summary}
                  onChange={(event) => setContest({ ...contest, summary: event.target.value })}
                />
              </label>
              <label className="grid gap-1 text-sm">
                Razorpay billing proof document IDs (comma separated)
                <input
                  required
                  value={contest.billingProof}
                  onChange={(event) => setContest({ ...contest, billingProof: event.target.value })}
                />
              </label>
              <Button type="submit" disabled={!providerActions.data?.disputeActionsEnabled}>
                Submit evidence to provider
              </Button>
            </form>
          </section>
        </>
      )}
    </main>
  );
}
