# Razorpay test setup and deferred sandbox checklist

No credentials are required for automated verification. The Spring tests mock RazorpayGateway. No manual checkout, real payment, refund or webhook registration was performed.

## Backend configuration

Use an ignored local environment file or process variables. Never put secrets into Vite, Git, logs or issue reports. The test key ID alone is returned to Checkout. The adapter accepts only the rzp_test_ prefix.

| Variable | Policy |
|---|---|
| RAZORPAY_KEY_ID | Test ID from a dedicated sandbox |
| RAZORPAY_KEY_SECRET | Server-side test API secret for Basic authentication and Checkout HMAC |
| RAZORPAY_WEBHOOK_SECRET | Separate shared webhook secret |
| BOOKING_FEE_PAISE | Default 500. Use 100–1000000 |
| BOOKING_FEE_ADDITIONAL | Default false credits the fee against the service total. True charges it in addition |
| BOOKING_APPROVAL_MINUTES | Default 10 |
| BOOKING_PAYMENT_MINUTES | Default 10 |
| BOOKING_TEST_REFUNDS | Default false leaves full refunds queued. Enable only for approved sandbox exercises |
| BOOKING_EMAIL_ENABLED | Default false. Leave off for tests |
| RATE_LIMIT_BOOKING_MAX | Authenticated POST budget per user per minute. Default 40 |

A ₹150 service costs ₹5 online and ₹145 at the salon by default. With additional mode it costs ₹5 online and ₹150 at the salon. The fee is flat. One group incurs one primary fee. Discount is zero. Services below the credited fee cannot be booked as the sole primary service. Owner walk-ins pay no online fee. Confirm fee treatment and refund eligibility before release.

## Manual procedure for a later approved session

1. Start isolated local PostgreSQL, Redis and the dev applications as described in [testing](phase-05-testing.md). Confirm test keys and check that all payment controls say Test.
2. Follow [Standard Checkout](https://razorpay.com/docs/payments/payment-gateway/web-integration/standard/integration-steps/). For a manual salon verify that order creation is unavailable until approval. For an automatic salon compare the order amount with the fee in paise.
3. Only with explicit approval, expose the exact POST webhook URL on an authorized HTTPS sandbox. Configure payment.captured, payment.failed, refund.processed and refund.failed. Follow [webhook validation](https://razorpay.com/docs/webhooks/validate-test/). Preserve the exact request bytes. A modified body must fail signature validation.
4. Complete a test checkout. Check the server signature using stored order ID, a pipe and the payment ID. Confirm API capture, INR and exact amount. Refresh all three roles. Verify the same callback and webhook cannot confirm twice.
5. Exercise cancellation, dismissal, failure, retry, expiry and an interrupted callback. Use Check payment to reconcile. Replaying failure after capture must preserve confirmation. A late or second distinct capture must queue a refund without reviving the appointment.
6. Review refund rows first. If separately approved for test refunds, use the sandbox only and check [normal refund processing](https://razorpay.com/docs/api/refunds/create-normal/). Compare payment, amount, stable idempotency key, provider reference and terminal event. Disable dispatch after the exercise.
7. Resolve REVIEW, FAILED or stale PENDING records against the provider dashboard. Do not create a replacement refund until the prior outcome is known. Remove temporary sandbox exposure and clear local credentials.
