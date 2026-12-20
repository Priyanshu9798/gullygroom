# GullyGroom Phase 05 stabilization

**Disposition — local candidate, hold hosted rollout.** The branch contains fixes for all fourteen audit findings. The policy cutover still requires explicit review. No persistent migration, registry push, cloud change, live payment or live media operation was performed.

- [Defects, changed files, tests and limitations](phase-05-defect-resolution-matrix.md)
- [Local acceptance and reproduction commands](phase-05-final-acceptance.md)
- [V18 compatibility, reconciliation and recovery](phase-05-policy-reconciliation.md)
- [Offline privacy and recovery contract](phase-05-offline-privacy-contract.md)
- [Original audit baseline](phase-05-16-3-coverage-audit.md)

## Results

118 backend and 119 frontend tests passed, up from 205 combined to 237. Lint and production build passed. The Docker smoke check passed twice on the final local image. All fourteen findings have local changes and regression evidence. This does not grant migration or release approval.

## Provenance

Local feature/phase-05-booking and the origin branch returned by git ls-remote matched 6179b8e6e65d0f84b53e164b72690791be88aebc at preparation. The isolated branch is fix/phase-05-stabilization in the sibling gg-stabilization worktree. Original untracked diagnostics, Catalyst configuration and audit sources remain in gg-booking. No original tracked files were changed there.

| Local commit | Scope |
|---|---|
| 88f062c | Preserve all three audit documents |
| 36cb84d | Authentication log redaction and canary |
| d105a44 | Walk-in minimization, retention, recovery and timezone |
| c975f5a | Salon calendar and lifecycle guards, refund copy and scoped pagination |
| 8ea9aca | Capability copy, gallery failure feedback and multiple-item replacement |
| 8946fbd | User lookup, account protection, session management and queue display |
| 76bff2a | Additive V18 and revisioned booking rules |
| 59ec454 | Final backend runtime revision, buffer-aware readiness, isolated settings write and session surfaces |
| 3aa87a8 | Browser, Docker and operational regressions |
| f511eaa | Final frontend runtime revision, expired cancellation guard and boundary tests |
| 96a8470 | Concurrent policy writers and eligibility checks |
| 516b7fc | Mobile media deletes, portfolio replacement and elapsed draft re-entry tests |

The diff spans 21 backend runtime or resource files, five backend test files, 18 frontend files including tests and eight documents. Use git diff --name-status 6179b8e..HEAD for the exact list. The release image and backend source match at 59ec454. The local production tag is gullygroom-backend:phase05-stabilization. The image digest and measured results are in the acceptance record.

## Release decisions

1. Review the proposed policy contract. Review conflicting salons individually before authorizing persistent V18. Keep existing appointment terms and restrict changes to grace with outstanding reservations. No automatic historical reconciliation was performed.
2. Communicate the privacy upgrade before changing existing devices. Reconcile outstanding legacy work on trusted devices. After refresh, staff must re-enter identities and check the calendar before correcting uncertain submissions.
3. Upgrade web and server together. Holiday PATCH and DELETE require a current revision. Both rule editors now use the owner policy resource. Do not enable the provider or supply live payment credentials for this candidate.
4. Before hosted acceptance, review the backup and recovery plan, provision a separate authorized staging run, and verify startup, migrations, session rotation, reminders, an agreed test payment flow and cross-role access on that platform. An internal Docker test cannot establish AppSail reliability.

No changes to V1–V17, no new dependencies, no new media kinds and no Phase 06 work. The verified scope excludes provider account configuration, live original delivery, real refund settlement and recovery of identifying information from a lost offline browser session.
