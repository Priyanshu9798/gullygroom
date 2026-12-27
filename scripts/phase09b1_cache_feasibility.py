"""Deterministic Phase 09B.1 cache model and disposable Redis probe.

No application cache is enabled. Never point --redis-port at an application Redis.
"""

import argparse
import json
import random
import socket
import statistics
import time


SIZES = {"list": 5727, "city": 5717, "rated": 5959, "detail": 1420,
         "services": 2063, "search": 5726, "reviews": 4762, "offers": 190,
         "amenities": 456}
SQL_UPPER = {"list": 9, "city": 9, "rated": 9, "detail": 7,
             "services": 10, "search": 9, "reviews": 8, "offers": 1,
             "amenities": 3}
TTLS = (15, 30, 60, 120, 300, 900)


def workloads():
    rng = random.Random(911)
    result = {}
    result["A-popular"] = [(i * 0.5, i % 20, "detail" if i % 2 else "services",
                             f"shop:{1 + (i // 2) % 10}") for i in range(600)]
    result["B-browse"] = [(i * 0.5, i % 20, "list" if i % 3 else "city",
                            f"page:{(i // 30) % 3}:city:{i % 3}") for i in range(600)]
    terms = ("Common", "common", "Salon", "salon", "Rare", "rare")
    result["C-search"] = [(i * 0.5, i % 20, "search", f"q:{terms[i % 6]}:page:{(i // 60) % 2}")
                          for i in range(600)]
    result["D-unique"] = [(i * 0.5, i % 20, "search", f"q:rare-{i:04d}:page:{i % 4}")
                          for i in range(600)]
    types = ("list", "detail", "services", "search", "city", "rated", "reviews", "offers", "amenities")
    weights = (20, 20, 15, 15, 10, 8, 6, 4, 2)
    mixed = []
    for i in range(600):
        kind = rng.choices(types, weights=weights)[0]
        key = f"{kind}:{rng.randrange(12 if kind in ('detail', 'services', 'reviews', 'offers') else 5)}"
        mixed.append((i * 0.5, i % 20, kind, key))
    result["E-mixed"] = mixed
    result["F-mutations"] = [(i * 0.5, i % 20, "detail" if i % 2 else "services",
                              f"shop:{1 + (i // 2) % 10}") for i in range(600)]
    return result


def simulate(events, ttl, frontend=False, mutation=False):
    entries, client_entries = {}, {}
    hits = misses = client_hits = churn = sql_upper = peak = 0
    unique = set()
    for at, client, kind, key in events:
        key = kind + ":" + key
        if mutation and at in (60, 150, 240):
            # Deliberately broad invalidation model, not a proven implementation.
            churn += len(entries)
            entries.clear()
            client_entries.clear()
        unique.add(key)
        ck = (client, key)
        if frontend and client_entries.get(ck, -1) > at:
            client_hits += 1
            continue
        if frontend:
            client_entries[ck] = at + (120 if kind == "media" else 60)
        if entries.get(key, -1) > at:
            hits += 1
            sql_upper += SQL_UPPER[kind]
        else:
            misses += 1
            if key in entries:
                churn += 1
            entries[key] = at + ttl
        peak = max(peak, sum(exp > at for exp in entries.values()))
    return dict(requests=len(events), unique=len(unique), client_hits=client_hits,
                eligible=hits + misses, hits=hits, misses=misses, hit_pct=round(100 * hits / max(1, hits + misses), 1),
                peak_entries=peak, churn=churn, sql_logged_upper_avoided=sql_upper,
                cache_commands=hits + 2 * misses)


class Redis:
    def __init__(self, port):
        self.connection = socket.create_connection(("127.0.0.1", port), 3)
        self.stream = self.connection.makefile("rb")

    def command(self, *args):
        encoded = [str(arg).encode() if not isinstance(arg, bytes) else arg for arg in args]
        self.connection.sendall(b"*" + str(len(encoded)).encode() + b"\r\n" + b"".join(
            b"$" + str(len(arg)).encode() + b"\r\n" + arg + b"\r\n" for arg in encoded))
        marker = self.stream.read(1)
        line = self.stream.readline().rstrip(b"\r\n")
        if marker == b"-":
            raise RuntimeError(line.decode())
        if marker == b":":
            return int(line)
        if marker == b"$":
            return None if int(line) < 0 else self.stream.read(int(line)) + self.stream.read(2)
        if marker == b"+":
            return line
        raise RuntimeError("unexpected Redis reply")


