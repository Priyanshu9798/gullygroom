import { useQuery } from "@tanstack/react-query";
import { request } from "@/lib/api/client";
import { Workspace } from "../layout";

export function OwnerReferralsPanel({ shop }) {
  const referral = useQuery({
    queryKey: ["salon-referral", shop?.numericId],
    enabled: Boolean(shop?.numericId),
    queryFn: ({ signal }) => request("/owner/shops/" + shop.numericId + "/referrals", { signal }),
  });

  return (
    <Workspace>
      <section className="notice-box" aria-labelledby="salon-referral-title">
        <h1 id="salon-referral-title" className="font-semibold">
          Salon referrals · {shop?.name ?? "Your salon"}
        </h1>
        {referral.isLoading ? (
          <p role="status">Loading referral eligibility…</p>
        ) : referral.isError ? (
          <p role="alert">
            Referral details unavailable.{" "}
            <button type="button" onClick={() => void referral.refetch()}>
              Retry
            </button>
          </p>
        ) : referral.data ? (
          <div className="mt-2">
            <p>
              Completed eligible bookings: {referral.data.eligibleReferrals}. Referred salons
              qualify after 10 genuine completed bookings.
            </p>
            <p>
              Reward terms{" "}
              {referral.data.rewardConfigured
                ? "are configured by the platform"
                : "await approved configuration"}
              .
            </p>
            <output className="font-mono font-semibold">{referral.data.code}</output>
          </div>
        ) : (
          <p>Select a salon to view its referral code.</p>
        )}
      </section>
    </Workspace>
  );
}
