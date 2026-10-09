"""Xác thực access token (JWT) do Supabase Auth cấp.

Theo tài liệu Supabase (Auth > JWTs, JWT Signing Keys):
- Dự án mới ký JWT bằng khóa BẤT ĐỐI XỨNG (RS256 hoặc ES256). Backend lấy khóa CÔNG KHAI
  ở endpoint JWKS: {SUPABASE_URL}/auth/v1/.well-known/jwks.json và tự kiểm tra chữ ký,
  không cần gọi về Supabase mỗi request, không cần giữ bí mật nào.
- Dự án cũ ký bằng shared secret HS256: chỉ dùng khi đặt SUPABASE_JWT_SECRET (không khuyến nghị).

Kiểm tra: chữ ký, hạn dùng (exp), người phát hành (iss), đối tượng (aud = "authenticated").
"""
import logging
from dataclasses import dataclass
from functools import lru_cache

import jwt
from jwt import PyJWKClient

from app.core.config import Settings
from app.core.errors import unauthorized

logger = logging.getLogger(__name__)

ASYMMETRIC_ALGS = ["RS256", "ES256"]


@dataclass(frozen=True)
class TokenClaims:
    user_id: str           # claim "sub"
    email: str | None
    role: str              # vai trò Postgres: "authenticated" (KHÔNG phải vai trò admin của app)
    session_id: str | None
    raw: dict


@lru_cache
def _jwks_client(jwks_url: str) -> PyJWKClient:
    # Cache bộ khóa 10 phút (bằng thời gian cache phía Supabase). Gặp "kid" lạ
    # (Supabase vừa xoay khóa) thì PyJWKClient tự tải lại bộ khóa.
    return PyJWKClient(jwks_url, cache_jwk_set=True, lifespan=600, timeout=5)


def verify_access_token(token: str, settings: Settings) -> TokenClaims:
    try:
        header = jwt.get_unverified_header(token)
    except jwt.InvalidTokenError:
        raise unauthorized("INVALID_TOKEN", "Token không hợp lệ")

    alg = header.get("alg")
    try:
        if alg in ASYMMETRIC_ALGS:
            signing_key = _jwks_client(settings.jwks_url).get_signing_key_from_jwt(token).key
            algorithms = [alg]
        elif alg == "HS256" and settings.supabase_jwt_secret is not None:
            signing_key = settings.supabase_jwt_secret.get_secret_value()
            algorithms = ["HS256"]
        else:
            # Chặn alg "none" và mọi thuật toán không mong muốn (lỗi kinh điển của JWT)
            raise unauthorized("INVALID_TOKEN", "Thuật toán ký token không được hỗ trợ")

        payload = jwt.decode(
            token,
            signing_key,
            algorithms=algorithms,
            audience=settings.jwt_audience,
            issuer=settings.jwt_issuer,
            options={"require": ["exp", "sub", "aud", "iss"]},
            leeway=10,  # cho phép lệch đồng hồ 10 giây
        )
    except jwt.ExpiredSignatureError:
        # Mã riêng để app biết cần gọi /auth/refresh thay vì bắt đăng nhập lại
        raise unauthorized("TOKEN_EXPIRED", "Phiên đăng nhập đã hết hạn")
    except jwt.PyJWKClientError as exc:
        logger.warning("Không lấy được khóa JWKS: %s", exc)
        raise unauthorized("INVALID_TOKEN", "Không xác thực được token")
    except jwt.InvalidTokenError as exc:
        logger.info("Token bị từ chối: %s", exc)
        raise unauthorized("INVALID_TOKEN", "Token không hợp lệ")

    # Chỉ nhận token của người dùng đã đăng nhập (không nhận token anon)
    if payload.get("role") != "authenticated":
        raise unauthorized("INVALID_TOKEN", "Token không phải của người dùng đã đăng nhập")

    return TokenClaims(
        user_id=payload["sub"],
        email=payload.get("email"),
        role=payload["role"],
        session_id=payload.get("session_id"),
        raw=payload,
    )
