# BE.4 preference and offer API contracts

Authenticated CUSTOMER:

| Method | Path | Contract |
| --- | --- | --- |
| GET | `/api/v1/users/me/notification-preferences` | `favouriteOffers`, `platformOffers`, `promotionalEmail`, `appointmentReminders`, `reviewReminders` booleans |
| PATCH | same | Partial object with only the first three boolean fields; returns persisted full view; unknown and non-boolean fields rejected |
| GET | `/api/v1/notifications/offers?before=0` | Own promotional rows, up to 20 plus `more` |
| GET | `/api/v1/notifications/offers/{id}` | Own offer and stored terms, with current `available` status |
| POST | `/api/v1/notifications/offers/{id}/read` | Marks only own row read |

Public CSRF-protected confirmation flow: `GET /api/v1/promotions/unsubscribe?token=...` returns generic `confirmationRequired` without mutation. `POST /api/v1/promotions/unsubscribe` accepts `{ "token": "opaque-value" }` and returns generic `received`; valid tokens disable only promotional email. Administrator-only `PUT /api/v1/admin/offers/{id}/status` accepts `ACTIVE`, `PAUSED` or `CLOSED` under existing ADMIN authorization. This is additive; no existing API response field was removed. Exact runtime contract remains unverified.
