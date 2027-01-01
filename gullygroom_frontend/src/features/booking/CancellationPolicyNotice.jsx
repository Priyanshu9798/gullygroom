import { useQuery } from "@tanstack/react-query";
import { request } from "@/lib/api/client";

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
