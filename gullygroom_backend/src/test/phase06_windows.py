"""Only called on phase06_smoke disposable infrastructure."""
from concurrent.futures import ThreadPoolExecutor
from collections import Counter
import math
import os
import time


def measure(app, cache, get, paths, sql, docker):
    def sample():
        return docker("exec", app, "sh", "-c",
                      """awk '/^usage_usec /{print $2}' /sys/fs/cgroup/cpu.stat
                      cat /sys/fs/cgroup/memory.current
                      awk '/Threads:/{print $2}' /proc/$(pidof java)/status
                      grep -c 'Pause' /tmp/bench-gc.log || true
                      grep 'Pause' /tmp/bench-gc.log | tail -1""").splitlines()

    levels = (1, 5, 10, 25, 50, 50, 25, 10, 5, 1)
    if os.getenv("GG_RESUME_SMALL") == "true":
        levels = (10, 5, 1)
    for workers in levels:
        def run(i):
            values = []
            while time.monotonic() < until:
                start = time.monotonic()
                status = get(paths[i % len(paths)])
                values.append((1000 * (time.monotonic() - start), status))
                i += 1
            return values

        with ThreadPoolExecutor(max_workers=workers) as pool:
            until = time.monotonic() + 4
            warm = Counter(code for batch in pool.map(run, range(workers)) for _, code in batch)
            print("warmup", workers, dict(warm), flush=True)
            if set(warm) != {200}:
                raise RuntimeError("Unexpected warmup response")
            sql("select pg_stat_statements_reset()")
            before = sample()
            start = time.monotonic()
            until = start + 20
            tasks = [pool.submit(run, i) for i in range(workers)]
            time.sleep(9)
            mid = sample()
            db = sql("select count(*),count(*) filter(where state='active') from pg_stat_activity "
                     "where datname=current_database() and pid<>pg_backend_pid()")
            redis = docker("exec", cache, "sh", "-c",
                'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli --latency -i 1 --raw | head -1')
            rows = sorted(row for task in tasks for row in task.result())
            elapsed = time.monotonic() - start
            end = sample()
        selects = sql("select sum(calls),round((sum(total_exec_time)/sum(calls))::numeric,4) "
                      "from pg_stat_statements where query ilike 'select%' and query not ilike '%pg_stat%'")
        errors = sum(status != 200 for _, status in rows)
        print("window", workers, len(rows), round(elapsed, 2), round(len(rows)/elapsed, 1),
              *(round(rows[math.ceil(len(rows)*q)-1][0], 2) for q in (.5,.95,.99)),
              errors, round((int(end[0])-int(before[0]))/elapsed/10000, 1),
              mid[1:3], int(end[3])-int(before[3]), end[4:], db, selects, redis, dict(Counter(status for _, status in rows)), flush=True)
        if errors:
            raise RuntimeError("Stop after unexpected responses")