def probe(port):
    redis = Redis(port)
    before = int(redis.command("INFO", "stats").split(b"total_commands_processed:")[1].split()[0])
    prefix = "gg:phase09b1:probe:"
    values = {kind: (kind.encode() * (size // len(kind) + 1))[:size] for kind, size in SIZES.items()}
    latencies = {op: [] for op in ("SET", "GET", "DEL")}
    memory = {}
    for kind, value in values.items():
        key = prefix + kind
        for op, args in (("SET", ("SET", key, value, "EX", 60)),
                         ("GET", ("GET", key)), ("DEL", ("DEL", key))):
            start = time.perf_counter_ns()
            redis.command(*args)
            latencies[op].append((time.perf_counter_ns() - start) / 1000)
        redis.command("SET", key, value, "EX", 60)
        memory[kind] = redis.command("MEMORY", "USAGE", key)
    for i in range(200):
        kind = list(SIZES)[i % len(SIZES)]
        key = prefix + kind
        start = time.perf_counter_ns()
        redis.command("GET", key)
        latencies["GET"].append((time.perf_counter_ns() - start) / 1000)
    # Synthetic security key only, in a disposable instance. Public keys cannot evict it here.
    redis.command("SET", prefix + "security", "counter", "EX", 60)
    for kind in values:
        redis.command("DEL", prefix + kind)
    redis.command("DEL", prefix + "security")
    after = int(redis.command("INFO", "stats").split(b"total_commands_processed:")[1].split()[0])
    used = int(redis.command("INFO", "memory").split(b"used_memory:")[1].split()[0])
    return {"memory_usage_bytes": memory, "command_delta_including_probe": after - before,
            "used_memory_after_cleanup": used,
            "latency_us": {op: {"median": round(statistics.median(samples), 1),
                                "p95": round(sorted(samples)[int(.95 * len(samples)) - 1], 1),
                                "n": len(samples)} for op, samples in latencies.items()}}


def eviction_demo(port):
    """Run only against a dedicated, 2 MiB allkeys-random disposable Redis."""
    redis = Redis(port)
    prefix = "gg:phase09b1:eviction:"
    security = prefix + "synthetic-security-counter"
    redis.command("SET", security, "1", "EX", 300)
    value = b"x" * 1024
    lost_at = None
    for i in range(5000):
        redis.command("SET", prefix + str(i), value, "EX", 300)
        if i % 50 == 0 and not redis.command("EXISTS", security):
            lost_at = i + 1
            break
    evictions = int(redis.command("INFO", "stats").split(b"evicted_keys:")[1].split()[0])
    return {"policy": "allkeys-random", "maxmemory_bytes": 2 * 1024 * 1024,
            "synthetic_security_key_lost_after_public_writes": lost_at,
            "evicted_keys": evictions, "max_public_writes": 5000}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--redis-port", type=int)
    parser.add_argument("--eviction-demo", action="store_true")
    args = parser.parse_args()
    for name, events in workloads().items():
        for ttl in TTLS:
            print("MODEL", json.dumps({"workload": name, "ttl": ttl, "frontend": False,
                                       **simulate(events, ttl, mutation=name == "F-mutations")}, sort_keys=True))
        print("FRONTEND_MODEL", json.dumps({"workload": name, "ttl": 60, "frontend": True,
                                             **simulate(events, 60, frontend=True,
                                                        mutation=name == "F-mutations")}, sort_keys=True))
    if args.redis_port:
        label = "EVICTION_DEMO" if args.eviction_demo else "REDIS_PROBE"
        print(label, json.dumps(eviction_demo(args.redis_port) if args.eviction_demo
                                else probe(args.redis_port), sort_keys=True))


if __name__ == "__main__":
    main()
