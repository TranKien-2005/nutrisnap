"""Quản trị cộng đồng (A15–A23): giám sát và xử lý ngoại lệ thay vì duyệt mọi bài.
Route kiểm quyền theo vai trò; SQL (admin_execute_community) kiểm lại và ghi audit cùng giao dịch.
Admin không sửa lời hay ảnh của tác giả: chỉ ẩn/khôi phục, cho đăng/chặn, hạn chế, kèm lý do."""
from datetime import datetime, timedelta, timezone
from typing import Annotated, Literal
from uuid import UUID

from fastapi import APIRouter, Depends, Query

from app.api.admin_deps import admin_access, admin_request_rate, require_permission
from app.api.deps import CurrentUser
from app.schemas.community import (AdminReason, AppealDecision, ReportDecision, RestrictionCreate, ReviewDecision,
                                   RulesWrite, TopicWrite)
from app.services import admin_service as service, community_moderation as moderation, community_service as svc

router = APIRouter(prefix="/admin/community", tags=["Admin cộng đồng"],
                   dependencies=[Depends(admin_request_rate), Depends(admin_access)])

PostStatus = Literal["pending", "published", "review", "blocked", "hidden", "deleted"]
Page = dict


def _user(permission: str):
    return Annotated[CurrentUser, Depends(require_permission(permission))]


def _with_urls(data):
    """Gắn image_urls {path: signed url} cho mọi ảnh trong kết quả (ảnh private, kể cả bài chưa công khai)."""
    paths: list[str] = []

    def walk(x):
        if isinstance(x, dict):
            for k, v in x.items():
                if k == "images" and isinstance(v, list):
                    paths.extend(p for p in v if isinstance(p, str))
                else:
                    walk(v)
        elif isinstance(x, list):
            for v in x:
                walk(v)
    walk(data)
    if isinstance(data, dict):
        data["image_urls"] = svc.sign_admin(paths)
    return data


def _drop_orphans(result):
    if isinstance(result, dict):
        moderation.remove_images(result.pop("orphans", None) or [])
    return result


# ---------- Tổng quan, bài, bình luận ----------
@router.get("/overview")
def overview(user: _user("community.read")):
    return service.rpc(user.id, "community.overview")


@router.get("/posts")
def posts(user: _user("community.read"), status: PostStatus | None = None, topic_id: int | None = Query(None, ge=1),
          author_id: UUID | None = None, q: str | None = Query(None, max_length=100),
          page_size: int = Query(20, ge=1, le=100), offset: int = Query(0, ge=0, le=1_000_000)):
    return service.rpc(user.id, "community.posts", {"status": status, "topic_id": topic_id, "q": q,
                                                     "author_id": str(author_id) if author_id else None,
                                                     "page_size": page_size, "offset": offset})


@router.get("/posts/{post_id}")
def post(post_id: int, user: _user("community.read")):
    return _with_urls(service.rpc(user.id, "community.post", {"id": post_id}))


@router.post("/posts/{post_id}/hide")
def hide_post(post_id: int, body: AdminReason, user: _user("community.moderate")):
    return service.rpc(user.id, "community.post_hide", {"id": post_id, "reason": body.reason})


@router.post("/posts/{post_id}/restore")
def restore_post(post_id: int, body: AdminReason, user: _user("community.moderate")):
    return service.rpc(user.id, "community.post_restore", {"id": post_id, "reason": body.reason})


@router.get("/comments")
def comments(user: _user("community.read"), status: PostStatus | None = None, post_id: int | None = Query(None, ge=1),
             q: str | None = Query(None, max_length=100), page_size: int = Query(20, ge=1, le=100),
             offset: int = Query(0, ge=0, le=1_000_000)):
    return service.rpc(user.id, "community.comments", {"status": status, "post_id": post_id, "q": q,
                                                        "page_size": page_size, "offset": offset})


@router.post("/comments/{comment_id}/hide")
def hide_comment(comment_id: int, body: AdminReason, user: _user("community.moderate")):
    return service.rpc(user.id, "community.comment_hide", {"id": comment_id, "reason": body.reason})


@router.post("/comments/{comment_id}/restore")
def restore_comment(comment_id: int, body: AdminReason, user: _user("community.moderate")):
    return service.rpc(user.id, "community.comment_restore", {"id": comment_id, "reason": body.reason})


