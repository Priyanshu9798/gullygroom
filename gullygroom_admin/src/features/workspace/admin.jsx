import VerificationDocuments from "@/features/media/VerificationDocuments";
import { ReviewList } from "@/ReviewDiscussion";
import { Accounts, Sessions } from "./AccessControls";
// The platform admin's area: overview, salon approvals, salons, users and operations.

import { useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { Button } from "@/components/ui/button";
import { Empty, StatusBadge, Confirm, Photo, Modal } from "@/components/shared/ui";
import { useStore, useCommand } from "@/lib/api/hooks";
import { currentUser, defaultWeek, describeDay } from "@/mocks/engine";
import { dataMode, formatDate, formatTime, money } from "@/config/brand";
import { useQuery } from "@tanstack/react-query";
import { loadAdminShopPage, normalizeShop, request } from "@/lib/api/client";
import { Workspace } from "./layout";

const lifecycleStatus = (shop) => shop.status ?? shop.approval;
const isCompleteShopPage = (state) =>
  dataMode === "mock" ||
  (state.shopPage &&
    state.shopPage.page === 0 &&
    state.shops.length >= state.shopPage.totalElements &&
    !state.shopPage.hasNext);

// All admin screens; `view` picks which one is showing.
export function Admin({ view, shopId: propShopId }) {
  const params = useParams();
  const shopId = propShopId ?? (params.shopId ? Number(params.shopId) : undefined);

  const s = useStore();
  const cmd = useCommand();
  const u = s ? currentUser(s) : null;

  const [query, setQuery] = useState("");
  const [filter, setFilter] = useState("all");
  const [tab, setTab] = useState("Bookings");
  const [page, setPage] = useState(0);
  const [detail, setDetail] = useState(null);
  const [kind, setKind] = useState("");
  const [pageLoading, setPageLoading] = useState(false);
  const [pageError, setPageError] = useState("");
  const [statusHistory, setStatusHistory] = useState({
    shopId: null,
    status: "idle",
    items: [],
    error: null,
  });

  const listed = s?.shops.find((x) => x.id === shopId);
  const detailQuery = useQuery({
    queryKey: ["admin-shop", shopId],
    enabled: dataMode === "http" && view === "application" && !!shopId && !listed,
    queryFn: async () => normalizeShop(await request("/admin/shops/" + shopId)),
  });
  const monitoring = useQuery({
    queryKey: ["admin-monitoring"],
    enabled: dataMode === "http" && view === "dashboard" && u?.role === "ADMIN",
    queryFn: () => request("/admin/monitoring"),
  });
  const shop = listed ?? detailQuery.data;
  useEffect(() => {
    if (dataMode !== "http" || view !== "application" || !shop?.numericId) return undefined;
    let active = true;
    setStatusHistory({ shopId: shop.numericId, status: "loading", items: [], error: null });
    request(`/admin/shops/${shop.numericId}/status-history`)
      .then((items) => {
        if (active) {
          setStatusHistory({
            shopId: shop.numericId,
            status: "loaded",
            items: Array.isArray(items) ? items : [],
            error: null,
          });
        }
      })
      .catch((error) => {
        if (active) {
          setStatusHistory({
            shopId: shop.numericId,
            status: "error",
            items: [],
            error: error.message,
          });
        }
      });
    return () => {
      active = false;
    };
  }, [shop?.numericId, shop?.status, view]);

  if (!s || !u) return null;
  if (!shop && detailQuery.isFetching) return <p role="status">Loading salon...</p>;
  if (!shop && detailQuery.isError)
    return <Button onClick={() => void detailQuery.refetch()}>Retry salon details</Button>;
  const hasCapability = (capability) =>
    dataMode === "mock" || s.capabilities?.[capability] === "available";
  const bookingStatuses = [
    "AWAITING_APPROVAL",
    "CONFIRMED",
    "CHECKED_IN",
    "IN_SERVICE",
    "COMPLETED",
    "CANCELLED",
  ];

  const pending = s.shops.filter((x) =>
    dataMode === "http"
      ? lifecycleStatus(x) === "PENDING"
      : ["PENDING", "CHANGES_REQUESTED"].includes(x.approval),
  );
  const names = {
    dashboard: "Platform overview",
    approvals: "Salon approval queue",
    application: "Review this application",
    shops: "Your marketplace salons",
    users: "People on the platform",
    operations: "Marketplace operations",
  };

  const decision = (approval, reason) =>
    cmd.mutateAsync({ kind: "shopDecision", shopId: shopId ?? 0, approval, reason });

  const rows = s.shops.filter(
    (x) =>
      x.name.toLowerCase().includes(query.toLowerCase()) &&
      (!kind || x.type === kind) &&
      (view === "approvals"
        ? filter === "all"
          ? dataMode === "http"
            ? ["DRAFT", "PENDING", "REJECTED"].includes(lifecycleStatus(x))
            : x.approval !== "APPROVED"
          : lifecycleStatus(x) === filter
        : filter === "all" || lifecycleStatus(x) === filter),
  );
  const hasLocalNext = (page + 1) * 12 < rows.length;
  const hasServerNext = dataMode === "http" && Boolean(s.shopPage?.hasNext) && !hasLocalNext;
  const canLoadPreviousServerPage =
    dataMode === "http" && page === 0 && (s.shopPage?.page ?? 0) > 0;
  const moveServerPage = async (targetPage, lastLocalPage = false) => {
    setPageLoading(true);
    setPageError("");
    try {
      const nextState = await loadAdminShopPage(targetPage);
      setPage(lastLocalPage ? Math.max(0, Math.ceil(nextState.shops.length / 12) - 1) : 0);
    } catch (error) {
      setPageError(error.message);
    } finally {
      setPageLoading(false);
    }
  };

  const shopRows = (
    <>
      <div className="flex flex-wrap gap-3 mb-5">
        <input
          className="form-input w-full sm:max-w-sm"
          aria-label="Search salons"
          placeholder="Search salons"
          value={query}
          onChange={(e) => {
            setQuery(e.target.value);
            setPage(0);
          }}
        />
        <select
          aria-label="Salon status filter"
          className="w-full sm:max-w-52"
          value={filter}
          onChange={(e) => {
            setFilter(e.target.value);
            setPage(0);
          }}
        >
          <option value="all">All statuses</option>
          {(view === "approvals"
            ? dataMode === "http"
              ? ["PENDING", "REJECTED", "DRAFT"]
              : ["PENDING", "CHANGES_REQUESTED", "REJECTED", "DRAFT"]
            : dataMode === "http"
              ? ["DRAFT", "PENDING", "ACTIVE", "REJECTED", "PAUSED", "SUSPENDED", "ARCHIVED"]
              : ["ACTIVE", "PAUSED", "SUSPENDED"]
          ).map((x) => (
            <option key={x} value={x}>
              {x.toLowerCase().replaceAll("_", " ")}
            </option>
          ))}
        </select>
        <select
          aria-label="Salon type filter"
          className="w-full sm:max-w-44"
          value={kind}
          onChange={(e) => {
            setKind(e.target.value);
            setPage(0);
          }}
        >
          <option value="">All types</option>
          {["BARBER_SHOP", "GENTS", "LADIES", "UNISEX"].map((x) => (
            <option key={x} value={x}>
              {x.toLowerCase()}
            </option>
          ))}
        </select>
      </div>
      <div className="record-list">
        {rows.slice(page * 12, (page + 1) * 12).map((x) => (
          <div className="record-row" key={x.id}>
            <div>
              <h3>{x.name}</h3>
              <p>
                {x.area}, Jabalpur
                {dataMode === "http"
                  ? " · Owner details unavailable"
                  : ` · Owner: ${s.users.find((v) => v.id === x.ownerId)?.name ?? "Unknown"}`}
              </p>
            </div>
            <div className="record-actions">
              <StatusBadge value={lifecycleStatus(x)} />
              <Button variant="outline" size="sm" asChild>
                <Link to={`/admin/approvals/${x.id}`}>Review details</Link>
              </Button>
              {view === "shops" &&
                (dataMode === "mock" || ["ACTIVE", "PAUSED", "SUSPENDED"].includes(x.status)) && (
                  <Confirm
                    title={x.operational === "SUSPENDED" ? "Reactivate salon?" : "Suspend salon?"}
                    description="Suspension removes discovery and new booking access. Existing appointments are not silently cancelled."
                    onConfirm={(reason) =>
                      cmd.mutateAsync({
                        kind: "shopDecision",
                        shopId: x.id,
                        operational: x.operational === "SUSPENDED" ? "ACTIVE" : "SUSPENDED",
                        reason,
                      })
                    }
                  >
                    {x.operational === "SUSPENDED" ? "Reactivate" : "Suspend"}
                  </Confirm>
                )}
            </div>
          </div>
        ))}
      </div>
      {!rows.length && (
        <Empty title="No matching salons" description="Try another search or status filter." />
      )}
      {pageError && (
        <p className="notice-box" role="alert">
          Could not load the next salon page: {pageError}
        </p>
      )}
      <div className="flex justify-between mt-5">
        <Button
          variant="outline"
          size="sm"
          disabled={pageLoading || (page === 0 && !canLoadPreviousServerPage)}
          onClick={() => {
            if (page > 0) setPage((p) => p - 1);
            else void moveServerPage((s.shopPage?.page ?? 1) - 1, true);
          }}
        >
          Previous
        </Button>
        <p className="text-xs text-muted-foreground">
          Server page {(s.shopPage?.page ?? 0) + 1} · page {page + 1} · {rows.length} matches
        </p>
        <Button
          variant="outline"
          size="sm"
          disabled={pageLoading || (!hasLocalNext && !hasServerNext)}
          onClick={() => {
            if (hasLocalNext) setPage((p) => p + 1);
            else void moveServerPage((s.shopPage?.page ?? 0) + 1);
          }}
        >
          {pageLoading ? "Loading…" : "Next"}
        </Button>
      </div>
    </>
  );

  return (
    <Workspace>
      <div className="workspace-header">
        <div>
          <div className="eyebrow">Administrator workspace</div>
          <h1>{names[view]}</h1>
          <p>Platform oversight · Review salon applications, operations, and user access.</p>
        </div>
      </div>
      {/* ===== Screen: Overview ===== */}
      {view === "dashboard" && (
        <>
          <section
            className="dashboard-section dashboard-section--priority"
            aria-labelledby="admin-action-title"
          >
            <div className="flex flex-wrap items-center justify-between gap-3">
              <h2 className="data-title" id="admin-action-title">
                Action centre
              </h2>
              <Link to="/admin/approvals" className="text-primary font-semibold">
                Open approvals
              </Link>
            </div>
            <p className="text-sm text-muted-foreground">
              {isCompleteShopPage(s)
                ? `${pending.length} pending salon approvals`
                : `${pending.length} pending approvals on the loaded salon page; more pages may exist`}
              .
            </p>
            {dataMode === "http" && monitoring.data && (
              <div className="stats mt-4 mb-2" aria-label="Financial exceptions">
                <div className="stat">
                  <p>Refund REVIEW</p>
                  <strong>{monitoring.data.reviewRefunds ?? "Unavailable"}</strong>
                </div>
                <div className="stat">
                  <p>Payment REVIEW</p>
                  <strong>{monitoring.data.paymentReviews ?? "Unavailable"}</strong>
                </div>
                <div className="stat">
                  <p>Failed payments</p>
                  <strong>{monitoring.data.failedPayments ?? "Unavailable"}</strong>
                </div>
                <div className="stat">
                  <p>Failed settlements</p>
                  <strong>{monitoring.data.failedSettlements ?? "Unavailable"}</strong>
                </div>
              </div>
            )}
            {dataMode === "http" && !monitoring.data && (
              <p className="notice-box">
                Financial exception counts are {monitoring.isError ? "unavailable" : "loading"}.
                Open financial review for the full detail and retry controls.
              </p>
            )}
            {dataMode === "http" && monitoring.data && (
              <p className="text-xs text-muted-foreground mb-3">
                Monitoring fetched {new Date(monitoring.dataUpdatedAt).toLocaleString()}. Oldest
                refund REVIEW: {monitoring.data.oldestReviewRefundSeconds ?? "unavailable"} seconds.
              </p>
            )}
            {dataMode === "http" && (
              <Link to="/admin/finance" className="text-primary font-semibold">
                Open financial review
              </Link>
            )}
          </section>
          <section className="dashboard-section" aria-labelledby="admin-health-title">
            <h2 className="data-title" id="admin-health-title">
              Platform health
            </h2>
            {dataMode !== "http" ? (
              <p className="notice-box">Monitoring is unavailable in demo mode.</p>
            ) : monitoring.isPending ? (
              <p role="status">Loading current monitoring status…</p>
            ) : monitoring.isError ? (
              <div className="notice-box" role="alert">
                Monitoring unavailable.{" "}
                <Button variant="outline" onClick={() => void monitoring.refetch()}>
                  Retry
                </Button>
              </div>
            ) : (
              <p className="notice-box">
                Dependency status: <strong>{monitoring.data?.dependencyHealth ?? "Unknown"}</strong>
                . This is the current endpoint response, not an uptime guarantee.
              </p>
            )}
          </section>
          {dataMode === "http" && (
            <>
              <Sessions />
              <details>
                <summary>Review moderation</summary>
                <ReviewList />
              </details>
            </>
          )}
          <div className="stats">
            {[
              {
                label: "Total salons",
                n: hasCapability("shops") ? (s.shopPage?.totalElements ?? s.shops.length) : "—",
              },
              {
                label: "Draft salons",
                n: isCompleteShopPage(s)
                  ? s.shops.filter((x) => lifecycleStatus(x) === "DRAFT").length
                  : "—",
              },
              {
                label: "Active salons",
                n: isCompleteShopPage(s)
                  ? s.shops.filter((x) => lifecycleStatus(x) === "ACTIVE").length
                  : "—",
              },
              {
                label: "Pending approvals",
                n: isCompleteShopPage(s) ? pending.length : "—",
              },
            ].map((x) => (
              <div className="stat" key={x.label}>
                <p>{x.label}</p>
                <strong>{x.n}</strong>
              </div>
            ))}
          </div>
          <div className="two-col">
            <section>
              <h2 className="data-title">Approval queue</h2>
              {pending.map((x) => (
                <div className="record-row mb-3" key={x.id}>
                  <div>
                    <h3>{x.name}</h3>
                    <p>{x.area}</p>
                  </div>
                  <Button asChild variant="outline" size="sm">
                    <Link to={`/admin/approvals/${x.id}`}>Review</Link>
                  </Button>
                </div>
              ))}
              {!pending.length &&
                (s.shopPage?.hasNext ? (
                  <p className="notice-box">
                    No pending applications on this page. More salons are available on later pages.
                  </p>
                ) : (
                  <Empty title="Queue is clear" description="New applications will appear here." />
                ))}
              {dataMode === "http" && s.shopPage?.hasNext && (
                <p className="text-xs text-muted-foreground">
                  The queue continues on subsequent salon pages.
                </p>
              )}
            </section>
            <section>
              <h2 className="data-title">Recent audit actions</h2>
              {hasCapability("audit") ? (
                <ul className="timeline">
                  {(Array.isArray(s.audit) ? s.audit : []).slice(0, 10).map((v, i) => (
                    <li key={i}>{v}</li>
                  ))}
                </ul>
              ) : (
                <p className="notice-box">
                  Audit history is not available from the current backend API.
                </p>
              )}
              <h2 className="data-title">Appointments by status</h2>
              {hasCapability("bookings") ? (
                bookingStatuses.map((status) => (
                  <div className="summary-line" key={status}>
                    <StatusBadge value={status} />
                    <strong>
                      {
                        (Array.isArray(s.bookings) ? s.bookings : []).filter(
                          (b) => b.status === status,
                        ).length
                      }
                    </strong>
                  </div>
                ))
              ) : (
                <p className="notice-box">Appointment analytics are not available yet.</p>
              )}
            </section>
          </div>
        </>
      )}
      {(view === "approvals" || view === "shops") && shopRows}
      {view === "application" &&
        (shop ? (
          <div className="two-col">
            <section>
              <div className="h-60 overflow-hidden rounded mb-5">
                <Photo shop={shop} />
              </div>
              <h2 className="data-title">{shop.name}</h2>
              <div className="flex gap-2 mb-5">
                <StatusBadge value={lifecycleStatus(shop)} />
              </div>
              <p className="notice-box">
                {shop.description}
                <br />
                {shop.address}
                <br />
                {shop.type}
                {dataMode === "http"
                  ? " · Photo gallery unavailable"
                  : ` · ${shop.gallery?.length ?? 1} photo(s)`}
              </p>
              <h3 className="data-title mt-5">Opening hours</h3>
              {dataMode === "mock" ? (
                ["Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"].map(
                  (d, i) => (
                    <div className="summary-line" key={d}>
                      <span>{d}</span>
                      <span>
                        {describeDay((shop.hours ?? defaultWeek(shop.start, shop.end))[i])}
                      </span>
                    </div>
                  ),
                )
              ) : (
                <p className="notice-box">
                  Business hours are not included in the administrator salon API response.
                </p>
              )}
              <h3 className="data-title mt-5">Applicant</h3>
              <p className="text-sm">
                {dataMode === "http"
                  ? "Applicant details are not included in the salon API response."
                  : (s.users.find((x) => x.id === shop.ownerId)?.name ?? "Unknown")}
              </p>
              <h3 className="data-title mt-5">Verification notes</h3>
              <p className="notice-box">
                {dataMode === "http"
                  ? "Verification evidence is not included in the current salon API response."
                  : "No sensitive personal documents submitted. Review based on salon details and photos."}
              </p>
            </section>
            <section>
              <h2 className="data-title">Review decision</h2>
              {lifecycleStatus(shop) === "PENDING" ? (
                <div className="record-actions">
                  <Confirm
                    title="Approve this salon?"
                    description="Active salons appear in public discovery."
                    onConfirm={(reason) => decision("APPROVED", reason)}
                  >
                    Approve
                  </Confirm>
                  {dataMode === "mock" && (
                    <Confirm
                      title="Request changes?"
                      description="Your reason is visible to the owner, who can edit and resubmit."
                      onConfirm={(reason) => decision("CHANGES_REQUESTED", reason)}
                    >
                      Request changes
                    </Confirm>
                  )}
                  <Confirm
                    title="Reject application?"
                    description="The salon will not appear in discovery. Explain the decision to the owner."
                    onConfirm={(reason) => decision("REJECTED", reason)}
                  >
                    Reject
                  </Confirm>
                </div>
              ) : (
                <p className="notice-box">
                  {dataMode === "http"
                    ? "This salon is not awaiting review. Status changes are available only for pending applications."
                    : "This application is no longer pending review."}
                </p>
              )}
              {shop.reason && <p className="notice-box mt-5">Latest reason: {shop.reason}</p>}
              {dataMode === "http" && shop.numericId && (
                <VerificationDocuments key={shop.numericId} shop={shop.numericId} reviewer />
              )}
              <h2 className="data-title mt-8">Decision history</h2>
              {dataMode === "http" &&
              statusHistory.shopId === shop.numericId &&
              statusHistory.status === "loading" ? (
                <p className="notice-box" role="status">
                  Loading status history…
                </p>
              ) : dataMode === "http" &&
                statusHistory.shopId === shop.numericId &&
                statusHistory.status === "error" ? (
                <p className="notice-box" role="alert">
                  Could not load status history: {statusHistory.error}
                </p>
              ) : dataMode === "http" && statusHistory.shopId === shop.numericId ? (
                statusHistory.items.length ? (
                  <ul className="timeline">
                    {statusHistory.items.map((item) => (
                      <li key={item.id}>
                        {item.previousStatus ?? "Created"} → {item.newStatus}
                        {item.reason ? ` · ${item.reason}` : ""}
                        {item.createdAt ? ` · ${formatDate(item.createdAt)}` : ""}
                      </li>
                    ))}
                  </ul>
                ) : (
                  <p className="notice-box">No status history is recorded for this salon.</p>
                )
              ) : Array.isArray(shop.history) && shop.history.length > 0 ? (
                <ul className="timeline">
                  {shop.history.map((v, i) => (
                    <li key={i}>{v.split("|")[1] ?? v}</li>
                  ))}
                </ul>
              ) : (
                <p className="notice-box">Salon status history is not available for this record.</p>
              )}
            </section>
          </div>
        ) : (
          <Empty
            title="Application not found"
            description="Check the approval queue for available applications."
          />
        ))}
      {/* ===== Screen: Users ===== */}
      {view === "users" &&
        (!hasCapability("users") ? (
          <Accounts />
        ) : (
          <>
            <div className="flex flex-wrap gap-3 mb-5">
              <input
                className="form-input w-full sm:max-w-sm"
                aria-label="Search users"
                placeholder="Search name or email"
                value={query}
                onChange={(e) => setQuery(e.target.value)}
              />
              <select
                aria-label="Filter users by role"
                className="w-full sm:max-w-48"
                value={filter}
                onChange={(e) => setFilter(e.target.value)}
              >
                <option value="all">All roles</option>
                {["CUSTOMER", "OWNER", "STAFF", "ADMIN"].map((v) => (
                  <option key={v}>{v}</option>
                ))}
              </select>
            </div>
            <div className="record-list">
              {s.users
                .filter(
                  (x) =>
                    (filter === "all" || x.role === filter) &&
                    `${x.name} ${x.email}`.toLowerCase().includes(query.toLowerCase()),
                )
                .map((x) => (
                  <div className="record-row" key={x.id}>
                    <div>
                      <h3>{x.name}</h3>
                      <p>
                        {x.email} · {x.role.toLowerCase()}
                      </p>
                    </div>
                    <div className="record-actions">
                      <StatusBadge value={x.active ? "ACTIVE" : "SUSPENDED"} />
                      {x.id === u.id ? (
                        <span className="text-xs text-muted-foreground">
                          Your account — protected from self-lockout
                        </span>
                      ) : (
                        <Confirm
                          title={x.active ? "Suspend user?" : "Reactivate user?"}
                          description="This changes account access. Existing appointment records remain."
                          onConfirm={(reason) =>
                            cmd.mutateAsync({
                              kind: "userStatus",
                              id: x.id,
                              active: !x.active,
                              reason,
                            })
                          }
                        >
                          {x.active ? "Suspend" : "Reactivate"}
                        </Confirm>
                      )}
                    </div>
                  </div>
                ))}
            </div>
          </>
        ))}
      {/* ===== Screen: Operations ===== */}
      {view === "operations" && (
        <>
          <div className="tabs-row">
            {["Bookings", "Support tickets", "Reviews"].map((v) => (
              <Button key={v} variant={tab === v ? "default" : "outline"} onClick={() => setTab(v)}>
                {v}
              </Button>
            ))}
          </div>
          {tab === "Bookings" && !hasCapability("bookings") ? (
            <p className="notice-box">
              Booking operations are not available in the current backend module.
            </p>
          ) : (
            tab === "Bookings" && (
              <>
                <div className="flex flex-wrap gap-3 mb-5">
                  <select
                    aria-label="Filter appointments by status"
                    className="w-full sm:max-w-52"
                    value={filter}
                    onChange={(e) => setFilter(e.target.value)}
                  >
                    <option value="all">All statuses</option>
                    {[
                      "AWAITING_APPROVAL",
                      "CONFIRMED",
                      "CHECKED_IN",
                      "IN_SERVICE",
                      "COMPLETED",
                      "CANCELLED",
                      "REJECTED",
                      "NO_SHOW",
                      "EXPIRED",
                    ].map((x) => (
                      <option key={x} value={x}>
                        {x.toLowerCase().replaceAll("_", " ")}
                      </option>
                    ))}
                  </select>
                  <select
                    aria-label="Filter appointments by salon"
                    className="w-full sm:max-w-60"
                    value={kind}
                    onChange={(e) => setKind(e.target.value)}
                  >
                    <option value="">All salons</option>
                    {s.shops.map((x) => (
                      <option key={x.id} value={x.id}>
                        {x.name}
                      </option>
                    ))}
                  </select>
                </div>
                <div className="record-list">
                  {s.bookings
                    .filter(
                      (b) =>
                        (filter === "all" || b.status === filter) &&
                        (!kind || b.shopId === Number(kind)),
                    )
                    .map((b) => (
                      <div className="record-row" key={b.id}>
                        <div>
                          <h3>
                            {s.shops.find((x) => x.id === b.shopId)?.name} · {b.customerName}
                          </h3>
                          <p>
                            {formatDate(b.startAt)} · {formatTime(b.startAt)} · {money(b.total)}
                          </p>
                        </div>
                        <div className="record-actions">
                          <StatusBadge value={b.status} />
                          <Button variant="outline" size="sm" onClick={() => setDetail(b)}>
                            View timeline
                          </Button>
                        </div>
                      </div>
                    ))}
                </div>
                {!s.bookings.length && (
                  <Empty
                    title="No appointments yet"
                    description="Customer bookings and owner walk-ins appear here."
                  />
                )}
              </>
            )
          )}
          {tab === "Support tickets" && !hasCapability("tickets") ? (
            <p className="notice-box">
              Support tickets are not available from the current backend API.
            </p>
          ) : (
            tab === "Support tickets" && (
              <>
                <div className="record-list">
                  {(Array.isArray(s.tickets) ? s.tickets : []).map((t) => (
                    <div className="record-row" key={t.id}>
                      <div>
                        <h3>{t.subject}</h3>
                        <p>{t.description}</p>
                        <p>
                          {s.users.find((x) => x.id === t.userId)?.name} · {t.category}
                          {t.bookingId
                            ? ` · appointment at ${s.shops.find((x) => x.id === s.bookings.find((b) => b.id === t.bookingId)?.shopId)?.name ?? "a salon"}`
                            : ""}
                        </p>
                        {t.resolution && <p className="notice-box mt-3">{t.resolution}</p>}
                      </div>
                      <div className="record-actions">
                        <StatusBadge value={t.status} />
                        {t.status === "OPEN" && (
                          <Confirm
                            title="Resolve support ticket?"
                            description="The resolution note becomes visible in the customer’s ticket history."
                            onConfirm={(resolution) =>
                              cmd.mutateAsync({ kind: "resolveTicket", id: t.id, resolution })
                            }
                          >
                            Resolve
                          </Confirm>
                        )}
                      </div>
                    </div>
                  ))}
                </div>
                {Array.isArray(s.tickets) && !s.tickets.length && (
                  <Empty
                    title="No support tickets"
                    description="Create a ticket from a customer or owner account to test this flow."
                  />
                )}
              </>
            )
          )}
          {tab === "Reviews" && dataMode === "http" ? (
            <ReviewList />
          ) : tab === "Reviews" && !hasCapability("reviews") ? (
            <p className="notice-box">
              Review moderation is not available from the current backend API.
            </p>
          ) : (
            tab === "Reviews" && (
              <div className="record-list">
                {(Array.isArray(s.reviews) ? s.reviews : [])
                  .filter((x) => !x.hidden)
                  .map((r) => (
                    <div className="record-row" key={r.id}>
                      <div>
                        <h3>
                          {r.customerName} · {"★".repeat(r.rating)}
                        </h3>
                        <p>{r.text}</p>
                      </div>
                      <Confirm
                        title="Hide inappropriate review?"
                        description="The review disappears from public listings and the moderation reason is recorded."
                        onConfirm={(reason) =>
                          cmd.mutateAsync({ kind: "moderateReview", id: r.id, reason })
                        }
                      >
                        Moderate
                      </Confirm>
                    </div>
                  ))}
              </div>
            )
          )}
        </>
      )}
      <Modal
        title="Appointment timeline"
        description="Administrator read-only appointment record. No payment is recorded."
        open={!!detail}
        onClose={() => setDetail(null)}
      >
        {detail && (
          <>
            <StatusBadge value={detail.status} />
            <ul className="timeline">
              {detail.history.map((v, i) => (
                <li key={i}>{v.split("|")[1] ?? v}</li>
              ))}
            </ul>
          </>
        )}
      </Modal>
    </Workspace>
  );
}
