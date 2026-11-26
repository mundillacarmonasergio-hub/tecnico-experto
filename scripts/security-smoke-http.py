"""CI-only synthetic business flow over the real Spring Boot HTTP server."""
import json
import os
from urllib.error import HTTPError
from urllib.request import Request, urlopen

BASE = "http://127.0.0.1:18080"


def call(method, path, expected, body=None, token=None):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    request = Request(BASE + path, method=method, headers=headers,
                      data=None if body is None else json.dumps(body).encode())
    try:
        response = urlopen(request, timeout=20)
    except HTTPError as exc:
        response = exc
    with response:
        status = response.status
        raw = response.read()
    if status != expected:
        raise AssertionError(f"{method} {path}: HTTP {status}, expected {expected}")
    return json.loads(raw) if raw else None


def main():
    password = os.environ["BOOTSTRAP_ADMIN_PASSWORD"]
    worker_password = os.environ["SMOKE_WORKER_PASSWORD"]
    admin = call("POST", "/api/auth/login", 200,
                 {"username": "ci-admin", "password": password})["accessToken"]
    call("POST", "/api/users", 201, {"username": "ci-worker",
         "displayName": "CI worker", "password": worker_password, "role": "OPERARIO"}, admin)
    worker = call("POST", "/api/auth/login", 200,
                  {"username": "ci-worker", "password": worker_password})
    access = worker["accessToken"]
    call("GET", "/api/users/me", 200, token=access)
    call("GET", "/api/users", 403, token=access)
    call("GET", "/api/machines/PRENSA-03", 401)
    call("GET", "/api/machines/PRENSA-03", 200, token=access)
    incident = call("POST", "/api/machines/PRENSA-03/incidents", 201,
                    {"symptomText": "CI synthetic incident", "productionStopped": True}, access)
    call("GET", "/api/machines/PRENSA-03/downtimes/active", 200, token=access)
    call("POST", "/api/incidents/" + incident["id"] + "/confirm-production", 200,
         {"note": "CI synthetic production confirmation"}, access)
    call("GET", "/api/machines/PRENSA-03/downtimes/active", 204, token=access)
    call("GET", "/api/machines/PRENSA-03/downtimes/history", 403, token=access)
    call("GET", "/api/machines/PRENSA-03/downtimes/history", 200, token=admin)
    call("POST", "/api/auth/logout", 204, {"refreshToken": worker["refreshToken"]})
    call("GET", "/api/users/me", 401, token=access)
    print("Restricted Spring Boot HTTP business flow verified.")


if __name__ == "__main__":
    main()
