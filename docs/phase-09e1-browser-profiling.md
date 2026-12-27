# Phase 09E.1 browser profiling recovery

## Outcome

**LOCAL DIAGNOSTICS COMPLETE; BROWSER MEASUREMENT BLOCKED.** Starting branch `feature/phase-09-performance-optimization`, HEAD `0fa35313958a884457299c42a1225a8cde4856ed`. No application source, browser installation, security setting, backend, dependency or caching policy changed. The Phase 09C/09D browser measurement gaps remain open. This is not Phase 10 performance acceptance.

## Environment and tooling

Windows 11 build 26300, 12 reported logical processors, Node v22.24.0, 70.24 GB free on the temporary drive at diagnostic time. Python has `websocket` 1.9.0, `websockets` 16.0 and `psutil` 7.2.1; Selenium and Playwright are unavailable. A Lighthouse command is discoverable locally, but it cannot obtain route metrics without a working browser. Chrome executable `C:\Program Files\Google\Chrome\Application\chrome.exe` reports file version 159.0.8154.113; Edge executable `C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe` reports 159.0.4402.78. No Firefox executable was found at the standard Program Files path. The Python temporary root was `C:\Users\priya\AppData\Local\Temp`; no user browser profile was opened. Windows CIM memory query returned access denied. A later `psutil.virtual_memory()` sample, after the launch attempts, reported 6.29 GB total and 0.47 GB available; this single later sample cannot prove memory pressure caused the browser failure. Installed browsers and tooling may differ outside this execution context.

## Bounded launch diagnostics

Fresh `tempfile.mkdtemp(prefix='gg09e1-profile-')` profiles accepted a test file write. Python child processes ran; both browser processes started, wrote stderr and then exited. Each launch used `--headless=new`, `--no-first-run`, `--user-data-dir=<new temporary profile>`, `--disable-extensions`, `--dump-dom` and a minimal local `data:text/html` page. There was no network, GullyGroom or provider request. One bounded retry added `--disable-gpu --disable-software-rasterizer --disable-features=Vulkan`; these rendering diagnostics did not disable sandboxing, web security or certificate checks. GPU-disabled results would not be representative for animation even had startup succeeded.

| Browser | Minimal page result | Evidence |
| --- | --- | --- |
| Chrome | Exit `2147483651`; zero DOM bytes | Stderr contained GPU persistent-cache file contention, repeated GPU-process exits and `FATAL: GPU process isn't usable`. |
| Edge | Exit `2147483651`; zero DOM bytes | Stderr contained `GPU process isn't usable`. |

The preceding Phase 09C run separately saw a Crashpad profile access-denied message. The current fresh-profile diagnostics did **not** reproduce that exact Crashpad denial. **Confirmed:** the current headless launch fails before page navigation and automation, with unusable GPU process. **Strongly supported:** the blocker is local browser/runtime execution rather than GullyGroom page code, because a minimal data URL failed. **Unverified:** why the GPU child fails (browser build, process sandbox, CPU feature, file locking, driver or environment policy). Registry policy, drivers and memory pressure were not changed or proven causal. Repeating the same launches is unlikely to add evidence.

## Build and profiling status

`npm.cmd run build` passed in both frontend directories at the Phase 09E.1 checkpoint. Customer entry JS remained **336.17 kB raw / 105.22 kB gzip**; auth chunk **128.05 / 39.35 kB**. Administrator entry JS remained **436.55 / 138.67 kB**. These are Vite emitted sizes, **not actual browser transfer**. Build times were single local observations: customer 1.54 s and administrator 1.32 s. No backend fixture was started because the browser failed on a minimal page.

Successful browser launches: **0**. Successful route profiles: **0**. Failed browser launches in the final bounded diagnostic: **2**. No desktop/mobile viewport run, cold/warm browser cache comparison, network/CPU throttling, request waterfall, API or image request count, transferred/encoded/decoded bytes, search interaction, responsive source selection, LCP, CLS, long tasks or main-thread metric exists. There is no Phase 09C historical browser comparison. No browser cache or backend request savings can be inferred. Phase 09D media delivery remains source/static-asset evidence, not browser verification.

## Minimal diagnostic outside this execution context

From an ordinary, non-administrator PowerShell session on the user's machine, create a new temporary profile and test only a data URL. Do not attach to a normal browser profile. Share the exit code and a redacted last few stderr lines; do not share a profile, cookies or raw trace.

