import { useEffect, useState } from "react";
import { request } from "@/lib/api/client";

export function Readiness({ shop }) {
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
