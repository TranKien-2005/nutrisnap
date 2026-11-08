"""Cộng đồng phía người dùng (U23–U30). Danh tính lấy từ token trong SQL (auth.uid()); bài và bình luận
được AI kiểm tra NGAY khi gửi rồi mới công khai, lỗi AI thì giữ trạng thái đang kiểm tra để thử lại."""
import json
from typing import Annotated, Literal
from uuid import UUID

from fastapi import APIRouter, BackgroundTasks, File, Form, Query, UploadFile

from app.api.deps import CurrentUserDep
from app.core.errors import AppError
from app.schemas.community import AppealCreate, CommentWrite, MealPreview, ReportCreate
from app.services import admin_service, community_moderation as moderation, community_service as svc

router = APIRouter(prefix="/community", tags=["Cộng đồng"])
Images = Annotated[list[UploadFile] | None, File(description="Tối đa 4 ảnh JPEG/PNG/WebP, mỗi ảnh ≤ 5 MB")]
MEAL_FIELDS = {"items", "grams", "kcal", "macros", "photo"}


def _sweep(tasks: BackgroundTasks) -> None:
    tasks.add_task(moderation.run_due_jobs)


def _cursor(before_at: str | None, before_id: int | None) -> dict:
    # Dấu + của múi giờ thường bị giải mã thành dấu cách khi client không mã hóa URL.
    return {"before_at": before_at.replace(" ", "+"), "before_id": before_id} if before_at else {}


def _page(items: list[dict]) -> dict:
    items = svc.decorate(items)
    last = items[-1] if items else None
    return {"items": items, "next": {"before_at": last["published_at"], "before_id": last["id"]} if last else None}


def _read_images(files: list[UploadFile] | None) -> list[bytes]:
    files = [f for f in files or [] if f and f.filename is not None]
    if len(files) > svc.MAX_IMAGES:
        raise AppError(422, "TOO_MANY_IMAGES", "Tối đa 4 ảnh mỗi bài")
    out = []
    for f in files:
        raw = f.file.read(svc.MAX_IMAGE_BYTES + 1)
        if len(raw) > svc.MAX_IMAGE_BYTES:
            raise AppError(413, "IMAGE_TOO_LARGE", "Mỗi ảnh tối đa 5 MB")
        out.append(raw)
    return out


def _check_content(content: str) -> str:
    content = (content or "").strip()
    if len(content) > 2000:
        raise AppError(422, "CONTENT_TOO_LONG", "Bài viết tối đa 2000 ký tự")
    return content


_topics: dict[int, str] = {}


def _topic_name(user, topic_id: int) -> str | None:
    if topic_id not in _topics:
        for t in svc.call(user.access_token, "status").get("topics") or []:
            _topics[t["id"]] = t["name"]
    return _topics.get(topic_id)


def _post_result(user, post_id: int) -> dict:
    return svc.decorate([svc.call(user.access_token, "post.get", {"id": post_id})])[0]


# ---------- Trạng thái, nội quy ----------
@router.get("/status", summary="Nội quy, chủ đề, hạn chế của tôi")
def status(user: CurrentUserDep):
    return svc.call(user.access_token, "status")


@router.post("/rules/accept", summary="Đồng ý nội quy cộng đồng")
def accept_rules(user: CurrentUserDep):
    return svc.call(user.access_token, "accept_rules")


# ---------- Bảng tin ----------
@router.get("/feed", summary="Bảng tin: bài công khai mới nhất, lọc theo chủ đề")
def feed(user: CurrentUserDep, tasks: BackgroundTasks, topic_id: int | None = Query(None, ge=1),
         before_at: str | None = None, before_id: int | None = Query(None, ge=1), limit: int = Query(20, ge=1, le=50)):
    _sweep(tasks)
    data = svc.call(user.access_token, "feed", {"topic_id": topic_id, "limit": limit, **_cursor(before_at, before_id)})
    return _page(data["items"])


@router.get("/saved", summary="Bài đã lưu")
def saved(user: CurrentUserDep, before_at: str | None = None, before_id: int | None = Query(None, ge=1),
          limit: int = Query(20, ge=1, le=50)):
    data = svc.call(user.access_token, "feed", {"saved": True, "limit": limit, **_cursor(before_at, before_id)})
    return _page(data["items"])


@router.get("/users/{author_id}", summary="Hồ sơ cộng đồng: tên, ảnh đại diện, bài công khai")
def author(author_id: UUID, user: CurrentUserDep, before_at: str | None = None,
           before_id: int | None = Query(None, ge=1), limit: int = Query(20, ge=1, le=50)):
    data = svc.call(user.access_token, "feed", {"author_id": str(author_id), "limit": limit,
                                                **_cursor(before_at, before_id)})
    if not data.get("author"):
        raise AppError(404, "NOT_FOUND", "Không tìm thấy thành viên")
    a = data["author"]
    a["avatar"] = svc.avatar_url(a["id"], a.get("avatar"))
    a["mine"] = a["id"] == user.id
    return {"author": a, **_page(data["items"])}


