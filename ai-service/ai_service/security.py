"""Reject unauthorized and oversized internal requests before multipart parsing."""
import asyncio
import os
import secrets
from fastapi.responses import JSONResponse


def token_matches(actual: str | None, expected: str) -> bool:
    return bool(actual and expected and secrets.compare_digest(
        actual.encode("utf-8"), expected.encode("utf-8")))


class InternalSecurityMiddleware:
    def __init__(self, app, pdf_limit: int):
        self.app = app
        self.pdf_limit = pdf_limit
        self.active_uploads = 0

    async def __call__(self, scope, receive, send):
        if scope["type"] != "http":
            await self.app(scope, receive, send)
            return
        headers = dict(scope.get("headers", []))
        path = scope["path"]

        async def secure_send(message):
            if message["type"] == "http.response.start":
                message.setdefault("headers", []).extend([
                    (b"x-content-type-options", b"nosniff"),
                    (b"x-frame-options", b"DENY"),
                    (b"cache-control", b"no-store"),
                    (b"referrer-policy", b"no-referrer"),
                    (b"content-security-policy", b"default-src 'none'; frame-ancestors 'none'"),
                ])
            await send(message)

        async def reject(status, detail):
            await JSONResponse({"detail": detail}, status_code=status)(scope, receive, secure_send)

        if path.startswith("/internal/"):
            raw_token = headers.get(b"x-internal-token", b"").decode("latin-1")
            if not token_matches(raw_token, os.environ.get("AI_INTERNAL_TOKEN", "")):
                await reject(401, "unauthorized")
                return
            if scope["method"] in ("POST", "PUT", "PATCH"):
                upload = path.startswith("/internal/machines/") and path.endswith("/documents")
                maximum = self.pdf_limit + 65536 if upload else 65536
                try:
                    length = int(headers.get(b"content-length", b"0"))
                    if length < 0:
                        raise ValueError()
                except ValueError:
                    await reject(400, "invalid_content_length")
                    return
                if length > maximum:
                    await reject(413, "request_too_large")
                    return
                # Bound concurrent uploads before buffering or multipart parsing.
                if upload and self.active_uploads >= 2:
                    await reject(429, "document_parser_busy")
                    return
                if upload:
                    self.active_uploads += 1
                try:
                    body = bytearray()
                    try:
                        async with asyncio.timeout(20):
                            while True:
                                message = await receive()
                                if message["type"] == "http.disconnect":
                                    return
                                chunk = message.get("body", b"")
                                if len(body) + len(chunk) > maximum:
                                    await reject(413, "request_too_large")
                                    return
                                body.extend(chunk)
                                if not message.get("more_body", False):
                                    break
                    except TimeoutError:
                        await reject(408, "request_timeout")
                        return
                    replayed = False

                    async def replay():
                        nonlocal replayed
                        if replayed:
                            return await receive()
                        replayed = True
                        return {"type": "http.request", "body": bytes(body), "more_body": False}

                    await self.app(scope, replay, secure_send)
                finally:
                    if upload:
                        self.active_uploads -= 1
                return
        await self.app(scope, receive, secure_send)
