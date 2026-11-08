package com.example.nutrisnap.data.repository;

import androidx.annotation.Nullable;

import com.example.nutrisnap.data.model.CommunityModels;
import com.example.nutrisnap.data.remote.ApiCall;
import com.example.nutrisnap.data.remote.ApiService;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;

/** Cộng đồng (U23–U30). Thao tác ghi không tự gửi lại để tránh đăng trùng. */
public class CommunityRepository {
    private static final MediaType TEXT = MediaType.get("text/plain; charset=utf-8");
    private static final MediaType JPEG = MediaType.get("image/jpeg");
    private final ApiService api;

    public CommunityRepository(ApiService api) { this.api = api; }

    public void status(ApiCall.Listener<CommunityModels.Status> l) { ApiCall.enqueue(api.communityStatus(), l); }
    public void acceptRules(ApiCall.Listener<JsonObject> l) { ApiCall.enqueue(api.acceptCommunityRules(), l); }

    public void feed(@Nullable Integer topic, @Nullable CommunityModels.Cursor c, ApiCall.Listener<CommunityModels.FeedPage> l) {
        ApiCall.enqueue(api.communityFeed(topic, c == null ? null : c.beforeAt, c == null ? null : c.beforeId), l);
    }
    public void saved(@Nullable CommunityModels.Cursor c, ApiCall.Listener<CommunityModels.FeedPage> l) {
        ApiCall.enqueue(api.communitySaved(c == null ? null : c.beforeAt, c == null ? null : c.beforeId), l);
    }
    public void author(String id, @Nullable CommunityModels.Cursor c, ApiCall.Listener<CommunityModels.AuthorPage> l) {
        ApiCall.enqueue(api.communityAuthor(id, c == null ? null : c.beforeAt, c == null ? null : c.beforeId), l);
    }
    public void mine(@Nullable String status, int offset, ApiCall.Listener<CommunityModels.Posts> l) {
        ApiCall.enqueue(api.communityMine(status, offset), l);
    }
    public void post(long id, ApiCall.Listener<CommunityModels.Post> l) { ApiCall.enqueue(api.communityPost(id), l); }

    public void create(int topic, String content, @Nullable Long mealId, String mealFields, List<File> images,
                       ApiCall.Listener<CommunityModels.Post> l) {
        ApiCall.enqueue(api.createCommunityPost(text(String.valueOf(topic)), text(content),
                mealId == null ? null : text(String.valueOf(mealId)), mealId == null ? null : text(mealFields), parts(images)), r -> {
            if (r.error == null) com.example.nutrisnap.data.CommunityChanges.notifyChanged();
            l.onResult(r);
        });
    }

    public void update(long id, int topic, String content, List<String> keep, List<File> images,
                       ApiCall.Listener<CommunityModels.Post> l) {
        JsonArray kept = new JsonArray();
        for (String p : keep) kept.add(p);
        ApiCall.enqueue(api.updateCommunityPost(id, text(String.valueOf(topic)), text(content), text(kept.toString()), parts(images)), r -> {
            if (r.error == null) com.example.nutrisnap.data.CommunityChanges.notifyChanged();
            l.onResult(r);
        });
    }

    public void delete(long id, ApiCall.Listener<JsonObject> l) {
        ApiCall.enqueue(api.deleteCommunityPost(id), r -> {
            if (r.error == null) com.example.nutrisnap.data.CommunityChanges.notifyChanged();
            l.onResult(r);
        });
    }

    public void mealPreview(long mealId, String fields, ApiCall.Listener<CommunityModels.MealPreview> l) {
        JsonObject b = new JsonObject();
        b.addProperty("meal_id", mealId);
        JsonArray f = new JsonArray();
        for (String s : fields.split(",")) if (!s.isEmpty()) f.add(s);
        b.add("fields", f);
        ApiCall.enqueue(api.communityMealPreview(b), l);
    }

    public void like(long id, boolean on, ApiCall.Listener<CommunityModels.LikeResult> l) {
        ApiCall.enqueue(on ? api.likePost(id) : api.unlikePost(id), l);
    }
    public void save(long id, boolean on, ApiCall.Listener<JsonObject> l) {
        ApiCall.enqueue(on ? api.savePost(id) : api.unsavePost(id), l);
    }

    public void comments(long postId, ApiCall.Listener<CommunityModels.Comments> l) {
        ApiCall.enqueue(api.communityComments(postId), l);
    }
    public void comment(long postId, String content, ApiCall.Listener<CommunityModels.Comment> l) {
        ApiCall.enqueue(api.createComment(postId, content(content)), l);
    }
    public void editComment(long postId, long id, String content, ApiCall.Listener<CommunityModels.Comment> l) {
        ApiCall.enqueue(api.updateComment(id, postId, content(content)), l);
    }
    public void deleteComment(long id, ApiCall.Listener<JsonObject> l) { ApiCall.enqueue(api.deleteComment(id), l); }

    public void report(String type, String targetId, String reason, @Nullable String detail, ApiCall.Listener<JsonObject> l) {
        JsonObject b = new JsonObject();
        b.addProperty("target_type", type);
        b.addProperty("target_id", targetId);
        b.addProperty("reason", reason);
        if (detail != null && !detail.trim().isEmpty()) b.addProperty("detail", detail.trim());
        ApiCall.enqueue(api.reportCommunity(b), l);
    }

    public void appeal(String type, long targetId, String reason, ApiCall.Listener<JsonObject> l) {
        JsonObject b = new JsonObject();
        b.addProperty("target_type", type);
        b.addProperty("target_id", targetId);
        b.addProperty("reason", reason.trim());
        ApiCall.enqueue(api.appealCommunity(b), l);
    }

    public void blocks(ApiCall.Listener<CommunityModels.BlockedList> l) { ApiCall.enqueue(api.communityBlocks(), l); }
    public void block(String userId, boolean on, ApiCall.Listener<JsonObject> l) {
        ApiCall.enqueue(on ? api.blockUser(userId) : api.unblockUser(userId), l);
    }

    private static JsonObject content(String text) {
        JsonObject b = new JsonObject();
        b.addProperty("content", text.trim());
        return b;
    }

    private static RequestBody text(String value) { return RequestBody.create(value, TEXT); }

    private static List<MultipartBody.Part> parts(List<File> files) {
        List<MultipartBody.Part> out = new ArrayList<>();
        for (File f : files) out.add(MultipartBody.Part.createFormData("images", f.getName(), RequestBody.create(f, JPEG)));
        return out;
    }
}
