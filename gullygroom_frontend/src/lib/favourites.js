import { useState, useSyncExternalStore } from "react";
import { useQuery, useQueryClient, useMutation, useIsMutating } from "@tanstack/react-query";
import { toast } from "sonner";
import { dataMode } from "@/config/brand";
import { request, snapshot, subscribe } from "./api/client";
import { useLocalFavorites } from "./utils";

export function useFavorites() {
  const local = useLocalFavorites(dataMode === "mock");
  const state = useSyncExternalStore(subscribe, snapshot);
  const actor = state?.users?.find((u) => u.id === state.sessionId);
  const account = dataMode === "http" && actor?.role === "CUSTOMER" ? actor.id : null;
  const client = useQueryClient();
  const key = ["favourites", account];
  const busy = useIsMutating({ mutationKey: key }) > 0;
  const query = useQuery({
    queryKey: key,
    enabled: !!account,
    staleTime: 30000,
    retry: false,
    queryFn: async ({ signal }) => {
      if (!account) return [];
      const rows = [];
      let before = 0;
      for (;;) {
        const page = await request("/favourites?before=" + before, { signal, cache: "no-store" });
        // Do not continue a long cursor walk under a different customer session.
        if (signal.aborted || snapshot()?.sessionId !== account) throw new Error("Session changed");
        rows.push(...page.rows);
        if (!page.more) return rows;
        const last = page.rows.at(-1)?.id;
        if (!Number.isSafeInteger(last) || last <= 0 || (before && last >= before))
          throw new Error("Invalid favourites cursor");
        before = last;
      }
    },
  });
  const write = useMutation({
    mutationKey: key,
    retry: false,
    mutationFn: ({ slug, staff, saved }) => {
      if (snapshot()?.sessionId !== account) throw new Error("Session changed");
      return request(
        "/favourites/" + encodeURIComponent(slug) + (staff == null ? "" : "?staff=" + staff),
        { method: saved ? "DELETE" : "PUT" },
      );
    },
    onMutate: async ({ slug, staff, saved }) => {
      await client.cancelQueries({ queryKey: key });
      const old = client.getQueryData(key);
      if (old)
        client.setQueryData(
          key,
          saved
            ? old.filter((r) => r.slug !== slug || r.staff !== staff)
            : [{ slug, staff, name: slug, available: false }, ...old],
        );
      return old;
    },
    onError: (err, args, old) => {
      if (snapshot()?.sessionId !== account) return;
      if (old) client.setQueryData(key, old);
      toast.error("Could not update saved favourites. Please retry.");
    },
    onSettled: () => client.invalidateQueries({ queryKey: key }),
  });
  if (dataMode === "mock" || !actor) return local;
  const rows = query.data ?? [];
  const isFavorite = (slug, staff = null) => rows.some((r) => r.slug === slug && r.staff === staff);
  function toggleFavorite(slug, staff = null) {
    if (!account) return toast.error("Sign in as a customer to save favourites.");
    if (client.isMutating({ mutationKey: key })) return;
    if (!query.data || query.isError) {
      void query.refetch();
      return toast.error("Loading saved favourites. Please retry.");
    }
    write.mutate({ slug, staff, saved: isFavorite(slug, staff) });
  }
  return {
    favorites: rows.map((r) => r.slug),
    rows,
    account,
    query,
    busy,
    saving: busy || (!!account && query.isPending),
    isFavorite,
    toggleFavorite,
  };
}

export function useSavedPage(rows) {
  const [page, setPage] = useState(0);
  const last = Math.max(0, Math.ceil(rows.length / 10) - 1);
  const current = Math.min(last, page);
  return { current, last, setPage, items: rows.slice(current * 10, current * 10 + 10) };
}
