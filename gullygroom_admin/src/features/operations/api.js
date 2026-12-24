import { useRef } from "react";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { request } from "@/lib/api/client";
import { toast } from "sonner";

export function useResource(path) {
  return useQuery({
    queryKey: ["operations", path],
    enabled: !!path,
    staleTime: 0,
    queryFn: ({ signal }) => request(path, { signal, skipAuth: path.startsWith("/shops/") }),
  });
}
export function useWrite() {
  const client = useQueryClient();
  const busy = useRef(false);
  const mutation = useMutation({
    retry: false,
    mutationFn: ({ path, method, body }) =>
      request(path, { method, body: body instanceof FormData ? body : JSON.stringify(body) }),
    onError: (e) => toast.error(e.message),
    onSettled: () => client.invalidateQueries({ queryKey: ["operations"] }),
  });
  async function send(path, body, method = "POST", done) {
    if (busy.current) return;
    busy.current = true;
    try {
      const result = await mutation.mutateAsync({ path, method, body });
      done?.(result);
      if (!path.endsWith("/eligibility")) toast.success("Changes saved");
    } catch {
      /* The mutation displays the error. */
    } finally {
      busy.current = false;
    }
  }
  return { send, pending: mutation.isPending };
}
export const days = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"];
export const rupees = (value) =>
  new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR" }).format(value);
export const formatTime = (instant, zone) =>
  new Date(instant).toLocaleString("en-IN", {
    timeZone: zone,
    dateStyle: "medium",
    timeStyle: "short",
  });
// Resolve a salon wall time without interpreting it in the visitor's system zone.
export function instant(value, zone) {
  const wall = Date.parse(value + "Z");
  const formatter = new Intl.DateTimeFormat("sv-SE", {
    timeZone: zone,
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    hourCycle: "h23",
  });
  let timestamp = wall;
  for (let i = 0; i < 3; i++) {
    const local = formatter.format(timestamp).replace(" ", "T");
    if (local === value) return new Date(timestamp).toISOString();
    timestamp += wall - Date.parse(local + "Z");
  }
  throw new Error("Select a valid salon time.");
}
