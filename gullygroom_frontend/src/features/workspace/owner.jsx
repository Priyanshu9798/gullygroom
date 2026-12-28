import VerificationDocuments from "@/features/media/VerificationDocuments";
import Reputation from "@/Reputation";
import { ReviewList } from "@/ReviewDiscussion";
// The salon owner's area: overview, calendar, walk-ins, services, staff, holidays, reviews, settings and onboarding.

import MediaEditor, { MediaPanel } from "@/features/media/MediaEditor";
import { Checklist } from "@/features/operations/readiness";
import { useQuery } from "@tanstack/react-query";
import { Operations } from "@/features/operations/panels";
import { useRef, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { Button } from "@/components/ui/button";
import {
  Plus,
  Edit,
  ArrowRight,
  ChevronLeft,
  ChevronRight,
  Check,
  Circle,
  CalendarDays,
  Scissors,
  Users,
  Star,
} from "lucide-react";
import { Field, Empty, StatusBadge, Confirm, Modal, Photo } from "@/components/shared/ui";
import { loadOwnerBusinessHours, snapshot, request } from "@/lib/api/client";
import { useStore, useCommand } from "@/lib/api/hooks";
import {
  currentUser,
  availability,
  terminal,
  overlap,
  dayHours,
  defaultWeek,
  describeDay,
  rating,
} from "@/mocks/engine";
import { WeekHoursEditor, GalleryEditor } from "./owner-parts";
import { dayNames, envelope } from "./hours";
import { lazy } from "react";
const BookingsChart = lazy(() => import("./BookingsChart"));
import { dataMode, nextDate, indiaDate, formatDate, formatTime, money } from "@/config/brand";
import { Workspace } from "./layout";
import { visibleBookings } from "./visibleBookings";
import { BookingRow } from "./appointment";

// An empty salon used as the starting point when an owner adds a new one.
const blankShop = (id, ownerId) => ({
  id,
  ownerId,
  name: "",
  type: "UNISEX",
  area: "Wright Town",
  address: "",
  description: "",
  image: "gents",
  approval: "DRAFT",
  operational: "ACTIVE",
  services: [],
  start: 9,
  end: 20,
  autoConfirm: false,
  window: 7,
  notice: 30,
  buffer: 5,
  reason: "",
  history: ["Draft created"],
  hours:
    dataMode === "http"
      ? Array.from({ length: 7 }, () => ({
          open: false,
          start: 9,
          end: 20,
          breakStart: null,
          breakEnd: null,
        }))
      : undefined,
});

import SalonOfferWorkspace from "./SalonOfferWorkspace";

// All owner screens; `view` picks which one is showing.
export function Owner({ view, staffId: propStaffId }) {
  const params = useParams();
  const staffId = propStaffId ?? (params.staffId ? Number(params.staffId) : undefined);

  const s = useStore();
  const cmd = useCommand();

  const [shopId, setShopId] = useState(() =>
    Number(new URLSearchParams(window.location.search).get("shop")),
  );
  const [date, setDate] = useState(nextDate(0));
  const [dayMode, setDayMode] = useState("Day");
  const [filterStaff, setFilterStaff] = useState("");
  const [query, setQuery] = useState("");
  const [serviceCat, setServiceCat] = useState("");
  const [editor, setEditor] = useState(null);
  const [service, setService] = useState(null);
  const [person, setPerson] = useState(null);
  const [draft, setDraft] = useState(null);
  const [step, setStep] = useState(0);
  const [walkServices, setWalkServices] = useState([]);
  const [walkStaff, setWalkStaff] = useState("");
  const [walkTime, setWalkTime] = useState("");
  const [walkName, setWalkName] = useState("");
  const [blockStaff, setBlockStaff] = useState("");
  const [blockReason, setBlockReason] = useState("");
  const [blockEnd, setBlockEnd] = useState(nextDate(1));
  const [saved, setSaved] = useState(false);
  const [saveError, setSaveError] = useState("");
  const [creationUncertain, setCreationUncertain] = useState(false);
  const [blockMode, setBlockMode] = useState("day");
  const [blockFrom, setBlockFrom] = useState("13:00");
  const [blockTo, setBlockTo] = useState("15:00");
  const [blockId, setBlockId] = useState("");
  const [statusFilter, setStatusFilter] = useState("");
  const [stars, setStars] = useState(0);
  const saveInFlight = useRef(false);

  const u = s ? currentUser(s) : null;
  // The dashboard needs only the salon list. Load hours for the selected salon on demand.
  const shops = u ? s.shops.filter((x) => u.shopIds.includes(x.id)) : [];
  const selected = shops.find((x) => x.id === shopId) ?? shops[0];
  const needsHours =
    dataMode === "http" &&
    u?.role === "OWNER" &&
    !!selected?.numericId &&
    (view === "settings"
      ? !["SUSPENDED", "ARCHIVED"].includes(selected.status)
      : view === "approval" &&
        ["DRAFT", "CHANGES_REQUESTED", "REJECTED"].includes(selected.approval));
  const businessHours = useQuery({
    queryKey: ["owner-business-hours", u?.id, selected?.numericId],
    queryFn: ({ signal }) => loadOwnerBusinessHours(selected.numericId, signal),
    enabled: needsHours,
    staleTime: 30_000,
  });
  const salonReferral = useQuery({
    queryKey: ["salon-referral", selected?.numericId],
    enabled: dataMode === "http" && !!selected?.numericId && view === "referrals",
    queryFn: ({ signal }) =>
      request("/owner/shops/" + selected.numericId + "/referrals", { signal }),
  });
  if (!s || !u) return null;
  if (view === "offers" && dataMode === "http")
    return (
      <Workspace>
        {selected ? <SalonOfferWorkspace shop={selected} /> : <p>No salon selected.</p>}
      </Workspace>
    );

  const shop = needsHours ? { ...selected, hours: businessHours.data ?? null } : selected;
  const waitingForHours = needsHours && !businessHours.data;
  const hoursStatus = waitingForHours ? (
    <div className="notice-box" role="status">
      {businessHours.isError ? (
        <>
          Business hours could not be loaded.{" "}
          <Button
            type="button"
            variant="outline"
            size="sm"
            onClick={() => void businessHours.refetch()}
          >
            Retry hours
          </Button>
        </>
      ) : (
        "Loading business hours…"
      )}
    </div>
  ) : null;
  const titles = {
    dashboard: "Business overview",
    calendar: "The appointment book",
    "walk-ins": "A chair for your walk-in",
    services: "Your service menu",
    staff: "The people behind the craft",
    schedule: "Working hours",
    holidays: "Holidays & leave",
    settings: "Make it your salon",
    reviews: "From your customers",
    referrals: "Grow your salon through referrals",
    approval: "Your application",
    onboarding: "Bring your salon online",
  };

  const bookings = visibleBookings(s).filter((b) => b.shopId === shop?.id);
  const today = bookings
    .filter((b) => indiaDate(new Date(b.startAt)) === indiaDate())
    .sort((a, b) => new Date(a.startAt).getTime() - new Date(b.startAt).getTime());
  const team = s.staff.filter((x) => x.shopId === shop?.id);
  const activeStaff = team.filter((x) => x.active);
  const menu = shop?.services ?? [];
  const menuCategories = [...new Set(menu.map((v) => v.category))];

  const value =
    draft ??
    (view === "onboarding" ? blankShop(Math.max(0, ...s.shops.map((x) => x.id)) + 1, u.id) : shop);

  const update = (patch) => {
    if (value) {
      setDraft({ ...value, ...patch });
      setSaved(false);
    }
  };

  const saveShop = async (submit = false) => {
    if (!value || saveInFlight.current || creationUncertain) return;
    if (!value.name.trim() || !value.address.trim() || !value.area?.trim()) {
      setSaveError("Enter the salon name, locality and street address before saving.");
      return;
    }
    if (dataMode === "http" && !/^[0-9]{6}$/.test(value.pincode ?? value.postalCode ?? "")) {
      setSaveError("Enter a valid 6-digit pincode before saving this salon.");
      return;
    }
    if (submit && !value.hours?.some((day) => day.open)) {
      setSaveError("Set opening hours for at least one day before submitting.");
      return;
    }
    if (
      !onboarding &&
      step === 3 &&
      value.policy?.revision === 0 &&
      !window.confirm(
        (value.policy.legacy || "") +
          " Review and adopt the displayed effective rules for new bookings?",
      )
    )
      return;
    saveInFlight.current = true;
    setSaveError("");
    let createRequestStarted = false;
    let createdShopId = value.numericId ?? null;
    try {
      const result = await cmd.mutateAsync({
        kind: "saveShop",
        submit,
        persistPolicy: !onboarding && step === 3,
        persistHours: onboarding || step === 2,
        shop: {
          ...value,
          policy: value.policy
            ? {
                ...value.policy,
                reconcile: true,
                maxAdvanceDays: value.window,
                minAdvanceMinutes: value.notice,
                cleanupBufferMinutes: value.buffer,
              }
            : null,
        },
        onCreateStarted: () => {
          createRequestStarted = true;
        },
        onCreated: (created) => {
          createdShopId = created.numericId;
          setDraft((current) => ({
            ...created,
            ...current,
            id: created.id,
            numericId: created.numericId,
          }));
          setShopId(created.id);
        },
      });
      setShopId(result?.shopId ?? value.id);
      if (result?.shopId) {
        const persisted = snapshot().shops.find((item) => item.id === result.shopId);
        setDraft(
          onboarding
            ? {
                ...value,
                ...persisted,
                id: result.shopId,
                numericId: result.shopId,
                hours: value.hours,
              }
            : null,
        );
      }
      setSaved(true);
    } catch (error) {
      if (
        createRequestStarted &&
        !createdShopId &&
        (error.status == null || error.status >= 500 || error.status === 408)
      ) {
        setCreationUncertain(true);
        setSaveError(
          "The server response was interrupted, so the draft may have been created. Reload your workspace before trying again to avoid a duplicate.",
        );
      } else {
        setSaveError(error.message);
      }
    } finally {
      saveInFlight.current = false;
    }
  };

  const slots = shop
    ? availability(s, shop.id, walkServices, date, walkStaff ? Number(walkStaff) : null)
    : [];

  const blocks = s.blocks.filter((x) => x.shopId === shop?.id);
  const blockStart =
    blockMode === "day" ? `${date}T00:00:00+05:30` : `${date}T${blockFrom}:00+05:30`;
  const blockFinish =
    blockMode === "day" ? `${blockEnd}T23:59:00+05:30` : `${date}T${blockTo}:00+05:30`;

  const shift = (d, by) =>
    indiaDate(new Date(new Date(`${d}T12:00:00+05:30`).getTime() + by * 86400000));

  const conflicts = bookings.filter(
    (b) =>
      !terminal.includes(b.status) &&
      (!blockStaff || b.staffId === Number(blockStaff)) &&
      overlap(blockStart, blockFinish, b.startAt, b.occupiedEnd),
  );

  const openService = (v) => {
    setService(
      v ?? {
        id: Date.now(),
        name: "",
        category: "Haircut",
        description: "",
        price: 25000,
        minutes: 30,
        active: true,
      },
    );
    setEditor("service");
  };

  const openStaff = (v) => {
    if (shop) {
      setPerson(
        v ?? {
          id: Date.now(),
          shopId: shop.id,
          name: "",
          serviceIds: [],
          active: true,
          start: shop.start,
          end: shop.end,
        },
      );
      setEditor("staff");
    }
  };

  const onboarding = view === "onboarding";
  const sec = (o, tab) => (onboarding ? step === o : step === tab);

  const shopForm = value ? (
    <form
      className="form-grid content-narrow"
      onSubmit={async (e) => {
        e.preventDefault();
        if (onboarding && step < 5) {
          setStep((v) => v + 1);
          return;
        }
        await saveShop(onboarding);
      }}
    >
      {onboarding ? (
        <div className="wizard-steps">
          {["Business", "Location", "Photos", "Hours", "Verification", "Review"].map((v, i) => (
            <span key={v} className={step === i ? "active" : ""}>
              <b>{i + 1}</b>
              {v}
            </span>
          ))}
        </div>
      ) : (
        <div className="tabs-row" role="tablist" aria-label="Settings sections">
          {["Profile", "Photos", "Hours", "Booking rules"].map((v, i) => (
            <Button
              type="button"
              role="tab"
              aria-selected={step === i}
              key={v}
              variant={step === i ? "default" : "outline"}
              onClick={() => setStep(i)}
            >
              {v}
            </Button>
          ))}
        </div>
      )}
      {sec(0, 0) && (
        <>
          <Field label="Salon name">
            <input
              className="form-input"
              required
              value={value.name}
              onChange={(e) => update({ name: e.target.value })}
            />
          </Field>
          <Field label="Salon type">
            <select
              className="form-input"
              value={value.type}
              onChange={(e) => update({ type: e.target.value })}
            >
              {(dataMode === "http"
                ? ["BARBER_SHOP", "GENTS", "LADIES", "UNISEX"]
                : ["GENTS", "LADIES", "UNISEX"]
              ).map((x) => (
                <option key={x}>{x}</option>
              ))}
            </select>
          </Field>
          <Field label="About your salon">
            <textarea
              className="form-input"
              value={value.description}
              onChange={(e) => update({ description: e.target.value })}
            />
          </Field>
          <Field label="Public contact number (optional)" hint="Shown on your salon page.">
            <input
              className="form-input"
              type="tel"
              value={value.phone ?? ""}
              onChange={(e) => update({ phone: e.target.value })}
            />
          </Field>
        </>
      )}
      {sec(1, 0) && (
        <>
          <Field label="City">
            <input className="form-input" disabled value="Jabalpur" />
          </Field>
          <Field label="Area">
            <select
              className="form-input"
              required
              value={value.area}
              onChange={(e) => update({ area: e.target.value })}
            >
              {!value.area && <option value="">Select locality</option>}
              {["Wright Town", "Vijay Nagar", "Napier Town", "Civil Lines", "Gorakhpur"].map(
                (x) => (
                  <option key={x}>{x}</option>
                ),
              )}
            </select>
          </Field>
          <Field label="Street address">
            <input
              className="form-input"
              required
              value={value.address}
              onChange={(e) => update({ address: e.target.value })}
            />
          </Field>
          <Field label={dataMode === "http" ? "Pincode" : "Pincode (optional)"}>
            <input
              className="form-input"
              inputMode="numeric"
              pattern="[0-9]{6}"
              title="Enter a 6-digit pincode"
              required={dataMode === "http"}
              value={value.pincode ?? ""}
              onChange={(e) => update({ pincode: e.target.value })}
            />
          </Field>
        </>
      )}
      {sec(2, 1) &&
        (dataMode === "http" ? (
          <p className="notice-box" role="status">
            Manage cover and gallery photos from your salon dashboard after saving.
          </p>
        ) : (
          <GalleryEditor shop={value} onChange={(gallery) => update({ gallery })} />
        ))}
      {sec(3, 2) &&
        (value.hours ? (
          <WeekHoursEditor
            label="Opening hours"
            value={value.hours}
            base={value}
            onChange={(hours) => update({ hours, ...envelope(hours, value) })}
          />
        ) : (
          <p className="notice-box" role="status">
            Business hours could not be loaded. Retry the workspace before editing or saving hours.
          </p>
        ))}
      {sec(3, 3) && dataMode === "http" && !value.policy && (
        <p className="notice-box">Booking policy settings are unavailable for this salon.</p>
      )}
      {sec(3, 3) && (dataMode === "mock" || !!value.policy) && (
        <>
          <div className="two-col">
            <Field label="Booking window (days)" hint="Up to 90 days.">
              <input
                className="form-input"
                type="number"
                min={1}
                max={dataMode === "http" ? 90 : 15}
                value={value.window}
                onChange={(e) => update({ window: Number(e.target.value) })}
              />
            </Field>
            <Field label="Minimum notice (minutes)" hint="0 to 1440 minutes.">
              <input
                className="form-input"
                type="number"
                min={dataMode === "http" ? 0 : 15}
                max={1440}
                value={value.notice}
                onChange={(e) => update({ notice: Number(e.target.value) })}
              />
            </Field>
          </div>
          <Field
            label="Cleaning buffer (minutes)"
            hint="Minimum for the visit. Longer service buffers take precedence."
          >
            <input
              className="form-input"
              type="number"
              min={0}
              value={value.buffer}
              onChange={(e) => update({ buffer: Number(e.target.value) })}
            />
          </Field>
          {dataMode === "http" ? (
            <p className="notice-box">
              {value.policy?.legacy} Effective walk-ins{" "}
              {value.policy?.walkInsAccepted ? "allowed" : "disabled"}, groups{" "}
              {value.policy?.groupBookingAccepted ? "allowed" : "disabled"}. Online token and salon
              balance apply. Free cancellation before start. Manage manual or automatic approval on
              the dashboard. Online booking also requires a ready salon.
            </p>
          ) : (
            <label className="filter-option">
              <input
                type="checkbox"
                checked={value.autoConfirm}
                onChange={(e) => update({ autoConfirm: e.target.checked })}
              />
              Automatically confirm available appointments
            </label>
          )}
        </>
      )}
      {onboarding && step === 4 && (
        <>
          <h2 className="data-title">Verification</h2>
          <p className="notice-box">
            No identity documents are required in this step. Photos are optional. Check the
            dashboard for upload availability.
          </p>
          <label className="filter-option">
            <input type="checkbox" required />I confirm the salon details are accurate.
          </label>
        </>
      )}
      {onboarding && step === 5 && (
        <>
          <h2 className="data-title">{value.name}</h2>
          <div className="h-40 overflow-hidden rounded">
            <Photo shop={value} />
          </div>
          <p className="notice-box">
            {value.address}
            {value.pincode ? ` · ${value.pincode}` : ""}
            <br />
            {value.type}
            {dataMode === "http"
              ? " · Manage photos on dashboard"
              : ` · ${value.gallery?.length ?? 1} photo(s)`}
            <br />
            Booking window: {value.window} days
            <br />
            Admin approval is required before public discovery.
          </p>
          {value.hours ? (
            dayNames.map((d, i) => (
              <div className="summary-line" key={d}>
                <span>{d}</span>
                <span>{describeDay(value.hours[i])}</span>
              </div>
            ))
          ) : (
            <p className="notice-box">Business hours could not be loaded for review.</p>
          )}
        </>
      )}
      <div className="flex flex-wrap gap-3">
        {onboarding && step > 0 && (
          <Button type="button" variant="outline" onClick={() => setStep((v) => v - 1)}>
            Back
          </Button>
        )}
        <Button
          disabled={
            cmd.isPending ||
            (onboarding && value.status === "PENDING") ||
            creationUncertain ||
            (onboarding && step === 5 && !value.hours?.some((day) => day.open))
          }
        >
          {!onboarding ? "Save settings" : step === 5 ? "Submit application" : "Continue"}
          <ArrowRight />
        </Button>
        {onboarding && (
          <Button
            type="button"
            variant="outline"
            disabled={
              value.status === "PENDING" ||
              !value.name ||
              !value.address ||
              cmd.isPending ||
              creationUncertain
            }
            onClick={() => void saveShop()}
          >
            Save draft
          </Button>
        )}
      </div>
      {saveError && (
        <p className="notice-box" role="alert">
          {saveError}
        </p>
      )}
      {draft && !saved && (
        <p className="notice-box" role="status">
          You have unsaved changes.
        </p>
      )}
      {saved && (
        <p className="notice-box" role="status">
          {onboarding
            ? value.status === "PENDING"
              ? "Application submitted for review."
              : "Draft saved. You can return from your dashboard."
            : "Settings saved."}
        </p>
      )}
      {dataMode === "http" && onboarding && saved && value.numericId && (
        <div className="notice-box">
          <p>
            Approval publishes your salon. Set up the people, services and hours customers can book.
          </p>
          <Link className="underline" to={"/owner/readiness?shop=" + value.numericId}>
            Choose who takes appointments
          </Link>
        </div>
      )}
      {!onboarding && value.approval === "APPROVED" && (
        <p className="text-xs text-muted-foreground">
          Changes to an approved salon apply straight away.
        </p>
      )}
    </form>
  ) : null;

  const calRows = bookings
    .filter(
      (b) =>
        (!filterStaff || b.staffId === Number(filterStaff)) &&
        (!statusFilter || b.status === statusFilter) &&
        (dayMode === "Day"
          ? indiaDate(new Date(b.startAt)) === date
          : indiaDate(new Date(b.startAt)) >= date &&
            indiaDate(new Date(b.startAt)) <= shift(date, 6)),
    )
    .sort((a, b) => a.startAt.localeCompare(b.startAt));

  const checklist = shop
    ? [
        { name: "Describe your salon", done: !!shop.description.trim() },
        { name: "Set opening hours", done: !!shop.hours },
        { name: "Add at least one service", done: menu.some((x) => x.active) },
        {
          name: "Add a team member with service skills",
          done: activeStaff.some((x) => x.serviceIds.length > 0),
        },
        { name: "Get marketplace approval", done: shop.approval === "APPROVED" },
      ]
    : [];

  const editBlock = (b) => {
    const d = indiaDate(new Date(b.startAt));
    const hm = (iso) =>
      new Intl.DateTimeFormat("en-GB", {
        timeZone: "Asia/Kolkata",
        hour: "2-digit",
        minute: "2-digit",
        hourCycle: "h23",
      }).format(new Date(iso));
    const full = hm(b.startAt) === "00:00" && hm(b.endAt) === "23:59";
    setBlockId(b.id);
    setDate(d);
    setBlockEnd(indiaDate(new Date(b.endAt)));
    setBlockMode(full ? "day" : "range");
    if (!full) {
      setBlockFrom(hm(b.startAt));
      setBlockTo(hm(b.endAt));
    }
    setBlockStaff(b.staffId ? String(b.staffId) : "");
    setBlockReason(b.reason);
    setSaved(false);
  };

  const shopReviews = s.reviews.filter((x) => x.shopId === shop?.id && !x.hidden);
  const focus = view === "schedule" ? team.find((x) => x.id === staffId) : undefined;
  const filteredServices = menu.filter(
    (v) =>
      v.name.toLowerCase().includes(query.toLowerCase()) &&
      (!serviceCat || v.category === serviceCat),
  );

  if (
    dataMode === "http" &&
    ["services", "staff", "schedule", "holidays", "chairs", "readiness"].includes(view)
  ) {
    return <Operations key={view} view={view} shops={shops} staffId={staffId} />;
  }
  if (dataMode === "http" && view === "reviews")
    return (
      <Workspace>
        <h1>Salon reviews</h1>
        {!shops.length && <p>No salons yet.</p>}
        {shops.map((item) => (
          <section key={item.id}>
            <h2>{item.name}</h2>
            <ReviewList shop={item.id} />
          </section>
        ))}
      </Workspace>
    );
  if (view === "referrals" && dataMode === "http")
    return (
      <Workspace>
        <section className="notice-box" aria-labelledby="salon-referral-title">
          <h1 id="salon-referral-title" className="font-semibold">
            Salon referrals · {selected?.name ?? "Your salon"}
          </h1>
          {salonReferral.isLoading ? (
            <p role="status">Loading referral eligibility…</p>
          ) : salonReferral.isError ? (
            <p role="alert">
              Referral details unavailable.{" "}
              <button type="button" onClick={() => salonReferral.refetch()}>
                Retry
              </button>
            </p>
          ) : salonReferral.data ? (
            <div className="mt-2">
              <p>
                Completed eligible bookings: {salonReferral.data.eligibleReferrals}. Referred salons
                qualify after 10 genuine completed bookings.
              </p>
              <p>
                Reward terms{" "}
                {salonReferral.data.rewardConfigured
                  ? "are configured by the platform"
                  : "await approved configuration"}
                .
              </p>
              <output className="font-mono font-semibold">{salonReferral.data.code}</output>
            </div>
          ) : (
            <p>Select a salon to view its referral code.</p>
          )}
        </section>
      </Workspace>
    );
  if (dataMode === "http" && ["calendar", "walk-ins"].includes(view)) {
    return (
      <Workspace>
        <div className="workspace-header">
          <div>
            <div className="eyebrow">Salon owner workspace</div>
            <h1>{titles[view]}</h1>
          </div>
        </div>
        <p className="notice-box">Appointments and walk-ins are unavailable.</p>
      </Workspace>
    );
  }

  if (dataMode === "http" && view === "dashboard") {
    return (
      <Workspace>
        <div className="workspace-header">
          <div>
            <div className="eyebrow">Salon owner workspace</div>
            <h1>{titles[view]}</h1>
            <p>{shop ? shop.name : "Start by adding your first salon."}</p>
          </div>
        </div>
        {shops.length > 0 && (
          <ul className="mb-5">
            {shops.map((item) => (
              <li key={item.id} className="summary-line">
                <Link to={"/owner/settings?shop=" + item.id}>
                  {item.name} #{item.id}
                </Link>
                <Link to={"/owner/approval?shop=" + item.id}>
                  {item.status || "Status unavailable"}
                </Link>
              </li>
            ))}
          </ul>
        )}
        {shop ? (
          <section className="dashboard-hero-card">
            <div className="dashboard-hero-main">
              <div className="dashboard-hero-thumb">
                <Photo shop={shop} />
              </div>
              <div className="min-w-0 flex-1">
                <div className="flex flex-wrap items-center gap-2 mb-1.5">
                  <StatusBadge value={shop.status} />
                </div>
                <h2 className="text-lg font-bold leading-tight">{shop.name}</h2>
                <p className="text-xs text-muted-foreground mt-1">
                  {shop.area}, Jabalpur · {shop.type?.toLowerCase()} salon
                </p>
              </div>
            </div>
            <Button asChild>
              <Link to="/owner/settings">Manage salon details</Link>
            </Button>
          </section>
        ) : (
          <Empty
            title="Your first salon starts here"
            description="Create a draft and submit it for the administrator to review."
            action={
              <Button asChild>
                <Link to="/owner/onboarding">Add a salon</Link>
              </Button>
            }
          />
        )}
        {shops.map((item) => (
          <div key={item.id}>
            <Checklist shop={item} />
            <Reputation shop={item} />
            <Link to="/owner/reviews">Respond to salon reviews</Link>
          </div>
        ))}
        {shops.map((shop) => (
          <MediaPanel label={"Manage photos · " + shop.name} key={"media" + shop.id}>
            <MediaEditor title="Choose salon cover" kind="COVER" shop={shop.id} target={shop.id} />
            <MediaEditor title="Salon gallery" kind="GALLERY" shop={shop.id} target={shop.id} />
          </MediaPanel>
        ))}
        {dataMode === "http" &&
          shops.map((shop) => (
            <details key={"docs" + shop.id}>
              <summary>Verification · {shop.name}</summary>
              <VerificationDocuments shop={shop.id} />
            </details>
          ))}
        <p className="notice-box mt-5">
          <Link className="font-semibold text-primary" to="/owner/readiness">
            Check operational readiness
          </Link>{" "}
          · Manage staff, services and chairs before enabling appointments.
        </p>
      </Workspace>
    );
  }

  return (
    <Workspace>
      <div className="workspace-header">
        <div>
          <div className="eyebrow">Salon owner workspace</div>
          <h1>{titles[view]}</h1>
          <p>
            {view === "onboarding"
              ? "A new salon draft, ready for review."
              : shop
                ? `${shop.name} · ${formatDate(new Date().toISOString())}`
                : "Start by adding your first salon."}
          </p>
        </div>
        {shops.length > 0 && view !== "onboarding" && (
          <select
            aria-label="Current salon"
            value={shop?.id ?? ""}
            onChange={(e) => {
              setShopId(Number(e.target.value));
              setDraft(null);
              setWalkServices([]);
              setWalkTime("");
              setSaved(false);
            }}
          >
            {shops.map((x) => (
              <option key={x.id} value={x.id}>
                {x.name}
              </option>
            ))}
          </select>
        )}
      </div>
      {!shop && view !== "onboarding" ? (
        <Empty
          title="Your first salon starts here"
          description="Create a draft and submit it for the administrator to review."
          action={
            <Button asChild>
              <Link to="/owner/onboarding">Add a salon</Link>
            </Button>
          }
        />
      ) : (
        <>
          {/* ===== Screen: Overview ===== */}
          {view === "dashboard" &&
            shop &&
            (() => {
              const shopRating = rating(s, shop.id);
              const pendingRequests = bookings.filter((x) => x.status === "AWAITING_APPROVAL");
              const todayActive = today.filter(
                (x) => !["CANCELLED", "REJECTED", "NO_SHOW", "EXPIRED"].includes(x.status),
              );
              const projectedTodayValue = todayActive.reduce((a, b) => a + b.total, 0);
              const completedTodayValue = today
                .filter((x) => x.status === "COMPLETED")
                .reduce((a, b) => a + b.total, 0);
              const activeMenuCount = menu.filter((x) => x.active).length;

              return (
                <>
                  <section className="dashboard-hero-card" aria-label="Salon summary">
                    <div className="dashboard-hero-main">
                      <div className="dashboard-hero-thumb">
                        <Photo shop={shop} />
                      </div>
                      <div className="min-w-0 flex-1">
                        <div className="flex flex-wrap items-center gap-2 mb-1.5">
                          <StatusBadge value={shop.approval} />
                          <StatusBadge value={shop.operational} />
                          {shopRating.average && (
                            <span className="dashboard-rating-pill tabular-nums">
                              <Star size={12} className="fill-current" />
                              {shopRating.average} ({shopRating.count})
                            </span>
                          )}
                        </div>
                        <h2 className="text-lg font-bold leading-tight truncate">{shop.name}</h2>
                        <p className="text-xs text-muted-foreground mt-1">
                          {shop.area}, Jabalpur · {shop.type.toLowerCase()} salon ·{" "}
                          {activeMenuCount} services · {activeStaff.length} active staff
                        </p>
                      </div>
                    </div>
                    <div className="record-actions">
                      <Button
                        variant="outline"
                        onClick={() =>
                          cmd.mutate({
                            kind: "shopDecision",
                            shopId: shop.id,
                            operational: shop.operational === "PAUSED" ? "ACTIVE" : "PAUSED",
                            reason: "Owner operational update",
                          })
                        }
                        disabled={shop.operational === "SUSPENDED"}
                      >
                        {shop.operational === "PAUSED" ? "Resume bookings" : "Pause bookings"}
                      </Button>
                      <Button asChild>
                        <Link to="/owner/walk-ins">
                          <Plus />
                          Add walk-in
                        </Link>
                      </Button>
                    </div>
                  </section>

                  <div className="stats dashboard-stats">
                    <div className="stat">
                      <p>Today’s appointments</p>
                      <strong className="tabular-nums">{today.length}</strong>
                      <span className="stat-sub">
                        {today.filter((x) => x.status === "COMPLETED").length} completed today
                      </span>
                    </div>
                    <div className={`stat ${pendingRequests.length > 0 ? "stat-highlight" : ""}`}>
                      <p>Awaiting approval</p>
                      <strong className="tabular-nums">{pendingRequests.length}</strong>
                      <span className="stat-sub">
                        {pendingRequests.length ? "15-min hold active" : "All caught up"}
                      </span>
                    </div>
                    <div className="stat">
                      <p>Estimated today</p>
                      <strong className="tabular-nums">{money(projectedTodayValue)}</strong>
                      <span className="stat-sub tabular-nums">
                        {money(completedTodayValue)} completed
                      </span>
                    </div>
                    <div className="stat">
                      <p>Salon rating</p>
                      <strong className="tabular-nums">
                        {shopRating.average ? `${shopRating.average} ★` : "New"}
                      </strong>
                      <span className="stat-sub tabular-nums">
                        {shopRating.count} verified reviews
                      </span>
                    </div>
                  </div>

                  <section
                    className="dashboard-section dashboard-section--priority"
                    aria-label="Pending actions and today's schedule"
                  >
                    <h2 className="data-title">Requires your attention</h2>
                    {pendingRequests.length ? (
                      pendingRequests.map((b) => (
                        <div key={b.id} className="mb-2">
                          <BookingRow booking={b} state={s} />
                          <div className="flex justify-end gap-2 bg-card px-4 py-2 border-x border-b border-border rounded-b">
                            <Button
                              size="sm"
                              disabled={cmd.isPending}
                              onClick={() =>
                                void cmd.mutateAsync({
                                  kind: "transition",
                                  bookingId: b.id,
                                  status: "CONFIRMED",
                                })
                              }
                            >
                              <Check size={14} />
                              Quick accept
                            </Button>
                          </div>
                        </div>
                      ))
                    ) : (
                      <Empty
                        title="No pending requests"
                        description="Customer requests will appear here. Pending requests reserve capacity for 15 minutes."
                      />
                    )}
                    <h2 className="data-title mt-8">Today’s appointment book</h2>
                    {today.length ? (
                      today.map((b) => <BookingRow key={b.id} booking={b} state={s} />)
                    ) : (
                      <Empty
                        title="A little room in your day"
                        description="No appointments scheduled for today."
                      />
                    )}
                  </section>
                  <div className="dashboard-quick-grid" aria-label="Quick salon actions">
                    <Link to="/owner/calendar" className="dashboard-quick-tile">
                      <span className="dashboard-quick-icon">
                        <CalendarDays size={16} />
                      </span>
                      <div>
                        <strong>Appointment book</strong>
                        <span>Day &amp; week schedule</span>
                      </div>
                      <ArrowRight size={14} className="text-muted-foreground ml-auto" />
                    </Link>
                    <Link to="/owner/walk-ins" className="dashboard-quick-tile">
                      <span className="dashboard-quick-icon">
                        <Plus size={16} />
                      </span>
                      <div>
                        <strong>Seat a walk-in</strong>
                        <span>Book guest at counter</span>
                      </div>
                      <ArrowRight size={14} className="text-muted-foreground ml-auto" />
                    </Link>
                    <Link to="/owner/services" className="dashboard-quick-tile">
                      <span className="dashboard-quick-icon">
                        <Scissors size={16} />
                      </span>
                      <div>
                        <strong>Service menu</strong>
                        <span>{activeMenuCount} active treatments</span>
                      </div>
                      <ArrowRight size={14} className="text-muted-foreground ml-auto" />
                    </Link>
                    <Link to="/owner/staff" className="dashboard-quick-tile">
                      <span className="dashboard-quick-icon">
                        <Users size={16} />
                      </span>
                      <div>
                        <strong>Team roster</strong>
                        <span>{activeStaff.length} stylists available</span>
                      </div>
                      <ArrowRight size={14} className="text-muted-foreground ml-auto" />
                    </Link>
                  </div>

                  {checklist.some((x) => !x.done) && (
                    <>
                      <h2 className="data-title">Getting set up</h2>
                      <ul className="checklist">
                        {checklist.map((x) => (
                          <li key={x.name}>
                            {x.done ? (
                              <Check size={15} aria-hidden />
                            ) : (
                              <Circle size={15} aria-hidden />
                            )}
                            <span>
                              {x.name} — {x.done ? "done" : "to do"}
                            </span>
                          </li>
                        ))}
                      </ul>
                    </>
                  )}
                  <h2 className="data-title">Appointments in the next 7 days</h2>
                  <BookingsChart bookings={bookings} />
                  <h2 className="data-title mt-8">Upcoming appointments</h2>
                  {bookings
                    .filter(
                      (x) =>
                        !terminal.includes(x.status) &&
                        indiaDate(new Date(x.startAt)) !== indiaDate(),
                    )
                    .map((b) => (
                      <BookingRow key={b.id} booking={b} state={s} />
                    ))}
                  <p className="text-xs text-muted-foreground mt-4">
                    Service value is an estimate, not verified revenue or recorded payment.
                  </p>
                </>
              );
            })()}
          {/* ===== Screen: Calendar ===== */}
          {view === "calendar" && (
            <>
              <div className="flex flex-wrap gap-3 mb-6">
                <div className="tabs-row mb-0">
                  {["Day", "Week"].map((x) => (
                    <Button
                      key={x}
                      variant={dayMode === x ? "default" : "outline"}
                      onClick={() => setDayMode(x)}
                    >
                      {x}
                    </Button>
                  ))}
                </div>
                <Button
                  variant="outline"
                  aria-label={dayMode === "Day" ? "Previous day" : "Previous week"}
                  onClick={() => setDate(shift(date, dayMode === "Day" ? -1 : -7))}
                >
                  <ChevronLeft />
                </Button>
                <input
                  aria-label="Calendar date"
                  type="date"
                  className="form-input w-full sm:max-w-44"
                  value={date}
                  onChange={(e) => setDate(e.target.value)}
                />
                <Button
                  variant="outline"
                  aria-label={dayMode === "Day" ? "Next day" : "Next week"}
                  onClick={() => setDate(shift(date, dayMode === "Day" ? 1 : 7))}
                >
                  <ChevronRight />
                </Button>
                <Button
                  variant={date === nextDate(0) ? "default" : "outline"}
                  onClick={() => setDate(nextDate(0))}
                >
                  Today
                </Button>
                <select
                  aria-label="Filter calendar staff"
                  className="w-full sm:max-w-48"
                  value={filterStaff}
                  onChange={(e) => setFilterStaff(e.target.value)}
                >
                  <option value="">All staff</option>
                  {team.map((x) => (
                    <option key={x.id} value={x.id}>
                      {x.name}
                    </option>
                  ))}
                </select>
                <select
                  aria-label="Filter calendar status"
                  className="w-full sm:max-w-48"
                  value={statusFilter}
                  onChange={(e) => setStatusFilter(e.target.value)}
                >
                  <option value="">All statuses</option>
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
              </div>
              <p className="text-xs text-muted-foreground mb-4">
                {dayMode === "Day"
                  ? formatDate(`${date}T12:00:00+05:30`)
                  : `${formatDate(`${date}T12:00:00+05:30`)} – ${formatDate(`${shift(date, 6)}T12:00:00+05:30`)}`}{" "}
                · {shop ? describeDay(dayHours(shop, date)) : ""} · {calRows.length} appointment(s)
              </p>
              {calRows.map((b) => (
                <BookingRow key={b.id} booking={b} state={s} />
              ))}
              {s.blocks
                .filter(
                  (x) =>
                    x.shopId === shop?.id &&
                    x.status === "APPROVED" &&
                    overlap(
                      `${date}T00:00:00+05:30`,
                      `${shift(date, dayMode === "Day" ? 0 : 6)}T23:59:00+05:30`,
                      x.startAt,
                      x.endAt,
                    ),
                )
                .map((x) => (
                  <p className="notice-box mb-3" key={x.id}>
                    Blocked: {x.reason} ·{" "}
                    {team.find((v) => v.id === x.staffId)?.name ?? "Whole salon"} ·{" "}
                    {formatDate(x.startAt)} {formatTime(x.startAt)} – {formatDate(x.endAt)}{" "}
                    {formatTime(x.endAt)}
                  </p>
                ))}
              {!calRows.length && (
                <Empty
                  title="An open appointment book"
                  description="No appointments match this date and these filters. Online appointments and walk-ins share the same calendar."
                />
              )}
            </>
          )}
          {/* ===== Screen: Walk-ins ===== */}
          {view === "walk-ins" && shop && (
            <form
              className="form-grid content-narrow"
              onSubmit={async (e) => {
                e.preventDefault();
                try {
                  await cmd.mutateAsync({
                    kind: "book",
                    shopId: shop.id,
                    serviceIds: walkServices,
                    staffId: walkStaff ? Number(walkStaff) : null,
                    startAt: walkTime,
                    intent: crypto.randomUUID(),
                    walkIn: walkName,
                  });
                  setWalkTime("");
                  setSaved(true);
                } catch {
                  /* Error toast. */
                }
              }}
            >
              <h2 className="data-title">Choose services</h2>
              {menu
                .filter((x) => x.active)
                .map((v) => (
                  <label className="filter-option" key={v.id}>
                    <input
                      type="checkbox"
                      checked={walkServices.includes(v.id)}
                      onChange={(e) => {
                        setWalkServices((a) =>
                          e.target.checked ? [...a, v.id] : a.filter((x) => x !== v.id),
                        );
                        setWalkTime("");
                      }}
                    />
                    {v.name} · {money(v.price)} · {v.minutes} min
                  </label>
                ))}
              <Field label="Team member">
                <select
                  className="form-input"
                  value={walkStaff}
                  onChange={(e) => {
                    setWalkStaff(e.target.value);
                    setWalkTime("");
                  }}
                >
                  <option value="">Any eligible staff</option>
                  {activeStaff
                    .filter((x) => walkServices.every((v) => x.serviceIds.includes(v)))
                    .map((x) => (
                      <option key={x.id} value={x.id}>
                        {x.name}
                      </option>
                    ))}
                </select>
              </Field>
              <Field label="Date">
                <input
                  className="form-input"
                  type="date"
                  min={nextDate(0)}
                  max={nextDate(shop.window - 1)}
                  value={date}
                  onChange={(e) => {
                    setDate(e.target.value);
                    setWalkTime("");
                  }}
                />
              </Field>
              <Field label="Available start time">
                <select
                  className="form-input"
                  required
                  value={walkTime}
                  onChange={(e) => setWalkTime(e.target.value)}
                >
                  <option value="">Choose a time</option>
                  {slots.map((x) => (
                    <option key={x.startAt} value={x.startAt}>
                      {formatTime(x.startAt)}
                    </option>
                  ))}
                </select>
              </Field>
              <Field label="Guest label (optional)">
                <input
                  className="form-input"
                  value={walkName}
                  onChange={(e) => setWalkName(e.target.value)}
                  placeholder="Walk-in guest"
                />
              </Field>
              <div className="notice-box">
                {money(
                  menu.filter((x) => walkServices.includes(x.id)).reduce((a, v) => a + v.price, 0),
                )}{" "}
                ·{" "}
                {menu.filter((x) => walkServices.includes(x.id)).reduce((a, v) => a + v.minutes, 0)}{" "}
                min. The same staff capacity and cleaning buffer apply to online appointments.
              </div>
              <Button disabled={!walkServices.length || !walkTime || cmd.isPending}>
                Create walk-in appointment
              </Button>
              {saved && (
                <p className="notice-box">
                  Walk-in saved. It is now in your calendar and staff agenda.
                </p>
              )}
            </form>
          )}
          {/* ===== Screen: Services ===== */}
          {view === "services" && (
            <>
              <div className="flex flex-wrap justify-between gap-3 mb-5">
                <div className="flex flex-wrap gap-3 flex-1">
                  <input
                    className="form-input w-full sm:max-w-sm"
                    aria-label="Search services"
                    placeholder="Search your service menu"
                    value={query}
                    onChange={(e) => setQuery(e.target.value)}
                  />
                  {menuCategories.length > 1 && (
                    <select
                      aria-label="Filter services by category"
                      className="w-full sm:max-w-48"
                      value={serviceCat}
                      onChange={(e) => setServiceCat(e.target.value)}
                    >
                      <option value="">All categories</option>
                      {menuCategories.map((c) => (
                        <option key={c} value={c}>
                          {c}
                        </option>
                      ))}
                    </select>
                  )}
                </div>
                <Button onClick={() => openService()}>
                  <Plus />
                  Add service
                </Button>
              </div>
              <div className="record-list">
                {filteredServices.map((v) => (
                  <div className="record-row" key={v.id}>
                    <div>
                      <h3>{v.name}</h3>
                      <p>
                        {v.category} · {money(v.price)} · {v.minutes} min ·{" "}
                        {team.filter((x) => x.serviceIds.includes(v.id) && x.active).length}{" "}
                        assigned staff
                      </p>
                    </div>
                    <div className="record-actions">
                      <StatusBadge value={v.active ? "ACTIVE" : "Inactive"} />
                      <Button variant="outline" size="sm" onClick={() => openService(v)}>
                        <Edit />
                        Edit
                      </Button>
                      <Confirm
                        title={v.active ? "Deactivate service?" : "Reactivate service?"}
                        description="Historical booking prices and durations remain unchanged."
                        onConfirm={() =>
                          cmd.mutateAsync({
                            kind: "saveService",
                            shopId: shop?.id ?? 0,
                            service: { ...v, active: !v.active },
                          })
                        }
                      >
                        {v.active ? "Deactivate" : "Reactivate"}
                      </Confirm>
                    </div>
                  </div>
                ))}
              </div>
              {!filteredServices.length && (
                <Empty
                  title={menu.length ? "No matching services" : "Build your menu"}
                  description={
                    menu.length
                      ? "Try clearing your search or category filter."
                      : "Add your first service and assign staff to make it bookable."
                  }
                />
              )}
            </>
          )}
          {/* ===== Screen: Staff ===== */}
          {(view === "staff" || view === "schedule") && (
            <>
              <div className="flex flex-wrap justify-between gap-3 mb-5">
                <input
                  className="form-input w-full sm:max-w-sm"
                  aria-label="Search staff"
                  placeholder="Search your team"
                  value={query}
                  onChange={(e) => setQuery(e.target.value)}
                />
                <Button onClick={() => openStaff()} className="min-h-[44px]">
                  <Plus />
                  Invite or add staff
                </Button>
              </div>
              <div className="record-list">
                {team
                  .filter(
                    (v) =>
                      (!staffId || v.id === staffId) &&
                      v.name.toLowerCase().includes(query.toLowerCase()),
                  )
                  .map((st) => (
                    <div className="record-row" key={st.id}>
                      <div>
                        <h3>{st.name}</h3>
                        <p>
                          Today: {describeDay(dayHours(st, indiaDate()))} · {st.serviceIds.length}{" "}
                          service skills{st.email ? ` · ${st.email}` : ""} ·{" "}
                          {today.filter((b) => b.staffId === st.id).length} appointments today
                        </p>
                      </div>
                      <div className="record-actions">
                        <StatusBadge value={st.active ? "ACTIVE" : "Inactive"} />
                        <Button variant="outline" size="sm" onClick={() => openStaff(st)}>
                          Edit hours &amp; skills
                        </Button>
                        <Button variant="link" size="sm" asChild>
                          <Link to={`/owner/staff/${st.id}/schedule`}>Schedule</Link>
                        </Button>
                        <Confirm
                          title={st.active ? "Deactivate staff?" : "Reactivate staff?"}
                          description="Existing appointments are not moved or cancelled. Resolve those separately."
                          onConfirm={() =>
                            cmd.mutateAsync({
                              kind: "saveStaff",
                              staff: { ...st, active: !st.active },
                            })
                          }
                        >
                          {st.active ? "Deactivate" : "Reactivate"}
                        </Confirm>
                      </div>
                    </div>
                  ))}
              </div>
              {focus && (
                <div className="two-col mt-8">
                  <section>
                    <h2 className="data-title">{focus.name}’s working week</h2>
                    {dayNames.map((d, i) => (
                      <div className="summary-line" key={d}>
                        <span>{d}</span>
                        <span>
                          {describeDay((focus.hours ?? defaultWeek(focus.start, focus.end))[i])}
                        </span>
                      </div>
                    ))}
                    <div className="record-actions mt-4">
                      <Button variant="outline" size="sm" onClick={() => openStaff(focus)}>
                        Edit hours, breaks &amp; skills
                      </Button>
                      <Button variant="link" size="sm" asChild>
                        <Link to="/owner/holidays">Add leave</Link>
                      </Button>
                      <Button variant="link" size="sm" asChild>
                        <Link to="/owner/staff">All staff</Link>
                      </Button>
                    </div>
                    <h2 className="data-title mt-8">Leave and time blocks</h2>
                    {blocks
                      .filter((b) => b.staffId === focus.id || b.staffId === null)
                      .map((b) => (
                        <div className="record-row mb-3" key={b.id}>
                          <div>
                            <h3>{b.reason}</h3>
                            <p>
                              {formatDate(b.startAt)} {formatTime(b.startAt)} –{" "}
                              {formatDate(b.endAt)} {formatTime(b.endAt)} ·{" "}
                              {b.staffId ? focus.name : "Whole salon"}
                            </p>
                          </div>
                          <StatusBadge value={b.status} />
                        </div>
                      ))}
                    {!blocks.some((b) => b.staffId === focus.id || b.staffId === null) && (
                      <Empty
                        title="No leave recorded"
                        description="Leave and holidays for this team member appear here."
                      />
                    )}
                  </section>
                  <section>
                    <h2 className="data-title">Upcoming appointments</h2>
                    {bookings
                      .filter((b) => b.staffId === focus.id && !terminal.includes(b.status))
                      .map((b) => (
                        <BookingRow key={b.id} booking={b} state={s} />
                      ))}
                    {!bookings.some(
                      (b) => b.staffId === focus.id && !terminal.includes(b.status),
                    ) && (
                      <Empty
                        title="Nothing booked yet"
                        description="Appointments assigned to this team member appear here."
                      />
                    )}
                  </section>
                </div>
              )}
              <p className="notice-box mt-5">
                Adding a staff email creates a staff login account with default password Demo123! in
                local demo mode.
              </p>
            </>
          )}
          {/* ===== Screen: Holidays and leave ===== */}
          {view === "holidays" && shop && (
            <div className="two-col">
              <form
                className="form-grid self-start"
                onSubmit={async (e) => {
                  e.preventDefault();
                  try {
                    await cmd.mutateAsync({
                      kind: "block",
                      block: {
                        id: blockId || crypto.randomUUID(),
                        shopId: shop.id,
                        staffId: blockStaff ? Number(blockStaff) : null,
                        startAt: blockStart,
                        endAt: blockFinish,
                        reason: blockReason,
                        status: "APPROVED",
                      },
                    });
                    setBlockReason("");
                    setBlockId("");
                    setSaved(true);
                  } catch {
                    /* Error toast. */
                  }
                }}
              >
                <h2 className="data-title">
                  {blockId ? "Edit this block" : "Add a holiday or time block"}
                </h2>
                <div className="tabs-row mb-0">
                  {[
                    ["day", "Full days"],
                    ["range", "Part of a day"],
                  ].map(([k, v]) => (
                    <Button
                      type="button"
                      key={k}
                      variant={blockMode === k ? "default" : "outline"}
                      onClick={() => setBlockMode(k)}
                    >
                      {v}
                    </Button>
                  ))}
                </div>
                <Field label="Applies to">
                  <select
                    className="form-input"
                    value={blockStaff}
                    onChange={(e) => setBlockStaff(e.target.value)}
                  >
                    <option value="">Entire salon</option>
                    {team.map((x) => (
                      <option key={x.id} value={x.id}>
                        {x.name}
                      </option>
                    ))}
                  </select>
                </Field>
                <Field label={blockMode === "day" ? "From date" : "Date"}>
                  <input
                    className="form-input"
                    type="date"
                    required
                    value={date}
                    onChange={(e) => setDate(e.target.value)}
                  />
                </Field>
                {blockMode === "day" ? (
                  <Field label="Through date">
                    <input
                      className="form-input"
                      type="date"
                      min={date}
                      required
                      value={blockEnd}
                      onChange={(e) => setBlockEnd(e.target.value)}
                    />
                  </Field>
                ) : (
                  <div className="two-col">
                    <Field label="From time">
                      <input
                        className="form-input"
                        type="time"
                        required
                        value={blockFrom}
                        onChange={(e) => setBlockFrom(e.target.value)}
                      />
                    </Field>
                    <Field label="To time">
                      <input
                        className="form-input"
                        type="time"
                        required
                        value={blockTo}
                        onChange={(e) => setBlockTo(e.target.value)}
                      />
                    </Field>
                  </div>
                )}
                <Field label="Reason">
                  <input
                    className="form-input"
                    required
                    value={blockReason}
                    onChange={(e) => setBlockReason(e.target.value)}
                  />
                </Field>
                <p className="notice-box">
                  {conflicts.length} appointment conflict(s).{" "}
                  {conflicts.length
                    ? "Cancel or reschedule conflicting appointments before applying."
                    : "No overlapping appointments in the selected interval."}
                </p>
                {conflicts.map((b) => (
                  <BookingRow booking={b} state={s} key={b.id} />
                ))}
                <div className="flex flex-wrap gap-3">
                  <Button disabled={!!conflicts.length || cmd.isPending}>
                    {blockId ? "Save changes" : "Apply block"}
                  </Button>
                  {blockId && (
                    <Button
                      type="button"
                      variant="outline"
                      onClick={() => {
                        setBlockId("");
                        setBlockReason("");
                      }}
                    >
                      Cancel editing
                    </Button>
                  )}
                </div>
                {saved && (
                  <p className="notice-box" role="status">
                    Unavailability saved.
                  </p>
                )}
              </form>
              <section>
                <h2 className="data-title">Blocks &amp; staff leave requests</h2>
                <div className="record-list">
                  {[...blocks]
                    .sort((a, b) => a.startAt.localeCompare(b.startAt))
                    .map((b) => (
                      <div className="record-row" key={b.id}>
                        <div>
                          <h3>{b.reason}</h3>
                          <p>
                            {formatDate(b.startAt)} {formatTime(b.startAt)} – {formatDate(b.endAt)}{" "}
                            {formatTime(b.endAt)} ·{" "}
                            {team.find((x) => x.id === b.staffId)?.name ?? "Whole salon"}
                          </p>
                          <StatusBadge value={b.status} />
                        </div>
                        <div className="record-actions">
                          {b.status === "PENDING" && (
                            <>
                              <Confirm
                                title="Approve leave?"
                                description="Approval is blocked if active appointments overlap."
                                onConfirm={() =>
                                  cmd.mutateAsync({
                                    kind: "blockDecision",
                                    id: b.id,
                                    status: "APPROVED",
                                  })
                                }
                              >
                                Approve
                              </Confirm>
                              <Confirm
                                title="Reject leave?"
                                description="The request will be marked rejected."
                                onConfirm={() =>
                                  cmd.mutateAsync({
                                    kind: "blockDecision",
                                    id: b.id,
                                    status: "REJECTED",
                                  })
                                }
                              >
                                Reject
                              </Confirm>
                            </>
                          )}
                          {b.status === "APPROVED" && (
                            <Button variant="outline" size="sm" onClick={() => editBlock(b)}>
                              <Edit />
                              Edit
                            </Button>
                          )}
                          <Confirm
                            title="Remove this block?"
                            description="The time becomes bookable again. Existing appointments are not changed."
                            onConfirm={() => cmd.mutateAsync({ kind: "removeBlock", id: b.id })}
                          >
                            Remove
                          </Confirm>
                        </div>
                      </div>
                    ))}
                </div>
                {!blocks.length && (
                  <Empty
                    title="No time blocks"
                    description="Add a holiday or review staff leave here."
                  />
                )}
              </section>
            </div>
          )}
          {/* ===== Screen: Shop settings ===== */}
          {view === "settings" && shop && (
            <>
              <div className="flex flex-wrap items-center gap-3 mb-6">
                <StatusBadge value={shop.operational} />
                {dataMode === "mock" || ["ACTIVE", "PAUSED"].includes(shop.status) ? (
                  <Confirm
                    title={shop.operational === "PAUSED" ? "Resume bookings?" : "Pause bookings?"}
                    description="Existing appointments remain in the calendar. This only affects new bookings."
                    onConfirm={(reason) =>
                      cmd.mutateAsync({
                        kind: "shopDecision",
                        shopId: shop.id,
                        operational: shop.operational === "PAUSED" ? "ACTIVE" : "PAUSED",
                        reason,
                      })
                    }
                  >
                    {shop.operational === "PAUSED" ? "Resume" : "Pause"}
                  </Confirm>
                ) : (
                  <p className="text-xs text-muted-foreground">
                    Pause and resume are available for active salons.
                  </p>
                )}
                {(dataMode === "mock" || (shop.slug && shop.status === "ACTIVE")) && (
                  <Button variant="link" asChild>
                    <Link to={`/shops/${shop.slug ?? shop.id}`}>Public preview</Link>
                  </Button>
                )}
              </div>
              {["SUSPENDED", "ARCHIVED"].includes(shop.status) ? (
                <p className="notice-box">This salon cannot be edited in its current status.</p>
              ) : (
                (hoursStatus ?? shopForm)
              )}
              <p className="text-xs text-muted-foreground mt-5">
                Need help with your salon?{" "}
                <Link className="text-primary font-semibold" to="/owner/support">
                  Contact support
                </Link>
              </p>
            </>
          )}
          {view === "onboarding" && shopForm}
          {/* ===== Screen: Approval status ===== */}
          {view === "approval" && shop && (
            <div className="content-narrow">
              <StatusBadge value={shop.approval} />
              <h2 className="data-title mt-5">{shop.name}</h2>
              {hoursStatus}
              {!waitingForHours &&
                dataMode === "http" &&
                ["DRAFT", "REJECTED"].includes(shop.status) &&
                (!shop.address || !shop.hours?.some((day) => day.open)) && (
                  <p className="notice-box">
                    Save an address and at least one open day before submitting.
                  </p>
                )}
              {shop.reason && <p className="notice-box">Administrator note: {shop.reason}</p>}
              {Array.isArray(shop.history) && shop.history.length > 0 ? (
                <ul className="timeline">
                  {shop.history.map((h, i) => (
                    <li key={i}>{h.split("|")[1] ?? h}</li>
                  ))}
                </ul>
              ) : (
                <p className="notice-box">Status history is not available from the current API.</p>
              )}
              {["DRAFT", "CHANGES_REQUESTED", "REJECTED"].includes(shop.approval) && (
                <div className="flex flex-wrap gap-3">
                  <Button asChild variant="outline">
                    <Link to={"/owner/settings?shop=" + shop.id}>Edit application</Link>
                  </Button>
                  <Button
                    disabled={
                      cmd.isPending ||
                      (dataMode === "http" &&
                        (!shop.address || !shop.hours?.some((day) => day.open)))
                    }
                    onClick={() =>
                      cmd.mutate({
                        kind: "shopDecision",
                        shopId: shop.id,
                        approval: "PENDING",
                        reason: "Owner resubmitted corrections",
                      })
                    }
                  >
                    Submit for review
                  </Button>
                </div>
              )}
              <p className="text-xs text-muted-foreground mt-5">
                Approval is a marketplace review, not government certification.
              </p>
            </div>
          )}
          {/* ===== Screen: Reviews ===== */}
          {view === "reviews" && (
            <>
              <div className="flex flex-wrap items-center justify-between gap-3 mb-5">
                <p className="text-sm">
                  {shop ? (rating(s, shop.id).average?.toFixed(1) ?? "No rating yet") : ""} ·{" "}
                  {shopReviews.length} review(s)
                </p>
                <select
                  aria-label="Filter reviews by rating"
                  className="max-w-48"
                  value={stars}
                  onChange={(e) => setStars(Number(e.target.value))}
                >
                  <option value={0}>All ratings</option>
                  {[5, 4, 3, 2, 1].map((v) => (
                    <option key={v} value={v}>
                      {v} stars
                    </option>
                  ))}
                </select>
              </div>
              {shopReviews
                .filter((r) => !stars || r.rating === stars)
                .map((r) => (
                  <div className="record-row mb-3" key={r.id}>
                    <div>
                      <h3>
                        {r.customerName} · {"★".repeat(r.rating)}
                        <span className="sr-only"> {r.rating} out of 5</span>
                      </h3>
                      <p>{r.text}</p>
                      <p>{formatDate(r.date)}</p>
                    </div>
                    <Confirm
                      title="Report review?"
                      description="Creates a support ticket for administrator review. The review is not hidden automatically."
                      onConfirm={(reason) =>
                        cmd.mutateAsync({
                          kind: "ticket",
                          category: "Review report",
                          subject: `Review report: ${r.customerName}, ${formatDate(r.date)}`,
                          description: `${reason}\n\nReported review: “${r.text}”`,
                        })
                      }
                    >
                      Report
                    </Confirm>
                  </div>
                ))}
              {!shopReviews.some((r) => !stars || r.rating === stars) && (
                <Empty
                  title={shopReviews.length ? "No reviews with this rating" : "No reviews yet"}
                  description="Completed customer appointments can receive reviews."
                />
              )}
            </>
          )}
        </>
      )}
      <Modal
        title={editor === "service" ? "Your service details" : "Your team member"}
        description={
          editor === "service"
            ? "Prices and durations on existing bookings remain unchanged."
            : "Manage working hours, breaks, and assigned services."
        }
        open={!!editor}
        onClose={() => setEditor(null)}
      >
        {editor === "service" && service && shop && (
          <form
            className="form-grid"
            onSubmit={async (e) => {
              e.preventDefault();
              try {
                await cmd.mutateAsync({ kind: "saveService", shopId: shop.id, service });
                setEditor(null);
              } catch {
                /* Error toast. */
              }
            }}
          >
            <Field label="Service name">
              <input
                className="form-input"
                required
                value={service.name}
                onChange={(e) => setService({ ...service, name: e.target.value })}
              />
            </Field>
            <Field label="Category">
              <select
                className="form-input"
                value={service.category}
                onChange={(e) => setService({ ...service, category: e.target.value })}
              >
                {[
                  "Haircut",
                  "Beard",
                  "Hair color",
                  "Facial",
                  "Spa",
                  "Women's grooming",
                  "Bridal/Makeup",
                ].map((x) => (
                  <option key={x}>{x}</option>
                ))}
              </select>
            </Field>
            <Field label="Description">
              <textarea
                className="form-input"
                value={service.description}
                onChange={(e) => setService({ ...service, description: e.target.value })}
              />
            </Field>
            <div className="two-col">
              <Field label="Price (INR)">
                <input
                  className="form-input"
                  type="number"
                  min={1}
                  step={1}
                  required
                  value={service.price / 100}
                  onChange={(e) =>
                    setService({ ...service, price: Math.round(Number(e.target.value) * 100) })
                  }
                />
              </Field>
              <Field label="Duration (minutes)">
                <input
                  className="form-input"
                  type="number"
                  min={5}
                  step={5}
                  required
                  value={service.minutes}
                  onChange={(e) => setService({ ...service, minutes: Number(e.target.value) })}
                />
              </Field>
            </div>
            <p className="text-xs text-muted-foreground">
              Assign this service from Staff → Edit hours &amp; skills after saving.
            </p>
            <Button disabled={cmd.isPending}>Save service</Button>
          </form>
        )}
        {editor === "staff" && person && (
          <form
            className="form-grid"
            onSubmit={async (e) => {
              e.preventDefault();
              try {
                await cmd.mutateAsync({ kind: "saveStaff", staff: person });
                setEditor(null);
              } catch {
                /* Error toast. */
              }
            }}
          >
            <Field label="Display name">
              <input
                className="form-input"
                required
                value={person.name}
                onChange={(e) => setPerson({ ...person, name: e.target.value })}
              />
            </Field>
            <Field
              label="Email for a staff invitation (optional)"
              hint="Creates a staff sign-in with the password Demo123! in demo mode."
            >
              <input
                className="form-input"
                type="email"
                disabled={s.users.some((x) => x.staffId === person.id)}
                value={person.email ?? s.users.find((x) => x.staffId === person.id)?.email ?? ""}
                onChange={(e) => {
                  const { email: _old, ...rest } = person;
                  setPerson(e.target.value ? { ...rest, email: e.target.value } : rest);
                }}
              />
            </Field>
            <WeekHoursEditor
              label={`Working hours (salon: ${shop?.start ?? 0}:00–${shop?.end ?? 24}:00)`}
              value={person.hours}
              base={person}
              onChange={(hours) => setPerson({ ...person, hours, ...envelope(hours, person) })}
            />
            <h3 className="text-xs font-semibold">Assigned services</h3>
            {menu
              .filter((x) => x.active)
              .map((v) => (
                <label className="filter-option" key={v.id}>
                  <input
                    type="checkbox"
                    checked={person.serviceIds.includes(v.id)}
                    onChange={(e) =>
                      setPerson({
                        ...person,
                        serviceIds: e.target.checked
                          ? [...person.serviceIds, v.id]
                          : person.serviceIds.filter((x) => x !== v.id),
                      })
                    }
                  />
                  {v.name}
                </label>
              ))}
            <Button disabled={cmd.isPending}>Save staff record</Button>
          </form>
        )}
      </Modal>
    </Workspace>
  );
}
