// Builds and updates the browser-tab title and meta description for a page.

import { useEffect } from "react";
import { brand } from "./brand";

export const headFor = (
  title,
  description = `${title} on ${brand.name}, the ${brand.city} salon appointment marketplace.`,
) => ({
  title: `${title} | ${brand.name}`,
  description,
});

// React hook to keep the browser tab title and description updated on route changes.
export function usePageTitle(title, description) {
  useEffect(() => {
    const info = headFor(title, description);
    document.title = info.title;
    const meta = document.querySelector('meta[name="description"]');
    if (meta) {
      meta.setAttribute("content", info.description);
    }
    document.querySelector('meta[property="og:title"]')?.setAttribute("content", info.title);
    document
      .querySelector('meta[property="og:description"]')
      ?.setAttribute("content", info.description);
  }, [title, description]);
}
