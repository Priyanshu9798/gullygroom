# Phase 10D.2 connected booking wizard

Local implementation on `feature/phase-10-frontend-design-system` at baseline `292239c34570025cda9fb1f98554e6d39e5343a7`; no commit. Approved service, schedule, review, status and internal navigation direction is applied to HTTP mode only. `Visits.jsx` remains the single draft/state owner. The existing `/booking/:shopId/services`, `/slot`, `/review` routes remain; direct `/review` starts from services because a quote cannot be reconstructed from a URL. A `/slot` URL with a valid requested service can start on scheduling; unavailable previous combinations return to services. Leaving and re-entering the route does not persist a draft. Mock `wizard.jsx` remains separate.

Services use the existing options response, compatible multi-select controls and AUTO/ANY/FASTEST/specific eligible barber options. The server still assigns the chair. Group controls appear only when enabled and remain separate on review; the existing `/visits/group` preview/submission and maximum five guests remain. The UI does not add an independent group booking mutation. The progressive summary distinguishes missing date and unreturned quote. No new package or backend change.

Changed application files: `gullygroom_frontend/src/Visits.jsx`, `gullygroom_frontend/src/components/shared/shell.jsx`, `gullygroom_frontend/src/styles.css`. Focused tests: `gullygroom_frontend/src/test/visits.test.jsx` and `gullygroom_frontend/src/test/app-routing.test.jsx`.

Limit: the internal step state is transient. Browser Back and direct URLs can return to the earliest safe selection, but a completed quote is not restored after refresh. Connected API and browser acceptance remain pending.