# ---------- Nội dung cần xem xét ----------
@router.get("/review")
def review(user: _user("community.review")):
    return _with_urls(service.rpc(user.id, "community.review_list"))


@router.post("/review/{kind}/{target_id}")
def review_decide(kind: Literal["post", "comment"], target_id: int, body: ReviewDecision,
                  user: _user("community.review")):
    return _drop_orphans(service.rpc(user.id, "community.review_decide", {"type": kind, "id": target_id,
                                                                          "decision": body.decision, "reason": body.reason}))


# ---------- Báo cáo, khiếu nại ----------
@router.get("/reports")
def reports(user: _user("community.reports"), status: Literal["open", "dismissed", "actioned"] | None = "open",
            page_size: int = Query(20, ge=1, le=100), offset: int = Query(0, ge=0, le=1_000_000)):
    return _with_urls(service.rpc(user.id, "community.reports", {"status": status, "page_size": page_size, "offset": offset}))


@router.post("/reports/{report_id}")
def report_decide(report_id: int, body: ReportDecision, user: _user("community.reports")):
    return service.rpc(user.id, "community.report_decide", {"id": report_id, **body.model_dump()})


@router.get("/appeals")
def appeals(user: _user("community.appeals"), status: Literal["open", "upheld", "reversed"] | None = "open",
            page_size: int = Query(20, ge=1, le=100), offset: int = Query(0, ge=0, le=1_000_000)):
    return _with_urls(service.rpc(user.id, "community.appeals", {"status": status, "page_size": page_size, "offset": offset}))


@router.post("/appeals/{appeal_id}")
def appeal_decide(appeal_id: int, body: AppealDecision, user: _user("community.appeals")):
    return service.rpc(user.id, "community.appeal_decide", {"id": appeal_id, **body.model_dump()})


# ---------- Hạn chế tài khoản (tách khỏi khóa tài khoản NutriSnap) ----------
@router.get("/restrictions")
def restrictions(user: _user("community.restrict"), user_id: UUID | None = None, active: bool = False,
                 page_size: int = Query(20, ge=1, le=100), offset: int = Query(0, ge=0, le=1_000_000)):
    return service.rpc(user.id, "community.restrictions", {"user_id": str(user_id) if user_id else None,
                                                            "active": active, "page_size": page_size, "offset": offset})


@router.post("/restrictions", status_code=201)
def restrict(body: RestrictionCreate, user: _user("community.restrict")):
    return service.rpc(user.id, "community.restrict", {**body.model_dump(), "user_id": str(body.user_id)})


@router.post("/restrictions/{restriction_id}/revoke")
def unrestrict(restriction_id: int, body: AdminReason, user: _user("community.restrict")):
    return service.rpc(user.id, "community.unrestrict", {"id": restriction_id, "reason": body.reason})


# ---------- Chủ đề, nội quy ----------
@router.get("/topics")
def topics(user: _user("community.topics")):
    return service.rpc(user.id, "community.topics")


@router.post("/topics", status_code=201)
def topic_create(body: TopicWrite, user: _user("community.topics")):
    return service.rpc(user.id, "community.topic_save", body.model_dump())


@router.put("/topics/{topic_id}")
def topic_update(topic_id: int, body: TopicWrite, user: _user("community.topics")):
    return service.rpc(user.id, "community.topic_save", {"id": topic_id, **body.model_dump()})


@router.put("/rules")
def rules(body: RulesWrite, user: _user("community.topics")):
    return service.rpc(user.id, "community.rules_save", {"text": body.text})


# ---------- Giám sát AI ----------
@router.get("/ai")
def ai_stats(user: _user("community.ai"), days: int = Query(7, ge=1, le=90)):
    now = datetime.now(timezone.utc)
    return service.rpc(user.id, "community.ai_stats", {"from": (now - timedelta(days=days)).isoformat(),
                                                        "to": (now + timedelta(minutes=1)).isoformat()})


@router.post("/ai/run")
def ai_run(user: _user("community.ai")):
    """Chạy ngay các việc kiểm tra đang chờ thử lại (không đợi lượt quét tự động)."""
    return {"processed": moderation.run_due_jobs(limit=10, force=True)}
