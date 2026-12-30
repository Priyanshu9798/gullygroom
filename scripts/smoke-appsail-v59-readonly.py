"""Bounded, read-only Development AppSail smoke checks. No provider requests."""
import json
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime, timezone

BASES = {
    "direct": "https://gullygroom-backend-50048924081.development.catalystappsail.in",
    "customer": "https://gullygroom.anonymouschat.online",
    "admin": "https://admin-gullygroom.anonymouschat.online",
}


def get(base, path, origin=None):
    headers = {"Accept": "application/json", "User-Agent": "GullyGroom-BE8-readonly-smoke/1"}
    if origin:
        headers["Origin"] = origin
    req = urllib.request.Request(base + path, headers=headers, method="GET")
    started = time.monotonic()
    try:
        with urllib.request.urlopen(req, timeout=25) as response:
            code, content_type = response.status, response.headers.get("Content-Type", "")
            cors = response.headers.get("Access-Control-Allow-Origin", "")
            raw = response.read(65536)
    except urllib.error.HTTPError as error:
        code, content_type = error.code, error.headers.get("Content-Type", "")
        cors = error.headers.get("Access-Control-Allow-Origin", "")
        raw = error.read(65536)
    except Exception as error:
        return {"http": None, "error": type(error).__name__, "elapsedMs": round((time.monotonic() - started) * 1000)}
    result = {"http": code, "contentType": content_type.split(";")[0], "elapsedMs": round((time.monotonic() - started) * 1000)}
    if origin:
        result["corsAllowedOriginMatches"] = cors == origin
    if "json" in content_type.lower():
        try:
            body = json.loads(raw)
            result["json"] = True
            if isinstance(body, dict):
                result["keys"] = sorted(body.keys())
                for key in ("status", "schemaVersion", "apiVersion", "service"):
                    if key in body:
                        result[key] = body[key]
            elif isinstance(body, list):
                result["arrayCount"] = len(body)
        except ValueError:
            result["json"] = False
    else:
        result["json"] = False
    return result


def main():
    evidence = {"atUtc": datetime.now(timezone.utc).isoformat(), "checks": []}
    for attempt in range(1, 6):
        result = get(BASES["direct"], "/actuator/health/readiness")
        evidence["checks"].append({"base": "direct", "path": "/actuator/health/readiness", "attempt": attempt, **result})
        if result.get("http") == 200 and result.get("json") and result.get("status") == "UP":
            break
        if attempt < 5:
            time.sleep(8)
    for name, base in BASES.items():
        origin = BASES["customer"] if name == "direct" else None
        for path in ("/api/v1/status", "/api/v1/shops", "/api/v1/users/me", "/api/v1/admin/mfa/status"):
            result = get(base, path, origin)
            evidence["checks"].append({"base": name, "path": path, **result})
    expected = []
    for item in evidence["checks"]:
        if item["path"] == "/actuator/health/readiness":
            continue
        target = 401 if item["path"] in ("/api/v1/users/me", "/api/v1/admin/mfa/status") else 200
        expected.append(item.get("http") == target and item.get("json") is True)
    evidence["readinessPassed"] = any(x["path"] == "/actuator/health/readiness" and x.get("http") == 200 and x.get("status") == "UP" for x in evidence["checks"])
    evidence["apiChecksPassed"] = all(expected)
    output = sys.argv[1]
    with open(output, "w", encoding="utf-8") as file:
        json.dump(evidence, file, indent=2)
    print(json.dumps({"readinessPassed": evidence["readinessPassed"], "apiChecksPassed": evidence["apiChecksPassed"], "checks": len(evidence["checks"]), "evidence": output}))
    if not evidence["readinessPassed"] or not evidence["apiChecksPassed"]:
        sys.exit(1)


if __name__ == "__main__":
    main()