# ---------- Bài của tôi ----------
@router.get("/posts/mine", summary="Bài của tôi kèm trạng thái kiểm tra")
def my_posts(user: CurrentUserDep, tasks: BackgroundTasks,
             status: Literal["pending", "published", "review", "blocked", "hidden"] | None = None,
             offset: int = Query(0, ge=0, le=100000), limit: int = Query(20, ge=1, le=50)):
    _sweep(tasks)
    data = svc.call(user.access_token, "my_posts", {"status": status, "offset": offset, "limit": limit})
    return {"items": svc.decorate(data["items"])}


@router.post("/meal-preview", summary="Xem trước đúng thông tin bữa ăn sẽ công khai")
def meal_preview(body: MealPreview, user: CurrentUserDep):
    snap, photo = svc.meal_snapshot(user.access_token, user.id, body.meal_id, set(body.fields))
    return {"meal": snap, "photo_url": svc.meal_photo_url(photo)}


@router.post("/posts", status_code=201, summary="Đăng bài (AI kiểm tra trước khi công khai)")
def create_post(user: CurrentUserDep, topic_id: Annotated[int, Form(ge=1)], content: Annotated[str, Form()] = "",
                meal_id: Annotated[int | None, Form(ge=1)] = None, meal_fields: Annotated[str, Form()] = "items,kcal,photo",
                images: Images = None):
    admin_service.check_rate("community-post:" + user.id, 5, 600)
    content = _check_content(content)
    raws = _read_images(images)
    meal, photo = None, None
    if meal_id:
        fields = {f.strip() for f in meal_fields.split(",")} & MEAL_FIELDS
        meal, photo = svc.meal_snapshot(user.access_token, user.id, meal_id, fields)
    if len(raws) + (1 if photo else 0) > svc.MAX_IMAGES:
        raise AppError(422, "TOO_MANY_IMAGES", "Tối đa 4 ảnh mỗi bài (kể cả ảnh bữa ăn)")
    stored: list[str] = []
    checked: list[bytes] = []
    try:
        if photo:
            path, data = svc.copy_meal_photo(user.id, photo)
            stored.append(path)
            checked.append(data)
        for raw in raws:
            path, data = svc.store_image(user.id, raw)
            stored.append(path)
            checked.append(data)
        out = svc.call(user.access_token, "post.create", {"topic_id": topic_id, "content": content,
                                                          "images": stored, "meal": meal})
    except Exception:
        svc.cleanup(stored)
        raise
    moderation.run_job_now(out["job_id"], {"active": True, "content": content, "meal": meal,
                                           "topic": _topic_name(user, topic_id), "image_bytes": checked})
    return _post_result(user, out["post_id"])


@router.get("/posts/{post_id}", summary="Chi tiết bài")
def post_detail(post_id: int, user: CurrentUserDep):
    return _post_result(user, post_id)


@router.put("/posts/{post_id}", summary="Sửa bài: bản đang công khai giữ nguyên cho tới khi bản sửa đạt yêu cầu")
def update_post(post_id: int, user: CurrentUserDep, topic_id: Annotated[int, Form(ge=1)],
                content: Annotated[str, Form()] = "", keep_images: Annotated[str, Form()] = "[]", images: Images = None):
    admin_service.check_rate("community-post:" + user.id, 5, 600)
    content = _check_content(content)
    try:
        keep = [p for p in json.loads(keep_images or "[]") if isinstance(p, str)]
    except ValueError:
        raise AppError(422, "INVALID_DATA", "keep_images phải là danh sách JSON")
    if any(not svc.owns(user.id, p) for p in keep):
        raise AppError(422, "INVALID_IMAGE", "Ảnh không hợp lệ")
    raws = _read_images(images)
    if len(keep) + len(raws) > svc.MAX_IMAGES:
        raise AppError(422, "TOO_MANY_IMAGES", "Tối đa 4 ảnh mỗi bài")
    stored: list[str] = []
    try:
        for raw in raws:
            stored.append(svc.store_image(user.id, raw)[0])
        out = svc.call(user.access_token, "post.update", {"id": post_id, "topic_id": topic_id, "content": content,
                                                          "images": keep + stored})
    except Exception:
        svc.cleanup(stored)
        raise
    svc.cleanup(out.get("orphans") or [])
    moderation.run_job_now(out["job_id"])
    return _post_result(user, post_id)


