// Two small React helpers the screens use: one to read the data, one to change it.

import { useEffect, useSyncExternalStore } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api, hydrateStore, snapshot, subscribe } from "./client";

// Gives a screen the current data and re-draws it whenever the data changes.
export function useStore() {
  const value = useSyncExternalStore(subscribe, snapshot);
  const qc = useQueryClient();

  useEffect(() => {
    hydrateStore();
    return subscribe(() => {
      void qc.invalidateQueries();
    });
  }, [qc]);

  return value;
}

// Gives a screen a way to run a command. Errors appear as a small pop-up message.
export function useCommand() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (c) => api.command(c),
    onSuccess: (_s, c) => {
      if (["login", "logout", "demoLogin", "reset"].includes(c.kind)) qc.clear();
      else void qc.invalidateQueries();
    },
    onError: (e) => toast.error(e.message),
  });
}
