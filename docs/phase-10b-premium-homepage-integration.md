# Phase 10B: customer homepage integration

**Scope:** local customer frontend only, on `feature/phase-10-frontend-design-system`. No backend, booking, authentication, financial, administrator or hosted change. This is an implementation checkpoint, not visual or production acceptance.

## Approved direction and implementation

- Light cream `#FFFCF7`, white, peach `#FFF4E8`, orange `#F26322`, accessible action orange `#C43F0C`, charcoal `#242424`, muted text `#66615C`, and border `#EAE4DC` are mapped to existing semantic OKLCH tokens. Existing DM Sans and Manrope remain; Georgia supplies editorial headings. No font dependency was added.
- The real customer homepage retains its React Query `api.list({})` query, existing `SearchBar`, `ShopCard`, URL filters, favourite behavior, booking links, routing and demo/live data modes. Fictional prototype salon fixtures were not imported.
- Existing `ShopCard` now shows the lowest available finite active-service price in both data modes. When no valid price is available, it directs customers to the service menu rather than inventing a starting price. No booking price or payment calculation changed.
- The supplied 913,980-byte GLB is lazily loaded through one Three.js canvas on eligible desktop devices. Mobile and reduced-motion views receive a local static SVG chair illustration. Search and salon discovery remain usable without WebGL. The GLB is copied unchanged; its distribution rights remain unverified.
- Compact benefits, seven existing service shortcuts, live salon cards, a photographic editorial banner, three booking steps, an original SVG scissors banner, owner CTA, existing FAQ and final discovery CTA form the homepage. No fabricated reviews, ratings or platform counts were added. The existing Shell supplies navigation, legal/demo notice, mobile navigation and footer.
- The banner photograph is an existing local customer-app image used as editorial illustration; actual listing imagery remains supplied by each salon in live API mode. Image licensing remains unverified for public distribution.

## Verification and limits

- Customer production build: PASS. The lazy `HomeChairStage` chunk is 565.90 kB raw / 143.37 kB gzip; this is a bundle measure, not page transfer or load-time evidence.
- Customer lint: PASS after formatting changed files.
- Production dependency `npm audit --omit=dev`: zero reported vulnerabilities across 113 production dependencies. This is advisory coverage only; it does not establish absence of undisclosed issues or asset safety.
- One full suite execution: 13 suites / 135 tests passed, while the routing suite initially failed due to a missing import. The focused routing suite then passed 10 tests after fixing the import, handling absent `IntersectionObserver`, and updating the approved headline expectation. A later focused routing and HTTP workspace run passed 34/34 after a salon-card price presentation fix. **Unique passing methods: 145; 224 successful executions, including 79 repeated successes.** Repeated successful executions are counted separately and do not increase this total.
- Static colour calculations: white on `#C43F0C` 5.17:1; `#242424` on `#FFFCF7` 15.17:1; `#66615C` on `#FFFCF7` 5.98:1. Bright `#F26322` on white is only 3.19:1 and is reserved for decorative emphasis.
- Chrome headless at 390 px exited before page rendering with an unusable GPU process. No screenshot, visual approval, responsive acceptance, browser request measurement, Core Web Vitals, keyboard audit or screen-reader audit is claimed. Other requested widths remain untested.

## Open requirements

1. Establish redistribution rights for the chair GLB and existing editorial images; replace or license assets before a public release.
2. Render and inspect 360, 390, 768, 1024, 1440 px and wide desktop, including chair framing, search overlap, card density, no horizontal overflow, reduced motion, no-WebGL fallback and colour contrast in actual states.
3. Measure initial route transfer, GLB fetch, LCP, CLS, INP and frame cost against the proposed Phase 10 budget. Evaluate whether the 3D enhancement should remain enabled after measurements.
4. Complete keyboard, focus, screen-reader, touch-target and error-state checks for the homepage and its real discovery and booking paths.
5. Confirm editorial photography provenance and final legal/support copy. Existing FAQ preserves current data-mode-specific payment and cancellation wording; it is not a new policy.
6. Obtain separate approval for each dashboard layout proposal before redesigning customer, owner, staff or administrator workspaces.

## Skill decisions applied

`frontend-developer` and `frontend-architecture`: reuse the existing query and routing boundaries. `premium-3d-website` and `3d-web-experience`: one capped, lazy canvas and cleanup. `cinematic-ui-ux` and `scroll-experience`: short hero motion with immediate search, no forced scrolling. `anti-slop-design`: no vanity metrics or generic testimonial cards. `accessibility-compliance-accessibility-audit` and `ui-visual-validator`: preserve focus, reduced motion and explicitly leave browser/manual acceptance open. `design-research-check` could not complete its screenshot-based reference comparison because Chrome failed before rendering.

## Safe checkpoint clarification

The original local evaluation above used the user-supplied GLB. For the reproducible Git checkpoint, the unlicensed GLB is excluded and `VITE_ENABLE_CHAIR_GLB` defaults off. The original `chair-poster.svg` is the static chair on desktop and mobile; search and salon discovery remain functional. A local operator with the untracked model may explicitly set `VITE_ENABLE_CHAIR_GLB=true` for evaluation. A production build run while the GLB was temporarily absent passed and emitted no GLB. The focused home routing/search suite passed 13/13 after this change. This does not establish GLB or existing editorial-image commercial rights, browser visual acceptance or production readiness.
