import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { request } from "@/lib/api/client";
import { Button } from "@/components/ui/button";

export default function CampaignDashboard() {
  const [form, setForm] = useState({
    code: "",
    name: "",
    benefit: "CUSTOMER_FEE_WAIVER",
    budgetPaise: "",
    startsAt: "",
    endsAt: "",
    maxRedemptions: "",
    status: "DRAFT",
  });
  const [error, setError] = useState("");
  const campaigns = useQuery({
    queryKey: ["admin-offer-campaigns"],
    queryFn: () => request("/admin/offers"),
  });
  const salonOffers = useQuery({
    queryKey: ["admin-salon-offers"],
    queryFn: () => request("/admin/salon-offers"),
  });
  async function setSalonOfferStatus(id, status) {
    setError("");
    try {
      await request(`/admin/salon-offers/${id}/status`, {
        method: "PUT",
        body: JSON.stringify({ status }),
      });
      await salonOffers.refetch();
    } catch (err) {
      setError(err.message);
    }
  }
  const referral = useQuery({
    queryKey: ["admin-referral-policy"],
    queryFn: () => request("/admin/referrals"),
  });
  const [policy, setPolicy] = useState({ rewardPaise: "", disputeWindowDays: "" });
  const salonPolicy = useQuery({
    queryKey: ["admin-salon-referral-policy"],
    queryFn: () => request("/admin/referrals/salon"),
  });
  const [salonReward, setSalonReward] = useState("");
  async function create(e) {
    e.preventDefault();
    setError("");
    try {
      await request("/admin/offers", {
        method: "POST",
        body: JSON.stringify({
          ...form,
          budgetPaise: Number(form.budgetPaise),
          maxRedemptions: Number(form.maxRedemptions),
          startsAt: new Date(form.startsAt).toISOString(),
          endsAt: new Date(form.endsAt).toISOString(),
        }),
      });
      await campaigns.refetch();
    } catch (err) {
      setError(err.message);
    }
  }
  async function savePolicy(e) {
    e.preventDefault();
    setError("");
    try {
      await request("/admin/referrals", {
        method: "PUT",
        body: JSON.stringify({
          rewardPaise: Number(policy.rewardPaise),
          disputeWindowDays: Number(policy.disputeWindowDays),
        }),
      });
      await referral.refetch();
    } catch (err) {
      setError(err.message);
    }
  }
  async function saveSalonReward(e) {
    e.preventDefault();
    setError("");
    try {
      await request("/admin/referrals/salon", {
        method: "PUT",
        body: JSON.stringify({ rewardPaise: Number(salonReward) }),
      });
      await salonPolicy.refetch();
    } catch (err) {
      setError(err.message);
    }
  }
  return (
    <main className="container-page section space-y-7">
      <header>
        <p className="eyebrow">Platform configuration</p>
        <h1 className="mt-2 text-3xl font-semibold">Offers & referrals</h1>
        <p className="mt-2 text-muted-foreground">
          Fee waivers and commission waivers reserve campaign budget atomically. Rewards remain
          unconfigured until approved.
        </p>
      </header>
      {error && (
        <p role="alert" className="text-destructive">
          {error}
        </p>
      )}
      <section className="rounded-xl border bg-card p-5">
        <h2 className="text-xl font-semibold">Create offer campaign</h2>
        <form onSubmit={create} className="mt-4 grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          {[
            ["code", "Code"],
            ["name", "Name"],
            ["budgetPaise", "Budget (paise)"],
            ["maxRedemptions", "Max redemptions"],
            ["startsAt", "Starts", "datetime-local"],
            ["endsAt", "Ends", "datetime-local"],
          ].map(([key, label, type = "text"]) => (
            <label key={key} className="grid gap-1 text-sm">
              {label}
              <input
                required
                type={type}
                value={form[key]}
                onChange={(e) => setForm({ ...form, [key]: e.target.value })}
              />
            </label>
          ))}
          <label className="grid gap-1 text-sm">
            Waiver type
            <select
              value={form.benefit}
              onChange={(e) => setForm({ ...form, benefit: e.target.value })}
            >
              <option value="CUSTOMER_FEE_WAIVER">Customer fee waiver</option>
              <option value="COMMISSION_WAIVER">Salon commission waiver</option>
            </select>
          </label>
          <label className="grid gap-1 text-sm">
            Initial status
            <select
              value={form.status}
              onChange={(e) => setForm({ ...form, status: e.target.value })}
            >
              <option>DRAFT</option>
              <option>ACTIVE</option>
            </select>
          </label>
          <Button className="self-end">Save campaign</Button>
        </form>
      </section>
      <section className="rounded-xl border bg-card p-5">
        <h2 className="text-xl font-semibold">Customer referral reward policy</h2>
        {referral.data && (
          <p className="mt-2 text-sm">
            Current:{" "}
            {referral.data.reward_paise == null
              ? "Not configured"
              : "₹" +
                (Number(referral.data.reward_paise) / 100).toFixed(2) +
                " after " +
                referral.data.dispute_window_days +
                " days"}
          </p>
        )}
        <form onSubmit={savePolicy} className="mt-4 flex flex-wrap items-end gap-3">
          <label className="grid gap-1 text-sm">
            Reward (paise)
            <input
              required
              inputMode="numeric"
              value={policy.rewardPaise}
              onChange={(e) => setPolicy({ ...policy, rewardPaise: e.target.value })}
            />
          </label>
          <label className="grid gap-1 text-sm">
            Dispute window (days)
            <input
              required
              type="number"
              min="1"
              max="365"
              value={policy.disputeWindowDays}
              onChange={(e) => setPolicy({ ...policy, disputeWindowDays: e.target.value })}
            />
          </label>
          <Button variant="outline">Save approved policy</Button>
        </form>
      </section>
      <section className="rounded-xl border bg-card p-5">
        <h2 className="text-xl font-semibold">Salon referral reward policy</h2>
        <p className="mt-2 text-sm">
          Eligibility begins after 10 genuine completed bookings. Current:{" "}
          {salonPolicy.data?.reward_paise == null
            ? "Not configured"
            : "₹" + (Number(salonPolicy.data.reward_paise) / 100).toFixed(2)}
        </p>
        <form onSubmit={saveSalonReward} className="mt-4 flex flex-wrap items-end gap-3">
          <label className="grid gap-1 text-sm">
            Reward (paise)
            <input
              required
              inputMode="numeric"
              value={salonReward}
              onChange={(e) => setSalonReward(e.target.value)}
            />
          </label>
          <Button variant="outline">Save approved policy</Button>
        </form>
      </section>
      <section className="overflow-hidden rounded-xl border bg-card">
        <div className="p-5">
          <h2 className="text-xl font-semibold">Salon-funded offers</h2>
          <p className="text-sm text-muted-foreground">
            Owner drafts require admin approval. Discounts are paid from the salon balance.
          </p>
        </div>
        {salonOffers.isLoading ? (
          <p className="p-5" role="status">
            Loading salon offers…
          </p>
        ) : salonOffers.isError ? (
          <p className="p-5" role="alert">
            Salon offers unavailable.{" "}
            <button type="button" onClick={() => salonOffers.refetch()}>
              Retry
            </button>
          </p>
        ) : salonOffers.data.length === 0 ? (
          <p className="p-5">No salon offers submitted.</p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[760px] text-left text-sm">
              <thead>
                <tr className="border-y bg-muted/40">
                  <th className="p-3">Salon</th>
                  <th className="p-3">Code</th>
                  <th className="p-3">Type</th>
                  <th className="p-3">Budget</th>
                  <th className="p-3">Reserved</th>
                  <th className="p-3">Spent</th>
                  <th className="p-3">Status</th>
                  <th className="p-3">Action</th>
                </tr>
              </thead>
              <tbody>
                {salonOffers.data.map((offer) => (
                  <tr key={offer.id} className="border-b">
                    <td className="p-3">{offer.shop}</td>
                    <td className="p-3 font-mono">{offer.code}</td>
                    <td className="p-3">{offer.kind}</td>
                    <td className="p-3">₹{(Number(offer.budget_paise) / 100).toFixed(2)}</td>
                    <td className="p-3">₹{(Number(offer.reserved_paise) / 100).toFixed(2)}</td>
                    <td className="p-3">₹{(Number(offer.spent_paise) / 100).toFixed(2)}</td>
                    <td className="p-3">{offer.status}</td>
                    <td className="p-3">
                      {offer.status !== "CLOSED" && (
                        <Button
                          type="button"
                          size="sm"
                          variant="outline"
                          onClick={() =>
                            setSalonOfferStatus(
                              offer.id,
                              offer.status === "ACTIVE" ? "PAUSED" : "ACTIVE",
                            )
                          }
                        >
                          {offer.status === "ACTIVE" ? "Pause" : "Approve"}
                        </Button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
      <section className="overflow-hidden rounded-xl border bg-card">
        <h2 className="p-5 text-xl font-semibold">Campaigns</h2>
        {campaigns.isLoading ? (
          <p role="status" className="p-5">
            Loading campaigns…
          </p>
        ) : campaigns.isError ? (
          <p role="alert" className="p-5">
            Campaign data is unavailable.
          </p>
        ) : campaigns.data.length === 0 ? (
          <p className="p-5">No campaigns configured.</p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[720px] text-left text-sm">
              <thead>
                <tr className="border-y bg-muted/40">
                  {["Code", "Benefit", "Budget", "Reserved", "Spent", "Redemptions", "Status"].map(
                    (x) => (
                      <th className="p-3" key={x}>
                        {x}
                      </th>
                    ),
                  )}
                </tr>
              </thead>
              <tbody>
                {campaigns.data.map((c) => (
                  <tr className="border-b" key={c.id}>
                    <td className="p-3 font-mono">{c.code}</td>
                    <td className="p-3">{c.benefit}</td>
                    <td className="p-3">₹{(c.budget_paise / 100).toFixed(2)}</td>
                    <td className="p-3">₹{(c.reserved_paise / 100).toFixed(2)}</td>
                    <td className="p-3">₹{(c.spent_paise / 100).toFixed(2)}</td>
                    <td className="p-3">{c.max_redemptions}</td>
                    <td className="p-3">{c.status}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </main>
  );
}
