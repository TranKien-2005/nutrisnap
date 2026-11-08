package com.example.nutrisnap.data.remote.admin;

import com.google.gson.*;
import java.util.*;

public final class AdminModels {
    private AdminModels() { }
    public static class Access {
        public String role;
        public List<String> permissions = new ArrayList<>();
        public boolean allows(String permission) { return permissions != null && permissions.contains(permission); }
        public boolean isAdmin() {
            return Arrays.asList("super_admin", "content_admin", "support").contains(role) && allows("admin.me");
        }
        public List<String> menu() {
            List<String> items = new ArrayList<>();
            if (!isAdmin()) return items;
            if (allows("stats.read")) items.add("dashboard");
            if (allows("foods.read")) items.add("foods");
            if (allows("users.read")) items.add("users");
            if (allows("audit.read")) items.add("audit-logs");
            if (!moreSections().isEmpty()) items.add("more");
            return items;
        }
        /** Các mục Đợt 2 nằm trong tab Thêm vì Bottom Navigation tối đa 5 mục. */
        public List<String> moreSections() {
            List<String> items = new ArrayList<>();
            if (!isAdmin()) return items;
            if (allows("community.read")) items.add("community");
            if (allows("tickets.manage")) items.add("tickets");
            if (allows("suggestions.review")) items.add("suggestions");
            if (allows("feedback.review")) items.add("feedback");
            if (allows("ai.read")) items.add("ai");
            if (allows("chat.reported")) items.add("chat");
            if (allows("settings.write")) items.add("settings");
            if (allows("reports.read")) items.add("reports");
            return items;
        }
        public static String sectionLabel(String key) {
            switch (key) {
                case "community": return "Quản lý cộng đồng";
                case "tickets": return "Hỗ trợ người dùng";
                case "suggestions": return "Duyệt món đề xuất";
                case "feedback": return "Phản hồi nhận diện";
                case "ai": return "Giám sát AI";
                case "chat": return "Tin nhắn bị báo cáo";
                case "settings": return "Cấu hình và chatbot";
                case "reports": return "Báo cáo";
                default: return key;
            }
        }
    }
    public static String text(JsonObject o, String key) {
        JsonElement v = o.get(key);
        return v == null || v.isJsonNull() ? "—" : v.isJsonPrimitive() ? v.getAsString() : v.toString();
    }
    public static JsonArray rows(JsonObject o, String key) {
        return o != null && o.has(key) && o.get(key).isJsonArray() ? o.getAsJsonArray(key) : new JsonArray();
    }
    public static boolean canCommit(JsonObject preview) {
        if (preview == null || !preview.has("can_commit") || !preview.get("can_commit").getAsBoolean()
                || !preview.has("preview_token") || preview.get("preview_token").isJsonNull()
                || preview.get("preview_token").getAsString().isEmpty() || rows(preview,"rows").size() == 0) return false;
        for (JsonElement e : rows(preview, "rows")) if (rows(e.getAsJsonObject(), "errors").size() > 0) return false;
        return true;
    }
}
