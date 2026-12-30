// Central doorway between React screens and GullyGroom data sources.

import { apiBaseUrl, dataMode } from "@/config/brand";
import { seed } from "@/mocks/seed";
import { execute, listShops, DomainError } from "@/mocks/engine";

const KEY = "gullygroom-demo-v1";
const LEGACY_KEY = "barberbooking-demo-v1";
let state = dataMode === "mock" ? seed() : emptyHttpState();
let hydrated = false;
let accessToken = null;
let csrfToken = null;
let csrfHeaderName = null;
let csrfPromise = null;
let refreshPromise = null;
let sessionRevision = 0;
const activeReadControllers = new Set();
function invalidateActiveReads() {
  sessionRevision += 1;
  for (const controller of activeReadControllers) controller.abort();
  activeReadControllers.clear();
}
let workspaceRefreshPromise = null;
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

const errorMessages = {
  400: "Check the submitted details.",
  401: "Sign in again to continue.",
  403: "The request was denied. Reload the page and check your access.",
  404: "This resource is unavailable.",
  409: "This record changed. Reload it before saving.",
  422: "Check the submitted details.",
  429: "Too many attempts. Please wait before trying again.",
  502: "The service is temporarily unavailable.",
  503: "The service is temporarily unavailable.",
  504: "The service did not respond in time.",
};
async function parseProblem(response) {
  const body = await response
    .clone()
    .json()
    .catch(() => null);
  const error = new DomainError(
    body?.code ?? body?.type ?? String(response.status),
    body?.detail ??
      body?.message ??
      errorMessages[response.status] ??
      "The service could not complete your request.",
    body?.fieldErrors ?? null,
  );
  error.status = response.status;
  error.title = body?.title ?? null;
  error.instance = body?.instance ?? null;
  error.correlationId = body?.correlationId ?? response.headers.get("X-Correlation-ID");
  error.timestamp = body?.timestamp ?? null;
  error.retryAfter = response.headers.get("Retry-After");
  return error;
}

