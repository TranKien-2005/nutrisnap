"""Kiểm thử ảnh đại diện: nội dung ảnh, quyền thư mục, dọn tệp cũ, lỗi giữa chừng."""
import io
import uuid
from types import SimpleNamespace
from unittest.mock import Mock

import pytest
from PIL import Image

from app.api.routes import me
from app.services import admin_service, avatar_service
from tests.conftest import make_token


def jpeg(size=(800, 400), exif=False):
    img = Image.new("RGB", size, "red")
    out = io.BytesIO()
    if exif:
        data = Image.Exif()
        data[0x010F] = "MayAnhBiMat"
        img.save(out, "JPEG", exif=data)
    else:
        img.save(out, "JPEG")
    return out.getvalue()


class Query:
    def __init__(self, db):
        self.db, self.changes = db, None

    def select(self, *a, **k): return self
    def eq(self, *a): return self
    def limit(self, *a): return self
    def update(self, changes): self.changes = changes; return self

    def execute(self):
        if self.changes is not None:
            if self.db.fail_update:
                raise RuntimeError("db")
            self.db.profile.update(self.changes)
            return SimpleNamespace(data=[self.db.profile])
        return SimpleNamespace(data=[self.db.profile])


class Db:
    def __init__(self, avatar=None):
        self.profile, self.fail_update = {"display_name": "A", "avatar_path": avatar}, False

    def table(self, name):
        return Query(self) if name == "profiles" else SimpleNamespace(
            select=lambda *a: SimpleNamespace(eq=lambda *a: SimpleNamespace(limit=lambda *a: SimpleNamespace(
                execute=lambda: SimpleNamespace(data=[])))))


@pytest.fixture
def env(profiles, monkeypatch):
    uid = str(uuid.uuid4())
    profiles[uid] = {"role": "user", "is_locked": False}
    db = Db()
    bucket = Mock()
    bucket.create_signed_url.return_value = {"signedURL": "https://x/signed"}
    admin = Mock()
    admin.storage.from_.return_value = bucket
    monkeypatch.setattr(me, "get_user_client", lambda token: db)
    monkeypatch.setattr(avatar_service, "get_admin_client", lambda: admin)
    monkeypatch.setattr(admin_service, "check_rate", Mock())
    return SimpleNamespace(uid=uid, db=db, bucket=bucket, auth={"Authorization": "Bearer " + make_token(uid)})


def post(client, env, data=None):
    return client.post("/me/avatar", headers=env.auth, files={"image": ("a.jpg", data if data is not None else jpeg(), "image/jpeg")})


def test_requires_login(client):
    assert client.post("/me/avatar", files={"image": ("a.jpg", jpeg(), "image/jpeg")}).status_code == 401


def test_prepare_makes_square_without_exif():
    with Image.open(io.BytesIO(avatar_service.prepare(jpeg(exif=True)))) as img:
        assert img.size == (512, 512) and not dict(img.getexif())


def test_upload_saves_in_own_folder_and_returns_url(client, env):
    res = post(client, env)
    assert res.status_code == 200 and res.json()["avatar_url"] == "https://x/signed"
    path = env.db.profile["avatar_path"]
    assert path.startswith(env.uid + "/") and path.endswith(".jpg")
    env.bucket.upload.assert_called_once()
    env.bucket.remove.assert_not_called()
    admin_service.check_rate.assert_called_once_with("avatar:" + env.uid, 10, 3600)


def test_upload_removes_previous_file(client, env):
    old = f"{env.uid}/cu.jpg"
    env.db.profile["avatar_path"] = old
    assert post(client, env).status_code == 200
    env.bucket.remove.assert_called_once_with([old])


def test_not_an_image_is_rejected(client, env):
    assert post(client, env, b"khong phai anh").status_code == 415
    env.bucket.upload.assert_not_called()


def test_too_large_is_rejected(client, env):
    assert post(client, env, b"x" * (8 * 1024 * 1024 + 1)).status_code == 413
    env.bucket.upload.assert_not_called()


def test_storage_error_keeps_old_avatar(client, env):
    old = f"{env.uid}/cu.jpg"
    env.db.profile["avatar_path"] = old
    env.bucket.upload.side_effect = RuntimeError("storage")
    assert post(client, env).status_code == 503
    assert env.db.profile["avatar_path"] == old
    env.bucket.remove.assert_not_called()


def test_profile_error_removes_new_file_and_keeps_old(client, env):
    old = f"{env.uid}/cu.jpg"
    env.db.profile["avatar_path"] = old
    env.db.fail_update = True
    assert post(client, env).status_code == 503
    removed = env.bucket.remove.call_args[0][0]
    assert removed != [old] and removed[0].startswith(env.uid + "/")


def test_delete_clears_profile_and_file(client, env):
    old = f"{env.uid}/cu.jpg"
    env.db.profile["avatar_path"] = old
    res = client.delete("/me/avatar", headers=env.auth)
    assert res.status_code == 200 and res.json()["avatar_url"] is None
    assert env.db.profile["avatar_path"] is None
    env.bucket.remove.assert_called_once_with([old])


@pytest.mark.parametrize("path,ok", [
    ("U/a.jpg", True), (None, False), ("", False), ("U", False), ("U/", False),
    ("KHAC/a.jpg", False), ("U/../KHAC/a.jpg", False), ("U/x/a.jpg", False), ("U/..", False),
])
def test_belongs_to(path, ok):
    assert avatar_service.belongs_to("U", path) is ok


def test_me_does_not_sign_path_of_other_user(client, env):
    env.db.profile["avatar_path"] = "nguoi-khac/a.jpg"
    assert client.get("/me", headers=env.auth).json()["avatar_url"] is None
    env.bucket.create_signed_url.assert_not_called()
