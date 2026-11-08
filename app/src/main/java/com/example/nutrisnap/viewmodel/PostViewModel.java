package com.example.nutrisnap.viewmodel;

import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.model.CommunityModels;
import com.example.nutrisnap.data.remote.ApiError;
import com.example.nutrisnap.data.repository.CommunityRepository;
import com.example.nutrisnap.utils.Event;
import com.example.nutrisnap.utils.Resource;

import java.io.File;
import java.util.List;

/** Chi tiết bài + bình luận, và soạn/sửa bài. Gửi đang chờ AI kiểm tra thì không cho gửi thêm lần nữa. */
public class PostViewModel extends ViewModel {
    private final CommunityRepository repo;
    private final MutableLiveData<Resource<CommunityModels.Post>> post = new MutableLiveData<>();
    private final MutableLiveData<Resource<CommunityModels.Comments>> comments = new MutableLiveData<>();
    private final MutableLiveData<Resource<CommunityModels.Status>> status = new MutableLiveData<>();
    private final MutableLiveData<Resource<CommunityModels.MealPreview>> meal = new MutableLiveData<>();
    private final MutableLiveData<Event<Resource<CommunityModels.Post>>> submitted = new MutableLiveData<>();
    private final MutableLiveData<Event<Resource<CommunityModels.Comment>>> commented = new MutableLiveData<>();
    private final MutableLiveData<Event<ApiError>> error = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> message = new MutableLiveData<>();
    private final MutableLiveData<Boolean> sending = new MutableLiveData<>(false);
    public long postId;
    /** Bình luận đang sửa (0: viết mới). */
    public long editingComment;

    public PostViewModel() { this(ServiceLocator.community()); }
    public PostViewModel(CommunityRepository repo) { this.repo = repo; }

    public LiveData<Resource<CommunityModels.Post>> post() { return post; }
    public LiveData<Resource<CommunityModels.Comments>> comments() { return comments; }
    public LiveData<Resource<CommunityModels.Status>> status() { return status; }
    public LiveData<Resource<CommunityModels.MealPreview>> meal() { return meal; }
    public LiveData<Event<Resource<CommunityModels.Post>>> submitted() { return submitted; }
    public LiveData<Event<Resource<CommunityModels.Comment>>> commented() { return commented; }
    public LiveData<Event<ApiError>> error() { return error; }
    public LiveData<Event<String>> message() { return message; }
    public LiveData<Boolean> sending() { return sending; }
    public boolean isSending() { return Boolean.TRUE.equals(sending.getValue()); }

    public void load() {
        post.setValue(Resource.loading(post.getValue() == null ? null : post.getValue().data));
        repo.post(postId, post::setValue);
        loadComments();
    }

    public void loadComments() {
        comments.setValue(Resource.loading(comments.getValue() == null ? null : comments.getValue().data));
        repo.comments(postId, comments::setValue);
    }

    public void loadStatus() { repo.status(status::setValue); }

    public void previewMeal(long mealId, String fields) {
        meal.setValue(Resource.loading());
        repo.mealPreview(mealId, fields, meal::setValue);
    }

    public void create(int topic, String content, @Nullable Long mealId, String mealFields, List<File> images) {
        if (isSending()) return;
        sending.setValue(true);
        repo.create(topic, content, mealId, mealFields, images, r -> {
            sending.setValue(false);
            submitted.setValue(new Event<>(r));
        });
    }

    public void update(long id, int topic, String content, List<String> keep, List<File> images) {
        if (isSending()) return;
        sending.setValue(true);
        repo.update(id, topic, content, keep, images, r -> {
            sending.setValue(false);
            submitted.setValue(new Event<>(r));
        });
    }

    public void sendComment(String content) {
        if (isSending()) return;
        sending.setValue(true);
        long editing = editingComment;
        com.example.nutrisnap.data.remote.ApiCall.Listener<CommunityModels.Comment> done = r -> {
            sending.setValue(false);
            if (r.error == null) editingComment = 0;
            commented.setValue(new Event<>(r));
            if (r.error == null) { loadComments(); repo.post(postId, post::setValue); }
        };
        if (editing != 0) repo.editComment(postId, editing, content, done);
        else repo.comment(postId, content, done);
    }

    public void deleteComment(long id) {
        repo.deleteComment(id, r -> {
            if (r.error != null) error.setValue(new Event<>(r.error));
            else { message.setValue(new Event<>("comment_deleted")); loadComments(); repo.post(postId, post::setValue); }
        });
    }

    public void toggleLike() {
        CommunityModels.Post p = post.getValue() == null ? null : post.getValue().data;
        if (p == null) return;
        boolean on = !p.liked;
        CommunityModels.Post copy = CommunityViewModel.copy(p);
        copy.liked = on;
        copy.likeCount = Math.max(0, p.likeCount + (on ? 1 : -1));
        post.setValue(Resource.success(copy));
        repo.like(p.id, on, r -> {
            if (r.error != null) { post.setValue(Resource.success(p)); error.setValue(new Event<>(r.error)); }
        });
    }

    public void toggleSave() {
        CommunityModels.Post p = post.getValue() == null ? null : post.getValue().data;
        if (p == null) return;
        CommunityModels.Post copy = CommunityViewModel.copy(p);
        copy.saved = !p.saved;
        post.setValue(Resource.success(copy));
        repo.save(p.id, copy.saved, r -> {
            if (r.error != null) { post.setValue(Resource.success(p)); error.setValue(new Event<>(r.error)); }
            else message.setValue(new Event<>(copy.saved ? "saved" : "unsaved"));
        });
    }

    public void deletePost() {
        repo.delete(postId, r -> {
            if (r.error != null) error.setValue(new Event<>(r.error));
            else message.setValue(new Event<>("deleted"));
        });
    }

    public void report(String type, String targetId, String reason, @Nullable String detail) {
        repo.report(type, targetId, reason, detail, r -> {
            if (r.error != null) error.setValue(new Event<>(r.error)); else message.setValue(new Event<>("reported"));
        });
    }

    public void appeal(String type, long id, String reason) {
        repo.appeal(type, id, reason, r -> {
            if (r.error != null) error.setValue(new Event<>(r.error));
            else { message.setValue(new Event<>("appealed")); load(); }
        });
    }

    public void block(String userId) {
        repo.block(userId, true, r -> {
            if (r.error != null) error.setValue(new Event<>(r.error)); else message.setValue(new Event<>("blocked"));
        });
    }
}
