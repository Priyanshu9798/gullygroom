# Booking API

The base path is `/api/v1/visits`. Use the existing authenticated client except for the signed webhook. UUIDs identify visits. Database resource IDs are numbers. Times are ISO instants, dates are YYYY-MM-DD. Money on service items is INR and gateway amounts are integer paise.

| Method and suffix | Access and inputs |
|---|---|
| GET /menu?slug=… | Active customer. Salon, approval mode, bookable service, barber and chair rows |
| POST /slots | Customer. Send {pick,date} without a start. Returns ranked quotes |
| POST /quote | Customer. Send a Pick including start to recheck one time |
| POST at base | Customer. Hold contains id, resolved pick, price, release, instant, notes, token and additional. Returns id |
| POST /group | Customer. Send primary Hold, guests [{name,services}], parallel and optional signature. Omit signature to preview then submit the returned digest |
| GET at base | Customer by default. Use ?owner=true or ?staff=true for owned salons or assigned work. Returns rows and owner settings. Up to 300 nearest appointments |
| POST /reception/{shop}/{staff}/{allowed} | Owner. Grant or revoke walk-in entry for a current linked staff account with true or false |
| GET /walk-menu/{shop} | Owner or delegated receptionist. Eligible service, staff and chair combinations |
| POST /walk | Owner or delegated receptionist. Send id, pick, name, optional phone, method CASH, CARD, UPI or UNPAID and offline boolean |
| POST /policy/{shop}/{instant} | Owner. Boolean automatic approval |
| POST /rules/{shop} | Owner. Send step (5,10,15,20,30,60), notice (0–1440 minutes), days (1–90), grace (10–15 minutes) |
| POST /{id}/approve or /decline | Owner. Decline may supply reason |
| POST /{id}/propose | Owner. Send time and optional reason |
| POST /{id}/acceptProposal or /rejectProposal | Customer. Applies to a single appointment |
| POST /{id}/reschedule | Customer. Send time and optional reason |
| POST /{id}/cancel or /stop | Customer cancels or owner stops a future booking |
| POST /{id}/checkin, /start, /finish, /delay | Owner or active assigned staff. Delay requires estimated finish in time |
| POST /{id}/noshow | Owner after grace |
| POST /{id}/order | Customer. Returns test key, order_id, amount and currency |
| POST /{id}/verify | Customer. Checkout fields razorpay_order_id, razorpay_payment_id and razorpay_signature |
| POST /{id}/sync | Customer. Fetch provider evidence for the stored order |
| POST /webhook | Raw JSON and X-Razorpay-Signature. Exact POST route exempt from session authentication and CSRF |

Example slot request

~~~json
{"date":"2030-01-07","pick":{"shop":1,"services":[2,3],"staff":0,"chair":0,"mode":"AUTO"}}
~~~

Choose a date inside the configured window. Zero leaves the resource unpinned. A quote includes pick, barber, seat, items, price, token, additional, atSalon, completion and release. No discounts are currently applied. Do not reuse a UUID for changed inputs. Refresh conflicts before a new submission. Treat expired or paid holds as final for checkout. Reconcile ambiguous payment outcomes before retrying. API authorization, validation, throttling and conflict errors use the existing HTTP error handling.
