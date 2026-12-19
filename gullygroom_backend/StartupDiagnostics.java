import java.lang.instrument.Instrumentation;
import java.lang.management.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.Arrays;

/** Opt-in startup observer. Never log arbitrary thread names, locals or exception text. */
public final class StartupDiagnostics {
    private static void log(String message) {
        System.err.println(Instant.now() + " startup " + message);
    }

    // Independent breadcrumb for PID 1 even when the agent's stderr is dropped.
    private static void mark(Path directory, String phase) {
        try {
            Files.writeString(directory.resolve("observer"), phase + "\n");
        } catch (java.io.IOException ignored) { /* shell reports missing marker */ }
    }

    public static void premain(String directory, Instrumentation unused) {
        Path dir = Path.of(directory);
        mark(dir, "armed");
        log("availableProcessors=" + Runtime.getRuntime().availableProcessors());
        Thread observer = new Thread(() -> {
            try {
                observe(Path.of(directory, "watch"));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (RuntimeException failure) {
                mark(dir, "failed");
                log("thread observer unavailable");
            }
        }, "startup-observer");
        observer.setDaemon(true);
        observer.start();
    }

    private static void observe(Path marker) throws InterruptedException {
        RuntimeMXBean runtime = ManagementFactory.getRuntimeMXBean();
        long deadline = 60_000;
        for (int number = 1; number <= 3; number++) {
            while (Files.exists(marker) && runtime.getUptime() < deadline) {
                Thread.sleep(Math.clamp(deadline - runtime.getUptime(), 1, 1000));
            }
            if (!Files.exists(marker) || runtime.getUptime() >= 180_000) {
                mark(marker.getParent(), "cancelled");
                return;
            }
            deadline = runtime.getUptime() + 10_000;
            mark(marker.getParent(), "capturing_" + number);
            dump(number, runtime.getUptime());
            mark(marker.getParent(), "complete_" + number);
        }
    }

    private static void dump(int number, long uptime) {
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        long[] ids = threads.getAllThreadIds();
        Arrays.sort(ids);
        log("dump=" + number + " uptime_ms=" + uptime + " threads=" + ids.length);
        for (ThreadInfo info : threads.getThreadInfo(Arrays.copyOf(ids, Math.min(ids.length, 96)), 96)) {
            if (info == null) continue;
            long id = info.getThreadId();
            String role = switch (info.getThreadName()) {
                case "main" -> "main";
                case "gullygroom-prod-pool:housekeeper" -> "housekeeper";
                default -> "worker";
            };
            long cpu = threads.isThreadCpuTimeSupported() ? threads.getThreadCpuTime(id) : -1;
            log("thread=" + id + " role=" + role + " state=" + info.getThreadState()
                    + " cpu_ns=" + cpu + " lock_owner=" + info.getLockOwnerId());
            int depth = 0;
            for (StackTraceElement frame : info.getStackTrace()) {
                if (++depth > (role.equals("main") ? 96 : 6)) break;
                System.err.println("  at " + frame.getClassName() + "." + frame.getMethodName()
                        + ":" + frame.getLineNumber());
            }
        }
        log("dump_complete=" + number);
    }
}
