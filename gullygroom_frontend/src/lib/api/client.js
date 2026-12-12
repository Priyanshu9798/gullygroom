// The single doorway between the screens and the data.
// - In 'mock' mode (default), data lives in this browser via localStorage.
// - In 'http' mode, requests go to your Spring Boot + MySQL backend at VITE_API_BASE_URL.

import { apiBaseUrl, dataMode } from "@/config/brand";
import { seed } from "@/mocks/seed";
import { execute, listShops, availability, planVisitIntent, DomainError } from "@/mocks/engine";

// The name under which the demo data is saved in this browser.
const KEY = "gullygroom-demo-v1";
const LEGACY_KEY = "barberbooking-demo-v1";

// The data currently in memory. Starts as the fresh demo data in mock mode,
// or an empty workspace shell in http mode until synced with Spring Boot.
let state = dataMode === "mock" ? seed() : null;
let hydrated = false;

// Screens that asked to be told when the data changes.
const listeners = new Set();

// Loads the saved demo data from this browser (once), and keeps other open tabs in step.
export function hydrateStore() {
  if (hydrated || typeof window === "undefined") return;
  hydrated = true;

  if (dataMode === "http") {
    // In Spring Boot HTTP mode, never read or write the local synthetic mock store.
    // Optionally hydrate the current session from Spring Boot (/auth/me) on startup.
    void refreshHttpWorkspace();
    return;
  }

  try {
    const saved = localStorage.getItem(KEY) ?? localStorage.getItem(LEGACY_KEY);
    if (saved) {
      const value = JSON.parse(saved);
      if (value && value.version === 1) {
        state = value;
        if (!localStorage.getItem(KEY)) {
          localStorage.setItem(KEY, saved);
          localStorage.removeItem(LEGACY_KEY);
        }
      }
    }
  } catch {
    localStorage.removeItem(KEY);
  }

  window.addEventListener("storage", (e) => {
    if (e.key === KEY && e.newValue) {
      try {
        state = JSON.parse(e.newValue);
        emit();
      } catch {
        // Ignore malformed local data.
      }
    }
  });
  emit();
}

// Tells every listening screen that the data changed.
function emit() {
  listeners.forEach((fn) => fn());
}

// Lets a screen start (and later stop) listening for changes.
export const subscribe = (fn) => {
  listeners.add(fn);
  return () => {
    listeners.delete(fn);
  };
};

// The current data, for React to read.
export const snapshot = () => state;

// Calls the Spring Boot server (http mode only) and turns a failed reply into a readable error.
export async function request(path, options = {}) {
  const res = await fetch(`${apiBaseUrl}${path}`, {
    ...options,
    credentials: "include",
    headers: {
      "Content-Type": "application/json",
      ...options.headers,
    },
  });

  if (!res.ok) {
    const body = await res
      .json()
      .catch(() => ({ message: "The service could not complete your request." }));
    throw new DomainError(
      body.code ?? String(res.status),
      body.message ?? "Request failed.",
      body.fieldErrors ?? null,
    );
  }

  if (res.status === 204) return null;
  return res.json();
}

// Pulls live workspace/session state from Spring Boot when VITE_DATA_MODE=http.
export async function refreshHttpWorkspace() {
  if (dataMode !== "http") return state;
  try {
    const data = await request("/workspace/bootstrap");
    if (data && typeof data === "object") {
      state = data;
      emit();
    }
  } catch {
    // Public routes still work even if no authenticated Spring Boot session exists yet.
  }
  return state;
}

