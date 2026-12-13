// Central doorway between React screens and GullyGroom data sources.

import { apiBaseUrl, dataMode } from "@/config/brand";
import { seed } from "@/mocks/seed";
import { execute, listShops, DomainError } from "@/mocks/engine";

const KEY = "gullygroom-demo-v1";
const LEGACY_KEY = "barberbooking-demo-v1";
let state = dataMode === "mock" ? seed() : null;
let hydrated = false;
let accessToken = null;
let csrfToken = null;
let csrfHeaderName = null;
let refreshPromise = null;
const listeners = new Set();

export function subscribe(fn) {
  listeners.add(fn);
  return () => listeners.delete(fn);
}

function emit() {
  listeners.forEach((fn) => fn());
}

export const snapshot = () => state;

function notSupported() {
  throw new DomainError(
    "NOT_AVAILABLE",
    "This feature is not implemented in the current backend module.",
  );
}

async function parseProblem(response) {
  const body = await response
    .clone()
    .json()
    .catch(() => null);
  const error = new DomainError(
    body?.code ?? body?.type ?? String(response.status),
    body?.detail ?? body?.message ?? "The service could not complete your request.",
    body?.fieldErrors ?? null,
  );
  error.status = response.status;
  return error;
}

async function ensureCsrf() {
  if (csrfToken) return csrfToken;
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 15000);
  try {
    const response = await fetch(`${apiBaseUrl}/auth/csrf`, {
      method: "GET",
      credentials: "include",
      signal: controller.signal,
    });
    if (!response.ok) throw await parseProblem(response);
    const body = await response.json();
    if (!body.token || !body.headerName) {
      throw new DomainError(
        "CSRF_CONFIGURATION_ERROR",
        "The service did not provide the required CSRF token metadata.",
      );
    }
    csrfToken = body.token;
    csrfHeaderName = body.headerName;
    return csrfToken;
  } finally {
    clearTimeout(timeout);
  }
}

async function refreshAccessToken() {
  if (refreshPromise) return refreshPromise;
  refreshPromise = (async () => {
    const token = await ensureCsrf();
    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), 15000);
    try {
      const response = await fetch(`${apiBaseUrl}/auth/refresh`, {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json", [csrfHeaderName]: token },
        signal: controller.signal,
      });
      if (!response.ok) {
        accessToken = null;
        throw await parseProblem(response);
      }
      const body = await response.json();
      accessToken = body.accessToken;
      return accessToken;
    } finally {
      clearTimeout(timeout);
    }
  })();

  try {
    return await refreshPromise;
  } finally {
    refreshPromise = null;
  }
}

async function coordinatedRefresh() {
  if (typeof navigator !== "undefined" && navigator.locks?.request) {
    return navigator.locks.request("gullygroom-refresh", refreshAccessToken);
  }
  return refreshAccessToken();
}

export async function request(path, options = {}) {
  const { retry = true, ...fetchOptions } = options;
  const method = (fetchOptions.method || "GET").toUpperCase();
  const unsafe = !["GET", "HEAD", "OPTIONS"].includes(method);
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), options.timeoutMs ?? 15000);

  try {
    const headers = new Headers(fetchOptions.headers || {});
    if (fetchOptions.body && !headers.has("Content-Type")) {
      headers.set("Content-Type", "application/json");
    }
    if (accessToken && !options.skipAuth) {
      headers.set("Authorization", `Bearer ${accessToken}`);
    }
    if (unsafe) {
      const token = await ensureCsrf();
      headers.set(csrfHeaderName, token);
    }

    let response = await fetch(`${apiBaseUrl}${path}`, {
      ...fetchOptions,
      credentials: "include",
      headers,
      signal: fetchOptions.signal ? fetchOptions.signal : controller.signal,
    });

    if (response.status === 401 && retry && accessToken && !options.skipAuth) {
      try {
        await coordinatedRefresh();
      } catch {
        accessToken = null;
        throw await parseProblem(response);
      }
      headers.set("Authorization", `Bearer ${accessToken}`);
      const retryController = new AbortController();
      response = await fetch(`${apiBaseUrl}${path}`, {
        ...fetchOptions,
        credentials: "include",
        headers,
        signal: fetchOptions.signal ? fetchOptions.signal : retryController.signal,
      });
    }

    if (!response.ok) throw await parseProblem(response);
    if (response.status === 204) return null;
    return response.json();
  } catch (error) {
    if (error instanceof DomainError) throw error;
    if (error?.name === "AbortError") {
      throw new DomainError("REQUEST_TIMEOUT", "The request timed out. Please retry.");
    }
    throw new DomainError("NETWORK_ERROR", "Could not reach the GullyGroom service.");
  } finally {
    clearTimeout(timeout);
  }
}

