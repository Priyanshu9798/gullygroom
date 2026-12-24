import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { request } from "@/lib/api/client";
import { Button } from "@/components/ui/button";

const kinds = [
  ["PERCENT", "Percentage discount"],
  ["FIXED", "Fixed service discount"],
  ["COMBO", "Service combo"],
  ["FIRST_VISIT", "First salon visit"],
  ["DAY_SPECIFIC", "Selected weekday"],
  ["OFF_PEAK", "Off-peak time"],
];
const initial = {
  code: "",
  name: "",
  kind: "PERCENT",
  discountBps: "",
  discountPaise: "",
  minimumServicePaise: "",
  budgetPaise: "",
  maxRedemptions: "",
  startsAt: "",
  endsAt: "",
  weekday: "",
  localStartMinute: "",
  localEndMinute: "",
  requiredServices: [],
};

export default function SalonOfferWorkspace({ shop }) {
  const [form, setForm] = useState(initial);
  const [error, setError] = useState("");
  const [saved, setSaved] = useState("");
  const offers = useQuery({
    queryKey: ["salon-offers", shop.numericId],
    queryFn: ({ signal }) => request(`/owner/shops/${shop.numericId}/offers`, { signal }),
  });
  const set = (key, value) => setForm((old) => ({ ...old, [key]: value }));
  async function create(event) {
    event.preventDefault();
    setError("");
    setSaved("");
    try {
      await request(`/owner/shops/${shop.numericId}/offers`, {
        method: "POST",
        body: JSON.stringify({
          ...form,
          discountBps: Number(form.discountBps || 0),
          discountPaise: Number(form.discountPaise || 0),
          minimumServicePaise: Number(form.minimumServicePaise || 0),
          budgetPaise: Number(form.budgetPaise),
          maxRedemptions: Number(form.maxRedemptions),
          weekday: form.weekday ? Number(form.weekday) : null,
          localStartMinute: form.localStartMinute ? Number(form.localStartMinute) : null,
          localEndMinute: form.localEndMinute ? Number(form.localEndMinute) : null,
          startsAt: new Date(form.startsAt).toISOString(),
          endsAt: new Date(form.endsAt).toISOString(),
        }),
      });
      setSaved("Offer draft saved for admin approval.");
      setForm(initial);
      await offers.refetch();
    } catch (err) {
      setError(err.message);
    }
  }
  return (
    <div className="space-y-6">
      <header>
        <h1 className="text-3xl font-semibold">Salon-funded offers</h1>
        <p className="mt-2 text-muted-foreground">
          Discounts reduce your salon balance. Platform fees and commission stay visible in the
          booking quote. An admin reviews each draft before activation.
        </p>
      </header>
      {error && (
        <p role="alert" className="text-destructive">
          {error}
        </p>
      )}
      {saved && (
        <p role="status" className="text-green-700">
          {saved}
        </p>
      )}
      <form
        onSubmit={create}
        className="salon-offer-form grid gap-4 rounded-xl border bg-card p-5 sm:grid-cols-2"
      >
        <label className="grid gap-1">
          Offer name
          <input
            required
            maxLength={120}
            value={form.name}
            onChange={(e) => set("name", e.target.value)}
          />
        </label>
        <label className="grid gap-1">
          Code
          <input
            required
            pattern="[A-Za-z0-9_-]{3,24}"
            maxLength={24}
            value={form.code}
            onChange={(e) => set("code", e.target.value)}
          />
        </label>
        <label className="grid gap-1">
          Offer type
          <select value={form.kind} onChange={(e) => set("kind", e.target.value)}>
            {kinds.map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
        </label>
        <label className="grid gap-1">
          Percentage in basis points (100 = 1%)
          <input
            type="number"
            min="0"
            max="10000"
            value={form.discountBps}
            onChange={(e) => set("discountBps", e.target.value)}
          />
        </label>
        <label className="grid gap-1">
          Fixed discount in paise
          <input
            type="number"
            min="0"
            value={form.discountPaise}
            onChange={(e) => set("discountPaise", e.target.value)}
          />
        </label>
        <label className="grid gap-1">
          Minimum service value in paise
          <input
            type="number"
            min="0"
            value={form.minimumServicePaise}
            onChange={(e) => set("minimumServicePaise", e.target.value)}
          />
        </label>
        <label className="grid gap-1">
          Total discount budget in paise
          <input
            required
            type="number"
            min="1"
            value={form.budgetPaise}
            onChange={(e) => set("budgetPaise", e.target.value)}
          />
        </label>
        <label className="grid gap-1">
          Maximum redemptions
          <input
            required
            type="number"
            min="1"
            value={form.maxRedemptions}
            onChange={(e) => set("maxRedemptions", e.target.value)}
          />
        </label>
        <label className="grid gap-1">
          Starts
          <input
            required
            type="datetime-local"
            value={form.startsAt}
            onChange={(e) => set("startsAt", e.target.value)}
          />
        </label>
        <label className="grid gap-1">
          Ends
          <input
            required
            type="datetime-local"
            value={form.endsAt}
            onChange={(e) => set("endsAt", e.target.value)}
          />
        </label>
        {form.kind === "DAY_SPECIFIC" && (
          <label className="grid gap-1">
            Weekday
            <select required value={form.weekday} onChange={(e) => set("weekday", e.target.value)}>
              <option value="">Choose a day</option>
              {["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"].map(
                (day, i) => (
                  <option key={day} value={i + 1}>
                    {day}
                  </option>
                ),
              )}
            </select>
          </label>
        )}
        {form.kind === "OFF_PEAK" && (
          <>
            <label className="grid gap-1">
              Start minute after midnight
              <input
                required
                type="number"
                min="0"
                max="1439"
                value={form.localStartMinute}
                onChange={(e) => set("localStartMinute", e.target.value)}
              />
            </label>
            <label className="grid gap-1">
              End minute after midnight
              <input
                required
                type="number"
                min="1"
                max="1440"
                value={form.localEndMinute}
                onChange={(e) => set("localEndMinute", e.target.value)}
              />
            </label>
          </>
        )}
        {form.kind === "COMBO" && (
          <fieldset className="sm:col-span-2">
            <legend className="font-medium">Required services (choose at least two)</legend>
            <div className="mt-2 grid gap-2 sm:grid-cols-2">
              {(shop.services || []).map((service) => {
                const id = Number(service.numericId ?? service.id);
                return (
                  <label key={service.id} className="flex items-center gap-2">
                    <input
                      type="checkbox"
                      checked={form.requiredServices.includes(id)}
                      onChange={(e) =>
                        set(
                          "requiredServices",
                          e.target.checked
                            ? [...form.requiredServices, id]
                            : form.requiredServices.filter((value) => value !== id),
                        )
                      }
                    />
                    {service.name}
                  </label>
                );
              })}
            </div>
          </fieldset>
        )}
        <p className="text-sm text-muted-foreground sm:col-span-2">
          Enter either a percentage or a fixed discount. A salon offer cannot exceed the
          salon-funded part of a booking.
        </p>
        <Button className="sm:col-span-2">Submit draft for review</Button>
      </form>
      <section className="rounded-xl border bg-card p-5">
        <h2 className="text-xl font-semibold">Your offers</h2>
        {offers.isLoading ? (
          <p role="status">Loading offers…</p>
        ) : offers.isError ? (
          <p role="alert">
            Offers could not be loaded.{" "}
            <button type="button" onClick={() => offers.refetch()}>
              Retry
            </button>
          </p>
        ) : offers.data.length === 0 ? (
          <p>No offers created yet.</p>
        ) : (
          <ul className="mt-3 space-y-3">
            {offers.data.map((offer) => (
              <li key={offer.id} className="rounded-lg border p-3">
                <strong>{offer.name}</strong> · {offer.code} · {offer.kind} · {offer.status}
                <p className="text-sm text-muted-foreground">
                  Budget ₹{(Number(offer.budget_paise) / 100).toFixed(2)} · Reserved ₹
                  {(Number(offer.reserved_paise) / 100).toFixed(2)} · Used ₹
                  {(Number(offer.spent_paise) / 100).toFixed(2)}
                </p>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}
