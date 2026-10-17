package com.example.nutrisnap.data.model;

import java.util.ArrayList;
import java.util.List;
import com.google.gson.JsonObject;

/** Tên trường giữ nguyên hợp đồng backend để dễ đối chiếu Swagger. */
public final class AssistantModels {
    private AssistantModels() { }
    public static class SupportLine {
        public String name, number, note;
        @Override public boolean equals(Object obj) {
            if (!(obj instanceof SupportLine)) return false;
            SupportLine b=(SupportLine)obj;
            return java.util.Objects.equals(name,b.name)&&java.util.Objects.equals(number,b.number)&&java.util.Objects.equals(note,b.note);
        }
        @Override public int hashCode(){return java.util.Objects.hash(name,number,note);}
    }
    public static class Support {
        public String group;
        public List<SupportLine> lines = new ArrayList<>(), context_lines = new ArrayList<>();
        @Override public boolean equals(Object obj) {
            if (!(obj instanceof Support)) return false;
            Support b=(Support)obj;
            return java.util.Objects.equals(group,b.group)&&java.util.Objects.equals(lines,b.lines)&&java.util.Objects.equals(context_lines,b.context_lines);
        }
        @Override public int hashCode(){return java.util.Objects.hash(group,lines,context_lines);}
    }
    public static class Message {
        public long id; public String role, content, created_at, safety_mode;
        public boolean is_reported; public Support support;
    }
    public static class ChatIn {
        public String message, client_message_id;
        public ChatIn(String message, String id) { this.message = message; client_message_id = id; }
    }
    public static class ChatReply {
        public Message user_message, reply; public String safety_mode; public boolean used_ai;
        public int limit, remaining; public Support support;
    }
    public static class History {
        public List<Message> messages = new ArrayList<>(); public boolean has_more, enabled;
        public Long next_before_id; public int max_chars, limit, remaining;
    }
    public static class Consent {
        public boolean accepted; public String version, accepted_at, revoked_at, required_version, policy_text;
    }
    public static class ConsentIn {
        public String version;
        public ConsentIn(String v) { version = v; }
    }
    public static class ReportIn {
        public String reason;
        public ReportIn(String reason) { this.reason = reason; }
    }
    public static class MenuIn {
        public int days; public String client_message_id;
        public MenuIn(int days, String id) { this.days = days; client_message_id = id; }
    }
    public static class Totals { public double kcal, protein, carb, fat; }
    public static class MenuItem {
        public long food_id; public String name, serving_label;
        public double servings, grams, kcal, protein, carb, fat;
        public List<String> may_contain = new ArrayList<>();
    }
    public static class MenuMeal {
        public String meal_type, label; public double target_kcal;
        public List<MenuItem> items = new ArrayList<>(); public Totals totals;
    }
    public static class MenuDay {
        public int day_index; public String date;
        public List<MenuMeal> meals = new ArrayList<>(); public Totals totals;
        public double kcal_diff_pct; public boolean within_tolerance;
    }
    public static class MenuPlan {
        public long id; public String start_date, created_at, stale_reason;
        public int days_count, ai_attempts; public Totals target;
        public List<MenuDay> days = new ArrayList<>();
        public List<String> warnings = new ArrayList<>(), notes = new ArrayList<>();
        public List<JsonObject> added = new ArrayList<>(); public boolean cached, stale, off_target;
    }
    public static class MenuSummary {
        public long id; public String start_date; public int days_count; public double target_kcal;
    }
    public static class SwapIn {
        public int day_index; public String meal_type; public long food_id;
        public SwapIn(int day, String type, long food) { day_index=day; meal_type=type; food_id=food; }
    }
    public static class DiaryIn {
        public int day_index; public String meal_type;
        public DiaryIn(int day, String type) { day_index=day; meal_type=type; }
    }
    public static class Insight {
        public String period, period_start, period_end, status, message, suggestion, source, next_refresh_at;
        public boolean partial, cached, stale, can_refresh; public int refresh_remaining;
        public List<String> good = new ArrayList<>(), attention = new ArrayList<>(); public JsonObject data;
    }
}
