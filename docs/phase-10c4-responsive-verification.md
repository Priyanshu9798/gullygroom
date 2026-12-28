# Phase 10C.4 responsive and functional verification

## Local outcome

Customer production build: **PASS**. Customer lint: **PASS with one pre-existing `HomeChairStage.jsx` hook-dependency warning**. Focused tests: **21 unique passing methods** (15 `app-routing`, 3 connected discovery/photo, 3 connected detail). Successful individual method executions: **84** (route runs: 13, 13, 14, 15 and 15 successes; connected detail: 3, 3 and 3; connected discovery: 2 and 3). **63** of those are repeats beyond the 21 unique methods. Intermediate route runs had two failures and then one failure; both test setup and implementation placement were corrected before the final 21-method pass. The three detail methods were rerun after the gallery index guard change and passed. These counts are separated from unique coverage.

The tests used jsdom and synthetic responses. They cover mock categories/inline filters, compact cards, route-scoped mobile navigation, connected amenity parameter, URL preservation and page reset, top-rated sort, Load more, missing-cover illustration, supplied address and amenity display, booking route, actual gallery controls and clipboard failure. They do **not** establish full connected API or rendered visual acceptance. Manual review remains required for long labels, 320–1440 px reflow, filter chips, guest/auth favourites, gallery focus return, swipe, screen reader, keyboard, zoom, contrast and safe-area/virtual-keyboard overlap.

## Browser attempt

A bounded local mock Vite server ran on `127.0.0.1:3002` and was stopped afterward. Headless Chrome and Edge were each asked to capture `/shops` at 390×844 with isolated temporary profiles. Both exited before any screenshot was produced: `GPU process isn't usable` after repeated GPU-process exit code `-1073741790`. No route pixels, network waterfall, accessibility tree, viewport screenshots, navigation bytes, Core Web Vitals or visual approval were obtained. The running backend was not used. The 320, 360, 390, 430, 768, 1024, 1280 and 1440 px rendered checks are **BLOCKED**, not passing. The browser issue is consistent with the earlier Phase 09E and Phase 10C.1 blocker; its cause remains unconfirmed.

## Next acceptance action

With a working isolated browser and disposable local backend data, review both routes at all eight widths and exercise search, sorting, amenity filter, saved guest/auth state, pagination, detail media and retry, real service/staff/review data, directions/share, keyboard dialog dismissal and focus return, mobile CTA overlap and nav restoration. Capture screenshots, horizontal-overflow and request evidence. Keep WCAG 2.2 AA journey and performance gates open until manual and instrumented evidence exists. Do not start hosted services for this local phase.

## Local preview commands

Use two PowerShell terminals from the repository root. Reuse local PostgreSQL and Redis and the existing local development credentials. Do not start the full Docker stack or point the application at hosted services.

```powershell
# Terminal 1: backend, with local PostgreSQL and Redis available.
cd .\gullygroom_backend
$env:JAVA_HOME = 'C:\Users\priya\.jdks\azul-21.0.8'
$env:SPRING_PROFILES_ACTIVE = 'dev'
.\mvnw.cmd spring-boot:run
```

```powershell
# Terminal 2: actual connected customer frontend.
cd .\gullygroom_frontend
$env:VITE_DATA_MODE = 'http'
$env:VITE_API_BASE_URL = 'http://localhost:8080/api/v1'
$env:VITE_BASE_PATH = '/'
npm.cmd run dev
```

Verify the backend at `http://localhost:8080/actuator/health`, then open `http://localhost:3000/shops` and a real `/shops/:shopId` slug. The mock frontend uses `$env:VITE_DATA_MODE = 'mock'` in Terminal 2 and must be labelled synthetic. If Vite chooses another port, use the port it prints. Actual connected acceptance requires appropriate local salon fixtures and a working browser.
