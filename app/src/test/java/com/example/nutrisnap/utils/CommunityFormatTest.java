package com.example.nutrisnap.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.nutrisnap.data.model.CommunityModels;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import org.junit.Test;

import java.time.ZonedDateTime;

public class CommunityFormatTest {
    private static final ZonedDateTime NOW = ZonedDateTime.parse("2026-11-08T20:00:00+07:00");

    @Test public void ageBuckets() {
        assertEquals(CommunityFormat.Unit.JUST_NOW, CommunityFormat.age("2026-11-08T12:59:40+00:00", NOW).unit);
        CommunityFormat.Age m = CommunityFormat.age("2026-11-08T19:35:00+07:00", NOW);
        assertEquals(CommunityFormat.Unit.MINUTES, m.unit);
        assertEquals(25, m.value);
        assertEquals(CommunityFormat.Unit.HOURS, CommunityFormat.age("2026-11-08T08:00:00+07:00", NOW).unit);
        // 23:30 hôm qua theo giờ Việt Nam (16:30 UTC) là "Hôm qua", không phải "x giờ trước".
        assertEquals(CommunityFormat.Unit.YESTERDAY, CommunityFormat.age("2026-11-07T16:30:00Z", NOW).unit);
        assertEquals(CommunityFormat.Unit.DAYS, CommunityFormat.age("2026-11-04T10:00:00+07:00", NOW).unit);
        CommunityFormat.Age old = CommunityFormat.age("2026-10-01T10:00:00+07:00", NOW);
        assertEquals(CommunityFormat.Unit.DATE, old.unit);
        assertEquals("01/10/2026", old.date);
    }

    @Test public void futureTimeIsJustNow() {
        assertEquals(CommunityFormat.Unit.JUST_NOW, CommunityFormat.age("2026-11-08T20:05:00+07:00", NOW).unit);
    }

    private static CommunityModels.Post post(String status, boolean mine) {
        CommunityModels.Post p = new CommunityModels.Post();
        p.status = status;
        p.mine = mine;
        return p;
    }

    @Test public void editAndAppealRules() {
        assertTrue(CommunityFormat.canEdit(post("blocked", true)));
        assertFalse(CommunityFormat.canEdit(post("hidden", true)));        // bài bị ẩn: khiếu nại, không sửa
        assertFalse(CommunityFormat.canEdit(post("published", false)));
        assertTrue(CommunityFormat.canAppeal(post("hidden", true)));
        assertFalse(CommunityFormat.canAppeal(post("published", true)));
        assertFalse(CommunityFormat.canAppeal(post("blocked", false)));
        CommunityModels.Post open = post("blocked", true);
        open.appeal = new JsonPrimitive("open");
        assertFalse(CommunityFormat.canAppeal(open));
        CommunityModels.Post decided = post("blocked", true);
        JsonObject a = new JsonObject();
        a.addProperty("status", "upheld");
        decided.appeal = a;
        assertTrue(CommunityFormat.canAppeal(decided));
    }

    @Test public void postValidation() {
        assertTrue(CommunityFormat.validPost("Phở bò", 0));
        assertTrue(CommunityFormat.validPost("   ", 1));
        assertFalse(CommunityFormat.validPost("  ", 0));
        assertFalse(CommunityFormat.validPost("x", 5));
        StringBuilder emoji = new StringBuilder();
        for (int i = 0; i < 2000; i++) emoji.append("🍜");      // 2000 code point = 4000 char UTF-16: vẫn hợp lệ
        assertTrue(CommunityFormat.validPost(emoji.toString(), 0));
        assertFalse(CommunityFormat.validPost(emoji + "a", 0));
    }

    @Test public void commentAndAppealLength() {
        assertFalse(CommunityFormat.validComment(" "));
        assertTrue(CommunityFormat.validComment("Ngon quá"));
        assertFalse(CommunityFormat.validComment(new String(new char[501]).replace('\0', 'a')));
        assertFalse(CommunityFormat.validAppeal("ngắn"));
        assertTrue(CommunityFormat.validAppeal("Bài chỉ chia sẻ bữa trưa"));
    }

    @Test public void counts() {
        assertEquals("999", CommunityFormat.count(999));
        assertEquals("1.234", CommunityFormat.count(1234));
        assertEquals("12,3K", CommunityFormat.count(12_300));
    }

    @Test public void editStatusFromEitherApiShape() {
        CommunityModels.Post p = post("published", true);
        assertEquals(null, p.editStatusValue());
        JsonObject edit = new JsonObject();
        edit.addProperty("status", "blocked");
        edit.addProperty("reason", "Xúc phạm");
        p.edit = edit;
        assertEquals("blocked", p.editStatusValue());
        assertEquals("Xúc phạm", p.editReason());
        p.editStatus = "pending";
        assertEquals("pending", p.editStatusValue());
    }

    /** Đúng JSON backend trả cho bài bị chặn (edit/meal/appeal null): trước đây Gson ném ClassCastException. */
    @Test public void parsesRealPostJson() {
        String json = "{\"id\":22,\"edit\":null,\"meal\":null,\"mine\":true,\"liked\":false,\"saved\":false,\"topic\":\"Công thức\","
                + "\"appeal\":null,\"images\":[],\"status\":\"blocked\",\"content\":\"x\",\"topic_id\":2,\"author_id\":\"a\","
                + "\"created_at\":\"2026-11-08T14:22:10.739857+00:00\",\"like_count\":0,\"author_name\":\"Lan\","
                + "\"published_at\":null,\"author_avatar\":null,\"comment_count\":0,\"status_reason\":\"Xúc phạm\"}";
        CommunityModels.Post p = com.example.nutrisnap.data.remote.ApiClient.GSON.fromJson(json, CommunityModels.Post.class);
        assertEquals("blocked", p.status);
        assertEquals("Xúc phạm", p.statusReason);
        assertEquals(null, p.editStatusValue());
        assertEquals(null, p.appealStatus());
        assertEquals(Integer.valueOf(2), p.topicId);
        String withEdit = "{\"id\":1,\"status\":\"published\",\"edit\":{\"status\":\"review\",\"reason\":null,\"images\":[{\"path\":\"u/a.jpg\",\"url\":null}]},"
                + "\"appeal\":{\"status\":\"open\",\"note\":null},\"images\":[{\"path\":\"u/a.jpg\",\"url\":\"https://x\"}],"
                + "\"meal\":{\"label\":\"Bữa tối\",\"kcal\":520,\"items\":[{\"name\":\"Bún chả\"}]}}";
        CommunityModels.Post q = com.example.nutrisnap.data.remote.ApiClient.GSON.fromJson(withEdit, CommunityModels.Post.class);
        assertEquals("review", q.editStatusValue());
        assertEquals("open", q.appealStatus());
        assertEquals("u/a.jpg", q.images.get(0).path);
        assertEquals(520.0, q.meal.kcal, 0.01);
    }
}
