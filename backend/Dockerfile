# ---- Image chạy backend NutriSnap ----
FROM python:3.11-slim

# Không tạo file .pyc, log in ra ngay (Render đọc stdout)
ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1 \
    PIP_DISABLE_PIP_VERSION_CHECK=1

WORKDIR /app

# Cài thư viện trước, copy code sau: sửa code không phải cài lại thư viện (tận dụng cache)
COPY requirements.txt .
RUN pip install -r requirements.txt

COPY app ./app

# Chạy bằng user thường, không chạy bằng root
RUN useradd --create-home --uid 10001 appuser
USER appuser

# Render truyền cổng qua biến PORT; chạy trên máy thì mặc định 8000
EXPOSE 8000
CMD ["sh", "-c", "uvicorn app.main:app --host 0.0.0.0 --port ${PORT:-8000} --proxy-headers --forwarded-allow-ips='*'"]
