import { cleanup, render, waitFor } from "@testing-library/react";
import { afterEach, expect, it } from "vitest";
import { usePublicSalonHead } from "@/config/publicHead";

function Head({ shop }) {
  usePublicSalonHead(shop);
  return null;
}

afterEach(() => {
  cleanup();
  document.getElementById("public-salon-structured-data")?.remove();
  document.querySelector('link[rel="canonical"]')?.remove();
});

it("publishes only genuine active public salon fields in structured data", async () => {
  render(
    <Head
      shop={{
        slug: "studio",
        name: "Studio",
        status: "ACTIVE",
        description: "Local grooming",
        addressDetails: { city: "Jabalpur", countryCode: "IN" },
      }}
    />,
  );
  await waitFor(() =>
    expect(document.getElementById("public-salon-structured-data")).not.toBeNull(),
  );
  const data = JSON.parse(document.getElementById("public-salon-structured-data").textContent);
  expect(data).toMatchObject({
    "@type": "LocalBusiness",
    name: "Studio",
    description: "Local grooming",
  });
  expect(data).not.toHaveProperty("aggregateRating");
  expect(data).not.toHaveProperty("openingHours");
  expect(document.querySelector('meta[name="robots"]').content).toBe("index, follow");
});

it("does not publish inactive salon markup", () => {
  render(<Head shop={{ slug: "closed", name: "Closed", status: "SUSPENDED" }} />);
  expect(document.getElementById("public-salon-structured-data")).toBeNull();
});
