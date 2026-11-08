"""Điểm khởi động FastAPI. Chạy:  uvicorn app.main:app --reload"""
import logging
import threading
from contextlib import asynccontextmanager
import time
import uuid

from fastapi import FastAPI, Request
from fastapi.middleware.cors import CORSMiddleware

from app.api.routes import (account, admin, admin_community, admin_dot2, ai, ai_consent, auth, chat, community, custom_foods, foods, health, insights, me, meals, menu, stats, support,
                            water, weight)
from app.core.config import get_settings
from app.core.admin_body_limit import AdminBodyLimit
from app.core.errors import register_exception_handlers
from app.core.logging import request_id_ctx, setup_logging

logger = logging.getLogger("nutrisnap")


@asynccontextmanager
async def lifespan(_app: FastAPI):
    # Việc kiểm tra cộng đồng dang dở trước khi Render khởi động lại được nhận lại ở đây (chạy nền).
    from app.services.community_moderation import run_due_jobs
    threading.Thread(target=run_due_jobs, kwargs={"force": True}, daemon=True).start()
    yield


def create_app() -> FastAPI:
    settings = get_settings()
    setup_logging(settings.log_level)

    app = FastAPI(
        title=settings.app_name,
        version=settings.app_version,
        description="Backend NutriSnap: quản lý dinh dưỡng bằng AI. "
                    "Bấm **Authorize** và dán access token của Supabase để thử các API cần đăng nhập.",
        # Swagger (/docs) để mở cả trên bản thử; có thể tắt ở production nếu muốn
        docs_url="/docs",
        redoc_url="/redoc",
        lifespan=lifespan,
    )

    # CORS chỉ cho phép web admin (trình duyệt). App Android không cần CORS.
    if settings.cors_origins:
        app.add_middleware(
            CORSMiddleware,
            allow_origins=settings.cors_origins,
            allow_credentials=False,          # dùng header Authorization, không dùng cookie
            allow_methods=["GET", "POST", "PUT", "PATCH", "DELETE"],
            allow_headers=["Authorization", "Content-Type", "X-Request-ID"],
            expose_headers=["X-Request-ID"],
        )

    app.add_middleware(AdminBodyLimit)

    @app.middleware("http")
    async def request_context(request: Request, call_next):
        # Gắn request_id cho mỗi request (nhận từ client nếu có) và log thời gian xử lý
        rid = request.headers.get("X-Request-ID") or uuid.uuid4().hex[:12]
        token = request_id_ctx.set(rid)
        started = time.perf_counter()
        try:
            response = await call_next(request)
            duration_ms = (time.perf_counter() - started) * 1000
            response.headers["X-Request-ID"] = rid
            # Không log query string (có thể chứa dữ liệu cá nhân) và không log header
            logger.info("%s %s -> %s (%.0f ms)", request.method, request.url.path,
                        response.status_code, duration_ms)
            return response
        finally:
            request_id_ctx.reset(token)

    register_exception_handlers(app)

    app.include_router(health.router)
    app.include_router(auth.router)
    app.include_router(me.router)
    app.include_router(custom_foods.router)   # /foods/mine phải khớp trước /foods/{food_id}
    app.include_router(foods.router)
    app.include_router(ai.router)
    app.include_router(ai_consent.router)
    app.include_router(meals.router)
    app.include_router(stats.router)
    app.include_router(water.router)
    app.include_router(weight.router)
    app.include_router(chat.router)
    app.include_router(menu.router)
    app.include_router(insights.router)
    app.include_router(admin.router)
    app.include_router(admin.login_router)
    app.include_router(admin_dot2.router)
    app.include_router(account.router)
    app.include_router(support.router)
    app.include_router(community.router)
    app.include_router(admin_community.router)

    logger.info("Khởi động %s v%s (env=%s)", settings.app_name, settings.app_version, settings.app_env)
    return app


app = create_app()
