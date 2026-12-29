import { useEffect } from "react";

function setMeta(selector, attribute, value) {
  let node = document.head.querySelector(selector);
  if (!value) {
    node?.remove();
    return;
  }
  if (!node) {
    node = document.createElement("meta");
    const [key, name] = attribute;
    node.setAttribute(key, name);
    document.head.appendChild(node);
  }
  node.content = value;
}

export function usePublicSalonHead(shop) {
  useEffect(() => {
    const canonical = document.head.querySelector('link[rel="canonical"]');
    const jsonLd = document.getElementById("public-salon-structured-data");
    canonical?.remove();
    jsonLd?.remove();
    if (!shop?.slug || !shop?.name || shop.status !== "ACTIVE") return undefined;

    const name = shop.name.trim().slice(0, 100);
    const description = (shop.description?.trim() || `${name} salon profile on GullyGroom.`).slice(
      0,
      160,
    );
    document.title = `${name} | GullyGroom`;
    setMeta('meta[name="description"]', ["name", "description"], description);
    setMeta('meta[property="og:title"]', ["property", "og:title"], name);
    setMeta('meta[property="og:description"]', ["property", "og:description"], description);
    setMeta('meta[property="og:type"]', ["property", "og:type"], "website");
    const configured = import.meta.env.VITE_PUBLIC_ORIGIN;
    let url;
    try {
      const origin = new URL(configured);
      if (
        origin.protocol === "https:" &&
        origin.pathname === "/" &&
        !origin.search &&
        !origin.hash
      ) {
        url = new URL(`/shops/${encodeURIComponent(shop.slug)}`, origin).href;
      }
    } catch {
      // A canonical is omitted until the production public origin is configured.
    }
    let link;
    if (url) {
      link = document.createElement("link");
      link.rel = "canonical";
      link.href = url;
      document.head.appendChild(link);
    }
    setMeta('meta[property="og:url"]', ["property", "og:url"], url);
    const address = shop.addressDetails;
    const data = {
      "@context": "https://schema.org",
      "@type": "LocalBusiness",
      name,
      description,
      ...(url ? { url } : {}),
      ...(address?.city && address?.countryCode
        ? {
            address: {
              "@type": "PostalAddress",
              streetAddress: [address.addressLine1, address.addressLine2]
                .filter(Boolean)
                .join(", "),
              addressLocality: address.city,
              addressRegion: address.state,
              postalCode: address.postalCode,
              addressCountry: address.countryCode,
            },
          }
        : {}),
    };
    const script = document.createElement("script");
    script.id = "public-salon-structured-data";
    script.type = "application/ld+json";
    script.textContent = JSON.stringify(data).replace(/</g, "\\u003c");
    document.head.appendChild(script);
    setMeta('meta[name="robots"]', ["name", "robots"], "index, follow");
    return () => {
      link?.remove();
      script.remove();
      setMeta('meta[name="robots"]', ["name", "robots"], "noindex, nofollow");
    };
  }, [shop]);
}
