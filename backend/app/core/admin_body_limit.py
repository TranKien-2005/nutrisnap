"""Chặn body admin quá lớn trước khi multipart ghi file tạm ra đĩa."""
from starlette.responses import JSONResponse

from app.core.logging import request_id_ctx


class AdminBodyLimit:
    def __init__(self, app, max_bytes: int = 8 * 1024 * 1024):
        self.app = app
        self.max_bytes = max_bytes

    async def __call__(self, scope, receive, send):
        if (scope["type"] != "http" or not scope["path"].startswith("/admin/")
                or scope["method"] not in ("POST", "PUT", "PATCH")):
            return await self.app(scope, receive, send)
        chunks, total = [], 0
        while True:
            message = await receive()
            if message["type"] == "http.disconnect":
                return
            chunk = message.get("body", b"")
            total += len(chunk)
            if total > self.max_bytes:
                response = JSONResponse({"error": {"code": "ADMIN_BODY_TOO_LARGE",
                    "message": "Request admin tối đa 8 MiB", "request_id": request_id_ctx.get()}}, 413)
                return await response(scope, receive, send)
            chunks.append(chunk)
            if not message.get("more_body", False):
                break
        body = b"".join(chunks)
        sent = False

        async def replay():
            nonlocal sent
            if not sent:
                sent = True
                return {"type": "http.request", "body": body, "more_body": False}
            return await receive()

        await self.app(scope, replay, send)
