"""U06: chụp / chọn ảnh -> nhận diện món bằng Gemini -> khớp bảng foods -> tính dinh dưỡng.

Luồng (docs/diagrams/seq_u06_u07_chup_anh.puml):
kiểm tra hạn mức -> kiểm tra & chuẩn hóa ảnh -> lưu Storage -> gọi Gemini (retry) -> ghi ai_requests
-> khớp foods -> tính dinh dưỡng -> trả kết quả (chưa lưu bữa ăn; người dùng xác nhận ở U07 rồi gọi POST /meals).
"""
from functools import lru_cache
from typing import Annotated, Literal

from fastapi import APIRouter, Depends, File, Form, UploadFile

from app.api.deps import CurrentUserDep
from app.api.routes.assistant_deps import ConsentDep
from app.core.config import Settings, get_settings
from app.core.errors import AppError
from app.core.supabase_client import get_user_client
from app.schemas.ai import MealType, RecognizeResponse
from app.services import ai_usage
from app.services.food_matching import match_items
from app.services.meal_comment import clamp_diners, sanitize_comment
from app.services.gemini_service import GeminiFailure, GeminiRecognizer
from app.services.image_service import normalize_image

router = APIRouter(prefix="/ai", tags=["AI nhận diện"])

EXEMPT_ROLES = {"support", "content_admin", "super_admin"}   # admin chạy script đánh giá không bị giới hạn


@lru_cache
def get_recognizer() -> GeminiRecognizer:
    return GeminiRecognizer(get_settings())


def default_meal_type(hour: int) -> str:
    """Loại bữa theo giờ (UC-U06): trước 10h sáng, 10–14h trưa, 17–21h tối, còn lại bữa phụ."""
    if hour < 10:
        return "breakfast"
    if hour < 14:
        return "lunch"
    if 17 <= hour < 21:
        return "dinner"
    return "snack"


def _read_limited(upload: UploadFile, max_bytes: int) -> bytes:
    data = upload.file.read(max_bytes + 1)
    if len(data) > max_bytes:
        raise AppError(413, "IMAGE_TOO_LARGE", f"Ảnh quá lớn (tối đa {max_bytes // (1024 * 1024)} MB)")
    return data


@router.post("/recognize", response_model=RecognizeResponse, summary="Nhận diện món ăn từ ảnh (U06)")
def recognize(
    user: CurrentUserDep,
    consent: ConsentDep,
    settings: Annotated[Settings, Depends(get_settings)],
    recognizer: Annotated[GeminiRecognizer, Depends(get_recognizer)],
    image: Annotated[UploadFile, File(description="Ảnh JPEG / PNG / WebP, tối đa 8 MB")],
    meal_type: Annotated[MealType | None, Form(description="Bỏ trống: tự chọn theo giờ")] = None,
    voice: Annotated[Literal["friend", "grandma", "chef"] | None,
                     Form(description="Giọng lời bình: bạn thân / bà nội / đầu bếp (Phần 2)")] = None,
):
    # 1. Hạn mức mỗi ngày (BR14) - kiểm tra TRƯỚC khi tốn băng thông / lượt gọi AI
    limit = ai_usage.daily_scan_limit(settings)
    used = 0
    if user.role not in EXEMPT_ROLES:
        used = ai_usage.scans_used_today(user.id, settings)
        if used >= limit:
            raise AppError(429, "SCAN_LIMIT_REACHED",
                           f"Bạn đã dùng hết {limit} lượt nhận diện ảnh hôm nay. "
                           "Bạn vẫn có thể nhập món thủ công, hoặc quay lại vào ngày mai nhé!")

    # 2. Kiểm tra nội dung file thật + chuẩn hóa (xoay, thu nhỏ, xóa EXIF)
    raw = _read_limited(image, int(settings.max_upload_mb * 1024 * 1024))
    img = normalize_image(raw, settings.image_max_side)
    meal = meal_type or default_meal_type(ai_usage.local_now(settings).hour)

    # 3. Lưu ảnh vào Storage (bucket private)
    path = ai_usage.new_image_path(user.id, settings)
    try:
        ai_usage.upload_image(path, img.data)
    except Exception:
        raise AppError(503, "STORAGE_UNAVAILABLE", "Không lưu được ảnh, vui lòng thử lại")

    # 4. Gọi Gemini (chỉ gửi ảnh + prompt, không có thông tin định danh)
    try:
        outcome = recognizer.recognize(img.data, voice=voice)
    except GeminiFailure as f:
        ai_usage.log_ai_request(user.id, "recognize", settings.gemini_model, f.status, f.latency_ms,
                                f"{f.code}: {f.detail} (attempts={f.attempts})")
        ai_usage.remove_image(path)            # nhận diện thất bại -> không giữ ảnh
        raise f.to_app_error()

    request_id = ai_usage.log_ai_request(user.id, "recognize", outcome.model, "success", outcome.latency_ms,
                                         None if outcome.attempts == 1 else f"attempts={outcome.attempts}")
    result = outcome.result

    if not result.is_food:
        ai_usage.remove_image(path)            # không phải đồ ăn -> không giữ ảnh
        return RecognizeResponse(is_food=False, meal_type=meal, image_path=None, image_url=None,
                                 ai_request_id=request_id, model=outcome.model, items=[], total_kcal=0,
                                 total_protein=0, total_carb=0, total_fat=0, has_unresolved=False,
                                 scans_left_today=None if user.role in EXEMPT_ROLES else max(limit - used - 1, 0))

    # 5. Khớp bảng foods + tính dinh dưỡng (USER client -> RLS áp dụng cho món riêng)
    items = match_items(get_user_client(user.access_token), result.items, settings.low_confidence_threshold)
    matched = [i for i in items if i["status"] == "matched"]

    return RecognizeResponse(
        is_food=True, meal_type=meal, image_path=path,
        image_url=ai_usage.signed_url(path, settings.signed_url_ttl_s),
        ai_request_id=request_id, model=outcome.model, items=items,
        total_kcal=round(sum(i["kcal"] for i in matched), 1),
        total_protein=round(sum(i["protein"] for i in matched), 1),
        total_carb=round(sum(i["carb"] for i in matched), 1),
        total_fat=round(sum(i["fat"] for i in matched), 1),
        has_unresolved=len(matched) < len(items),
        scans_left_today=None if user.role in EXEMPT_ROLES else max(limit - used - 1, 0),
        comment=sanitize_comment(result.comment),
        diners_hint=clamp_diners(result.diners),
    )