async function ensureCsrf() {
  if (csrfToken && document.cookie.split("; ").includes("XSRF-TOKEN=" + csrfToken))
    return csrfToken;
  if (!csrfPromise) {
    csrfPromise = (async () => {
      const revision = sessionRevision;
      const controller = new AbortController();
      const timeout = setTimeout(() => controller.abort(), 35000);
      try {
        const response = await fetchWithAvailabilityRetry(`${apiBaseUrl}/auth/csrf`, {
          method: "GET",
          cache: "no-store",
          credentials: "include",
          signal: controller.signal,
        });
        if (!response.ok) throw await parseProblem(response);
        const body = await response.json();
        if (revision !== sessionRevision)
          throw new DomainError("SESSION_CHANGED", "Session changed.");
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
    })();
  }
  try {
    return await csrfPromise;
  } finally {
    csrfPromise = null;
  }
}

function retryDelay(response, attempt) {
  const retryAfter = response.headers.get("Retry-After");
  if (retryAfter) {
    const seconds = Number(retryAfter);
    if (Number.isFinite(seconds)) return Math.min(Math.max(seconds * 1000, 0), 35000);
    const dateDelay = Date.parse(retryAfter) - Date.now();
    if (Number.isFinite(dateDelay)) return Math.min(Math.max(dateDelay, 0), 35000);
  }
  return Math.min(1000 * 2 ** attempt, 5000);
}

async function waitForRetry(delay, signal) {
  if (signal?.aborted) throw new DOMException("Request aborted.", "AbortError");
  await new Promise((resolve, reject) => {
    const timer = setTimeout(resolve, delay);
    signal?.addEventListener(
      "abort",
      () => {
        clearTimeout(timer);
        reject(new DOMException("Request aborted.", "AbortError"));
      },
      { once: true },
    );
  });
}

async function fetchWithAvailabilityRetry(url, options, attempts = 6) {
  if (options.uploadProgress) {
    return new Promise((resolve, reject) => {
      const xhr = new XMLHttpRequest();
      const abort = () => xhr.abort();
      options.signal.throwIfAborted();
      xhr.open(options.method, url);
      xhr.withCredentials = true;
      options.headers.forEach((value, key) => xhr.setRequestHeader(key, value));
      xhr.upload.onprogress = (e) => {
        if (e.lengthComputable) options.uploadProgress(Math.round((100 * e.loaded) / e.total));
      };
      xhr.onabort = () => reject(options.signal.reason);
      xhr.onerror = () => reject(new Error("Upload failed"));
      xhr.onload = () => {
        const headers = new Headers();
        for (const name of ["Content-Type", "X-Correlation-ID", "Retry-After"]) {
          const value = xhr.getResponseHeader(name);
          if (value !== null) headers.set(name, value);
        }
        const empty = [204, 205, 304].includes(xhr.status);
        resolve(new Response(empty ? null : xhr.responseText, { status: xhr.status, headers }));
      };
      xhr.onloadend = () => options.signal.removeEventListener("abort", abort);
      options.signal.addEventListener("abort", abort, { once: true });
      xhr.send(options.body);
    });
  }
  const method = (options.method || "GET").toUpperCase();
  const mayRetry = ["GET", "HEAD", "OPTIONS"].includes(method);
  for (let attempt = 0; ; attempt += 1) {
    options.signal?.throwIfAborted();
    let response;
    try {
      response = await fetch(url, options);
    } catch (error) {
      if (
        !mayRetry ||
        error?.name === "AbortError" ||
        options.signal?.aborted ||
        attempt >= attempts
      )
        throw error;
      await waitForRetry(Math.min(1000 * 2 ** attempt, 5000), options.signal);
      continue;
    }
    if (!mayRetry || attempt >= attempts || ![502, 503, 504].includes(response.status)) {
      return response;
    }
    await waitForRetry(retryDelay(response, attempt), options.signal);
  }
}

async function refreshAccessToken() {
  if (refreshPromise) return refreshPromise;
  refreshPromise = (async () => {
    const revision = sessionRevision;
    const token = await ensureCsrf();
    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), 35000);
    try {
      const response = await fetch(`${apiBaseUrl}/auth/refresh`, {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json", [csrfHeaderName]: token },
        signal: controller.signal,
      });
      if (revision !== sessionRevision)
        throw new DomainError("SESSION_CHANGED", "Session changed.");
      if (!response.ok) {
        const error = await parseProblem(response);
        if (response.status === 401) accessToken = null;
        if (response.status === 403) clearCsrf();
        throw error;
      }
      const body = await response.json();
      if (revision !== sessionRevision)
        throw new DomainError("SESSION_CHANGED", "Session changed.");
      clearCsrf();
      if (!body?.accessToken)
        throw new DomainError("INVALID_RESPONSE", "Session renewal could not be confirmed.");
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

let coordinatedPromise;
function coordinatedRefresh() {
  if (!coordinatedPromise) {
    coordinatedPromise = lockedRefresh().finally(() => {
      coordinatedPromise = null;
    });
  }
  return coordinatedPromise;
}
async function lockedRefresh() {
  if (typeof navigator !== "undefined" && navigator.locks?.request) {
    return navigator.locks.request("gullygroom-refresh", refreshAccessToken);
  }
  return refreshAccessToken();
}

export async function request(path, options = {}) {
  const { blob = false, retry = true, skipAuth, timeoutMs = 35000, ...fetchOptions } = options;
  const method = (fetchOptions.method || "GET").toUpperCase();
  const unsafe = !["GET", "HEAD", "OPTIONS"].includes(method);
  const revision = sessionRevision;
  const controller = new AbortController();
  if (!unsafe) activeReadControllers.add(controller);
  const timeout = setTimeout(() => controller.abort(), timeoutMs);

  try {
    const sentToken = accessToken;
    const signal = fetchOptions.signal
      ? AbortSignal.any([fetchOptions.signal, controller.signal])
      : controller.signal;
    const headers = new Headers(fetchOptions.headers || {});
    if (
      fetchOptions.body &&
      !(fetchOptions.body instanceof FormData) &&
      !headers.has("Content-Type")
    ) {
      headers.set("Content-Type", "application/json");
    }
    if (accessToken && !skipAuth) {
      headers.set("Authorization", `Bearer ${accessToken}`);
    }
    if (unsafe) {
      const token = await ensureCsrf();
      if (revision !== sessionRevision)
        throw new DomainError("SESSION_CHANGED", "Session changed.");
      headers.set(csrfHeaderName, token);
    }

    let response = await fetchWithAvailabilityRetry(`${apiBaseUrl}${path}`, {
      ...fetchOptions,
      credentials: "include",
      headers,
      signal,
    });
    if (revision !== sessionRevision) throw new DomainError("SESSION_CHANGED", "Session changed.");

    if (response.status === 401 && retry && sentToken && accessToken && !skipAuth) {
      try {
        if (accessToken === sentToken) await coordinatedRefresh();
      } catch (error) {
        if (error.status === 401 || error.status === "401") {
          accessToken = null;
          state = emptyHttpState(null, "ready");
          emit();
          throw await parseProblem(response);
        }
        throw error;
      }
      if (unsafe || !accessToken) {
        throw await parseProblem(response);
      }
      headers.set("Authorization", `Bearer ${accessToken}`);
      response = await fetchWithAvailabilityRetry(`${apiBaseUrl}${path}`, {
        ...fetchOptions,
        credentials: "include",
        headers,
        signal,
      });
      if (revision !== sessionRevision)
        throw new DomainError("SESSION_CHANGED", "Session changed.");
    }

    if (response.status === 403 && unsafe) clearCsrf();
    if (!response.ok) throw await parseProblem(response);
    if (response.status === 204) return null;
    if (blob) return await response.blob();
    return await response.json();
  } catch (error) {
    if (revision !== sessionRevision) {
      throw new DomainError("SESSION_CHANGED", "Session changed.");
    }
    if (options.signal?.aborted) throw options.signal.reason;
    if (error instanceof DomainError) throw error;
    if (error?.name === "AbortError") {
      throw new DomainError("REQUEST_TIMEOUT", "The request timed out. Please retry.");
    }
    throw new DomainError("NETWORK_ERROR", "Could not reach the GullyGroom service.");
  } finally {
    activeReadControllers.delete(controller);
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
    shopIds: [],
    staffId: null,
  };
}

function mapBusinessHours(days) {
  if (!Array.isArray(days)) return null;
  const hours = Array.from({ length: 7 }, () => ({
    open: false,
    start: 9,
    end: 20,
    breakStart: null,
    breakEnd: null,
  }));
  for (const day of days) {
    if (!Number.isInteger(day?.dayOfWeek) || day.dayOfWeek < 1 || day.dayOfWeek > 7) continue;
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
      const intervals = Array.isArray(day.intervals) ? day.intervals : [];
      const first = intervals[0];
      const last = intervals[intervals.length - 1];
      if (first && last) {
        const hour = (value) => Number(String(value).slice(0, 2));
        hours[index] = {
          open: true,
          start: hour(first.startTime),
          end: hour(last.endTime),
          breakStart: intervals.length > 1 ? hour(first.endTime) : null,
          breakEnd: intervals.length > 1 ? hour(last.startTime) : null,
        };
      }
    }
  }
  return hours;
}

function formatAddress(address) {
  if (!address) return "";
  return [
    address.addressLine1,
    address.addressLine2,
    address.landmark,
    address.locality,
    address.city,
    address.state,
    address.postalCode,
  ]
    .filter(Boolean)
    .join(", ");
}

export function normalizeShop(shop, businessHours = shop.businessHours) {
  const address = shop.address;
  const hasLifecycleStatus = typeof shop.status === "string";

  return {
    slug: shop.slug,
    id: shop.id ?? shop.slug ?? shop.publicId,
    numericId: shop.id ?? null,
    publicId: shop.publicId,
    ownerId: null,
    name: shop.name ?? "",
    type: shop.shopType,
    area: address?.locality || address?.city || "",
    address: address?.addressLine1 || formatAddress(address),
    addressDetails: address ?? null,
    postalCode: address?.postalCode ?? "",
    pincode: address?.postalCode ?? "",
    contactEmail: shop.contactEmail ?? null,
    contactMobile: shop.contactMobile ?? null,
    phone: shop.contactMobile ?? "",
    websiteUrl: shop.websiteUrl ?? null,
    businessRegNumber: shop.businessRegNumber ?? null,
    description: shop.description || "",
    image: shop.shopType === "LADIES" ? "ladies" : shop.shopType === "GENTS" ? "gents" : "unisex",
    gallery: [],
    approval: hasLifecycleStatus ? shop.status : null,
    operational: hasLifecycleStatus ? shop.status : null,
    status: hasLifecycleStatus ? shop.status : null,
    reason: shop.latestRejectionReason ?? null,
    latestRejectionReason: shop.latestRejectionReason ?? null,
    statusVersion: shop.version,
    version: shop.version,
    verifiedAt: shop.verifiedAt,
    latitude: address?.latitude,
    longitude: address?.longitude,
    amenities: Array.isArray(shop.amenities) ? shop.amenities : [],
    businessHours: Array.isArray(businessHours) ? businessHours : null,
    policy: shop.policy ?? null,
    hours: mapBusinessHours(businessHours),
    start: 9,
    end: 20,
    services: [],
    staff: [],
    bookings: [],
    reviews: [],
    window: shop.policy?.maxAdvanceDays || 30,
    notice: shop.policy?.minAdvanceMinutes ?? 30,
    buffer: shop.policy?.cleanupBufferMinutes ?? 5,
    history: [],
  };
}

export function normalizeShopPage(page) {
  const shops = (Array.isArray(page?.items) ? page.items : [])
    .filter((shop) => shop?.id != null)
    .map((shop) => normalizeShop(shop));
  return {
    shops,
    shopPage: {
      page: Number.isInteger(page?.page) ? page.page : 0,
      size: Number.isInteger(page?.size) ? page.size : shops.length,
      totalElements: Number.isFinite(page?.totalElements) ? page.totalElements : shops.length,
      totalPages: Number.isInteger(page?.totalPages) ? page.totalPages : 1,
      hasNext: Boolean(page?.hasNext),
    },
  };
}

function isPublicShop(shop) {
  return Boolean(shop?.slug || shop?.publicId) && (shop.status == null || shop.status === "ACTIVE");
}

function mapShop(shop) {
  const address = shop.address ?? null;
  const hours =
    Array.isArray(shop.businessHours) && shop.businessHours.length
      ? mapBusinessHours(shop.businessHours)
      : null;
  const locality = address?.locality || shop.locality || "";
  const city = address?.city || shop.city || "";
  return {
    id: shop.slug || shop.publicId,
    numericId: null,
    cover: shop.cover,
    coverDelivery: shop.coverDelivery,
    reputation: shop.reputation,
    publicId: shop.publicId,
    slug: shop.slug,
    ownerId: null,
    name: shop.name ?? "",
    type: shop.shopType,
    area: locality || city,
    address: address ? formatAddress(address) : [locality, city].filter(Boolean).join(", "),
    addressDetails: address,
    contactEmail: shop.contactEmail ?? null,
    contactMobile: shop.contactMobile ?? null,
    phone: shop.contactMobile ?? "",
    websiteUrl: shop.websiteUrl ?? null,
    description: shop.description ?? "",
    image: shop.shopType === "LADIES" ? "ladies" : shop.shopType === "GENTS" ? "gents" : "unisex",
    gallery: [],
    approval: "APPROVED",
    operational: "ACTIVE",
    status: "ACTIVE",
    amenities: Array.isArray(shop.amenities) ? shop.amenities : [],
    businessHours: Array.isArray(shop.businessHours) ? shop.businessHours : null,
    hours,
    policy: shop.policy ?? null,
    window: shop.policy?.maxAdvanceDays ?? 0,
    start: null,
    end: null,
    services: [],
    staff: [],
    reviews: [],
    latitude: address?.latitude ?? shop.latitude,
    longitude: address?.longitude ?? shop.longitude,
  };
}

function timeFromHour(hour) {
  const value = Number(hour);
  if (!Number.isInteger(value) || value < 0 || value > 24) {
    throw new DomainError("VALIDATION_ERROR", "Salon hours must use whole hours from 0 to 24.");
  }
  return value === 24 ? "23:59:59" : `${String(value).padStart(2, "0")}:00:00`;
}

function mapHoursToRequest(hours) {
  if (!Array.isArray(hours) || hours.length !== 7) return null;
  return {
    days: hours.map((day, index) => {
      if (!day.open) return { dayOfWeek: index === 0 ? 7 : index, closed: true, intervals: [] };
      const start = timeFromHour(day.start);
      const end = timeFromHour(day.end);
      if (start >= end)
        throw new DomainError("VALIDATION_ERROR", "Closing time must be after opening time.");
      if (day.breakStart == null && day.breakEnd == null) {
        return {
          dayOfWeek: index === 0 ? 7 : index,
          closed: false,
          intervals: [{ startTime: start, endTime: end }],
        };
      }
      if (day.breakStart == null || day.breakEnd == null) {
        throw new DomainError("VALIDATION_ERROR", "Enter both break times or leave both blank.");
      }
      const breakStart = timeFromHour(day.breakStart);
      const breakEnd = timeFromHour(day.breakEnd);
      if (!(start < breakStart && breakStart < breakEnd && breakEnd < end)) {
        throw new DomainError(
          "VALIDATION_ERROR",
          "Break times must fall between the opening and closing times.",
        );
      }
      return {
        dayOfWeek: index === 0 ? 7 : index,
        closed: false,
        intervals: [
          { startTime: start, endTime: breakStart },
          { startTime: breakEnd, endTime: end },
        ],
      };
    }),
  };
}

function emptyHttpState(me = null, workspaceStatus = "loading") {
  return {
    version: 1,
    sessionId: me?.id ?? null,
    users: me ? [mapUser(me)] : [],
    shops: [],
    shopPage: { page: 0, size: 0, totalElements: 0, totalPages: 0, hasNext: false },
    bookings: [],
    staff: [],
    services: [],
    blocks: [],
    reviews: [],
    audit: [],
    tickets: [],
    notices: [],
    capabilities: {
      shops: "available",
      users: "unavailable",
      audit: "unavailable",
      bookings: "unavailable",
      tickets: "unavailable",
      reviews: "unavailable",
      staff: "unavailable",
      services: "unavailable",
      businessHours: "unavailable",
      statusHistory: "unavailable",
    },
    workspaceStatus,
    workspaceError: null,
    sessionStatus: me ? "authenticated" : "anonymous",
  };
}

function clearCsrf() {
  csrfToken = null;
  csrfHeaderName = null;
  csrfPromise = null;
}

// Serialize the first same-origin calls so concurrent responses cannot seed competing CSRF cookies.
let readiness;
function ready() {
  if (!readiness) {
    readiness = request("/status", { skipAuth: true, cache: "no-store" }).catch((error) => {
      readiness = null;
      throw error;
    });
  }
  return readiness;
}

async function hydrateHttpUser() {
  await ready();
  if (!accessToken) {
    try {
      await coordinatedRefresh();
    } catch (error) {
      if (error.status === 401 || error.status === "401") {
        accessToken = null;
        return null;
      }
      throw error;
    }
  }
  try {
    return await request("/users/me");
  } catch (error) {
    if (error.status === 401 || error.status === "401") {
      accessToken = null;
      return null;
    }
    throw error;
  }
}

export async function refreshHttpWorkspace() {
  if (dataMode !== "http") return state;
  if (workspaceRefreshPromise) return workspaceRefreshPromise;
  workspaceRefreshPromise = (async () => {
    const revision = sessionRevision;
    if (!state?.sessionId || state.workspaceStatus !== "ready") {
      state = { ...(state ?? emptyHttpState()), workspaceStatus: "loading", workspaceError: null };
    }
    emit();
    try {
      const me = await hydrateHttpUser();
      if (revision !== sessionRevision) return state;
      if (!me) {
        state = emptyHttpState(null, "ready");
        emit();
        return state;
      }
      const next = emptyHttpState(me, "ready");

      if (me.role === "ADMIN") {
        const claims = readAccessTokenClaims();
        if (claims?.mfa_verified !== true) {
          next.mfaPending = true;
          state = next;
          emit();
          return state;
        }
      }

      next.mfaPending = false;
      if (me.role === "OWNER") {
        const shops = await request("/owner/shops");
        next.shops = Array.isArray(shops)
          ? shops.filter((shop) => shop?.id != null).map((shop) => normalizeShop(shop))
          : [];
        next.users[0].shopIds = next.shops.map((shop) => shop.id);
        next.capabilities.shops = "available";
      } else if (me.role === "ADMIN") {
        const page = await request("/admin/shops?page=0&size=50");
        Object.assign(next, normalizeShopPage(page));
        next.capabilities.shops = "available";
      }
      if (revision !== sessionRevision) return state;
      state = next;
      emit();
      return state;
    } catch (error) {
      if (revision !== sessionRevision) return state;
      if (error.status === 401 && !accessToken) {
        state = emptyHttpState(null, "ready");
        emit();
        return state;
      }
      state = {
        ...(state ?? emptyHttpState()),
        workspaceStatus: "unavailable",
        workspaceError: error,
      };
      emit();
      throw error;
    }
  })();
  try {
    return await workspaceRefreshPromise;
  } finally {
    workspaceRefreshPromise = null;
  }
}

export async function loadOwnerBusinessHours(shopId, signal) {
  const days = await request(`/owner/shops/${shopId}/business-hours`, { signal });
  if (!Array.isArray(days)) {
    throw new DomainError("INVALID_RESPONSE", "Business hours could not be loaded.");
  }
  return mapBusinessHours(days);
}

export async function loadAdminShopPage(page) {
  if (dataMode !== "http" || state?.users?.[0]?.role !== "ADMIN") {
    throw new DomainError("NOT_AVAILABLE", "Administrator salon data is not available.");
  }
  const previousState = state;
  const result = await request(`/admin/shops?page=${page}&size=50`);
  if (state !== previousState) return state;
  const normalized = normalizeShopPage(result);
  state = {
    ...state,
    ...normalized,
  };
  emit();
  return state;
}

export async function logoutAll() {
  await request("/auth/logout-all", { method: "POST", body: "{}" });
  invalidateActiveReads();
  accessToken = null;
  clearCsrf();
  state = emptyHttpState(null, "ready");
  emit();
}

export function hydrateStore() {
  if (hydrated || typeof window === "undefined") return;
  hydrated = true;

  if (dataMode === "http") {
    void refreshHttpWorkspace().catch(() => undefined);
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
      invalidateActiveReads();
      if (workspaceRefreshPromise) await workspaceRefreshPromise;
      if (coordinatedPromise) await coordinatedPromise.catch(() => {});
      clearCsrf();
      const token = await request("/auth/login", {
        method: "POST",
        skipAuth: true,
        retry: false,
        body: JSON.stringify({ identifier: command.email, password: command.password }),
      });
      if (!token?.accessToken)
        throw new DomainError("INVALID_RESPONSE", "Sign-in could not be confirmed.");
      accessToken = token.accessToken;
      clearCsrf();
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
      invalidateActiveReads();
      if (workspaceRefreshPromise) await workspaceRefreshPromise.catch(() => {});
      if (coordinatedPromise) await coordinatedPromise.catch(() => {});
      await request("/auth/logout", { method: "POST", body: "{}" });
      accessToken = null;
      clearCsrf();
      state = emptyHttpState(null, "ready");
      emit();
      return null;
    case "profile":
      await request("/users/me", {
        method: "PATCH",
        body: JSON.stringify({
          fullName: command.name,
          reminderChannel:
            command.reminderChannel || (command.preferences === false ? "NONE" : "EMAIL"),
          reminderLeadMinutes: command.reminderLeadMinutes || 30,
        }),
      });
      return refreshHttpWorkspace();
    case "password":
      await request("/users/me/change-password", {
        method: "POST",
        body: JSON.stringify({ currentPassword: command.current, newPassword: command.password }),
      });
      invalidateActiveReads();
      accessToken = null;
      clearCsrf();
      state = emptyHttpState(null, "ready");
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
      const businessHours = command.persistHours === false ? null : mapHoursToRequest(shop.hours);
      if (command.submit && !shop.hours?.some((day) => day.open))
        throw new DomainError("VALIDATION_ERROR", "Set at least one open day.");
      const isNew = !shop.numericId;
      let shopId = shop.numericId;
      if (!isNew && command.persistPolicy && shop.policy) {
        const { legacy: _legacy, ...rules } = shop.policy;
        await request(`/owner/shops/${shopId}/policies`, {
          method: "PUT",
          body: JSON.stringify(rules),
        });
        await refreshHttpWorkspace();
        return { shopId, created: false };
      }
      if (isNew) {
        await ensureCsrf();
        command.onCreateStarted?.();
        const created = await request("/owner/shops", {
          method: "POST",
          body: JSON.stringify({
            name: shop.name,
            description: shop.description || null,
            shopType: shop.type,
            contactEmail: shop.contactEmail || null,
            contactMobile: shop.phone ?? shop.contactMobile ?? null,
            websiteUrl: shop.websiteUrl || null,
            businessRegNumber: shop.businessRegNumber || null,
          }),
        });
        if (!created?.id)
          throw new DomainError("INVALID_RESPONSE", "Draft ID missing. Reload your salons.");
        shopId = created.id;
        command.onCreated?.(normalizeShop(created));
      } else {
        await request(`/owner/shops/${shopId}`, {
          method: "PATCH",
          body: JSON.stringify({
            name: shop.name,
            description: shop.description,
            shopType: shop.type,
            contactEmail: shop.contactEmail,
            contactMobile: shop.phone ?? shop.contactMobile,
            websiteUrl: shop.websiteUrl,
            businessRegNumber: shop.businessRegNumber,
            version: shop.statusVersion,
          }),
        });
      }
      if (shop.address) {
        const address = shop.addressDetails ?? {};
        await request(`/owner/shops/${shopId}/address`, {
          method: "PUT",
          body: JSON.stringify({
            addressLine1: shop.address || address.addressLine1,
            addressLine2: address.addressLine2 ?? null,
            landmark: address.landmark ?? null,
            locality: shop.area || address.locality,
            city: address.city || "Jabalpur",
            district: address.district ?? null,
            state: address.state || "Madhya Pradesh",
            postalCode: shop.pincode || shop.postalCode || address.postalCode || "",
            countryCode: address.countryCode || "IN",
            latitude: shop.latitude ?? address.latitude ?? null,
            longitude: shop.longitude ?? address.longitude ?? null,
            timezone: address.timezone || "Asia/Kolkata",
          }),
        });
      }
      if (businessHours) {
        await request(`/owner/shops/${shopId}/business-hours`, {
          method: "PUT",
          body: JSON.stringify(businessHours),
        });
      }
      if (command.submit) {
        await request(`/owner/shops/${shopId}/submit`, {
          method: "POST",
          body: "{}",
        });
      }
      await refreshHttpWorkspace();
      return { shopId, created: isNew };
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

let creatingShop = false;
let sessionChange = null;
async function runHttpCommand(command) {
  if (command.kind === "saveShop" && !command.shop.numericId) {
    if (creatingShop) throw new DomainError("SAVE_PENDING", "A draft is already being created.");
    creatingShop = true;
    try {
      return await dispatchHttpCommand(command);
    } finally {
      creatingShop = false;
    }
  }
  if (command.kind === "login" || command.kind === "logout") {
    if (sessionChange)
      throw new DomainError("AUTH_PENDING", "A session change is already in progress.");
    sessionChange = dispatchHttpCommand(command);
    try {
      return await sessionChange;
    } finally {
      sessionChange = null;
    }
  }
  return dispatchHttpCommand(command);
}

export const api = {
  async list(filters = {}, signal) {
    if (dataMode === "http") {
      await ready();
      const params = new URLSearchParams();
      if (filters.q) params.set("q", filters.q);
      if (filters.rating) params.set("minimumRating", filters.rating);
      if (filters.sort === "rating") params.set("topRated", "true");
      if (filters.area) params.set("locality", filters.area);
      if (filters.city) params.set("city", filters.city);
      if (filters.type) params.set("shopType", filters.type);
      if (filters.category) params.set("category", filters.category);
      if (filters.amenity) params.set("amenity", filters.amenity);
      params.set("page", String(filters.page ?? 0));
      params.set("size", "20");
      const page = await request(`/shops?${params.toString()}`, { skipAuth: true, signal });
      return {
        ...page,
        items: (Array.isArray(page?.items) ? page.items : []).filter(isPublicShop).map(mapShop),
      };
    }
    hydrateStore();
    return listShops(state, filters);
  },
  async shop(slug, signal) {
    if (dataMode === "http") {
      const shop = await request(`/shops/${encodeURIComponent(slug)}`, { skipAuth: true, signal });
      return isPublicShop(shop) ? mapShop(shop) : null;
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
    if (dataMode === "http") return runHttpCommand(command);
    hydrateStore();
    state = command.kind === "reset" ? seed() : execute(state, command);
    localStorage.setItem(KEY, JSON.stringify(state));
    emit();
    return state;
  },
};

export const apiRequest = request;

export function setAccessToken(token) {
  if (typeof token !== "string" || !token.trim()) {
    throw new DomainError("INVALID_RESPONSE", "Session token is missing.");
  }
  invalidateActiveReads();
  accessToken = token;
  clearCsrf();
}

export async function logoutHttpSession() {
  return runHttpCommand({ kind: "logout" });
}

function readAccessTokenClaims() {
  try {
    const payload = accessToken.split(".")[1];
    const base64 = payload.replace(/-/g, "+").replace(/_/g, "/");
    return JSON.parse(atob(base64.padEnd(Math.ceil(base64.length / 4) * 4, "=")));
  } catch {
    return null;
  }
}
