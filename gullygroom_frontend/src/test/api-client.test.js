import { afterEach, describe, expect, it, vi } from "vitest";
vi.mock("@/config/brand", async (original) => ({ ...(await original()), dataMode: "http" }));
import { api, normalizeShop, request } from "@/lib/api/client";

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("HTTP API client", () => {
  it("normalizes the backend salon page shape and lifecycle status", () => {
    const result = normalizeShop({
      id: 17,
      publicId: "salon-public-id",
      name: "Northside Barber",
      shopType: "UNISEX",
      status: "PENDING",
      address: {
        addressLine1: "12 Main Road",
        locality: "Wright Town",
        city: "Jabalpur",
        state: "Madhya Pradesh",
        postalCode: "482001",
      },
      businessHours: [],
    });

    expect(result).toMatchObject({
      id: 17,
      numericId: 17,
      status: "PENDING",
      approval: "PENDING",
      address: "12 Main Road",
      area: "Wright Town",
      postalCode: "482001",
      pincode: "482001",
    });
  });

  it("retries an unavailable safe GET and returns the successful response", async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(
        new Response(JSON.stringify({ detail: "Try again" }), {
          status: 503,
          headers: { "Retry-After": "0" },
        }),
      )
      .mockResolvedValueOnce(
        new Response(JSON.stringify({ status: "UP" }), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        }),
      );
    vi.stubGlobal("fetch", fetchMock);

    await expect(request("/status")).resolves.toEqual({ status: "UP" });
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it("maps the discovery serviceCategory filter to the backend category parameter", async () => {
    const fetchMock = vi.fn(
      async () =>
        new Response(JSON.stringify({ items: [], page: 0, totalElements: 0 }), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        }),
    );
    vi.stubGlobal("fetch", fetchMock);

    await api.list({ serviceCategory: "Haircut", area: "Napier Town" });

    const shopsRequest = fetchMock.mock.calls.find(([url]) => String(url).includes("/shops?"));
    expect(shopsRequest).toBeDefined();
    const requestedUrl = new URL(shopsRequest[0], "http://localhost");
    expect(requestedUrl.pathname).toBe("/api/v1/shops");
    expect(requestedUrl.searchParams.get("category")).toBe("Haircut");
    expect(requestedUrl.searchParams.get("locality")).toBe("Napier Town");
    expect(requestedUrl.searchParams.has("serviceCategory")).toBe(false);
  });
});
