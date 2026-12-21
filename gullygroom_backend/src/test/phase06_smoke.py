"""Run from gullygroom_backend after clean verify. Requires local Docker Desktop and Node."""
import hashlib
import json
import os
from pathlib import Path
import secrets
import statistics
import subprocess
import time
import urllib.error
import urllib.request


def run(*args, **kwargs):
    return subprocess.check_output(args, text=True, **kwargs).strip()


def docker(*args, **kwargs):
    return run("docker", *args, **kwargs)


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def local_credentials():
    # Generate disposable fixture keys in memory, never using a project env file.
    generate = """
    const {publicKey, privateKey} = require('node:crypto').generateKeyPairSync('rsa', {
        modulusLength: 2048,
        publicKeyEncoding: { type: 'spki', format: 'pem' },
        privateKeyEncoding: { type: 'pkcs8', format: 'pem' }
    });
    console.log(JSON.stringify([publicKey, privateKey]));
    """
    public, private = json.loads(run("node", "-e", generate))
    password = secrets.token_hex(32)
    return dict(
        POSTGRES_PASSWORD=password, DB_PASSWORD=password, DB_USERNAME="postgres",
        DB_URL="jdbc:postgresql://db:5432/postgres",
        REDIS_HOST="cache", REDIS_PORT="6379", REDIS_PASSWORD=secrets.token_hex(32),
        OTP_HMAC_SECRET=secrets.token_hex(32), CORS_ALLOWED_ORIGINS="https://gg.invalid",
        JWT_ISSUER="https://gg.invalid", JWT_AUDIENCE="local",
        JWT_PUBLIC_KEY_PEM=public.replace("\n", "\\n"),
        JWT_PRIVATE_KEY_PEM=private.replace("\n", "\\n"),
        MEDIA_INGESTION_ENABLED="false",
    )


def main():
    endpoint = os.getenv("DOCKER_HOST") or docker(
        "context", "inspect", "--format", "{{.Endpoints.docker.Host}}"
    )
    require(endpoint.startswith(("npipe://", "unix://")), "Use a local Docker engine")
    jar, = Path("target").glob("gullygroom-backend-*.jar")
    digest = hashlib.sha256(jar.read_bytes()).hexdigest()
    prefix = "gg06-" + secrets.token_hex(5)
    image = "gullygroom-backend:phase06-" + digest[:12]
    subprocess.run([
        "docker", "build", "--platform", "linux/amd64", "-f", "Dockerfile.zoho",
        "--build-arg", "APP_SHA256=" + digest, "-t", image, ".",
    ], check=True)
    image_id = docker("image", "inspect", image, "--format", "{{.Id}}")
    print("runtime", image, image_id, digest, flush=True)
    label = docker("image", "inspect", image_id, "--format",
                   '{{index .Config.Labels "com.gullygroom.jar.sha256"}}')
    require(label == digest, "Unexpected JAR digest")

    env = local_credentials()
    containers = []
    client = urllib.request.build_opener(urllib.request.ProxyHandler({}))

    def start(alias, keys, *args):
        options = [option for key in keys for option in ("-e", key)]
        cid = docker("run", "-d", "--network", prefix, "--network-alias", alias,
                     *options, *args, env={**os.environ, **env})
        containers.append(cid)
        return cid

    def get(path):
        try:
            with client.open(base + path, timeout=4) as response:
                response.read()
                return response.status
        except urllib.error.HTTPError as error:
            return error.code
        except OSError:
            return 0

    def sql(statement):
        return docker("exec", db, "psql", "-U", "postgres", "-v", "ON_ERROR_STOP=1",
                      "-Atc", statement)

    docker("network", "create", "--driver", "bridge", prefix)
    try:
        db = start("db", ["POSTGRES_PASSWORD"], "postgres:18.7-alpine",
                   "-c", "shared_preload_libraries=pg_stat_statements")
        start("cache", ["REDIS_PASSWORD"], "redis:7.4.12-alpine", "sh", "-c",
              'exec redis-server --requirepass "$REDIS_PASSWORD"')
        for _ in range(60):
            if subprocess.run(["docker", "exec", db, "pg_isready", "-h", "127.0.0.1",
                               "-U", "postgres"], stdout=subprocess.DEVNULL).returncode == 0:
                break
            time.sleep(1)
        else:
            raise RuntimeError("Disposable PostgreSQL not ready")

        started = time.monotonic()
        app = start("app", env.keys() - {"POSTGRES_PASSWORD"}, "--cpus=2", "--memory=1g",
                    "-p", "127.0.0.1::9000", image_id)
        address = docker("port", app, "9000/tcp").splitlines()[0]
        require(address.startswith("127.0.0.1:"), "Unexpected port binding")
        base = "http://" + address
        for _ in range(150):
            if get("/actuator/health/readiness") == 200:
                break
            require(docker("inspect", app, "--format", "{{.State.Running}}") == "true",
                    "Application exited before readiness")
            time.sleep(1)
        else:
            raise RuntimeError("Readiness timeout")
        print("ready seconds", round(time.monotonic() - started, 2))
        packaged = docker("exec", app, "sha256sum", "/app/app.jar").split()[0]
        require(packaged == digest, "Container JAR mismatch")
        print("packaged", packaged)
        paths = ["/api/v1/shops", "/api/v1/shops?topRated=true", "/api/v1/shops/demo/reviews"]
        for path in paths + ["/api/v1/reviews/queue", "/api/v1/favourites", "/api/v1/reputation",
                             "/api/v1/favourites/membership?slug=demo",
                             "/api/v1/reviews/eligibility/00000000-0000-0000-0000-000000000001/restriction"]:
            status = get(path)
            print(path, status)
            require(status in ((200,) if path in paths else (401, 403)), "Unexpected HTTP status")
        count = sql("select count(*) from flyway_schema_history where success")
        print("migrations", count)
        require(count == "27", "Unexpected migration count")
        sql("create extension pg_stat_statements")
        for path in paths:
            sql("select pg_stat_statements_reset()")
            times = []
            for _ in range(20):
                before = time.monotonic()
                require(get(path) == 200, "Sample request failed")
                times.append(round((time.monotonic() - before) * 1000, 2))
            calls = sql("""
                select coalesce(sum(calls),0) from pg_stat_statements where query ilike 'select%'
                and query not ilike '%pg_stat_statements%' and query not ilike '%from retention_jobs%'
                and query not ilike '%booking_event%'
            """)
            print("sample", path, "median", statistics.median(times), "p95", sorted(times)[18],
                  "select calls", calls)
        print(docker("stats", "--no-stream", app, "--format", "{{.MemUsage}} {{.CPUPerc}}"))
        print(sql("explain (analyze,buffers) select * from salon_scores where shop=1"))
        stopping = time.monotonic()
        docker("stop", "-t", "45", app)
        logs = docker("logs", app, stderr=subprocess.STDOUT)
        require("supervisor shutdown complete" in logs and "shutdown grace expired" not in logs,
                "Supervisor did not finish within grace period")
        print("shutdown seconds", round(time.monotonic() - stopping, 2),
              "spring graceful", "Graceful shutdown complete" in logs)
        state = docker("inspect", app, "--format", "{{.State.ExitCode}} {{.State.OOMKilled}}")
        print("stopped", state)
        require(state in ("0 false", "143 false"), "Unexpected shutdown")
    finally:
        for cid in reversed(containers):
            subprocess.run(["docker", "rm", "-f", "-v", cid], check=False)
        docker("network", "rm", prefix)


if __name__ == "__main__":
    main()
