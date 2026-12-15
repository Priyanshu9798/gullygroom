# Phase 04 HTTP contract

Paths below follow /api/v1. S means /owner/shops/{shopId}. P means /staff/shops/{shopId}/{staffId}. U means /shops/{slug}. Use the same-origin client. Supply the access JWT for private routes and the CSRF header from /auth/csrf for writes. Numeric IDs come from server responses. Public routes resolve a slug only for ACTIVE salons.

| Method | Path | Contract |
|---|---|---|
| GET, POST | S/staff, S/chairs, S/services | List including archived rows for owners or create a resource. Creation returns 201 and a projection. |
| GET, PATCH, DELETE | S/staff/{id}, S/chairs/{id}, S/services/{id} | Fetch, edit using a complete editable profile plus version, or archive using ?version=N. |
| PATCH | S/staff/{id}/status | status and version. ACTIVE, INACTIVE, SUSPENDED or ARCHIVED. |
| GET, POST | S/invitations | Safe history or send using email. Successful send returns 204. Delivery errors return 503 and retain the invitation for resend. |
| POST | S/invitations/{uuid}/resend or /revoke | Include ?version=N. Resend rotates the code. |
| POST | /staff/invitations/accept or /decline | Supply token in the JSON body and displayName for acceptance. Requires the matching verified account. |
| GET | /staff/memberships | Active memberships for this JWT subject across shops. |
| POST, GET | S/chairs/{id}/unavailability | Create downtime or list uncancelled intervals. |
| DELETE | S/chairs/{id}/unavailability/{blockId}?version=N | Mark a period cancelled. |
| PUT | S/services/{id}/image?version=N | Multipart file field. JPEG or PNG up to 1600 pixels per side and 1 MiB before and after PNG conversion. |
| GET | S/assignments | All staff-service links for the owner. |
| PUT | S/staff/{staffId}/services/{serviceId} | Set one link. Omit version on creation. Use active false to unassign. |
| GET | P/services | Assigned active services and effective terms. |
| GET, PUT | S/staff/{staffId}/schedule | Read or atomically replace the versioned week including dated exceptions and breaks. |
| GET | P/schedule | Own schedule only. |
| GET, POST | P/leaves | Own history or submit pending leave. |
| DELETE | P/leaves/{id}?version=N | Cancel own pending leave. |
| GET | S/leaves | Owner calendar, including history. |
| POST | S/staff/{staffId}/leaves | Owner-authorized leave. |
| PATCH | S/leaves/{id} | status APPROVED or REJECTED, comment and version. Rejection requires a comment. |
| POST | S/eligibility | Evaluate only. Returns eligible, reasons, terms, completion and release. |
| GET | U/services, U/staff, U/chairs, U/staff/{id}/services | Public catalogue, team with effective terms, operational chairs and offers per barber. |
| GET | U/services/{id}/image | PNG for an active public service. |

### Write examples

Use these payloads in order for a staff profile, chair, service, assignment, schedule, absolute period and eligibility check. Substitute the real IDs and revisions. Requests use camelCase. Flat resource responses retain SQL-style field names such as display_name, preferred_staff_id, display_order, custom_price and expires_at. Schedule windows, eligibility and effective offers use camelCase.

~~~json
[
 {"displayName":"Aman","title":"Barber","experience":3,"level":"JUNIOR","specialization":"Hair","bookable":true,"self":false},
 {"name":"Window","number":1,"preferredStaffId":7,"status":"ACTIVE"},
 {"name":"Haircut","category":"HAIR","price":"150.00","duration":30,"buffer":5,"featured":true,"displayOrder":0,"status":"ACTIVE"},
 {"customPrice":"175.00","customDuration":null,"active":true},
 {"version":0,"windows":[{"weekday":1,"workDate":null,"kind":"SHIFT","starts":"09:00","ends":"18:00"},{"weekday":1,"workDate":null,"kind":"BREAK","starts":"13:00","ends":"13:30","label":"Lunch"}]},
 {"starts":"2038-01-04T07:30:00Z","ends":"2038-01-04T08:00:00Z","reason":"Training"},
 {"staffId":7,"chairId":1,"serviceId":2,"start":"2038-01-04T04:30:00Z"}
]
~~~

Example positive result with no appointment checks performed

~~~json
{"eligible":true,"reasons":[],"terms":{"price":175.00,"duration":30,"buffer":5},"completion":"2038-01-04T05:00:00Z","release":"2038-01-04T05:05:00Z"}
~~~

Read responses use 200 and void commands use 204. Existing Problem Details cover validation, authorization, missing records, conflicts and throttling. Refresh stale versions on 409. Do not automatically replay an ambiguous write.
