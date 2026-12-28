# Phase 10B.1 homepage visual acceptance handoff

**Checkpoint update:** The reproducible application now defaults to its original static SVG chair poster. The optional untracked GLB is for explicit local evaluation with `VITE_ENABLE_CHAIR_GLB=true` only; its distribution rights are unverified. References below to a desktop GLB describe that opt-in evaluation mode. The static committed default still requires visual and accessibility acceptance.

The customer homepage is implemented locally. Source review and passing builds do **not** establish visual acceptance. Chrome previously failed before rendering (GPU process unusable); no desktop or mobile screenshot, browser accessibility journey, or Web Vitals measurement exists.

## Start the actual applications on Windows PowerShell

Use two terminals from the repository root. Use existing local PostgreSQL and Redis services; if they are absent, start only those required services through the operator's existing setup. Do not start the whole Docker stack for a visual review. Never point `DB_URL` or Redis variables at hosted services for this task. Use local test data only.

Terminal 1 — backend (requires Java 21, local PostgreSQL and Redis, and the existing local auth configuration):

```powershell
cd .\gullygroom_backend
$env:JAVA_HOME = 'C:\Users\priya\.jdks\azul-21.0.8'
$env:SPRING_PROFILES_ACTIVE = 'dev'
# Set DB_URL, DB_USERNAME, DB_PASSWORD, REDIS_HOST and REDIS_PORT here only if local defaults differ.
.\mvnw.cmd spring-boot:run
```

Backend local defaults: PostgreSQL `jdbc:postgresql://localhost:5432/gullygroom`, user `gullygroom`, Redis `localhost:6379`, API port `8080`. Existing credentials and key material must come from the local operator environment; do not place them in this document. Confirm `http://localhost:8080/actuator/health` responds before reviewing live listings.

Terminal 2 — customer frontend:

```powershell
cd .\gullygroom_frontend
$env:VITE_DATA_MODE = 'http'
$env:VITE_API_BASE_URL = 'http://localhost:8080/api/v1'
$env:VITE_BASE_PATH = '/'
npm run dev
```

Open `http://localhost:3000/`. The direct API URL needs backend CORS to allow the local Vite origin; if requests fail, inspect CORS and the browser console instead of switching to mock data and calling the live path accepted. Installed dependencies are assumed; use `npm ci` only if `node_modules` is absent. The real app defaults to HTTP mode, while `mock` is a separate fictional-data demonstration and does not validate live listing integration.

## Source-level creative review

| Approved element | Source evidence | Acceptance status |
| --- | --- | --- |
| Cream, white, peach, fresh orange | Scoped homepage CSS and semantic tokens; light palette documented in Phase 10B | Implemented in source; rendered colour and contrast pending |
| Real grooming photography | Existing local `gents` responsive image in photographic banner; salon photos come from live API | Implemented in source; photograph provenance and rendered quality pending |
| Serif editorial and sans UI | Georgia headings, existing DM Sans/Manrope UI | Implemented in source; rendered typography pending |
| Balanced animation and interactive chair | Lazy Three.js GLB stage on eligible desktop; pause, offscreen suspension, reduced-motion and static mobile fallback | Implemented in source; interaction, framing, frame cost and fallback pending browser review |
| Photographic and illustrated banners | Local photo banner and original SVG scissors illustration | Implemented in source; composition pending visual review |
| Subtle animated scissors and grooming tools | Animated SVG scissors with reduced-motion rule | Scissors implemented; no broader animated grooming-tool set. Treat additional tools as creative feedback, not approved implementation |
| Search and real listings | Existing `SearchBar` routes to `/shops?q=`; React Query `api.list({})` and `ShopCard` retained | Functionally covered by local tests; actual live-data browser journey pending |
| Desktop-to-mobile adaptation | Scoped breakpoints and static chair poster on mobile | Implemented in source; 360/390/768/1024/1440 px rendering pending |

The mobile chair is an original vector poster, not the interactive GLB. The photo banner reuses an existing local asset, so final photographic art direction and licensing are still unresolved. No visual result is inferred from these source observations.

**Still incomplete:** broader animated grooming tools beyond the existing scissors, mobile rendered visual acceptance, browser accessibility journeys, browser performance measurements, and chair GLB/editorial-photo licensing. Preserve the current homepage while these items await evidence and review.

## Manual acceptance record to complete with a working browser

At 1440 and 1024 px desktop, 768 px tablet, and 390 and 360 px mobile, record browser and viewport, screenshot, pass/fail, defect, and reviewer. Check hero/search visibility and overlap, chair framing or poster, photo crop, headings, banners, service links, listing cards, footer, and horizontal overflow. Compare the rendered page with the approved cream/peach/orange direction and reference imagery. Test hover, focus, pause/resume, scroll, reduced motion, no-WebGL/error fallback, loading/empty/error states, and keyboard-only search-to-listing. Verify live `/api/v1` responses using local synthetic data. Separately record accessibility tree/labels, focus order/visibility, contrast in rendered states, touch targets, 200% zoom/reflow, screen-reader announcements, and error recovery. Record cold/warm navigation bytes, chair GLB request/transfer, LCP, CLS, INP, and frame cost only from actual browser traces.

Desktop and mobile acceptance require rendered evidence and explicit reviewer approval. Browser accessibility and performance remain separate gates. Asset redistribution rights remain a release gate even if visuals are approved.