function mapUser(me) {
  return {
    id: me.id,
    name: me.fullName || me.email,
    email: me.email,
    phone: me.mobileE164 || "",
    role: me.role,
    active: me.accountStatus === "ACTIVE",
    accountStatus: me.accountStatus,
    mobileVerified: me.mobileVerified,
    preferences: me.reminderChannel !== "NONE",
    reminderChannel: me.reminderChannel,
    reminderLeadMinutes: me.reminderLeadMinutes,
  };
}

function mapShop(shop) {
  const address = shop.address;
  const hours = Array.from({ length: 7 }, () => ({
    open: false,
    start: 9,
    end: 20,
    breakStart: null,
    breakEnd: null,
  }));
  for (const day of shop.businessHours || []) {
    const index = day.dayOfWeek === 7 ? 0 : day.dayOfWeek;
    if (day.closed) {
      hours[index] = {
        open: false,
        start: 9,
        end: 20,
        breakStart: null,
        breakEnd: null,
      };
    } else {
      const first = day.intervals?.[0];
      const last = day.intervals?.[day.intervals.length - 1];
      if (first && last) {
        hours[index] = {
          open: true,
          start: Number(first.startTime.slice(0, 2)),
          end: Number(last.endTime.slice(0, 2)),
          breakStart: null,
          breakEnd: null,
        };
      }
    }
  }
  return {
    id: shop.slug || String(shop.publicId || shop.id),
    numericId: shop.id,
    publicId: shop.publicId,
    ownerId: null,
    name: shop.name,
    type: shop.shopType,
    area: address?.locality || address?.city || "",
    address: address?.addressLine1 || "",
    description: shop.description || "",
    image: shop.shopType === "LADIES" ? "ladies" : shop.shopType === "GENTS" ? "gents" : "unisex",
    gallery: [],
    approval: shop.status === "ACTIVE" ? "APPROVED" : shop.status,
    operational: shop.status,
    status: shop.status,
    statusVersion: shop.version,
    verifiedAt: shop.verifiedAt,
    latitude: address?.latitude,
    longitude: address?.longitude,
    amenities: shop.amenities || [],
    businessHours: shop.businessHours || [],
    policy: shop.policy,
    hours,
    start: 9,
    end: 20,
    services: [],
    staff: [],
    bookings: [],
    reviews: [],
    window: shop.policy?.maxAdvanceDays || 30,
    notice: shop.policy?.minAdvanceMinutes || 30,
    buffer: shop.policy?.cleanupBufferMinutes || 5,
  };
}

function emptyHttpState(me = null) {
  return {
    version: 1,
    sessionId: me?.id ?? null,
    users: me ? [mapUser(me)] : [],
    shops: [],
    bookings: [],
    staff: [],
    services: [],
    blocks: [],
    reviews: [],
    notices: [],
  };
}

async function hydrateHttpUser() {
  if (!accessToken) {
    try {
      await coordinatedRefresh();
    } catch {
      accessToken = null;
      return null;
    }
  }
  try {
    return await request("/users/me", { retry: false });
  } catch (error) {
    if (error.status === 401 || error.status === "401") {
      accessToken = null;
    }
    return null;
  }
}

export async function refreshHttpWorkspace() {
  if (dataMode !== "http") return state;
  const me = await hydrateHttpUser();
  if (!me) {
    state = null;
    emit();
    return state;
  }
  const next = emptyHttpState(me);
  try {
    if (me.role === "OWNER") {
      const shops = await request("/owner/shops");
      next.shops = shops.map(mapShop);
    } else if (me.role === "ADMIN") {
      const page = await request("/admin/shops?page=0&size=50");
      next.shops = page.items.map(mapShop);
    }
  } catch {
    // Protected workspace data can be unavailable independently of profile/session data.
  }
  state = next;
  emit();
  return state;
}

export async function logoutAll() {
  await request("/auth/logout-all", { method: "POST", body: "{}" });
  accessToken = null;
  state = null;
  emit();
}

