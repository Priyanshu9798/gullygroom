import { useEffect, useRef } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { request } from "./client";
export function useInbox(id) {
  const client = useQueryClient();
  const previous = useRef(null);
  const count = useQuery({
    queryKey: ["inbox", id, "count"],
    enabled: !!id,
    queryFn: ({ signal }) => request("/notifications/count", { signal, cache: "no-store" }),
    refetchInterval: (q) =>
      Math.min(
        120000,
        25000 *
          2 **
            Math.min(
              3,
              q.state.errorUpdateCount && q.state.status === "error" ? q.state.errorUpdateCount : 0,
            ),
      ),
    retry: false,
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: "always",
    staleTime: 0,
  });
  useEffect(() => {
    if (!id) {
      previous.current = null;
      return;
    }
    function changed() {
      previous.current = null;
      void client.invalidateQueries({ queryKey: ["inbox", id] });
    }
    window.addEventListener("appointment-action", changed);
    return () => window.removeEventListener("appointment-action", changed);
  }, [client, id]);
  useEffect(() => {
    if (!count.data || !id) return;
    const version = id + "-" + count.data.revision + "-" + count.data.latest;
    if (previous.current && previous.current !== version) {
      window.dispatchEvent(new Event("appointments-changed"));
      void client.invalidateQueries({ queryKey: ["inbox", id, "history"] });
    }
    previous.current = version;
  }, [client, count.data, id]);
  return count.data?.unread ?? 0;
}