// Maps frontend commands to Spring Boot REST endpoints.
async function dispatchHttpCommand(c) {
  switch (c.kind) {
    case "login":
      await request("/auth/login", {
        method: "POST",
        body: JSON.stringify({ email: c.email, password: c.password }),
      });
      break;

    case "logout":
      await request("/auth/logout", { method: "POST" });
      state = null;
      emit();
      return null;

    case "register":
      await request(c.role === "OWNER" ? "/auth/register-owner" : "/auth/register", {
        method: "POST",
        body: JSON.stringify({ name: c.name, email: c.email, password: c.password }),
      });
      break;

    case "resetPassword":
      await request("/auth/reset-password", {
        method: "POST",
        body: JSON.stringify({ email: c.email, password: c.password }),
      });
      break;

    case "book":
      if (c.walkIn !== undefined) {
        await request(`/owner/shops/${c.shopId}/walk-ins`, {
          method: "POST",
          headers: { "Idempotency-Key": c.intent },
          body: JSON.stringify({
            serviceIds: c.serviceIds,
            staffId: c.staffId,
            startAt: c.startAt,
            guestName: c.walkIn,
          }),
        });
      } else {
        await request("/bookings", {
          method: "POST",
          headers: { "Idempotency-Key": c.intent },
          body: JSON.stringify({
            shopId: c.shopId,
            serviceIds: c.serviceIds,
            staffId: c.staffId,
            startAt: c.startAt,
          }),
        });
      }
      break;

    case "transition": {
      const actionMap = {
        CONFIRMED: `/owner/bookings/${c.bookingId}/accept`,
        REJECTED: `/owner/bookings/${c.bookingId}/reject`,
        CANCELLED: `/bookings/${c.bookingId}/cancel`,
        CHECKED_IN: `/staff/bookings/${c.bookingId}/check-in`,
        IN_SERVICE: `/staff/bookings/${c.bookingId}/start`,
        COMPLETED: `/staff/bookings/${c.bookingId}/complete`,
        NO_SHOW: `/staff/bookings/${c.bookingId}/no-show`,
      };
      const endpoint = actionMap[c.status];
      if (!endpoint) {
        throw new DomainError("INVALID_TRANSITION", "Unsupported booking status transition.");
      }
      await request(endpoint, {
        method: "POST",
        body: JSON.stringify({ reason: c.reason, code: c.code }),
      });
      break;
    }

    case "reschedule":
      await request(`/bookings/${c.bookingId}/reschedule`, {
        method: "POST",
        body: JSON.stringify({ startAt: c.startAt, staffId: c.staffId }),
      });
      break;

    case "reassign":
      await request(`/owner/bookings/${c.bookingId}/reassign`, {
        method: "POST",
        body: JSON.stringify({ staffId: c.staffId }),
      });
      break;

    case "review":
      await request(`/bookings/${c.bookingId}/review`, {
        method: "POST",
        body: JSON.stringify({ rating: c.rating, text: c.text }),
      });
      break;

    case "shopDecision":
      if (c.approval === "APPROVED") {
        await request(`/admin/shops/${c.shopId}/approve`, {
          method: "POST",
          body: JSON.stringify({ reason: c.reason }),
        });
      } else if (c.approval === "REJECTED") {
        await request(`/admin/shops/${c.shopId}/reject`, {
          method: "POST",
          body: JSON.stringify({ reason: c.reason }),
        });
      } else if (c.approval === "CHANGES_REQUESTED") {
        await request(`/admin/shops/${c.shopId}/request-changes`, {
          method: "POST",
          body: JSON.stringify({ reason: c.reason }),
        });
      } else if (c.approval === "PENDING") {
        await request(`/owner/shops/${c.shopId}/submit`, {
          method: "POST",
          body: JSON.stringify({ reason: c.reason }),
        });
      } else if (c.operational === "SUSPENDED") {
        await request(`/admin/shops/${c.shopId}/suspend`, {
          method: "POST",
          body: JSON.stringify({ reason: c.reason }),
        });
      } else if (c.operational) {
        await request(`/owner/shops/${c.shopId}/availability`, {
          method: "PATCH",
          body: JSON.stringify({ operational: c.operational, reason: c.reason }),
        });
      }
      break;

    case "saveShop":
      await request(c.shop.id ? `/owner/shops/${c.shop.id}` : "/owner/shops", {
        method: c.shop.id ? "PATCH" : "POST",
        body: JSON.stringify(c.shop),
      });
      break;

    case "saveService":
      await request(
        c.service.id ? `/owner/services/${c.service.id}` : `/owner/shops/${c.shopId}/services`,
        {
          method: c.service.id ? "PATCH" : "POST",
          body: JSON.stringify(c.service),
        },
      );
      break;

    case "saveStaff":
      await request(
        c.staff.id ? `/owner/staff/${c.staff.id}` : `/owner/shops/${c.staff.shopId}/staff`,
        {
          method: c.staff.id ? "PATCH" : "POST",
          body: JSON.stringify(c.staff),
        },
      );
      break;

    case "block":
      await request(
        c.block.status === "PENDING" ? "/staff/leave" : `/owner/shops/${c.block.shopId}/blocks`,
        {
          method: "POST",
          body: JSON.stringify(c.block),
        },
      );
      break;

    case "removeBlock":
      await request(`/owner/blocks/${c.id}`, { method: "DELETE" });
      break;

    case "blockDecision":
      await request(`/owner/blocks/${c.id}/decision`, {
        method: "PATCH",
        body: JSON.stringify({ status: c.status }),
      });
      break;

    case "profile":
      await request("/users/me", {
        method: "PATCH",
        body: JSON.stringify({ name: c.name, phone: c.phone, preferences: c.preferences }),
      });
      break;

    case "reminderSettings":
      await request("/users/me/reminders", {
        method: "PATCH",
        body: JSON.stringify({
          channel: c.channel,
          leadMinutes: c.leadMinutes,
          phone: c.phone,
        }),
      });
      break;

    case "bookingReminder":
      await request(`/bookings/${c.bookingId}/reminder`, {
        method: "POST",
        body: JSON.stringify({
          enabled: c.enabled,
          channel: c.channel,
          leadMinutes: c.leadMinutes,
          phone: c.phone,
        }),
      });
      break;

    case "sendTestReminder":
      await request(`/bookings/${c.bookingId}/reminder/send`, {
        method: "POST",
        body: JSON.stringify({
          channel: c.channel,
          phone: c.phone,
        }),
      });
      break;

    case "password":
      await request("/users/me/password", {
        method: "PATCH",
        body: JSON.stringify({ currentPassword: c.current, newPassword: c.password }),
      });
      break;

    case "readNotice":
      await request(c.id === "all" ? "/notifications/read-all" : `/notifications/${c.id}/read`, {
        method: c.id === "all" ? "POST" : "PATCH",
      });
      break;

    case "ticket":
      await request("/support/tickets", {
        method: "POST",
        body: JSON.stringify({
          subject: c.subject,
          category: c.category,
          description: c.description,
          bookingId: c.bookingId,
        }),
      });
      break;

    case "resolveTicket":
      await request(`/admin/support/tickets/${c.id}`, {
        method: "PATCH",
        body: JSON.stringify({ resolution: c.resolution }),
      });
      break;

    case "moderateReview":
      await request(`/admin/reviews/${c.id}`, {
        method: "DELETE",
        body: JSON.stringify({ reason: c.reason }),
      });
      break;

    case "userStatus":
      await request(`/admin/users/${c.id}/status`, {
        method: "PATCH",
        body: JSON.stringify({ active: c.active, reason: c.reason }),
      });
      break;

    default:
      throw new DomainError("NOT_SUPPORTED", "This operation is not supported in HTTP mode.");
  }

  return refreshHttpWorkspace();
}

