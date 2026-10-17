"""Khóa trong PostgreSQL dùng được với nhiều worker; không tự lấy lại khóa đang xử lý."""
import hashlib
import json
from fastapi.encoders import jsonable_encoder
from app.core.errors import AppError


def execute(repo, kind, client_id, payload, work):
    # Trường tùy chọn giữ tương thích client cũ. Android GĐ8B luôn gửi UUID.
    if client_id is None:
        return work()
    digest = hashlib.sha256(json.dumps(payload, sort_keys=True, ensure_ascii=False, default=str).encode()).hexdigest()
    claim = repo.claim_operation(str(client_id), kind, digest)
    if not claim["claimed"]:
        row = claim["operation"]
        if row["kind"] != kind or row["request_hash"] != digest:
            raise AppError(409, "CLIENT_MESSAGE_ID_CONFLICT", "Mã yêu cầu này đã dùng cho nội dung khác.")
        if row["status"] == "completed":
            return row["response"]
        if row["status"] == "failed":
            e = row["response"]
            raise AppError(e["status"], e["code"], e["message"], e.get("details"))
        raise AppError(409, "REQUEST_IN_PROGRESS", "Yêu cầu đang được xử lý. Hãy thử lại cùng mã yêu cầu sau ít giây.",
                       {"retry_after_seconds": 5})
    try:
        result = jsonable_encoder(work())
    except AppError as e:
        repo.finish_operation(str(client_id), "failed", {"status": e.status_code, "code": e.code,
                              "message": e.message, "details": e.details})
        raise
    # Lỗi bất ngờ hoặc chết worker: giữ processing để KHÔNG gọi lại AI có thể đã chạy.
    repo.finish_operation(str(client_id), "completed", result)
    return result
