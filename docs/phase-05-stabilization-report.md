# GullyGroom Phase 05 stabilization

**Disposition — local candidate, hold hosted rollout.** The branch contains fixes for all fourteen audit findings. The policy cutover still requires explicit review. No persistent migration, registry push, cloud change, live payment or live media operation was performed.

- [Defects, changed files, tests and limitations](phase-05-defect-resolution-matrix.md)
- [Local acceptance and reproduction commands](phase-05-final-acceptance.md)
- [V18 compatibility, reconciliation and recovery](phase-05-policy-reconciliation.md)
- [Offline privacy and recovery contract](phase-05-offline-privacy-contract.md)
- [Original audit baseline](phase-05-16-3-coverage-audit.md)

## Phase 05.17.1 release decision

**Local verification passed. Hosted rollout stays on hold.** The reviewed candidate be76764e220da1056b9d7a23d49317397d872221 is the thirteenth stabilization commit. The verification-only commit c099b4d3953348eac5f0119a604cde38a5edd6f0 adds four test-file changes. The following evidence commit updates these five reports. Neither changes the application, migrations or deployment inputs.

The earlier 236 subtotal excluded the last offline case. The candidate had 237 tests. Release verification added two server tests and one storage-denial test, giving **120 backend plus 120 frontend, 240 passing**. The PostgreSQL 18.7 compatibility run repeated 73 of these tests. The final browser run used the rebuilt frontend against local Spring, PostgreSQL 17.12 and Redis. The retained image passed the production smoke sequence again. See the [acceptance evidence](phase-05-final-acceptance.md) for immutable identifiers, resource samples and reproduction instructions.

Release gates remain explicit approval for V18 and per-salon reconciliation, a coordinated client and server cutover, and a rehearsed recovery path. The previous dashboard could load but its old policy write returned HTTP 400. The browser tests used mocked payment and media infrastructure. Hosted reliability, live providers, production DDL lock duration and an actual recovery exercise remain unverified. Offline drafts support reconciliation only. They do not reconstruct historical walk-ins.

## Original stabilization results

118 backend and 119 frontend tests passed, up from 205 combined to 237. Lint and production build passed. The Docker smoke check passed twice on the final local image. All fourteen findings have local changes and regression evidence. This does not grant migration or release approval.

## Provenance

Local feature/phase-05-booking and the origin branch returned by git ls-remote matched 6179b8e6e65d0f84b53e164b72690791be88aebc at preparation. The isolated branch is fix/phase-05-stabilization in the sibling gg-stabilization worktree. Original untracked diagnostics, Catalyst configuration and audit sources remain in gg-booking. No original tracked files were changed there.

| Local commit | Scope |
|---|---|
| 88f062cdf84ac0782b8ff99c4f39d43ec851f3aa | Preserve all three audit documents |
| 36cb84d84486f158da4c624715b2f21045503e7a | Authentication log redaction and canary |
| d105a442f0a9f6a0b74eab08f41951c78073ffc9 | Walk-in minimization, retention, recovery and timezone |
| c975f5a09500739279d022a52d5ff3cb64a69981 | Salon calendar and lifecycle guards, refund copy and scoped pagination |
| 8ea9aca987100ff1a7f0b18423e81af379eaf92b | Capability copy, gallery failure feedback and multiple-item replacement |
| 8946fbd6f6d070d2d820f1b0924e76d82e8893ab | User lookup, account protection, session management and queue display |
| 76bff2a40bee3801597a6d45840ba13ffdbb9255 | Additive V18 and revisioned booking rules |
| 59ec45480d537e1142334017a00caba5bf126410 | Final backend runtime revision, buffer-aware readiness, isolated settings write and session surfaces |
| 3aa87a8d763c5da376e1a808e9251d1a6c21d791 | Browser, Docker and operational regressions |
| f511eaa02d8965caf1c16b7c8cfa2027a6dbc4c3 | Final frontend runtime revision, expired cancellation guard and boundary tests |
| 96a84709ae02a965be6e7dbc99a7cd34375baa83 | Concurrent policy writers and eligibility checks |
| 516b7fc99d8a272b9ede136958edc0a1df23615e | Mobile media deletes, portfolio replacement and elapsed draft re-entry tests |
| be76764e220da1056b9d7a23d49317397d872221 | Original stabilization report, acceptance evidence and approval gates |

The original 13-commit diff spans 21 backend runtime or resource files, five backend test files, 18 frontend files including tests and eight documents. Use git diff --name-status 6179b8e..be76764 for the exact list. The release image and backend source match at 59ec454. The local production tag is gullygroom-backend:phase05-stabilization. The image digest and measured results are in the acceptance record.

## Release decisions

1. Review the proposed policy contract. Review conflicting salons individually before authorizing persistent V18. Keep existing appointment terms and restrict changes to grace with outstanding reservations. No automatic historical reconciliation was performed.
2. Communicate the privacy upgrade before changing existing devices. Reconcile outstanding legacy work on trusted devices. After refresh, staff must re-enter identities and check the calendar before correcting uncertain submissions.
3. Upgrade web and server together. Holiday PATCH and DELETE require a current revision. Both rule editors now use the owner policy resource. Do not enable the provider or supply live payment credentials for this candidate.
4. Before hosted acceptance, review the backup and recovery plan, provision a separate authorized staging run, and verify startup, migrations, session rotation, reminders, an agreed test payment flow and cross-role access on that platform. An internal Docker test cannot establish AppSail reliability.

No changes to V1–V17, no new dependencies, no new media kinds and no Phase 06 work. The verified scope excludes provider account configuration, live original delivery, real refund settlement and recovery of identifying information from a lost offline browser session.
