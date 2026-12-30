import { VisitReview } from "./VisitReview";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Scissors } from "lucide-react";
import WalkIn from "./WalkIn";
import { useEffect, useRef, useState } from "react";
import { useSearchParams, Link, useNavigate, useParams, useLocation } from "react-router-dom";
import { request } from "@/lib/api/client";

const post = (path, body = {}, signal) =>
  request("/visits" + path, { method: "POST", body: JSON.stringify(body), signal });
const when = (value) =>
  new Date(value).toLocaleString("en-IN", {
    timeZone: "Asia/Kolkata",
    dateStyle: "medium",
    timeStyle: "short",
  }) + " IST";
const button =
  "rounded-xl bg-primary px-4 py-2 text-primary-foreground font-semibold disabled:opacity-50";
const card = "grid gap-3 rounded-2xl border border-stone-200 bg-white p-5 shadow-sm";
const labels = {
  REQUESTED: "Waiting for owner",
  PAY: "Approved · payment due",
  CONFIRMED: "Confirmed",
  DONE: "Completed",
  CANCELLED: "Cancelled",
  EXPIRED: "Expired",
  DECLINED: "Declined",
};

const customerStatus = {
  REQUESTED: ["Appointment request submitted", "Awaiting salon approval."],
  PAY: ["Complete your payment", "Your appointment is held until the server deadline."],
  CONFIRMED: ["Appointment confirmed", "Your booking is confirmed."],
  EXPIRED: ["Appointment hold expired", "Choose another available time to book again."],
  DECLINED: ["Appointment request declined", "This request was not approved."],
  CANCELLED: ["Appointment cancelled", "Check the refund status below if you paid online."],
  CHECKED_IN: ["Checked in", "Your visit has started at the salon."],
  IN_PROGRESS: ["Service in progress", "Your appointment is underway."],
  DONE: ["Appointment completed", "Your visit is complete."],
  NO_SHOW: ["Marked as no-show", "View the appointment details below."],
};

