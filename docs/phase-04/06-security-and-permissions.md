# Permissions

| Principal | Permitted scope |
|---|---|
| Anonymous | Whitelisted projections of active public salons. |
| Customer | Public access and invitation responses for their own verified email. Membership grants only their own staff operations. |
| Owner | Manage owned shops, including assignments, leave review and operational checks. An owner cannot approve their own leave. |
| Staff member | Their own active memberships, schedules, effective service terms and leave. |
| Administrator | Existing admin permissions. No blanket operational management access. |

SalonAccess reads the authenticated JWT subject and checks the current account and ownership or active membership. Management controllers never accept a user ID as proof of ownership. Composite foreign keys enforce tenant boundaries in the database. Response records allowlist fields. Only an image re-encoded by the server is publicly served.

Invitations reuse V2 UUIDs and the existing cryptographic generator. Only a domain-prefixed SHA-256 digest is stored. The legacy signup endpoint cannot redeem these codes. Register and verify first, then accept in My team. Redemption locks the pending row and checks expiry, verified identity and shop status. Listing or sending reconciles expired rows. A per-account PostgreSQL counter allows 20 invitation actions per ten minutes, including failures. The email adapter is called after commit. No token is returned to an API client. Development delivery is simulated. Protect request bodies and environment values in logs.
