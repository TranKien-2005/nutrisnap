package com.example.nutrisnap.admin;

import com.example.nutrisnap.ui.admin.AdminActivity;
import com.google.gson.JsonParser;
import com.google.gson.JsonObject;
import org.junit.Test;
import static org.junit.Assert.*;

/** Trường boolean thiếu/null/sai kiểu từ server không được làm khu quản trị đóng đột ngột. */
public class AdminJsonTest {
    private static JsonObject json(String s) { return JsonParser.parseString(s).getAsJsonObject(); }

    @Test public void readsBooleanOrNullWithoutThrowing() {
        assertEquals(Boolean.TRUE, AdminActivity.bool(json("{is_locked:true}"), "is_locked"));
        assertEquals(Boolean.FALSE, AdminActivity.bool(json("{is_locked:false}"), "is_locked"));
        assertNull(AdminActivity.bool(json("{}"), "is_locked"));
        assertNull(AdminActivity.bool(json("{is_locked:null}"), "is_locked"));
        assertNull(AdminActivity.bool(json("{is_locked:'yes'}"), "is_locked"));
    }
}