export function CancellationPolicyNotice({ slug }) {
  const policy = useQuery({
    queryKey: ["customer-cancellation-policy", slug],
    queryFn: ({ signal }) =>
      request("/visits/cancellation-policy?slug=" + encodeURIComponent(slug), {
        signal,
        cache: "no-store",
      }),
    staleTime: 0,
  });
  const terms = policy.data;
  const available =
    Number.isSafeInteger(terms?.freeBeforeMinutes) &&
    terms.freeBeforeMinutes >= 0 &&
    Number.isSafeInteger(terms?.lateDeductionPaise) &&
    terms.lateDeductionPaise >= 0 &&
    Number.isSafeInteger(terms?.revision);
  return (
    <section
      className="rounded-xl border border-stone-200 bg-stone-50 p-4"
      aria-label="Cancellation policy"
    >
      <h2 className="font-semibold">Cancellation policy</h2>
      {policy.isPending && <p role="status">Loading the salon's current policy…</p>}
      {(policy.isError || (policy.isSuccess && !available)) && (
        <p role="alert">
          Current cancellation terms are unavailable. Check again before requesting.
          <button type="button" className="ml-2 underline" onClick={() => policy.refetch()}>
            Retry
          </button>
        </p>
      )}
      {available && (
        <>
          <p>
            Free cancellation applies at least {terms.freeBeforeMinutes} minutes before the
            appointment starts.
          </p>
          <p>
            After that window, the current policy's late-cancellation deduction is ₹
            {(terms.lateDeductionPaise / 100).toFixed(2)}.
          </p>
          <p className="text-sm text-stone-600">
            These are policy terms, not a refund quote. Any actual refund is calculated by the
            server when cancellation is processed. Policy revision {terms.revision}.
          </p>
        </>
      )}
    </section>
  );
}

async function checkout() {
  if (window.Razorpay) return;
  await new Promise((resolve, reject) => {
    const script = document.createElement("script");
    script.src = "https://checkout.razorpay.com/v1/checkout.js";
    script.onload = resolve;
    script.onerror = () => reject(new Error("Checkout unavailable. Please retry."));
    document.head.appendChild(script);
  });
}

function Readiness({ shop }) {
  const [issues, setIssues] = useState(null);
  useEffect(() => {
    const abort = new AbortController();
    request("/visits/readiness/" + shop, { signal: abort.signal })
      .then(setIssues)
      .catch(() => {
        if (!abort.signal.aborted) setIssues(["Could not check readiness."]);
      });
    return () => abort.abort();
  }, [shop]);
  return (
    <div role="status">
      {!issues ? (
        "Checking configuration…"
      ) : issues.length ? (
        <>
          <strong>Online booking needs attention</strong>
          {issues.map((issue) => (
            <p key={issue}>{issue}</p>
          ))}
        </>
      ) : (
        "Booking configured · times depend on daily availability"
      )}
    </div>
  );
}
export default function Visits({ book = false, owner = false, staff = false }) {
  const { shopId } = useParams();
  const [search] = useSearchParams();
  return (
    <VisitScreen
      key={book ? shopId + "?" + search : shopId}
      book={book}
      owner={owner}
      staff={staff}
    />
  );
}

function VisitScreen({ book, owner, staff }) {
  const { shopId, bookingId } = useParams();
  const location = useLocation();
  const go = useNavigate();
  const queries = useQueryClient();
  const [page, setPage] = useState(0);
  const [query, setQuery] = useState("");
  const [day, setDay] = useState("");
  const [status, setStatus] = useState("");
  const [now, setNow] = useState(Date.now);
  useEffect(() => {
    if (book) return;
    const timer = setInterval(() => {
      if (!document.hidden) setNow(Date.now());
    }, 10000);
    return () => clearInterval(timer);
  }, [book]);
  const [data, setData] = useState(null);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [revision, reload] = useState(0);
  const [params] = useSearchParams();
  const [requested] = useState(() =>
    (params.get("services") || "")
      .split(",")
      .map(Number)
      .filter(Number.isSafeInteger)
      .filter((n) => n > 0),
  );
  const wanted = requested[0];
  const preferred = Number(params.get("staff"));
  const repeat = params.has("repeat");
  const [composition, setComposition] = useState(!repeat);
  const [warning, setWarning] = useState("");
  const [choice, select] = useState(null);
  const [unavailable, setUnavailable] = useState([]);
  const [missing, setMissing] = useState([]);
  const [notes, setNotes] = useState("");
  const [guests, setGuests] = useState([]);
  const [groupMode, setGroupMode] = useState(false);
  const [parallel, setParallel] = useState(false);
  const [preview, setPreview] = useState(null);
  const [move, setMove] = useState(null);
  const [date, setDate] = useState("");
  const [mode, setMode] = useState(preferred || repeat ? "" : "AUTO");
  const [extra, setExtra] = useState([]);
  const [slots, setSlots] = useState(null);
  const [review, setReview] = useState(null);
  // The connected booking draft remains owned by this screen across visual steps.
  const [bookingStep, setBookingStep] = useState(() =>
    book && location.pathname.endsWith("/slot") && requested.length ? 1 : 0,
  );
  const availabilityRequest = useRef(null);
  useEffect(() => () => availabilityRequest.current?.abort(), []);
  const [offerCode, setOfferCode] = useState("");
  const [salonOfferCode, setSalonOfferCode] = useState("");
  function invalidateAvailability() {
    availabilityRequest.current?.abort();
    availabilityRequest.current = null;
    setSlots(null);
    setReview(null);
  }
  useEffect(() => {
    const controller = new AbortController();
    let live = true;
    const url = book
      ? "/visits/options?slug=" + encodeURIComponent(shopId)
      : "/visits?owner=" +
        owner +
        "&staff=" +
        staff +
        (bookingId
          ? "&visit=" + encodeURIComponent(bookingId)
          : page || query || status || day
            ? "&" + new URLSearchParams({ page, search: query, status, day })
            : "");
    async function load() {
      try {
        const result = await request(url, { cache: "no-store", signal: controller.signal });
        if (live && book) {
          if (!Array.isArray(result?.offers) || !Array.isArray(result.missing))
            throw new Error("Booking details were not returned. Please retry.");
          const compatible = result.offers.filter(
            (offer) =>
              (!wanted || offer.service === wanted) &&
              requested.every((service) =>
                result.offers.some(
                  (item) => item.staff === offer.staff && item.service === service,
                ),
              ),
          );
          if (requested.length && !compatible.length) {
            select(-1);
            setExtra([]);
            setBookingStep(0);
            setWarning("The previous services are unavailable together. Choose a new selection.");
          } else {
            if (wanted) setExtra(requested.slice(1));
            if (preferred && compatible.some((item) => item.staff === preferred)) {
              setBarber(preferred);
              if (!wanted) select(compatible.find((item) => item.staff === preferred).service);
            } else if (preferred) {
              setWarning(
                "Your previous barber is unavailable for this selection. Choose another barber or preference.",
              );
            }
          }
          setUnavailable(result.unavailable ?? []);
          setData(result.offers);
          setMissing(result.missing);
        } else if (live) setData(result);
      } catch (e) {
        if (live)
          setError(
            book && [401, 403].includes(e.status)
              ? "Sign in with a customer account to book."
              : e.status >= 500 ||
                  ["NETWORK_ERROR", "REQUEST_TIMEOUT"].includes(e.code) ||
                  e instanceof TypeError
                ? "Booking server unavailable. Please retry."
                : e.message,
          );
      }
    }
    load();
    const changed = () => {
      if (!book) reload((n) => n + 1);
    };
    window.addEventListener("appointments-changed", changed);
    return () => {
      live = false;
      controller.abort();
      window.removeEventListener("appointments-changed", changed);
    };
  }, [
    book,
    shopId,
    bookingId,
    owner,
    staff,
    revision,
    page,
    query,
    status,
    day,
    requested,
    preferred,
    wanted,
  ]);

  async function run(fn) {
    if (busy) return;
    setBusy(true);
    setError("");
    try {
      await fn();
      window.dispatchEvent(new Event("appointment-action"));
    } catch (e) {
      if (book && e.status === 409) {
        invalidateAvailability();
        setBookingStep(1);
        setError("That slot is no longer available. Find times again.");
        reload((n) => n + 1);
      } else setError(e.message || "Please refresh and try again.");
    } finally {
      setBusy(false);
      if (!book) reload((n) => n + 1);
    }
  }
  const groupKey = JSON.stringify([guests, parallel, review?.id, notes]);
  const groupQuote = preview?.key === groupKey ? preview : null;
  // Pricing is supplied by the booking API; never derive an authoritative amount in the browser.
  const reviewPricing = review?.pricing ?? null;
  const dateKey = (value) =>
    new Date(value).toLocaleDateString("sv-SE", { timeZone: "Asia/Kolkata" });
  const rows = data?.rows;
  const currentRows = Array.isArray(rows) ? rows : [];
  const todayRows = currentRows
    .filter((visit) => dateKey(visit.starts) === dateKey(now))
    .sort((a, b) => Date.parse(a.starts) - Date.parse(b.starts));
  const nextOnPage = [...currentRows]
    .filter(
      (visit) =>
        Date.parse(visit.starts) >= Date.now() &&
        !["DONE", "CANCELLED", "EXPIRED", "DECLINED", "NO_SHOW"].includes(visit.state),
    )
    .sort((a, b) => Date.parse(a.starts) - Date.parse(b.starts))[0];
  const pendingOnPage = currentRows.filter((visit) => visit.state === "REQUESTED");
  const offers = book && Array.isArray(data) ? data : [];
  const services = [...new Map(offers.map((x) => [x.service, x])).values()];
  const selected = choice ?? (wanted || services[0]?.service);
  const [barber, setBarber] = useState(0);
  const option = services.find((x) => x.service === selected);
  const [availableSalonOffers, setAvailableSalonOffers] = useState([]);
  useEffect(() => {
    if (!book || !option?.shop) return;
    const controller = new AbortController();
    request(`/shops/${option.shop}/offers`, { signal: controller.signal })
      .then((offers) => setAvailableSalonOffers(Array.isArray(offers) ? offers : []))
      .catch(() => {
        if (!controller.signal.aborted) setAvailableSalonOffers([]);
      });
    return () => controller.abort();
  }, [book, option?.shop]);
  const team = offers.filter(
    (x) =>
      x.service === selected &&
      extra.every((id) => offers.some((y) => y.staff === x.staff && y.service === id)),
  );
  function resetSelection() {
    invalidateAvailability();
    setGuests([]);
    setBarber(0);
    if (preferred || repeat) setMode("");
    if (repeat) setComposition(false);
  }

  async function check() {
    const { shop, service } = option;
    const staff = barber;
    const pick = {
      staff,
      chair: 0,
      shop,
      services: [service, ...extra],
      mode: staff ? "SPECIFIC" : mode,
      offerCode: offerCode.trim() || null,
      salonOfferCode: salonOfferCode.trim() || null,
    };
    invalidateAvailability();
    const controller = new AbortController();
    availabilityRequest.current = controller;
    try {
      const returnedSlots = await post("/slots", { pick, date }, controller.signal);
      if (!controller.signal.aborted && availabilityRequest.current === controller)
        setSlots(returnedSlots);
    } catch (error) {
      if (!controller.signal.aborted) throw error;
    } finally {
      if (availabilityRequest.current === controller) availabilityRequest.current = null;
    }
  }
  async function sync(id) {
    const result = await post("/" + id + "/sync");
    if (result.received === false)
      throw new Error("Payment not captured yet. Check payment again before retrying.");
  }
  async function pay(id) {
    await checkout();
    const order = await post("/" + id + "/order");
    await new Promise((resolve, reject) => {
      const modal = new window.Razorpay({
        ...order,
        name: "GullyGroom",
        description: "Test deposit",
        handler: (data) =>
          post("/" + id + "/verify", data).then(
            (result) =>
              result.received
                ? resolve()
                : reject(new Error("Capture pending. Check payment again.")),
            reject,
          ),
        modal: {
          ondismiss: () => reject(new Error("Checkout closed. Check payment before retrying.")),
        },
      });
      modal.on?.("payment.failed", () => {
        reject(new Error("Payment failed. Check payment before retrying."));
        modal.close?.();
      });
      modal.open();
    });
  }
  return (
    <main
      className={`mx-auto grid w-full gap-5 px-4 py-8 text-stone-900 ${book ? "booking-connected max-w-6xl" : bookingId ? "max-w-2xl" : "max-w-6xl"}`}
    >
      <Link to={owner ? "/owner/dashboard" : book ? `/shops/${shopId}` : "/shops"}>
        ← {owner ? "Owner dashboard" : book ? "Back to salon" : "Salons"}
      </Link>
      <h1 className="text-3xl font-bold">
        {book
          ? ["Find your style.", "Make time for you.", "Almost ready."][bookingStep]
          : staff
            ? "My agenda"
            : owner
              ? "Appointment book"
              : "My appointments"}
      </h1>
      {book ? (
        <p className="text-sm">
          Choose your services, then review available times and the server quote.
        </p>
      ) : (
        <p className="text-sm">Test checkout · Review your booking fee before reserving.</p>
      )}
      {book && (
        <nav aria-label="Booking progress" className="booking-progress">
          {["Services", "Date & time", "Review"].map((label, index) => (
            <button
              key={label}
              type="button"
              aria-current={bookingStep === index ? "step" : undefined}
              disabled={index > bookingStep || (index === 2 && !review)}
              onClick={() => setBookingStep(index)}
            >
              <span>{String(index + 1).padStart(2, "0")}</span> {label}
            </button>
          ))}
        </nav>
      )}
      {!book && !bookingId && Array.isArray(rows) && (
        <section
          className="dashboard-section dashboard-section--priority"
          aria-label="Appointment overview from current results page"
        >
          {owner ? (
            <>
              <h2 className="data-title">Appointments on this results page</h2>
              <p className="text-sm">
                {todayRows.length} appointments today and {pendingOnPage.length} pending decisions
                on this results page.
              </p>
              <h3 className="font-semibold mt-3">Pending decisions on this page</h3>
              {pendingOnPage.length ? (
                pendingOnPage.slice(0, 3).map((visit) => (
                  <p key={visit.id}>
                    <Link className="text-primary font-semibold" to={`/owner/bookings/${visit.id}`}>
                      {visit.salon} · {visit.treatment} · {when(visit.starts)}
                    </Link>
                  </p>
                ))
              ) : (
                <p>No pending decisions on this page.</p>
              )}
              <h3 className="font-semibold mt-3">Today's schedule</h3>
              {todayRows.length ? (
                todayRows.slice(0, 3).map((visit) => (
                  <p key={visit.id}>
                    {when(visit.starts)} · {visit.treatment} · {visit.state}
                  </p>
                ))
              ) : (
                <p>No appointments today on this page.</p>
              )}
            </>
          ) : staff ? (
            <>
              <h2 className="data-title">Your workday</h2>
              <h3 className="font-semibold">Next appointment in current results</h3>
              {nextOnPage ? (
                <Link
                  className="text-primary font-semibold"
                  to={`/staff/bookings/${nextOnPage.id}`}
                >
                  {when(nextOnPage.starts)} · {nextOnPage.treatment} · {nextOnPage.state}
                </Link>
              ) : (
                <p>No active assignment on this page.</p>
              )}
              <h3 className="font-semibold mt-3">Today's timeline</h3>
              {todayRows.length ? (
                todayRows.slice(0, 3).map((visit) => (
                  <p key={visit.id}>
                    {when(visit.starts)} · {visit.treatment} · {visit.state}
                  </p>
                ))
              ) : (
                <p>No appointments today on this page.</p>
              )}
            </>
          ) : (
            <>
              <h2 className="data-title">Your grooming space</h2>
              {nextOnPage ? (
                <>
                  <h3 className="font-semibold">Next appointment in current results</h3>
                  <Link
                    className="text-primary font-semibold"
                    to={`/account/bookings/${nextOnPage.id}`}
                  >
                    {nextOnPage.salon} · {nextOnPage.treatment} · {when(nextOnPage.starts)} ·{" "}
                    {nextOnPage.state}
                  </Link>
                </>
              ) : (
                <div className="dashboard-discovery">
                  <div>
                    <h3>Ready for your next fresh look?</h3>
                    <p>No active appointment on this results page.</p>
                  </div>
                  <Link className="text-primary font-semibold" to="/shops">
                    Explore salons
                  </Link>
                </div>
              )}
              <p className="mt-3">
                <Link className="text-primary font-semibold" to="/account/favorites">
                  Your saved salons
                </Link>
              </p>
            </>
          )}
        </section>
      )}
      {error && (
        <p role="alert" className="text-red-800">
          {error}{" "}
          <button
            className="underline"
            onClick={() => {
              setError("");
              reload((n) => n + 1);
            }}
          >
            Retry
          </button>
        </p>
      )}
      {!data && !error && <p>Loading…</p>}
      {book && <Link to="/account/bookings">My appointments →</Link>}
      {book &&
        data &&
        (missing.length ? (
          <p>
            {missing.includes("Salon temporarily unavailable.")
              ? "Online booking unavailable for this salon"
              : "Salon not ready for online booking"}
          </p>
        ) : (
          option && <p>{option.instant ? "Automatic approval" : "Manual approval by salon"}</p>
        ))}
      {book && data && missing.length > 0 && (
        <div role="status" className={card}>
          {missing.map((x) => (
            <p key={x}>{x}</p>
          ))}
        </div>
      )}
      {book && data && !services.length && !missing.length && !unavailable.length && (
        <p role="status">No services returned for this salon.</p>
      )}
      {book && data && unavailable.length > 0 && (
        <section className={card}>
          <h2 className="font-bold">Unavailable services</h2>
          {unavailable.map((item) => (
            <p key={item.service} className="py-2">
              <strong>{item.treatment}</strong> · {item.message}
            </p>
          ))}
        </section>
      )}
      {book && data && services.length > 0 && (
        <div className="booking-connected-grid">
          <section className={`${card} booking-connected-main`}>
            <h2 className="text-xl font-bold">{services[0].salon}</h2>
            {bookingStep > 0 && (
              <button
                type="button"
                className="booking-back"
                onClick={() => setBookingStep(bookingStep - 1)}
              >
                ← Back to {bookingStep === 2 ? "times" : "services"}
              </button>
            )}
            {warning && <p role="status">{warning}</p>}
            {!option && (
              <p role="status">
                {selected === -1
                  ? "Select a service to see available barbers."
                  : "No eligible barber for that service. Choose another service."}
              </p>
            )}
            {bookingStep === 0 && (
              <>
                <fieldset disabled={busy}>
                  <legend className="font-bold">Select services</legend>
                  {services.map((x) => {
                    const prices = offers.filter((y) => y.service === x.service);
                    const primary = x.service === selected;
                    const checked = primary || extra.includes(x.service);
                    const compatible =
                      !option ||
                      checked ||
                      team.some((y) => prices.some((z) => z.staff === y.staff));
                    return (
                      <label
                        key={x.service}
                        className={`booking-service-card ${checked ? "is-selected" : ""}`}
                      >
                        <Scissors size={18} aria-hidden="true" />
                        <input
                          type="checkbox"
                          checked={checked}
                          disabled={!compatible}
                          onChange={(e) => {
                            resetSelection();
                            if (!option) select(x.service);
                            else if (primary) {
                              select(extra[0] ?? -1);
                              setExtra(extra.slice(1));
                            } else
                              setExtra(
                                e.target.checked
                                  ? [...extra, x.service]
                                  : extra.filter((id) => id !== x.service),
                              );
                          }}
                        />{" "}
                        {x.treatment} · from ₹{Math.min(...prices.map((y) => y.price))} ·{" "}
                        {Math.min(...prices.map((y) => y.duration))} min minimum{" "}
                        {!compatible && "· No shared barber"}
                      </label>
                    );
                  })}
                </fieldset>
                <label>
                  Barber preference
                  <select
                    className="block w-full rounded-lg border p-3"
                    disabled={busy || !option}
                    value={barber ? "staff-" + barber : mode}
                    onChange={(e) => {
                      const val = e.target.value;
                      invalidateAvailability();
                      setBarber(val.startsWith("staff-") ? Number(val.slice(6)) : 0);
                      if (!val.startsWith("staff-")) setMode(val);
                    }}
                  >
                    {preferred || repeat ? (
                      <option value="" disabled>
                        Choose a barber preference
                      </option>
                    ) : null}
                    <option value="AUTO">Balance workloads</option>
                    <option value="ANY">Any available barber</option>
                    <option value="FASTEST">Earliest finish</option>
                    {team.map((x) => (
                      <option key={x.staff} value={"staff-" + x.staff}>
                        {x.barber}
                        {x.votes === 0
                          ? " - New"
                          : x.votes
                            ? " - " + x.average + "/5 (" + x.votes + ")"
                            : ""}
                      </option>
                    ))}
                  </select>
                </label>
                {repeat && (
                  <label className="block py-3">
                    <input
                      type="checkbox"
                      checked={composition}
                      onChange={(e) => {
                        setComposition(e.target.checked);
                        invalidateAvailability();
                      }}
                    />{" "}
                    I confirm this new selection. Previous guests are not included.
                  </label>
                )}
                <button
                  type="button"
                  className={`${button} booking-primary-action`}
                  disabled={busy || !option || !team.length || (!barber && !mode) || !composition}
                  onClick={() => setBookingStep(1)}
                >
                  Find available times
                </button>
              </>
            )}
            {bookingStep === 1 && (
              <>
                <div className="booking-date-strip" aria-label="Choose a date">
                  {Array.from({ length: 4 }, (_, index) => {
                    const base =
                      date || new Date().toLocaleDateString("sv-SE", { timeZone: "Asia/Kolkata" });
                    const day = new Date(`${base}T00:00:00Z`);
                    day.setUTCDate(day.getUTCDate() + index);
                    const value = day.toISOString().slice(0, 10);
                    return (
                      <button
                        key={value}
                        type="button"
                        aria-pressed={date === value}
                        onClick={() => {
                          setDate(value);
                          invalidateAvailability();
                        }}
                      >
                        {day.toLocaleDateString("en-IN", {
                          timeZone: "UTC",
                          weekday: "short",
                          day: "numeric",
                        })}
                      </button>
                    );
                  })}
                </div>
                <label>
                  Date in India{" "}
                  <input
                    disabled={busy}
                    type="date"
                    value={date}
                    onChange={(e) => {
                      setDate(e.target.value);
                      invalidateAvailability();
                    }}
                  />
                </label>
                <label className="grid gap-1 text-sm">
                  Platform coupon
                  <input
                    className="form-input"
                    aria-label="Offer code"
                    autoCapitalize="characters"
                    maxLength={24}
                    value={offerCode}
                    onChange={(e) => {
                      setOfferCode(e.target.value);
                      invalidateAvailability();
                    }}
                  />
                </label>
                <label className="grid gap-1 text-sm">
                  Salon offer code
                  <input
                    className="form-input"
                    aria-label="Salon offer code"
                    autoCapitalize="characters"
                    maxLength={24}
                    value={salonOfferCode}
                    onChange={(e) => {
                      setSalonOfferCode(e.target.value);
                      invalidateAvailability();
                    }}
                  />
                </label>
                {availableSalonOffers.length > 0 && (
                  <section aria-label="Available salon offers" className="rounded-xl border p-3">
                    <strong>Salon offers</strong>
                    <div className="mt-2 flex flex-wrap gap-2">
                      {availableSalonOffers.map((offer) => (
                        <button
                          key={offer.code}
                          type="button"
                          className="rounded-lg border px-3 py-2 text-sm"
                          onClick={() => {
                            setSalonOfferCode(offer.code);
                            invalidateAvailability();
                          }}
                        >
                          {offer.name} · {offer.code}
                        </button>
                      ))}
                    </div>
                  </section>
                )}
                <button
                  className={`${button} booking-primary-action`}
                  disabled={
                    busy || !date || !option || !team.length || (!barber && !mode) || !composition
                  }
                  onClick={() => run(check)}
                >
                  Find times
                </button>
                {busy && (
                  <div role="status" className="animate-pulse bg-stone-100 p-4">
                    Checking availability…
                  </div>
                )}
                {slots?.length === 0 && <p>No openings. Try another date or barber.</p>}
                <div className="booking-slot-grid">
                  {slots?.map((q) => (
                    <button
                      key={q.pick.start}
                      className={button}
                      disabled={busy}
                      onClick={() => {
                        setReview({ ...q, id: crypto.randomUUID(), instant: option.instant });
                        setBookingStep(2);
                      }}
                    >
                      {when(q.pick.start)} · {q.barber} · ₹{q.price}
                    </button>
                  ))}
                </div>
              </>
            )}
            {bookingStep === 2 && review && (
              <>
                <p>
                  {when(review.pick.start)} – {when(review.completion)}
                </p>
                <p>
                  {review.barber} · Chair {review.seat}
                </p>
                {!reviewPricing && (
                  <p role="alert">The server quote is incomplete. Choose a time again.</p>
                )}
                {reviewPricing && (
                  <dl className="grid grid-cols-[1fr_auto] gap-x-4 gap-y-1 text-sm">
                    {review.salonOfferSavingsPaise > 0 && (
                      <>
                        <dt>Service subtotal</dt>
                        <dd>
                          ₹
                          {(
                            (reviewPricing.serviceAmountPaise + review.salonOfferSavingsPaise) /
                            100
                          ).toFixed(2)}
                        </dd>
                        <dt>Salon-funded discount</dt>
                        <dd>−₹{(review.salonOfferSavingsPaise / 100).toFixed(2)}</dd>
                      </>
                    )}
                    <dt>Services after discount</dt>
                    <dd>₹{(reviewPricing.serviceAmountPaise / 100).toFixed(2)}</dd>
                    <dt>Customer booking fee</dt>
                    <dd>₹{(reviewPricing.customerFeePaise / 100).toFixed(2)}</dd>
                    <dt>Pay online</dt>
                    <dd>₹{(reviewPricing.platformChargePaise / 100).toFixed(2)}</dd>
                    {reviewPricing.paymentMode === "SPLIT" && (
                      <>
                        <dt>Pay directly to salon</dt>
                        <dd>₹{(reviewPricing.salonAmountPaise / 100).toFixed(2)}</dd>
                      </>
                    )}
                    <dt className="font-semibold">Total customer liability</dt>
                    <dd className="font-semibold">
                      ₹{(reviewPricing.customerTotalPaise / 100).toFixed(2)}
                    </dd>
                  </dl>
                )}
                {option?.groups_enabled !== false && (
                  <fieldset className="booking-mode" disabled={busy}>
                    <legend>Booking type</legend>
                    <label>
                      <input
                        type="radio"
                        name="booking-type"
                        checked={!groupMode}
                        onChange={() => {
                          setGroupMode(false);
                          setGuests([]);
                          setPreview(null);
                        }}
                      />{" "}
                      Individual appointment
                    </label>
                    <label>
                      <input
                        type="radio"
                        name="booking-type"
                        checked={groupMode}
                        onChange={() => {
                          setGroupMode(true);
                          setPreview(null);
                        }}
                      />{" "}
                      Group appointment
                    </label>
                  </fieldset>
                )}
                {groupMode && (
                  <fieldset disabled={busy} className="grid gap-2">
                    <legend>Friends and family</legend>
                    {guests.map((g, index) => (
                      <div key={index}>
                        <input
                          aria-label="Guest name"
                          placeholder="Guest name"
                          maxLength={80}
                          value={g.name}
                          onChange={(e) =>
                            setGuests(
                              guests.map((x, i) =>
                                i === index ? { ...x, name: e.target.value } : x,
                              ),
                            )
                          }
                        />
                        {services.map((x) => (
                          <label className="block" key={x.service}>
                            <input
                              type="checkbox"
                              checked={g.services.includes(x.service)}
                              onChange={(e) =>
                                setGuests(
                                  guests.map((y, i) =>
                                    i === index
                                      ? {
                                          ...y,
                                          services: e.target.checked
                                            ? [...g.services, x.service]
                                            : g.services.filter((id) => id !== x.service),
                                        }
                                      : y,
                                  ),
                                )
                              }
                            />
                            {x.treatment}
                          </label>
                        ))}
                        <button onClick={() => setGuests(guests.filter((_, i) => i !== index))}>
                          Remove guest
                        </button>
                      </div>
                    ))}
                    {option?.groups_enabled === false && <p>Group bookings disabled by salon.</p>}
                    {option?.groups_enabled !== false && guests.length < 5 && (
                      <button
                        onClick={() =>
                          setGuests([...guests, { name: "", services: review.pick.services }])
                        }
                      >
                        + Add guest
                      </button>
                    )}
                    {guests.length > 0 && (
                      <label>
                        <input
                          type="checkbox"
                          checked={parallel}
                          onChange={(e) => setParallel(e.target.checked)}
                        />{" "}
                        Start together instead of one after another
                      </label>
                    )}
                    {groupQuote && (
                      <>
                        <strong>Group services ₹{groupQuote.total} · one booking fee</strong>
                        {groupQuote.guests.map((q, i) => (
                          <p key={i}>
                            {guests[i].name} · {q.barber} · {when(q.pick.start)} · ₹{q.price}
                          </p>
                        ))}
                      </>
                    )}
                  </fieldset>
                )}
                <label>
                  Instructions (optional)
                  <textarea
                    className="block w-full rounded-lg border p-3"
                    maxLength={300}
                    value={notes}
                    onChange={(e) => setNotes(e.target.value)}
                  />
                </label>
                <p>
                  {review.instant ? "Instant approval." : "Owner approval required."} Pay before the
                  displayed deadline.
                </p>
                <CancellationPolicyNotice slug={shopId} />
                <button
                  className={`${button} booking-primary-action`}
                  disabled={busy || !reviewPricing || (groupMode && !guests.length)}
                  onClick={() =>
                    run(async () => {
                      const { id, pick, price, release, instant } = review;
                      const primary = {
                        id,
                        pick,
                        price,
                        release,
                        instant,
                        token: review.token,
                        additional: review.additional,
                        notes,
                      };
                      if (guests.length) {
                        const result = await post("/group", {
                          primary,
                          guests,
                          parallel,
                          signature: groupQuote?.signature,
                        });
                        if (!groupQuote) {
                          setPreview({ ...result, key: groupKey });
                          return;
                        }
                      } else await post("", primary);
                      go("/account/bookings");
                    })
                  }
                >
                  {guests.length && !groupQuote
                    ? "Review group"
                    : review.instant
                      ? "Hold & continue"
                      : "Request appointment"}
                </button>
              </>
            )}
          </section>
          <aside className="booking-connected-summary" aria-label="Your appointment summary">
            <h2>Your appointment</h2>
            <p>
              <strong>{services[0].salon}</strong>
            </p>
            <p>
              {[selected, ...extra]
                .map((id) => services.find((item) => item.service === id)?.treatment)
                .filter(Boolean)
                .join(", ") || "Choose your services"}
            </p>
            <p>
              {barber
                ? `Preferred barber: ${team.find((item) => item.staff === barber)?.barber ?? "Selected"}`
                : `Preference: ${mode || "Choose a preference"}`}
            </p>
            <p>
              {review
                ? when(review.pick.start)
                : date
                  ? `Date: ${date} · time not selected`
                  : "Date and time not selected"}
            </p>
            <p>
              {reviewPricing
                ? `Server quote: ₹${(reviewPricing.customerTotalPaise / 100).toFixed(2)}`
                : "Awaiting server quote"}
            </p>
            {review && (
              <p>
                {review.instant
                  ? "Payment is required after holding the appointment."
                  : "Salon approval is required before payment."}
              </p>
            )}
          </aside>
        </div>
      )}
      {!book &&
        data?.reception?.map((s) => (
          <section className={card} key={s.id}>
            <strong>{s.name}</strong>
            <WalkIn scope={data.queueScope} shop={s.id} refresh={() => reload((n) => n + 1)} />
          </section>
        ))}
      {!book &&
        data?.shops?.map((s) => (
          <section className={card} key={s.id}>
            <strong>{s.name}</strong>
            <Readiness shop={s.id} />
            <BookingRules shop={s.id} refresh={() => reload((n) => n + 1)} />
            <details>
              <summary>Reception access</summary>
              <p>Allow selected staff to register walk-ins for this salon.</p>
              {data.delegates
                ?.filter((x) => x.shop_id === s.id)
                .map((x) => (
                  <label className="block" key={x.id}>
                    <input
                      type="checkbox"
                      disabled={busy}
                      checked={x.reception}
                      onChange={() =>
                        run(() => post("/reception/" + s.id + "/" + x.id + "/" + !x.reception))
                      }
                    />{" "}
                    {x.display_name}
                  </label>
                ))}
            </details>
            <WalkIn scope={data.queueScope} shop={s.id} refresh={() => reload((n) => n + 1)} />
            <label>
              <input
                type="checkbox"
                checked={s.instant}
                disabled={busy}
                onChange={() =>
                  run(async () => {
                    await post("/policy/" + s.id + "/" + !s.instant);
                    await queries.invalidateQueries({
                      queryKey: ["operations", "/visits/readiness/" + s.id + "/details"],
                    });
                  })
                }
              />{" "}
              Automatically approve new bookings · This does not enable online booking by itself.
            </label>
          </section>
        ))}
      {!book && !bookingId && data && (
        <section className={card}>
          <div className="flex flex-wrap items-center justify-between gap-2">
            <button
              className="rounded-lg border px-3 py-2 disabled:opacity-40"
              disabled={!page}
              onClick={() => setPage(page - 1)}
            >
              Previous page
            </button>
            <span className="text-sm font-medium">Page {page + 1}</span>
            <button
              className="rounded-lg border px-3 py-2 disabled:opacity-40"
              disabled={!data?.hasMore}
              onClick={() => setPage(page + 1)}
            >
              Next page
            </button>
          </div>
          <input
            className="form-input"
            aria-label="Search appointments"
            maxLength={150}
            placeholder="Search service, chair, barber or reference"
            value={query}
            onChange={(e) => {
              setPage(0);
              setQuery(e.target.value);
            }}
          />
          <input
            className="form-input"
            aria-label="Calendar date"
            type="date"
            value={day}
            onChange={(e) => {
              setPage(0);
              setDay(e.target.value);
            }}
          />
          <button
            className="rounded-lg border px-3 py-2"
            onClick={() => {
              setPage(0);
              setDay(dateKey(now));
            }}
          >
            Today
          </button>
          <select
            aria-label="Filter appointments"
            value={status}
            onChange={(e) => {
              setPage(0);
              setStatus(e.target.value);
            }}
          >
            <option value="">All appointments</option>
            {[
              "Past",
              "Upcoming",
              "CONFIRMED",
              "REQUESTED",
              "PAY",
              "CHECKED_IN",
              "IN_PROGRESS",
              "CANCELLED",
              "NO_SHOW",
              "DONE",
              "EXPIRED",
              "DECLINED",
            ].map((x) => (
              <option key={x}>{x}</option>
            ))}
          </select>
        </section>
      )}
      {!book && rows?.length === 0 && <p>No appointments yet.</p>}
      {!book &&
        rows?.map((v) => {
          const action = (key, title, fn = () => post("/" + v.id + "/" + key)) => (
            <button disabled={busy} className={button} onClick={() => run(fn)}>
              {title}
            </button>
          );
          const pending = ["PAY", "REQUESTED"].includes(v.state);
          const expired = pending && Date.parse(v.deadline) <= now;
          const future = Date.parse(v.starts) > now;
          return (
            <article key={v.id} className={card}>
              {!owner && !staff && customerStatus[v.state] && (
                <div className="booking-status-card" role="status">
                  <strong>{customerStatus[v.state][0]}</strong>
                  <p>{customerStatus[v.state][1]}</p>
                </div>
              )}
              <strong>
                {v.salon} · {expired ? "Expired" : labels[v.state] || v.state}
              </strong>
              <p>
                {v.customer_name && v.customer_name + " · "}
                {v.treatment} · ₹{v.price} · {v.barber} · Chair {v.seat}
              </p>
              <p>
                {when(v.starts)} – {when(v.finishes)}
                <br />
                Ref {v.id.slice(0, 8)}
              </p>
              {v.guest && (
                <p>
                  {v.guest} {v.group_id && " · Group " + v.group_id.slice(0, 8)}
                </p>
              )}
              {v.notes && <p>{v.notes}</p>}
              {v.state === "CONFIRMED" && (
                <p>
                  Due at salon ₹
                  {(v.payment_mode === "SPLIT"
                    ? v.salon_amount_paise / 100
                    : v.payment_mode === "FULL_ONLINE"
                      ? 0
                      : v.price - (v.additional ? 0 : v.token / 100)
                  ).toFixed(2)}
                </p>
              )}
              {pending && (
                <p>
                  Deadline {when(v.deadline)} ·{" "}
                  {Math.max(0, Math.ceil((Date.parse(v.deadline) - now) / 1000))} seconds left
                </p>
              )}
              {v.paid && (
                <p>
                  ₹{v.token / 100} test payment captured{" "}
                  {!v.refund &&
                    (expired || ["EXPIRED", "CANCELLED"].includes(v.state)) &&
                    "· Refund review required"}
                </p>
              )}
              <div className="flex flex-wrap gap-2">
                {owner && !expired && !v.group_id && v.state === "REQUESTED" && (
                  <>
                    {action("approve", "Approve")}
                    {action("decline", "Decline", () => {
                      const reason = window.prompt("Reason for declining");
                      if (reason) return post("/" + v.id + "/decline", { reason });
                    })}
                  </>
                )}
                {!owner &&
                  !staff &&
                  !v.group_id &&
                  !expired &&
                  v.state === "PAY" &&
                  action("order", "Pay ₹" + v.token / 100 + " · Test", () => pay(v.id))}
                {!owner &&
                  !staff &&
                  v.ordered &&
                  !v.paid &&
                  action("sync", "Check payment", () => sync(v.id))}
                {!staff &&
                  !v.group_id &&
                  future &&
                  !expired &&
                  (pending || v.state === "CONFIRMED") &&
                  action("cancel", "Cancel", () => {
                    if (
                      window.confirm(
                        "Cancel appointment? The server will calculate any applicable refund under the effective policy. Refund processing is not guaranteed to be immediate.",
                      )
                    )
                      return post("/" + v.id + (owner ? "/stop" : "/cancel"));
                  })}
                {(owner || staff) &&
                  v.state === "CONFIRMED" &&
                  now >= Date.parse(v.starts) - 1800000 &&
                  action("checkin", "Check in")}
                {owner &&
                  v.state === "CONFIRMED" &&
                  now >= Date.parse(v.starts) + 60000 * v.grace_minutes &&
                  action("noshow", "No show")}
                {(owner || staff) &&
                  v.state === "CHECKED_IN" &&
                  !future &&
                  action("start", "Start service")}
                {(owner || staff) &&
                  v.state === "IN_PROGRESS" &&
                  action("finish", "Complete service")}
                {v.timeline && (
                  <details>
                    <summary>Appointment timeline</summary>
                    <p>{v.timeline}</p>
                  </details>
                )}
                <p>
                  {v.source} {v.method} · {v.payment_status || (v.paid ? "Captured" : "")}
                </p>
                {!owner && !staff && (
                  <Link
                    to={
                      "/booking/" +
                      v.slug +
                      "/services" +
                      (v.state === "DONE" && !v.group_id && v.repeat_services
                        ? "?" +
                          new URLSearchParams({
                            repeat: "1",
                            services: v.repeat_services,
                            staff: v.staff,
                          })
                        : "")
                    }
                  >
                    Book again
                  </Link>
                )}
                {v.state === "DONE" && !v.group_id && v.source === "ONLINE" && (
                  <VisitReview visit={v.id} scope={data.queueScope} />
                )}
                {v.refund && <p>Refund · {v.refund.replaceAll("_", " ")}</p>}
                {!staff &&
                  !v.group_id &&
                  future &&
                  !v.grouped &&
                  v.source === "ONLINE" &&
                  !expired &&
                  ["REQUESTED", "CONFIRMED"].includes(v.state) && (
                    <>
                      <button className={button} disabled={busy} onClick={() => setMove(v.id)}>
                        {owner ? "Suggest another time" : "Reschedule"}
                      </button>
                      {move === v.id && (
                        <dialog open className="relative rounded-lg p-3">
                          <form
                            onSubmit={(e) => {
                              e.preventDefault();
                              const time = new Date(
                                e.currentTarget.elements.targetTime.value + ":00+05:30",
                              ).toISOString();
                              run(async () => {
                                await post("/" + v.id + (owner ? "/propose" : "/reschedule"), {
                                  time,
                                });
                                setMove(null);
                              });
                            }}
                          >
                            <label>
                              New time (IST)
                              <input required name="targetTime" type="datetime-local" />
                            </label>
                            <button disabled={busy} className={button}>
                              Submit
                            </button>
                            <button type="button" onClick={() => setMove(null)}>
                              Close
                            </button>
                          </form>
                        </dialog>
                      )}
                      {v.proposed && <p>Suggested {when(v.proposed)}</p>}
                      {v.proposed && !owner && (
                        <>
                          {action("acceptProposal", "Accept time")}
                          {action("rejectProposal", "Keep original")}
                        </>
                      )}
                    </>
                  )}
                {v.estimate && <p>Expected finish {when(v.estimate)}</p>}
                {(owner || staff) &&
                  ["CONFIRMED", "CHECKED_IN", "IN_PROGRESS"].includes(v.state) &&
                  action("delay", "Report delay", () => {
                    const minutes = Number(
                      window.prompt("Additional minutes after scheduled finish"),
                    );
                    if (minutes > 0)
                      return post("/" + v.id + "/delay", {
                        time: new Date(Date.parse(v.finishes) + minutes * 60000).toISOString(),
                      });
                  })}
                {v.reason && <p>{v.reason}</p>}
              </div>
            </article>
          );
        })}
    </main>
  );
}

function BookingRules({ shop, refresh }) {
  const path = "/owner/shops/" + shop + "/policies";
  const [policy, set] = useState(null);
  const [message, notify] = useState("");
  const [busy, wait] = useState(false);
  async function load(body) {
    wait(true);
    notify("");
    try {
      const result = await request(
        path,
        body ? { method: "PUT", body: JSON.stringify(body) } : { cache: "no-store" },
      );
      set(result);
      if (body) {
        notify("Booking rules saved.");
        refresh();
      }
    } catch (e) {
      notify(e.message);
    } finally {
      wait(false);
    }
  }
  return (
    <details
      onToggle={(e) => {
        if (e.currentTarget.open && !policy) load();
      }}
    >
      <summary>Booking rules</summary>
      <p role="status">{busy ? "Loading rules…" : message}</p>
      {message && (
        <button disabled={busy} onClick={() => load()}>
          Reload rules
        </button>
      )}
      {policy && (
        <form
          className="grid"
          key={policy.revision}
          onSubmit={(e) => {
            e.preventDefault();
            const form = new FormData(e.currentTarget);
            const values = Object.fromEntries([...form].map(([k, v]) => [k, Number(v)]));
            load({
              ...policy,
              ...values,
              walkInsAccepted: form.has("walkInsAccepted"),
              groupBookingAccepted: form.has("groupBookingAccepted"),
              reconcile: true,
            });
          }}
        >
          {policy.legacy && <p>{policy.legacy}</p>}
          <p>
            Effective rules below. Online token and salon balance are required. Cancellation is free
            before start. Cleanup uses the larger of the salon minimum and total service buffers.
          </p>
          {Object.entries({
            slotMinutes: "Slot minutes (5,10,15,20,30,60)",
            minAdvanceMinutes: "Minimum notice (minutes)",
            maxAdvanceDays: "Booking window (days)",
            lateGraceMinutes: "Grace (10–15 minutes)",
            cleanupBufferMinutes: "Minimum cleanup minutes",
          }).map(([key, label]) => (
            <label key={key}>
              {label} <input required name={key} type="number" defaultValue={policy[key]} />
            </label>
          ))}
          <label>
            <input type="checkbox" name="walkInsAccepted" defaultChecked={policy.walkInsAccepted} />{" "}
            Allow walk-ins
          </label>
          <label>
            <input
              type="checkbox"
              name="groupBookingAccepted"
              defaultChecked={policy.groupBookingAccepted}
            />{" "}
            Allow groups
          </label>
          {policy.revision === 0 && (
            <label>
              <input type="checkbox" required /> I reviewed and adopt these effective rules.
            </label>
          )}
          <button disabled={busy}>Save rules</button>
        </form>
      )}
    </details>
  );
}
