# Phase 10C.1 salon discovery design proposal

**Design review only.** Compact cards, expandable inline filters, original grooming illustrations and the light corrected palette are approved directions; the final layout still needs separate approval. The current `/shops` implementation and public contracts are inventoried in [the feature inventory](phase-10c1-discovery-feature-inventory.csv). No discovery source is changed in this phase.

## Information hierarchy

Desktop: existing public header → short editorial heading → location and search → supported category shortcuts → inline Filters disclosure → result count and supported sort → compact grid → Load more → footer. At 1280–1440 px, use three cards; at 768–1023 px, two; at 320–430 px, one horizontal thumbnail card per row. Four desktop cards require a measured minimum width that still fits names, rating and actions; three is the default proposal. No permanent rail or filter modal. The mobile composition starts with the existing location control and search, then a scrollable category row, result count and sorting, inline filter disclosure, results and existing bottom navigation. Long names wrap to two lines; avoid truncating the only identifying text.

Each card has actual salon cover with fallback, name, locality/city, rating plus review count when supplied, one favourite control, and one clear View salon link. A Book action may remain if its existing route and permissions are preserved, but the compact layout should avoid two competing primary buttons. The HTTP listing contract has no price or services, so live cards must say **View services and prices** rather than inventing “from” prices. Do not treat public ACTIVE status as verified. Missing rating reads “New” or “Rating unavailable,” never zero stars. Stock/editorial photos must never impersonate a salon.

## Filters and data contract

Search remains URL synced and debounced; React Query retains its existing `['shops', filters]` key, `staleTime: 60000`, abort signal and 20-item page size. HTTP supports `q` (salon name only), `city`, `locality`, `shopType`, `amenity`, `minimumRating`, `topRated`, `page` and `size`. The existing HTTP UI shows type, fixed localities, minimum stars, top-rated and saved. Proposed inline controls should initially expose only correctly wired filters. An amenity selector can use `/amenities` after a focused UI decision; do not show a decorative amenity control without real options. Mock-only category, price, distance, open-now and AI planner options remain mock-only. HTTP distance and price sort are currently displayed in the mock view but unsupported by the API; the future implementation must not expose them as effective live controls. Saved results reflect loaded pages, so label that count as loaded saved salons, not the whole platform.

The filter disclosure is a normal-flow panel beneath search/categories, opened by a button with `aria-expanded` and `aria-controls`. Desktop uses a wrapping row; mobile uses stacked labelled controls in the same panel. Each selection retains other URL parameters, resets pagination and applies immediately through the existing request path. Active chips show selected values and each has a clear action; Reset filters must preserve or clearly reset the search query. Do not add a draft/Apply state without a behavior decision. On 320 px, controls remain inside the viewport and the results move down when the panel opens.

## States and accessibility

Skeleton cards reserve photo dimensions during initial loading; subsequent search retains clear busy feedback. Empty results explain how to broaden search and provide Clear filters. Errors use existing retry. Missing image, missing rating and guest favourite state use existing fallbacks and sign-in path. Search has a visible label, disclosure and sort have native/semantic labels, card links and hearts have distinct accessible names, focus is visible, and category choices have a text label plus selected state. Keyboard order follows visual order. Functional motion is 120–250 ms and stops under reduced motion. The 44 px mobile target is a design target that requires rendered verification.

## Visual and asset direction

Use `#FFFEFC` page, white navigation/cards, `#FFF9F5` occasional section, `#FFF5ED` category wells, `#FFEEE2` selection, `#EDE9E5` border, charcoal text, `#F26322` decorative orange and `#C43F0C` for small text or white-text actions. Keep existing DM Sans/Manrope for controls and an editorial serif for the short introduction. Propose original simple SVG scissors/comb, beard brush, styling tool, colour brush, facial outline and spa towel only for categories supported in the active catalogue. No new asset is added now. Record authorship and redistribution rights before use. Live salon images continue through `Photo`/responsive media delivery.

## Preservation and review

Retain the public route, guest navigation, favourite authorization, pagination, query cancellation, search debounce and all booking links. Do not add backend filtering, caching, polling or heavy artwork packages. Review at 320, 360, 390, 430, 768, 1024, 1280 and 1440 px with real long names, missing media, empty/error states and keyboard use. Browser acceptance and request savings are unmeasured. See [wireframes](phase-10c1-responsive-wireframes.md) and [implementation plan](phase-10c1-implementation-plan.md).
