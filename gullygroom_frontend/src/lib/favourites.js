import { useSyncExternalStore } from "react";
import {
  useQueries,
  useQuery,
  useQueryClient,
  useMutation,
  useIsMutating,
} from "@tanstack/react-query";
import { toast } from "sonner";
import { dataMode } from "@/config/brand";
import { request, snapshot, subscribe } from "./api/client";
import { useLocalFavorites } from "./utils";

export function useFavorites(targets = [], before = 0) {
  const local = useLocalFavorites(dataMode === "mock");
  const state = useSyncExternalStore(subscribe, snapshot);
  const actor = state?.users?.find((u) => u.id === state.sessionId);
  const account = dataMode === "http" && actor?.role === "CUSTOMER" ? actor.id : null;
  const client = useQueryClient();
  const key = ["favourites", account];
  const busy = useIsMutating({ mutationKey: key }) > 0;
  const pageKey = before ? [...key, "page", before] : key;
  async function read(url, signal) {
    if (!account || snapshot()?.sessionId !== account) throw new Error("Session changed");
    const result = await request(url, { signal, cache: "no-store" });
    if (signal.aborted || snapshot()?.sessionId !== account) throw new Error("Session changed");
    return result;
  }
  const query = useQuery({
    queryKey: pageKey,
    enabled: !!account,
    staleTime: 30000,
    retry: false,
    queryFn: async ({ signal }) => {
      const page = await read("/favourites?before=" + before, signal);
      const last = page.rows.at(-1)?.id;
      if (page.more && (!Number.isSafeInteger(last) || last <= 0 || (before && last >= before)))
        throw new Error("Invalid favourites cursor");
      return page;
    },
  });
  const rows = query.data?.rows ?? [];
  const listed = (slug, staff) => rows.some((r) => r.slug === slug && r.staff === staff);
  // An incomplete first page cannot establish absence. Share lookups for visible cards only.
  const missing =
    account && query.data?.more
      ? targets.filter(([slug, staff = null]) => !listed(slug, staff))
      : [];
  const status = useQueries({
    queries: missing.map(([slug, staff = null]) => ({
      queryKey: [...key, "membership", slug, staff],
      staleTime: 30000,
      retry: false,
      queryFn: ({ signal }) =>
        read(
          "/favourites/membership?slug=" +
            encodeURIComponent(slug) +
            (staff == null ? "" : "&staff=" + staff),
          signal,
        ),
    })),
  });
  const indexFor = (slug, staff) =>
    missing.findIndex(([name, id = null]) => name === slug && id === staff);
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
      const old = client.getQueryData(pageKey);
      if (old)
        client.setQueryData(pageKey, {
          ...old,
          rows: saved
            ? old.rows.filter((r) => r.slug !== slug || r.staff !== staff)
            : [{ slug, staff, name: slug, available: false }, ...old.rows],
        });
      return old;
    },
    onError: (err, args, old) => {
      if (snapshot()?.sessionId !== account) return;
      if (old) client.setQueryData(pageKey, old);
      toast.error("Could not update saved favourites. Please retry.");
    },
    onSettled: () => client.invalidateQueries({ queryKey: key }),
  });
  if (dataMode === "mock") return local;
  const isFavorite = (slug, staff = null) =>
    listed(slug, staff) || status[indexFor(slug, staff)]?.data?.saved === true;
  function toggleFavorite(slug, staff = null) {
    if (!account)
      return toast.error("Sign in as a customer to save favourites.", {
        action: { label: "Sign in", onClick: () => window.location.assign("/login") },
      });
    if (client.isMutating({ mutationKey: key })) return;
    const lookup = status[indexFor(slug, staff)];
    if (lookup && !lookup.data) {
      void lookup.refetch();
      return toast.error("Check saved status and retry.");
    }
    if (!query.data || query.isError) {
      void query.refetch();
      return toast.error("Loading saved favourites. Please retry.");
    }
    write.mutate({ slug, staff, saved: isFavorite(slug, staff) });
  }
  return {
    needsLogin: !actor,
    count: query.data?.total ?? rows.length,
    favorites: rows.map((r) => r.slug),
    rows,
    account,
    query,
    busy,
    saving: busy || status.some((q) => q.isPending) || (!!account && query.isPending),
    isFavorite,
    toggleFavorite,
  };
}
