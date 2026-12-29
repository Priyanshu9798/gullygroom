# BE.5 invitation API contract — source prepared, not runtime verified

All routes require authentication. Owner routes require the current ACTIVE OWNER of the specified active salon; staff routes require a currently ACTIVE STAFF account with verified email matching the invitation. Existing CSRF and session controls remain.

| Method and route | Request | Source response / effect |
| --- | --- | --- |
| GET `/api/v1/owner/shops/{shop}/invitations` | None | List ID, recipient email, status, expiry, version, `reissue_required`, and latest OTP `delivery_status`; no OTP or verifier. |
| POST `/api/v1/owner/shops/{shop}/invitations` | `{email,name}` | 202 `{id,deliveryStatus:"QUEUED"}`. |
| POST `/api/v1/owner/shops/{shop}/invitations/{id}/resend?version=N` | None | 202 queued replacement generation, preserving invitation expiry. |
| POST `/api/v1/owner/shops/{shop}/invitations/{id}/reissue?version=N` | None | 202 with a new invitation ID for a legacy-invalidated EXPIRED membership row. |
| POST `/api/v1/owner/shops/{shop}/invitations/{id}/revoke?version=N` | None | 204; suppresses queued OTP jobs. |
| GET `/api/v1/staff/invitations` | None | Pending invitations for the matching verified account; no OTP. |
| POST `/api/v1/staff/invitations/{id}/resend` | None | 202 queued replacement generation after cooldown. |
| POST `/api/v1/staff/invitations/accept` | `{invitation,otp,displayName}` | 204 after atomic membership creation and OTP consumption. |
| POST `/api/v1/staff/invitations/decline` | `{invitation,otp}` | 204 after OTP consumption and decline. |

`otp` is an exact six-digit **string**; leading zeros are meaningful. `deliveryStatus: QUEUED` means only durable outbox intent, never provider acceptance. The formerly public `POST /api/v1/auth/staff-invitations/accept` route is removed; callers must register/verify/sign in normally and use the staff acceptance route. This is an intentional breaking contract change explicitly approved for BE.5. Wrong, exhausted, expired, consumed, and inaccessible codes return a generic unavailable response, subject to rate limits. HTTP status and frontend behavior require execution verification.
