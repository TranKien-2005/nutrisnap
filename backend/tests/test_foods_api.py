"""Kiểm thử API /foods với client Supabase giả (không cần mạng / CSDL)."""
import uuid

import pytest

from app.api.routes import foods as foods_route
from tests.conftest import make_token


def food_row(**over):
    row = {"id": 1, "code": "pho-bo", "name_vi": "Phở bò", "name_en": "Beef pho", "category": "Bún/Phở/Mì",
           "food_kind": "dish", "kcal_100g": None, "protein_100g": None, "carb_100g": None,
           "fat_100g": None, "fiber_100g": None, "sodium_mg_100g": None, "default_serving_g": 500,
           "serving_label": "1 tô", "source": "VN_FCT", "source_ref": "CẦN XÁC MINH", "needs_verification": True,
           "is_custom": False, "status": "approved", "matched_alias": "pho bo", "match_rank": 1,
           "score": 1.0, "total_count": 1}
    row.update(over)
    return row


class FakeQuery:
    """Giả lập chuỗi gọi postgrest: .rpc(...).execute() / .table().select().eq()...execute()."""

    def __init__(self, data):
        self.data = data
        self.calls = []

    def __getattr__(self, name):
        def method(*args, **kwargs):
            self.calls.append((name, args, kwargs))
            return self
        return method

    def execute(self):
        return self


class FakeClient:
    def __init__(self, data):
        self.query = FakeQuery(data)
        self.rpc_args = None
        self.token = None

    def rpc(self, name, params):
        self.rpc_args = (name, params)
        return self.query

    def table(self, name):
        self.query.calls.append(("table", (name,), {}))
        return self.query


@pytest.fixture
def user_headers(profiles):
    uid = str(uuid.uuid4())
    profiles[uid] = {"role": "user", "is_locked": False}
    return {"Authorization": f"Bearer {make_token(uid)}"}


@pytest.fixture
def fake_db(monkeypatch):
    holder = {}

    def factory(data):
        fake = FakeClient(data)

        def get_user_client(token):
            fake.token = token
            return fake
        monkeypatch.setattr(foods_route, "get_user_client", get_user_client)
        holder["fake"] = fake
        return fake
    return factory


# ---------- GET /foods ----------
def test_search_requires_login(client):
    assert client.get("/foods", params={"q": "pho"}).status_code == 401


def test_search_returns_items_and_uses_user_token(client, user_headers, fake_db):
    fake = fake_db([food_row()])
    r = client.get("/foods", params={"q": "pho bo"}, headers=user_headers)
    assert r.status_code == 200
    body = r.json()
    assert body["total"] == 1 and body["has_more"] is False
    assert body["items"][0]["name_vi"] == "Phở bò"
    assert body["items"][0]["needs_verification"] is True
    # Gọi đúng hàm SQL, bằng token của NGƯỜI DÙNG (để RLS áp dụng), không dùng khóa secret
    assert fake.rpc_args == ("search_foods", {"q": "pho bo", "page_size": 20, "page_offset": 0})
    assert fake.token == user_headers["Authorization"].split()[1]


def test_search_pagination(client, user_headers, fake_db):
    fake = fake_db([food_row(id=i, total_count=45) for i in range(10)])
    body = client.get("/foods", params={"q": "bun", "page": 3, "page_size": 10}, headers=user_headers).json()
    assert fake.rpc_args[1]["page_offset"] == 20
    assert body["total"] == 45 and body["has_more"] is True      # 3*10 = 30 < 45
    body = client.get("/foods", params={"q": "bun", "page": 5, "page_size": 10}, headers=user_headers).json()
    assert body["has_more"] is False                             # 5*10 = 50 >= 45


def test_search_no_result(client, user_headers, fake_db):
    fake_db([])
    body = client.get("/foods", params={"q": "khong co mon nay"}, headers=user_headers).json()
    assert body["total"] == 0 and body["items"] == []


@pytest.mark.parametrize("params", [
    {},                                  # thiếu q
    {"q": ""},                           # q rỗng
    {"q": "   "},                        # chỉ có khoảng trắng
    {"q": "a" * 101},                    # quá dài
    {"q": "pho", "page_size": 51},       # quá 50 / trang
    {"q": "pho", "page": 0},
])
def test_search_validation(client, user_headers, fake_db, params):
    fake_db([])
    r = client.get("/foods", params=params, headers=user_headers)
    assert r.status_code == 422
    assert r.json()["error"]["code"] == "VALIDATION_ERROR"


# ---------- GET /foods/{id} ----------
def test_detail_ok_with_aliases(client, user_headers, fake_db):
    row = food_row(owner_id=None)
    for k in ("is_custom", "matched_alias", "match_rank", "score", "total_count"):
        row.pop(k)
    row["food_aliases"] = [{"alias": "Phở bò"}, {"alias": "phở tái"}, {"alias": "phở"}]
    fake_db([row])
    body = client.get("/foods/1", headers=user_headers).json()
    assert body["is_custom"] is False
    assert body["aliases"] == ["phở", "phở tái"]                 # bỏ trùng tên chính, sắp xếp


def test_detail_not_found_or_other_users_private_food(client, user_headers, fake_db):
    fake_db([])                                                  # RLS ẩn -> rỗng
    r = client.get("/foods/999", headers=user_headers)
    assert r.status_code == 404
    assert r.json()["error"]["code"] == "FOOD_NOT_FOUND"


def test_detail_invalid_id(client, user_headers, fake_db):
    fake_db([])
    assert client.get("/foods/0", headers=user_headers).status_code == 422
    assert client.get("/foods/abc", headers=user_headers).status_code == 422
