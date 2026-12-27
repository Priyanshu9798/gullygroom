# Business Workflow Matrix

Static source classification only; COMPLETE_STATIC does not imply hosted acceptance.

| Role/workflow | Classification | Evidence/status |
|---|---|---|
| Registration, email verification, login, refresh, logout, recovery | COMPLETE_STATIC / NOT_RUNTIME_VERIFIED | AuthController.java, AuthService.java |
| Admin MFA enrollment, confirmation, verification, recovery, reauth | COMPLETE_STATIC / HOSTED MFA OPERATOR-PASS | AdminMfaController.java, AdminMfaService.java |
| Customer discovery and availability | COMPLETE_STATIC | PublicShopController.java, DirectoryController.java, booking services |
| Booking hold/action lifecycle | COMPLETE_STATIC / HOSTED NOT VERIFIED | Visits.java, visit action/payment services |
| Payment verification/webhook/refunds | COMPLETE_STATIC / HOSTED NOT VERIFIED | local OperationsTest evidence; provider acceptance pending |
| Owner salon, service, staff, chair, schedule and policy management | COMPLETE_STATIC | owner/team/catalog/chair/calendar controllers |
| Staff invitations, memberships, schedule and leave | COMPLETE_STATIC | InvitationController.java, TeamController.java, CalendarController.java |
| Admin approval, finance, ledger, settlement and disputes | COMPLETE_STATIC / HOSTED NOT VERIFIED | admin shop and finance controllers |
| Background expiry, notifications and reconciliation | PARTIALLY / NOT_RUNTIME_VERIFIED | scheduled/provider services exist; failure/retry acceptance is not current evidence |

## Booking state model

AVAILABLE -> HELD -> PAYMENT_PENDING -> CONFIRMED -> CHECKED_IN -> IN_SERVICE -> COMPLETED.

Exception paths include HELD -> EXPIRED, PAYMENT_PENDING -> PAYMENT_FAILED, and eligible cancellation/refund paths. Exact guards are implemented in visit/action services; this audit does not infer unsupported transitions.

## Payment state model

ORDER_CREATED -> PAYMENT_VERIFIED -> LEDGER_POSTED; failure, duplicate and refund paths are handled by payment services and locally tested. Hosted provider evidence remains separate.
