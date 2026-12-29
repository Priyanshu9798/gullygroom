import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Heart, Gift, Mail, CalendarClock, Star, ShieldCheck } from "lucide-react";
import { toast } from "sonner";
import { dataMode } from "@/config/brand";
import { request, snapshot } from "@/lib/api/client";

const rows = [
  {
    key: "favouriteOffers",
    title: "Favourite salon offers",
    description: "Updates from your saved salons.",
    icon: Heart,
    group: "Offers & promotions",
  },
  {
    key: "platformOffers",
    title: "GullyGroom offers",
    description: "Eligible platform offers and campaigns.",
    icon: Gift,
    group: "Offers & promotions",
  },
  {
    key: "promotionalEmail",
    title: "Promotional emails",
    description: "Receive eligible offers by email after opting in.",
    icon: Mail,
    group: "Offers & promotions",
  },
  {
    key: "appointmentReminders",
    title: "Appointment reminders",
    description: "Email reminders for upcoming appointments.",
    icon: CalendarClock,
    group: "Reminders",
  },
  {
    key: "reviewReminders",
    title: "Review reminders",
    description: "Optional in-app prompts after eligible completed visits.",
    icon: Star,
    group: "Reminders",
  },
];

export function NotificationPreferences({ customerId }) {
  const client = useQueryClient();
  const key = ["notification-preferences", customerId];
  const live = dataMode === "http";
  const query = useQuery({
    queryKey: key,
    enabled: live && !!customerId,
    retry: false,
    queryFn: ({ signal }) =>
      request("/users/me/notification-preferences", { signal, cache: "no-store" }),
  });
  const update = useMutation({
    retry: false,
    mutationFn: async ({ name, enabled }) => {
      if (snapshot()?.sessionId !== customerId) throw new Error("Session changed");
      if (name === "appointmentReminders")
        await request(`/notifications/reminders/${enabled}`, { method: "POST" });
      else if (name === "reviewReminders")
        await request(`/notifications/optional/REVIEW/${enabled}`, { method: "POST" });
      else
        return request("/users/me/notification-preferences", {
          method: "PATCH",
          body: JSON.stringify({ [name]: enabled }),
        });
      return request("/users/me/notification-preferences", { cache: "no-store" });
    },
    onMutate: () => client.cancelQueries({ queryKey: key }),
    onSuccess: (saved) => {
      if (snapshot()?.sessionId !== customerId) return;
      client.setQueryData(key, saved);
      toast.success("Notification preferences saved.");
    },
    onError: () => toast.error("Could not save preferences. Please retry."),
    onSettled: () => client.invalidateQueries({ queryKey: key }),
  });
  return (
    <section
      aria-labelledby="notification-preferences-title"
      className="rounded-2xl border bg-white p-5 sm:p-7"
    >
      <h2 id="notification-preferences-title" className="text-xl font-semibold">
        Notification preferences
      </h2>
      <p className="mt-1 text-sm text-stone-600">
        Choose what you would like to hear from GullyGroom.
      </p>
      {!live && (
        <p role="status" className="mt-4 text-sm">
          Design preview. Sign in to the connected app to change these settings.
        </p>
      )}
      {live && query.isPending && (
        <p role="status" className="mt-4">
          Loading preferences...
        </p>
      )}
      {live && query.isError && (
        <p role="alert" className="mt-4">
          Could not load preferences.{" "}
          <button type="button" onClick={() => query.refetch()} className="underline">
            Retry
          </button>
        </p>
      )}
      {update.isError && (
        <p role="alert" className="mt-4">
          Your last change was not saved.
        </p>
      )}
      {["Offers & promotions", "Reminders"].map((group) => (
        <div key={group} className="mt-6">
          <h3 className="text-xs font-semibold uppercase tracking-wide text-orange-800">{group}</h3>
          {rows
            .filter((row) => row.group === group)
            .map(({ key: name, title, description, icon: notificationIcon }) => (
              <label
                key={name}
                className="flex min-h-20 cursor-pointer items-center gap-3 border-b py-4"
              >
                <span className="rounded-lg bg-orange-50 p-2 text-orange-800">
                  {notificationIcon &&
                    (() => {
                      const NotificationIcon = notificationIcon;
                      return <NotificationIcon size={18} aria-hidden="true" />;
                    })()}
                </span>
                <span className="min-w-0 flex-1">
                  <span className="block font-medium">{title}</span>
                  <span className="block text-sm text-stone-600">{description}</span>
                </span>
                <input
                  type="checkbox"
                  className="h-6 w-6 accent-orange-700 focus-visible:outline focus-visible:outline-2 focus-visible:outline-orange-700"
                  checked={live ? query.data?.[name] === true : false}
                  disabled={
                    !live || !query.data || update.isPending || snapshot()?.sessionId !== customerId
                  }
                  onChange={(event) => update.mutate({ name, enabled: event.target.checked })}
                />
              </label>
            ))}
        </div>
      ))}
      <div className="mt-6 flex gap-3 text-sm">
        <ShieldCheck size={18} className="text-orange-800" aria-hidden="true" />
        <p>
          <strong>Essential notifications remain enabled.</strong>
          <br />
          Important booking, payment and account security updates are independent of promotional
          choices.
        </p>
      </div>
    </section>
  );
}
