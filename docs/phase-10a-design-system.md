# Phase 10A proposed design system

## Phase 10C approved catalogue application

The approved customer discovery and detail implementation uses the corrected near-white semantic surfaces and orange action tokens. Discovery uses compact 1/2/3-column cards and an inline disclosure; detail uses a selective Georgia editorial serif for salon/profile headings, retaining DM Sans/Manrope for controls and data. The original SVG category marks and missing-photo illustration are recorded in [Phase 10C assets](phase-10c-assets.md). This is source/build/test evidence, not browser visual or WCAG acceptance; the local headless browser failed before screenshots.

## Approved Phase 10C.1 colour correction (28 December 2026)

The original candidate swatches and contrast calculations below are historical Phase 10A planning evidence, not the current application palette. The user reviewed the running homepage and approved a fresher system: page and hero `#FFFEFC`, navigation and cards `#FFFFFF`, secondary section `#FFF9F5`, soft peach `#FFF5ED`, selected surface `#FFEEE2`, brand orange `#F26322`, decorative orange `#FF783D`, white-text action `#C43F0C` with hover `#A93408`, text `#242424` and `#66615C`, border `#EDE9E5`, optional botanical `#70856A`. The approximate 80/12/8 white/peach/accent balance is visual guidance. Existing customer and administrator Tailwind 4 OKLCH semantic tokens are the implementation source. Preserve semantic success, warning, error and financial colours. Fresh orange is decorative or large-text emphasis; compact controls use the darker action colour. Browser computed-colour and contrast review remains pending.

**Historical Phase 10A proposal; the swatches in this section are superseded by the approved correction above.** Direction: modern Indian grooming marketplace with vintage luxury cues. Use warm editorial space and real salon photography where authorized, while keeping search, booking, price, status and access controls prominent. Avoid invented reviews, distance, availability, verification or revenue metrics. The existing Tailwind 4/OKLCH token system is the migration surface; do not create a parallel component library.

## Color and contrast candidates

Candidate swatches from the brief: ivory `#FAF6EF`, terracotta `#AD482F`, forest `#24432F`, charcoal `#242321`, sand `#E4D5C3`, leaf `#649447`, fresh botanical `#91B56C`. These are *not* final semantic tokens. WCAG relative-luminance calculations for **these exact sRGB hex pairs**, rounded to two decimals: charcoal on ivory **14.58:1**; white on terracotta **5.61:1**; ivory on forest **10.16:1**; forest on fresh botanical **4.71:1**; white on leaf **3.58:1** (fails 4.5:1 normal text); charcoal on sand **10.92:1**. Component states, gradients, opacity, image overlays and the actual OKLCH conversion still require browser verification. Use botanical greens as accents or with measured dark text, not automatically as white-text buttons.

| Semantic role | Proposed light candidate | Use and constraint |
| --- | --- | --- |
| Page / surface / elevated | Ivory / white / white | Separate with border or restrained shadow, not card proliferation. |
| Primary action | Terracotta with white text | 5.61:1 candidate pair; test hover/disabled/focus states. |
| Secondary action | Forest with ivory text | 10.16:1 candidate pair; distinguish from primary. |
| Text / muted text | Charcoal / a measured charcoal tint | Do not use sand or leaf as body text. |
| Border / focus | Sand / forest or terracotta focus ring | Focus needs visible shape and contrast on adjacent surfaces. |
| Success / warning / error / information | Current semantic CSS tokens pending review | Pair icon/text with color; never rely on color alone. Status labels retain backend meanings. |
| Disabled | Reduced emphasis with readable label | Test state contrast and prevent misleading action availability. |

Retain existing OKLCH token mapping until approved semantic substitutions are tested across light/dark and actual components. A different color in a mockup is not evidence of a safe token swap.

## Typography and layout proposal

Existing `DM Sans` and `Manrope` are loaded from Google Fonts in customer `index.html`; no new font is proposed. Candidate: Manrope for restrained editorial headings and DM Sans for functional copy/forms/tables, with system sans fallback. Proposed scale: display 40–56 px desktop / 32–40 mobile; h1 32/28; h2 26/24; h3 20; body 16; secondary 14; small 12 only for nonessential metadata. Prices, dates and financial amounts use tabular numerals; verify actual font support. Heading levels follow document structure, not appearance. Font weights and line heights must be verified in browser before approval.

Candidate layout tokens: 16 px mobile gutters, 24 px tablet, 32 px desktop; content max 1200 px for public pages and 1440 px for operations; readable text column 65–75 characters; spacing steps 4/8/12/16/24/32/48/64 px; header 64–72 px; operational sidebar 240–272 px. A salon card grid can use 1/2/3 columns as room permits; booking stays a single clear mobile flow. Tables preserve data via horizontal scroll or row transformation after testing, never silent column removal. Dialog width is content-driven with a safe mobile margin. Aim for at least 44×44 CSS-pixel targets in key touch interactions, subject to actual WCAG 2.2 and browser review. These are candidate dimensions, not measurements.

## Component contracts

Start with existing `Button`, `Dialog`, `Photo`, `StatusBadge`, `Empty`, `ErrorState`, `Field`, `SearchBar`, `ShopCard`, `OptimizedImage` and role shells. Specify normal/hover/active/focus/disabled/loading/error states where relevant; keep native semantics and accessible labels. Marketplace cards show only real API fields; rating needs count/context, location uses available locality/city, and distance appears only if the backend supplies trustworthy distance. Price shows currency and relevant duration; availability is fresh server data. Favourite uses current authenticated mutation and `aria-pressed`; verification indicators use actual approval state. Booking summary preserves selected services, slot, price and policy before payment. Status components must distinguish pending, REVIEW, failed and completed financial states without optimistic relabeling.

Customer pages may use editorial rhythm and photography. Owner/staff pages favor compact schedules, forms and tables. Admin pages favor dense readable operations, prominent security/financial states and minimal motion. Shared tokens and primitives should not force identical navigation or information density across roles.
