# 05.13 integration audit

Starting point feature/phase-05-booking at 9615fc9. The separate gg-booking worktree contained untracked Zoho Docker, proxy, startup, Catalyst and CLI files, excluded from commits. All references below use the original commit. Reproduce by inspecting git show 9615fc9:<path> and comparing HTTP and mock branches.

| Original path and lines | Reproduction and finding |
|---|---|
| gullygroom_frontend/src/features/public/home.jsx 245 and catalog.jsx 298–308, 443 | Both lists use ShopCard. Select HTTP mode and the mock-only condition removes Book. View still opens details. |
| features/public/catalog.jsx 1028–1132 and features/operations/directory.jsx 4–37 | HTTP fetches by slug, renders a generic booking link below hours and displays read-only services. No service choice passes to the form. The link assumes shop.slug even though Directory falls back to the route ID. |
| lib/api/client.js 428–431, 996–1006 and App.jsx 105–115 | The public shop mapper normally uses slug as ID. HTTP routes use Visits with CUSTOMER authorization. The unused legacy api.slots stub is not on this route. |
| Visits.jsx 64–88, 124–135, 183–225 and operations/Visits.java 73–87 | A staff/service/chair join can return no rows for many reasons. No price or duration was returned. The form synthesized any-barber rows then allowed unrelated extras. Public DirectoryController 33–46 only requires an active service. A listed service is not proof of allocation eligibility. |
| App.jsx 256–260, components/shared/shell.jsx 44–46, 88–96, 137–149 | The HTTP notification route rendered Visits. Customer-only bells read local notices. No per-recipient inbox existed. |
| operations/VisitNotifications.java 22–45, V10__visit_notifications.sql 1–18 | Events store one delivery flag. The sender joins only v.customer, losing owners, staff and group payers. No independent read state or backoff. BrevoEmailSender returned a fabricated identifier. |

The backend remains authoritative for paid confirmation, active shops, service eligibility, overlapping schedules, leave, chair blocks and PostgreSQL exclusions. The source establishes a broken discovery and selection path. No hosted bundle, live data or provider account was inspected. Stale deployment, missing hosted assignments, differences in slug payloads and actual provider configuration remain hypotheses.