export function hydrateStore() {
  if (hydrated || typeof window === "undefined") return;
  hydrated = true;

  if (dataMode === "http") {
    void refreshHttpWorkspace();
    return;
  }

  try {
    const saved = localStorage.getItem(KEY) ?? localStorage.getItem(LEGACY_KEY);
    if (saved) {
      const value = JSON.parse(saved);
      if (value?.version === 1) state = value;
    }
  } catch {
    localStorage.removeItem(KEY);
  }
  window.addEventListener("storage", (event) => {
    if (event.key === KEY && event.newValue) {
      try {
        state = JSON.parse(event.newValue);
        emit();
      } catch {
        // Ignore malformed demo state.
      }
    }
  });
  emit();
}

async function dispatchHttpCommand(command) {
  switch (command.kind) {
    case "login": {
      const token = await request("/auth/login", {
        method: "POST",
        skipAuth: true,
        retry: false,
        body: JSON.stringify({ identifier: command.email, password: command.password }),
      });
      accessToken = token.accessToken;
      return refreshHttpWorkspace();
    }
    case "register":
      return request("/auth/register", {
        method: "POST",
        skipAuth: true,
        retry: false,
        body: JSON.stringify({
          fullName: command.name,
          email: command.email,
          password: command.password,
          mobile: command.mobile || null,
          role: command.role,
          termsAccepted: command.termsAccepted !== false,
        }),
      });
    case "verifyEmail":
      return request("/auth/verify-email", {
        method: "POST",
        skipAuth: true,
        retry: false,
        body: JSON.stringify({ email: command.email, otp: command.otp }),
      });
    case "resendEmail":
      return request("/auth/resend-email-otp", {
        method: "POST",
        skipAuth: true,
        retry: false,
        body: JSON.stringify({ email: command.email }),
      });
    case "forgotPassword":
      return request("/auth/forgot-password", {
        method: "POST",
        skipAuth: true,
        retry: false,
        body: JSON.stringify({ email: command.email }),
      });
    case "resetPassword":
      return request("/auth/reset-password", {
        method: "POST",
        skipAuth: true,
        retry: false,
        body: JSON.stringify({ token: command.token, newPassword: command.password }),
      });
    case "logout":
      await request("/auth/logout", { method: "POST", body: "{}" });
      accessToken = null;
      state = null;
      emit();
      return null;
    case "profile":
      await request("/users/me", {
        method: "PATCH",
        body: JSON.stringify({
          fullName: command.name,
          reminderChannel: command.reminderChannel || "EMAIL",
          reminderLeadMinutes: command.reminderLeadMinutes || 30,
        }),
      });
      return refreshHttpWorkspace();
    case "password":
      await request("/users/me/change-password", {
        method: "POST",
        body: JSON.stringify({ currentPassword: command.current, newPassword: command.password }),
      });
      accessToken = null;
      state = null;
      emit();
      return null;
    case "sendMobileOtp":
      return request("/auth/mobile/send-otp", {
        method: "POST",
        body: JSON.stringify({
          mobile: command.mobile,
          currentPassword: command.currentPassword || null,
        }),
      });
    case "verifyMobileOtp":
      await request("/auth/mobile/verify-otp", {
        method: "POST",
        body: JSON.stringify({ mobile: command.mobile, otp: command.otp }),
      });
      return refreshHttpWorkspace();
    case "saveShop": {
      const shop = command.shop;
      if (!shop.numericId) {
        const created = await request("/owner/shops", {
          method: "POST",
          body: JSON.stringify({
            name: shop.name,
            description: shop.description || null,
            shopType: shop.type,
            contactEmail: shop.contactEmail || null,
            contactMobile: shop.contactMobile || null,
            websiteUrl: shop.websiteUrl || null,
            businessRegNumber: shop.businessRegNumber || null,
          }),
        });
        if (shop.address) {
          await request(`/owner/shops/${created.id}/address`, {
            method: "PUT",
            body: JSON.stringify({
              addressLine1: shop.address,
              addressLine2: null,
              landmark: null,
              locality: shop.area,
              city: "Jabalpur",
              district: null,
              state: "Madhya Pradesh",
              postalCode: shop.postalCode || "482001",
              countryCode: "IN",
              latitude: shop.latitude ?? null,
              longitude: shop.longitude ?? null,
              timezone: "Asia/Kolkata",
            }),
          });
        }
        if (shop.approval === "PENDING") {
          await request(`/owner/shops/${created.id}/submit`, {
            method: "POST",
            body: "{}",
          });
        }
        return refreshHttpWorkspace();
      }
      await request(`/owner/shops/${shop.numericId}`, {
        method: "PATCH",
        body: JSON.stringify({
          name: shop.name,
          description: shop.description,
          shopType: shop.type,
          contactEmail: shop.contactEmail,
          contactMobile: shop.contactMobile,
          websiteUrl: shop.websiteUrl,
          businessRegNumber: shop.businessRegNumber,
          version: shop.statusVersion,
        }),
      });
      if (shop.address) {
        await request(`/owner/shops/${shop.numericId}/address`, {
          method: "PUT",
          body: JSON.stringify({
            addressLine1: shop.address,
            addressLine2: null,
            landmark: null,
            locality: shop.area,
            city: "Jabalpur",
            district: null,
            state: "Madhya Pradesh",
            postalCode: shop.postalCode || "482001",
            countryCode: "IN",
            latitude: shop.latitude ?? null,
            longitude: shop.longitude ?? null,
            timezone: "Asia/Kolkata",
          }),
        });
      }
      if (shop.approval === "PENDING") {
        await request(`/owner/shops/${shop.numericId}/submit`, {
          method: "POST",
          body: "{}",
        });
      }
      return refreshHttpWorkspace();
    }
    case "shopDecision": {
      const numericShopId =
        state?.shops.find((shop) => shop.id === command.shopId)?.numericId ?? command.shopId;
      const role = state?.users.find((user) => user.id === state.sessionId)?.role;
      if (
        role === "OWNER" &&
        (command.operational === "PAUSED" || command.operational === "ACTIVE")
      ) {
        const endpoint =
          command.operational === "PAUSED"
            ? `/owner/shops/${numericShopId}/pause`
            : `/owner/shops/${numericShopId}/resume`;
        await request(endpoint, { method: "POST", body: "{}" });
        return refreshHttpWorkspace();
      }
      if (command.approval === "APPROVED") {
        await request(`/admin/shops/${numericShopId}/approve`, {
          method: "POST",
          body: JSON.stringify({ reason: command.reason }),
        });
      } else if (command.approval === "REJECTED") {
        await request(`/admin/shops/${numericShopId}/reject`, {
          method: "POST",
          body: JSON.stringify({ reason: command.reason }),
        });
      } else if (command.operational === "SUSPENDED") {
        await request(`/admin/shops/${numericShopId}/suspend`, {
          method: "POST",
          body: JSON.stringify({ reason: command.reason }),
        });
      } else if (command.operational === "ACTIVE") {
        await request(`/admin/shops/${numericShopId}/restore`, {
          method: "POST",
          body: JSON.stringify({ reason: command.reason, restoreToStatus: "ACTIVE" }),
        });
      } else if (command.approval === "PENDING") {
        await request(`/owner/shops/${numericShopId}/submit`, { method: "POST", body: "{}" });
      } else if (command.operational === "PAUSED") {
        await request(`/owner/shops/${numericShopId}/pause`, { method: "POST", body: "{}" });
      } else {
        throw notSupported();
      }
      return refreshHttpWorkspace();
    }
    default:
      throw notSupported();
  }
}

