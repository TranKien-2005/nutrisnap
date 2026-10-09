"""Quy tắc kiểm tra dùng chung (khớp với cấu hình Supabase Auth và app Android)."""
import re

EMAIL_RE = re.compile(r"^[^@\s]+@[^@\s]+\.[^@\s]+$")
SPECIAL_CHARS = "!@#$%^&*()_+-=[]{};'\\:\"|<>?,./`~"

# BR01 (cập nhật GĐ4): khớp "Password requirements" đang bật trên Supabase:
# tối thiểu 8 ký tự, có chữ thường, chữ hoa, chữ số và ký tự đặc biệt.
PASSWORD_MIN = 8
PASSWORD_MAX = 72   # giới hạn của bcrypt mà Supabase Auth dùng


def password_problems(pw: str) -> list[str]:
    """Trả về danh sách điều kiện chưa đạt (rỗng = hợp lệ)."""
    problems = []
    if len(pw) < PASSWORD_MIN:
        problems.append(f"tối thiểu {PASSWORD_MIN} ký tự")
    if len(pw) > PASSWORD_MAX:
        problems.append(f"tối đa {PASSWORD_MAX} ký tự")
    if not any(c.islower() for c in pw):
        problems.append("có chữ thường")
    if not any(c.isupper() for c in pw):
        problems.append("có chữ hoa")
    if not any(c.isdigit() for c in pw):
        problems.append("có chữ số")
    if not any(c in SPECIAL_CHARS for c in pw):
        problems.append("có ký tự đặc biệt (ví dụ ! @ # $)")
    return problems


def check_password(pw: str) -> str:
    """Dùng trong field_validator của Pydantic."""
    problems = password_problems(pw)
    if problems:
        raise ValueError("Mật khẩu cần " + ", ".join(problems))
    return pw


def check_email(email: str) -> str:
    email = email.strip().lower()
    if not EMAIL_RE.match(email) or len(email) > 254:
        raise ValueError("Email không đúng định dạng")
    return email
