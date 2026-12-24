import { afterEach, describe, expect, it, vi } from "vitest";
import { normalizeShopPage, request } from "@/lib/api/client";

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("HTTP API client", () => {
  it("normalizes the backend salon page shape and lifecycle status", () => {
    const result = normalizeShopPage({
      items: [
        {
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
        },
      ],
      page: 2,
      size: 50,
      totalElements: 101,
      totalPages: 3,
      hasNext: true,
    });

    expect(result.shopPage).toEqual({
      page: 2,
      size: 50,
      totalElements: 101,
      totalPages: 3,
      hasNext: true,
    });
    expect(result.shops[0]).toMatchObject({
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
});
