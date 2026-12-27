# Confirmed Implementation Backlog

This register excludes hosted acceptance, unavailable fixtures, credentials and unexecuted tests. Static inspection found no confirmed missing endpoint or confirmed security/data-integrity defect beyond the already documented Phase 07 fixes.

## A. Confirmed missing endpoints

None confirmed. The controller catalog contains 153 method mappings. Absence of a product concept is not treated as a defect without a documented requirement.

## B–F. Source-confirmed implementation defects

None confirmed by this pass. Existing services contain substantial validation, ownership checks, persistence and provider integration. TODO/placeholder searches were reviewed as leads, not converted into defects without a concrete broken path.

## G. Separate testing/acceptance gaps

- GG-P07-01: hosted Test Mode booking/payment/refund/webhook/ledger/reconciliation/dispute acceptance remains pending.
- GG-FE-01: complete browser matrix is not current evidence.

## H. Optional scope

Favorites, expanded support and other features not established by current product scope remain optional, not backlog defects.

## Phase 07B status

Latest local checkpoint: Docker restored; `AdminMfaReplacementIntegrationTest` passed 17/17 and affected `AdminMfaSecurityTest` passed 6/6 under non-forked Maven with disposable PostgreSQL/Redis. `SecuritySettings.test.jsx` previously passed 4/4. Failed-attempt persistence, replacement rollback, bounded concurrency, privileged access/refresh-token rejection, actual Redis rate limiting and persisted audit redaction are verified locally. The newly confirmed suspended-account service-boundary defect was fixed and reproduced red-to-green. Phase 07B local implementation and targeted verification are **PASS**; hosted and normal forked/CI verification remain separate open gates. No new missing product endpoint is confirmed.

## Review gate

Before implementation, reproduce a specific failure and add exact source/test evidence. No application code was changed by this investigation.