export const api = {
  async list(filters = {}) {
    if (dataMode === "http") {
      const params = new URLSearchParams();
      if (filters.q) params.set("q", filters.q);
      if (filters.area) params.set("locality", filters.area);
      if (filters.city) params.set("city", filters.city);
      if (filters.type) params.set("shopType", filters.type);
      if (filters.category) params.set("category", filters.category);
      if (filters.amenity) params.set("amenity", filters.amenity);
      params.set("page", String(filters.page ?? 0));
      params.set("size", "20");
      const page = await request(`/shops?${params.toString()}`);
      return { ...page, items: page.items.map(mapShop) };
    }
    hydrateStore();
    return listShops(state, filters);
  },
  async shop(slug) {
    if (dataMode === "http") {
      const shop = await request(`/shops/${encodeURIComponent(slug)}`);
      return mapShop(shop);
    }
    hydrateStore();
    return state?.shops.find((x) => x.id === Number(slug)) ?? null;
  },
  async slots() {
    throw notSupported();
  },
  async aiRecommend() {
    throw notSupported();
  },
  async command(command) {
    if (dataMode === "http") return dispatchHttpCommand(command);
    hydrateStore();
    state = command.kind === "reset" ? seed() : execute(state, command);
    localStorage.setItem(KEY, JSON.stringify(state));
    emit();
    return state;
  },
};
