# Phase 06.2 private-document security

## Validation and quarantine

PDF upload validation uses Apache PDFBox 3.0.8. The API continues to cap input at 5,000,000 bytes before parsing. PDFBox reads from the bounded in-memory byte array (no plaintext temp file), allows at most 50 pages and 20,000 indirect objects, requires a strict header/terminal EOF and valid cross-reference pointer, rejects encrypted PDFs, and walks the parsed object graph to reject active actions, JavaScript, embedded files, rich media and interactive forms. A single parser permit limits concurrent parser memory use. It never renders pages. PNG/JPEG content types are explicitly allow-listed and still pass through the existing image sanitizer. This is structural validation; it does not prove a file is benign.

Uploads remain `QUARANTINE` / `PENDING` until `DocumentScanner` returns `CLEAN`. `INFECTED`, `FAILED`, `UNAVAILABLE`, missing configuration, timeouts and malformed scanner responses remain inaccessible. `DOCUMENT_STORAGE_ENABLED` remains default false.

Before enabling any document ingestion, run an approved adversarial PDF corpus covering malformed xref/object streams, recursive object graphs, decompression bombs, extreme page/object counts, encrypted files, embedded content and every active-action type. Measure parser CPU and peak memory under the 2 GiB app limit and review a fuzzing run. PDFBox executes in-process here and these tests have not been performed. Keep ingestion disabled until that gate and the real scanner acceptance both pass.

## Scanner adapter contract

`ConfiguredDocumentScanner` is disabled until both settings are configured:

* `DOCUMENT_SCANNER_URL`: HTTPS URL on private/internal DNS or a private IP. Plain HTTP is permitted only for loopback tests. No public endpoint, URL user-info, query or fragment is accepted.
* `DOCUMENT_SCANNER_TOKEN`: private bearer secret of at least 32 characters. Store it in the platform's secret store; never in Git or image build arguments.

The adapter sends a bounded raw `application/octet-stream` POST with bearer authorization. The request timeout is six seconds (two-second connect bound), redirects are disabled, and the response is capped at 32 bytes. Only HTTP 200 with `text/plain` and exact ASCII `CLEAN` or `INFECTED` is recognized. A clean response must also include non-empty `X-Scanner-Engine` and a parseable `X-Scanner-Signature-Updated` timestamp no more than seven days old or five minutes in the future. Missing/stale signature metadata is `UNAVAILABLE`, never clean. Every other status/body is non-clean. No request content, token or response body is logged.

The endpoint is an operator-managed private service contract, not a public malware-scanning API. It must accept only the application identity, keep no document copies after the request, return a verdict only after a completed scan, and expose a readiness check that verifies its signature database is loaded and recent. Keep document storage disabled until that service is deployed, network-isolated and accepted with EICAR plus clean synthetic samples.

## Deployment recommendation

Reuse an existing internally operated malware-scanning service if it can meet the above contract. Otherwise, the lowest operational-cost option is a separate, dedicated Linux scanner host/container service in the application's private network, with a small HTTPS adapter in front of a local ClamAV daemon, a persistent signature database volume, and strict egress/ingress rules. Keep `clamd` on a Unix socket or loopback; do not expose its unauthenticated TCP protocol. ClamAV documents `INSTREAM` for sending bytes to a remote daemon and warns that TCP is unauthenticated and must not be Internet-exposed. [ClamAV scanning guidance](https://docs.clamav.net/manual/Usage/Scanning.html), [clamd protocol](https://docs.clamav.net/manual/Usage/ClamdProtocol.html).

Do not fit ClamAV into the existing 2 GiB AppSail allocation. ClamAV's current guidance is 3 GiB+ minimum for server use and recommends 3–4 GiB in constrained container environments; signature reloads and updates need additional headroom. Start capacity planning at a separate 4 GiB service, then measure peak memory with signature reload and maximum-size scans. Reuse already-owned private compute to avoid new spend; if none exists, compare a dedicated 4 GiB instance with managed private scanning before provisioning. No instance, scanner or paid resource was provisioned for this implementation. [ClamAV system requirements](https://docs.clamav.net/Introduction.html), [Docker memory guidance](https://docs.clamav.net/manual/Installing/Docker.html).

PDFBox 3.0.8 is the current release listed by the Apache project. [Apache PDFBox downloads](https://pdfbox.apache.org/download).
