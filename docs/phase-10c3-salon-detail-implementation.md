# Phase 10C.3 salon detail implementation

Status: **locally implemented; rendered visual and connected backend acceptance pending**. The user approved the editorial layout, existing service booking handoff, mobile booking CTA replacing the public bottom navigation on this route only, real-media gallery, encoded directions, native sharing with copy fallback and original missing-photo illustration.

## Connected profile

`/shops/:shopId` loads authoritative public detail, then separate public media, services/staff and reviews. The page shows its actual name, description, address, contact, active amenities, hours and review summary. It does not derive a salon score from one review page or claim open-now, availability, verification, discounts or booking totals. The review summary and published reviews use the same React Query key; the gallery contains only public COVER and GALLERY media. Existing `Directory` retains real service prices, durations, staff, service-specific booking links and empty/error handling. The profile's main and mobile buttons enter `/booking/:shopId/services`; booking policy and flow are untouched.

The gallery uses the existing Radix dialog for focus containment, Escape close, focus return and background scroll handling. It exposes the actual photo count, previous/next controls, arrow-key navigation and bounded touch swipe. Images remain responsive and lazy except the cover/current viewer image. Media failures show an honest fallback or retry state. The encoded HTTPS directions URL is emitted only for a supplied public address. Share uses the route basename via `useHref`, tries Web Share, then Clipboard, and reports success only after a successful copy. A user cancellation creates no false error or success message.

The shared shell hides mobile bottom navigation only for `/shops/:shopId`; the header back link returns to `/shops`. Desktop navigation remains. Mobile CTA uses safe-area padding and detail content bottom padding. The mock detail retains its richer existing service selection and booking route; its sticky CTA is disabled when the salon is not active.

## Evidence and limits

Three unique connected detail presentation tests pass once: public address/amenities/booking and honest rating state; actual-media gallery controls; clipboard failure. One mock route test covers the route-scoped navigation and sticky booking link. Test doubles do not establish actual backend or browser behavior. Visual overlap, keyboard/focus, gallery swipe and connected service/staff/review journeys require a working browser and local API fixtures. The original SVG is inventoried in [Phase 10C assets](phase-10c-assets.md).
