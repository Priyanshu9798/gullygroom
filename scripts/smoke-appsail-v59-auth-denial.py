"""One-shot Development CSRF and unauthenticated login smoke; no account creation."""
import http.cookiejar
import json
import sys
import urllib.error
import urllib.request

base = sys.argv[2] if len(sys.argv) > 2 else "https://gullygroom.anonymouschat.online"
jar = http.cookiejar.CookieJar()
opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))


def send(method, path, payload=None, csrf=None):
    headers = {"Accept": "application/json", "User-Agent": "GullyGroom-BE8-readonly-smoke/1"}
    if "anonymouschat.online" in base:
        headers["Origin"] = base
    if payload is not None:
        headers["Content-Type"] = "application/json"
    if csrf:
        headers["X-XSRF-TOKEN"] = csrf
    request = urllib.request.Request(base + path, headers=headers, data=json.dumps(payload).encode() if payload is not None else None, method=method)
    try:
        with opener.open(request, timeout=25) as response:
            return response.status, response.headers.get("Content-Type", ""), response.read(65536)
    except urllib.error.HTTPError as error:
        return error.code, error.headers.get("Content-Type", ""), error.read(65536)


csrf_status, csrf_type, raw = send("GET", "/api/v1/auth/csrf")
csrf_body = json.loads(raw) if "json" in csrf_type.lower() else {}
token = csrf_body.get("token")
cookie_names = sorted(cookie.name for cookie in jar)
if csrf_status != 200 or not token or "XSRF-TOKEN" not in cookie_names:
    print(json.dumps({"csrfHttp": csrf_status, "csrfJson": bool(token), "xsrfCookie": "XSRF-TOKEN" in cookie_names, "loginExecuted": False}))
    sys.exit(1)
login_status, login_type, _ = send("POST", "/api/v1/auth/login", {"identifier": "be8-v59-nonexistent@example.invalid", "password": "invalid-smoke-password"}, token)
result = {"csrfHttp": csrf_status, "csrfJson": True, "xsrfCookie": True, "loginHttp": login_status, "loginJson": "json" in login_type.lower(), "refreshCookieIssued": any(cookie.name == "gg_v59_refresh_token" for cookie in jar)}
with open(sys.argv[1], "w", encoding="utf-8") as file:
    json.dump(result, file, indent=2)
print(json.dumps(result))
if login_status != 401 or not result["loginJson"] or result["refreshCookieIssued"]:
    sys.exit(1)