// What the screens actually call: list salons, get one salon, find free times, or run a command.
export const api = {
  async list(filters = {}) {
    if (dataMode === "http") {
      const params = new URLSearchParams(
        Object.entries(filters)
          .filter(([, v]) => v !== undefined && v !== "")
          .map(([k, v]) => [k, String(v)]),
      );
      return request(`/shops?${params.toString()}`);
    }
    hydrateStore();
    return listShops(state, filters);
  },

  async shop(shopId) {
    if (dataMode === "http") {
      return request(`/shops/${shopId}`);
    }
    hydrateStore();
    return state?.shops.find((x) => x.id === Number(shopId)) ?? null;
  },

  async slots(shopId, serviceIds, date, staffId = null) {
    if (dataMode === "http") {
      const staffParam = staffId ? `&staffId=${staffId}` : "";
      return request(
        `/shops/${shopId}/availability?serviceIds=${serviceIds.join(",")}&date=${date}${staffParam}`,
      );
    }
    hydrateStore();
    return availability(state, shopId, serviceIds, date, staffId);
  },

  // Natural-language occasion & day slot planner: calls Spring Boot POST /ai/visit-planner in http mode.
  async aiRecommend(prompt) {
    if (dataMode === "http") {
      return request("/ai/visit-planner", {
        method: "POST",
        body: JSON.stringify({ prompt, timezone: "Asia/Kolkata", now: new Date().toISOString() }),
      });
    }
    hydrateStore();
    return planVisitIntent(state, prompt);
  },

  async command(command) {
    if (dataMode === "http") {
      return dispatchHttpCommand(command);
    }
    hydrateStore();
    // Apply the change through the rule book, save it in this browser, then tell the screens.
    state = command.kind === "reset" ? seed() : execute(state, command);
    localStorage.setItem(KEY, JSON.stringify(state));
    emit();
    return state;
  },
};
