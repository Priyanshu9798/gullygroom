# Phase 10C.1 implementation plan for review

## Scope and decision gate

This is source-level planning only. Discovery and detail layouts need **separate user approvals**. The global colour correction in this phase is separately authorized and must not be confused with Phase 10C.2 page implementation. No backend, schema, dependency, asset, booking or authentication change is proposed here.

## Evidence and sequence after approval

1. Verify the current branch and preserve the Phase 10 commits, unrelated untracked files and Catalyst configuration. Read the [inventory](phase-10c1-discovery-feature-inventory.csv), [discovery proposal](phase-10c1-discovery-design-proposal.md), [detail proposal](phase-10c1-salon-detail-design-proposal.md) and [four wireframes](phase-10c1-responsive-wireframes.md).
2. Discovery: modify only `gullygroom_frontend/src/features/public/catalog.jsx` and scoped `gullygroom_frontend/src/styles.css` to replace the mock rail/mobile modal with the approved normal-flow filter disclosure and compact responsive cards. Keep HTTP controls limited to working API parameters. Retain `SearchBar`, `ShopCard`, `Photo`, `useInfiniteQuery`, URL state, debounce, abort signal and Load more. Any backend service/price filter requires a separate contract decision.
3. Detail: after its own approval, refine `ShopDetail`, `Directory` and scoped styles. Keep HTTP service/media/staff/review resources separate; preserve the existing booking route. Settle the proposed sticky CTA versus existing bottom nav behavior before implementing a fixed bar. Keep the detail's initial cover fetch priority and honest empty states.
4. Original illustrations: prepare small SVG line artwork only for categories actually supported by the active catalogue. Record authorship, repository path and permitted redistribution. Do not use the unlicensed editorial photos as live salon media or enable the optional GLB.
5. Focused regression checks: HTTP and mock discovery with query, type/locality/rating/sort, pagination, saved guest/auth states, no results and error; detail with media success/failure, services/staff/reviews, unavailable salon and booking handoff. Confirm no false price, rating, availability, verification or offer claims. Run affected focused tests, lint and customer build sequentially. Do not repeat unrelated full suites.
6. Browser acceptance: render at 320, 360, 390, 430, 768, 1024, 1280 and 1440 px. Capture desktop/mobile screenshots and inspect search, inline expansion, keyboard, focus, screen reader, zoom/reflow, gallery and sticky CTA overlap with safe area and keyboard. Measure actual requests, image bytes and core web vitals only in a working isolated browser. Until then, mark visual, accessibility and performance acceptance incomplete.

## Current constraints

HTTP `GET /shops` searches salon name and supports only city/locality/type/amenity/minimum rating/top rated plus pagination. It does not accept category, maximum price, distance or open-now; `api.list` passes a category parameter but the controller ignores it. The public listing response has no service price. HTTP detail response has no reputation or service list; those must come from separate existing resources. The mock AI planner is not a live feature. The current mock detail has richer selection/slot UI than HTTP. No new claim should be drawn from the attached reference images.

The current approved caching choice remains React Query plus optimized PostgreSQL; security Redis is isolated from public caching. Keep GG-OUT-018–020, 039, 048–052 and all previous production gates open. Phase 10D booking redesign is outside this plan.
