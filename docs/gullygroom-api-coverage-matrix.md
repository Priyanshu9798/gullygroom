# GullyGroom API Coverage Matrix

Static inventory from 27 controller classes and 153 method mappings (GET 64, POST 54, PUT 17, PATCH 10, DELETE 8). Class roots and method mappings are defined in the controller files listed below. `COMPLETE` means implementation and relevant local evidence exists; `HOSTED-PENDING` means local implementation exists but hosted acceptance is not evidenced.

| Controller/source | API family | Principal | Status / evidence |
|---|---|---|---|
| `auth/AuthController.java` | `/api/v1/auth` registration, verification, login, refresh, logout, recovery, invitations | public/authenticated | COMPLETE locally; hosted credential flows partly pending |
| `user/UserController.java` | `/api/v1/users` profile, password, sessions, lookup/status | self/admin | COMPLETE; profile/MFA integration PASS locally |
| `auth/mfa/AdminMfaController.java` | `/api/v1/admin/mfa` enrollment, verify, recovery, reauth | admin/MFA-pending | COMPLETE locally; hosted MFA operator-confirmed |
| `shop/PublicShopController.java`, `DirectoryController.java` | public shops, services, staff, chairs, eligibility | public/owner | COMPLETE locally; browser matrix not current |
| `shop/OwnerShopController.java` | owner shops, address, hours, holidays, policies, lifecycle | OWNER | COMPLETE locally |
| `shop/AdminShopController.java` | admin shop review/approve/reject/suspend/restore | ADMIN | COMPLETE locally |
| `operations/CatalogController.java`, `ChairController.java`, `TeamController.java` | owner services/chairs/team | OWNER | COMPLETE locally |
| `operations/CalendarController.java`, `AssignmentController.java` | schedules, leave, service assignments | OWNER/STAFF | COMPLETE locally |
| `operations/VisitCheckinController.java` and visit services | visit check-in, holds/actions, booking lifecycle | CUSTOMER/OWNER/STAFF | COMPLETE locally; hosted booking pending |
| `operations/MediaController.java` | media upload/finish/delete/order/read | authenticated roles | COMPLETE locally; provider acceptance separate |
| `operations/InvitationController.java` | staff invitations | OWNER/STAFF | COMPLETE locally |
| `operations/SalonOfferController.java`, `OfferCampaignController.java` | salon/admin offers | OWNER/ADMIN | COMPLETE locally |
| `operations/PricingAdminController.java`, `CancellationPolicyAdminController.java` | admin pricing/policy | ADMIN | COMPLETE locally |
| `operations/SettlementAdminController.java` | settlements, disputes, reconciliation, ledger, policy | ADMIN | COMPLETE locally; hosted financial acceptance pending |
| `operations/ProviderActionController.java` | provider route accounts, settlement/dispute provider actions | ADMIN + fresh MFA where service enforces it | COMPLETE locally; real payout prohibited |
| `operations/DisputeAdminController.java` | dispute triage | ADMIN | COMPLETE locally; hosted evidence pending |
| `operations/AdminInfrastructureController.java` | monitoring | ADMIN | COMPLETE locally |
| referral controllers | customer/salon referral operations | role-scoped | COMPLETE locally |
| `common/api/ApiStatusController.java` | status | public | PASS in deployment evidence |

## Security mapping

Spring Security configuration is the source of truth for authentication, CSRF, CORS and role rules. Controller-level `@PreAuthorize` is present on administrator and owner families. Fresh MFA is enforced by the relevant financial/security services, not inferred solely from a mapping. No wildcard credentialed CORS or authentication bypass is recommended.

## Known coverage gaps

| Gap ID | Affected endpoints | Frontend consumer | State |
|---|---|---|---|
| GG-P07-01 | visit actions/payment verification/webhook/refund and finance read/reconcile paths | customer checkout and admin finance surfaces | hosted acceptance pending; do not mark PASS |
| GG-P07-02 | settlement/ledger/dispute admin families | admin frontend | implementation present; hosted end-to-end evidence pending |
| GG-AUTH-01 | MFA recovery/replacement | admin frontend | supported endpoints exist; complete hosted replacement workflow not evidenced |
| GG-FE-01 | all role families | customer/owner/admin frontends | complete browser matrix not current |

Exact request/response DTOs are declared beside each mapping in the listed controller and service classes; this matrix deliberately does not invent contracts for endpoints not inspected at runtime.
