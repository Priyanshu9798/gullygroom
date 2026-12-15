# React integration

Owner navigation opens /owner/staff, /owner/chairs, /owner/services, /owner/holidays and /owner/readiness. The operations navigation includes Invitations, Assignments and Schedule. Select a salon first. Staff and services support editing, search, status and category filtering as applicable. Service image upload is available after creation. Archive requests include version. Schedule editing includes day toggles, split shifts, breaks, copying to selected days, dated overrides, reset and overlap feedback.

Use /account/team for authenticated invitation responses regardless of global role. Select a membership to inspect the profile, services, weekly and special hours, submit partial or full-day leave, inspect decisions and cancel pending requests. Existing /staff routes use this same workspace in HTTP mode.

Public /shops/{slug} shows the menu, team, effective prices and operational chairs. Existing salon hours remain on the page. No booking action is enabled. The existing HTTP transport sends multipart requests without manually setting the boundary. TanStack Query invalidates operations after mutations, disables automatic write retries and supplies cancellation to GETs. Client-side form guards supplement database constraints.