```powershell
$ggProfile = Join-Path $env:TEMP ('gg09e1-' + [guid]::NewGuid())
New-Item -ItemType Directory -Path $ggProfile | Out-Null
$ggBrowser = 'C:\Program Files\Google\Chrome\Application\chrome.exe'
& $ggBrowser --headless=new --no-first-run --user-data-dir=$ggProfile --dump-dom 'data:text/html,<h1>Local test</h1>' 2> (Join-Path $ggProfile 'stderr.txt')
$LASTEXITCODE
Get-Content (Join-Path $ggProfile 'stderr.txt') -Tail 8
```

If this succeeds, use an isolated profile and local production preview with synthetic API/media fixtures to profile supported customer and administrator routes. Record browser version, 1365x768 desktop and 390x844 mobile viewports, DPR 1 and 2, unchanged network/CPU conditions, cold and warm browser cache separately, and at least three runs per route before quoting a median or range. Capture request and response timing/size through CDP; report `transferSize`, `encodedBodySize` and `decodedBodySize` separately. Observe LCP element/time and CLS, but do not call local lab results production Core Web Vitals. Avoid sensitive headers, tokens and signed URLs in retained summaries. If the minimal page still fails, investigate browser runtime and operating-system policy with the user's explicit approval before installing or changing anything.

## Verification and next decision

Two production builds passed; zero unique application tests and zero repeated test executions, because no application code changed. Browser launches are not application tests. `git diff --check`, `git diff --cached --check` and a targeted sensitive-file scan passed. No raw profile, trace, HAR or screenshot was added to Git. The browser-measurement follow-up needs a working isolated browser or an approved alternative runtime; independent Phase 09E.2 backend assessment can proceed. Any browser binary/dependency install, Windows permission/security change, privileged command or application source change requires a separate decision. Existing Phase 07 financial and Phase 08 security, observability, recovery, plus hosted acceptance gates remain open.

The two task-created isolated profile directories and two temporary build logs were removed after results were recorded. Existing frontend build output was left in its ignored local location.

## Subsequent user-supplied environment observations

The user ran read-only commands in normal Windows PowerShell after this local diagnostic. These observations were **not independently reproduced here**: Lenovo 82K2 laptop; one detected 8 GB Samsung DDR4-3200 module (M471A1G44BB0-CWE), although firmware reported two memory devices; Windows usable physical memory 5.86 GB and available memory 0.58–0.63 GB; memory compression working set about 1015 MB in one sample. An NVIDIA GeForce GTX 1650 and integrated AMD Radeon both reported status OK, with driver versions 32.0.15.5599 and 31.0.21921.13001 respectively. GPU status OK does not establish browser GPU-process health.

Automatic page-file management was enabled, with 17,408 MB allocated, 2,077–2,214 MB observed use and 3,204 MB reported peak use. Docker stats showed no running containers, and WSL reported no running distributions. Available RAM rose from 0.58 to 0.63 GB following WSL shutdown. Physical memory pressure is established by these observations, but **has not been proven to cause** the GPU-process failure. About 2.14 GB of installed memory was outside Windows usable memory; integrated-GPU reservation is only a possibility. BIOS UMA configuration was not verified. No successful manual isolated browser launch or hardware upgrade was reported. No BIOS, driver, page-file or Windows-security change is authorized by these observations.

## Revised sequence and local resource discipline

Phase 09E.1 local diagnostics are complete, while browser measurements remain pending as a follow-up. The owner chose to continue independent backend work: Phase 09E.2 may assess JVM, PostgreSQL, Redis, scheduled jobs and backend HTTP without a browser; Phase 09F may compare backend load and performance. Phase 10 covers premium frontend design and animation implementation, but browser measurements remain an explicit acceptance requirement **before Phase 10 frontend performance acceptance**. Phase 11 remains hosted acceptance and launch. No earlier production gate is waived.

For subsequent local performance work use one agent, sequential builds and test suites, only necessary disposable containers, bounded concurrency and no simultaneous frontend builds/backend load/browser profiling. Check available memory before resource-intensive tasks; reduce or stop work under severe pressure. Avoid unnecessary repeated tests. Record laptop resource limits when interpreting benchmarks; do not treat constrained local timings as hosted performance. This checkpoint changes no JVM, Docker or production setting.
