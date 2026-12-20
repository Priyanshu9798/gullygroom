# Media API


All paths use /api/v1. Use the existing authenticated API client and normal CSRF rules. Never cache management responses or log grant bodies.

| Destination | kind | shop | target |
|---|---|---|---|
| Owner | COVER or GALLERY | owned salon | same salon ID |
| Owner | SERVICE | owned salon | its service ID |
| Linked staff | BARBER or PORTFOLIO | member salon | own staff ID |
| Customer | AVATAR | omit | own user ID |

1. GET /media?kind=GALLERY&shop=1&target=1 returns enabled, maxBytes, maxEdge, maxPixels, capacity and ordered items.
2. POST /media with JSON {"kind":"GALLERY","shop":1,"target":1,"bytes":24000,"format":"jpg","replace":null}. To replace, send the existing item UUID. Response contains only id and expires. No provider parameters are exposed.
3. Within five minutes POST /media/{id}/finish with application/octet-stream and the file as the body. The server checks access, claims the ticket once, sanitizes and uploads. Refresh after a lost response. A ready replay returns the item. Use a new ticket after failure.
4. PUT /media/order with {"kind":"GALLERY","shop":1,"target":1,"ids":["UUID1","UUID2"]} using all current distinct ready IDs for the collection. DELETE /media/{id} cancels or removes an owned item. Both return 204.
5. GET /media/{id}/avatar serves only the authenticated customer's JPEG. Public GET /shops/{slug}/media lists eligible non-avatar items with salon-level target masked as zero. Public shop summaries include cover variants.

Handle validation errors by correcting the file or destination, 401 by reauthentication, 403/404 by checking membership, 409 by refreshing expired or changed selections, 429 by backing off and 503 by allowing later retries. If provider configuration is absent the list reports disabled. Legacy images remain readable.