@router.delete("/posts/{post_id}", summary="Xóa bài (ngừng hiển thị ngay)")
def delete_post(post_id: int, user: CurrentUserDep):
    return svc.call(user.access_token, "post.delete", {"id": post_id})


# ---------- Tương tác ----------
def _interact(op: str, post_id: int, user) -> dict:
    admin_service.check_rate("community-interact:" + user.id, 120, 60)
    return svc.call(user.access_token, op, {"id": post_id})


@router.put("/posts/{post_id}/like", summary="Thích")
def like(post_id: int, user: CurrentUserDep):
    return _interact("like", post_id, user)


@router.delete("/posts/{post_id}/like", summary="Bỏ thích")
def unlike(post_id: int, user: CurrentUserDep):
    return _interact("unlike", post_id, user)


@router.put("/posts/{post_id}/save", summary="Lưu bài")
def save(post_id: int, user: CurrentUserDep):
    return _interact("save", post_id, user)


@router.delete("/posts/{post_id}/save", summary="Bỏ lưu bài")
def unsave(post_id: int, user: CurrentUserDep):
    return _interact("unsave", post_id, user)


@router.get("/posts/{post_id}/comments", summary="Bình luận (một cấp)")
def comments(post_id: int, user: CurrentUserDep, after_id: int = Query(0, ge=0), limit: int = Query(50, ge=1, le=50)):
    items = svc.call(user.access_token, "comments", {"id": post_id, "after_id": after_id, "limit": limit})["items"]
    return {"items": svc.decorate(items)}


def _comment_result(user, post_id: int, comment_id: int) -> dict:
    items = svc.call(user.access_token, "comments", {"id": post_id, "after_id": comment_id - 1, "limit": 1})["items"]
    return svc.decorate(items)[0] if items and items[0]["id"] == comment_id else {"id": comment_id, "status": "pending"}


@router.post("/posts/{post_id}/comments", status_code=201, summary="Bình luận (AI kiểm tra trước khi hiển thị)")
def create_comment(post_id: int, body: CommentWrite, user: CurrentUserDep):
    admin_service.check_rate("community-comment:" + user.id, 20, 600)
    out = svc.call(user.access_token, "comment.create", {"id": post_id, "content": body.content})
    moderation.run_job_now(out["job_id"])
    return _comment_result(user, post_id, out["comment_id"])


@router.put("/comments/{comment_id}", summary="Sửa bình luận (kiểm tra lại)")
def update_comment(comment_id: int, body: CommentWrite, user: CurrentUserDep, post_id: int = Query(ge=1)):
    admin_service.check_rate("community-comment:" + user.id, 20, 600)
    out = svc.call(user.access_token, "comment.update", {"id": comment_id, "content": body.content})
    moderation.run_job_now(out["job_id"])
    return _comment_result(user, post_id, comment_id)


@router.delete("/comments/{comment_id}", summary="Xóa bình luận (tác giả hoặc chủ bài)")
def delete_comment(comment_id: int, user: CurrentUserDep):
    return svc.call(user.access_token, "comment.delete", {"id": comment_id})


# ---------- Báo cáo, chặn, khiếu nại ----------
@router.post("/reports", status_code=201, summary="Báo cáo bài, bình luận hoặc thành viên")
def report(body: ReportCreate, user: CurrentUserDep):
    admin_service.check_rate("community-report:" + user.id, 10, 3600)
    return svc.call(user.access_token, "report", body.model_dump())


@router.get("/blocks", summary="Danh sách đã chặn")
def blocks(user: CurrentUserDep):
    items = svc.call(user.access_token, "blocks")["items"]
    for it in items:
        it["avatar"] = svc.avatar_url(it["user_id"], it.get("avatar"))
    return {"items": items}


@router.put("/blocks/{target_id}", summary="Chặn thành viên")
def block(target_id: UUID, user: CurrentUserDep):
    admin_service.check_rate("community-block:" + user.id, 30, 3600)
    return svc.call(user.access_token, "block", {"user_id": str(target_id)})


@router.delete("/blocks/{target_id}", summary="Bỏ chặn")
def unblock(target_id: UUID, user: CurrentUserDep):
    return svc.call(user.access_token, "unblock", {"user_id": str(target_id)})


@router.post("/appeals", status_code=201, summary="Khiếu nại quyết định chặn, ẩn hoặc hạn chế")
def appeal(body: AppealCreate, user: CurrentUserDep):
    admin_service.check_rate("community-appeal:" + user.id, 5, 3600)
    return svc.call(user.access_token, "appeal", body.model_dump())


@router.get("/appeals", summary="Khiếu nại của tôi")
def appeals(user: CurrentUserDep):
    return svc.call(user.access_token, "appeals")
