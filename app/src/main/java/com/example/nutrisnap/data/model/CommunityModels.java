package com.example.nutrisnap.data.model;

import androidx.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/** Dữ liệu cộng đồng (U23–U30), đối chiếu backend/app/api/routes/community.py. Tên trường tự đổi sang snake_case. */
public final class CommunityModels {
    private CommunityModels() { }

    public static final String PENDING = "pending", PUBLISHED = "published", REVIEW = "review",
            BLOCKED = "blocked", HIDDEN = "hidden";

    public static class Image {
        public String path;
        @Nullable public String url;
    }

    /** Thông tin bữa ăn người dùng chọn công khai lúc đăng (bản chụp, không đổi theo nhật ký). */
    public static class Meal {
        public String label;
        public String date;
        @Nullable public List<MealItem> items;
        @Nullable public Double kcal, protein, carb, fat;
    }

    public static class MealItem {
        public String name;
        @Nullable public Double grams;
    }

    public static class Post {
        public long id;
        public String authorId;
        public String authorName;
        @Nullable public String authorAvatar;
        public Integer topicId;
        @Nullable public String topic;
        public String content = "";
        public List<Image> images = new ArrayList<>();
        @Nullable public Meal meal;
        public int likeCount, commentCount;
        @Nullable public String publishedAt;
        public String createdAt;
        public boolean liked, saved, mine;
        /** Chỉ có với bài của chính mình. */
        @Nullable public String status, statusReason, editStatus;
        /** Bản sửa đang chờ/bị chặn; JsonElement vì backend có thể trả null (Gson tạo JsonNull, không ép được sang JsonObject). */
        @Nullable public JsonElement edit;
        /** "open" | "upheld" | "reversed" hoặc {status, note} tùy API. */
        @Nullable public JsonElement appeal;

        public String shownStatus() { return status == null ? PUBLISHED : status; }

        @Nullable public String appealStatus() {
            if (appeal == null || appeal.isJsonNull()) return null;
            if (appeal.isJsonPrimitive()) return appeal.getAsString();
            JsonElement s = appeal.getAsJsonObject().get("status");
            return s == null || s.isJsonNull() ? null : s.getAsString();
        }

        @Nullable public JsonObject editObject() {
            return edit != null && edit.isJsonObject() ? edit.getAsJsonObject() : null;
        }

        @Nullable public String editStatusValue() {
            if (editStatus != null) return editStatus;
            JsonObject e = editObject();
            if (e == null || !e.has("status") || e.get("status").isJsonNull()) return null;
            return e.get("status").getAsString();
        }

        @Nullable public String editReason() {
            JsonObject e = editObject();
            return e != null && e.has("reason") && !e.get("reason").isJsonNull() ? e.get("reason").getAsString() : null;
        }
    }

    public static class Cursor {
        public String beforeAt;
        public long beforeId;
    }

    public static class FeedPage {
        public List<Post> items = new ArrayList<>();
        @Nullable public Cursor next;
    }

    public static class Author {
        public String id;
        public String name;
        @Nullable public String avatar;
        public int postCount;
        public boolean blockedByMe, mine;
    }

    public static class AuthorPage extends FeedPage {
        public Author author;
    }

    public static class Comment {
        public long id;
        public String authorId;
        public String authorName;
        @Nullable public String authorAvatar;
        public String content;
        public String status;
        @Nullable public String statusReason;
        public String createdAt;
        public boolean mine;
        @Nullable public String appeal;
    }

    public static class Comments {
        public List<Comment> items = new ArrayList<>();
    }

    public static class Topic {
        public int id;
        public String name;
        @Override public String toString() { return name; }
    }

    public static class Restriction {
        public long id;
        public String kind;
        public String reason;
        @Nullable public String endsAt;
        @Nullable public String appeal;
    }

    public static class Rules {
        public int version;
        public String text;
    }

    public static class Status {
        public Rules rules;
        public boolean accepted;
        public List<Topic> topics = new ArrayList<>();
        public List<Restriction> restrictions = new ArrayList<>();

        public boolean restricted(String kind) {
            for (Restriction r : restrictions) if (kind.equals(r.kind)) return true;
            return false;
        }
    }

    public static class Blocked {
        public String userId;
        public String name;
        @Nullable public String avatar;
    }

    public static class BlockedList {
        public List<Blocked> items = new ArrayList<>();
    }

    public static class Posts {
        public List<Post> items = new ArrayList<>();
    }

    public static class MealPreview {
        public Meal meal;
        @Nullable public String photoUrl;
    }

    public static class LikeResult {
        public int likeCount;
    }
}
