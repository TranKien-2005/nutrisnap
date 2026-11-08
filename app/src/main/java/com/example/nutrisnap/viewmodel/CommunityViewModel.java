package com.example.nutrisnap.viewmodel;

import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.model.CommunityModels;
import com.example.nutrisnap.data.model.CommunityModels.Post;
import com.example.nutrisnap.data.remote.ApiCall;
import com.example.nutrisnap.data.remote.ApiError;
import com.example.nutrisnap.data.repository.CommunityRepository;
import com.example.nutrisnap.utils.Event;
import com.example.nutrisnap.utils.Resource;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Danh sách bài cộng đồng: bảng tin (lọc chủ đề), đã lưu, trang tác giả, bài của tôi. Tải thêm khi cuộn.
 * Thích/lưu cập nhật ngay trên màn hình rồi gửi; lỗi thì trả lại như cũ.
 */
public class CommunityViewModel extends ViewModel {
    public enum Mode { FEED, SAVED, AUTHOR, MINE }

    private final CommunityRepository repo;
    private final MutableLiveData<Resource<CommunityModels.Status>> status = new MutableLiveData<>();
    private final MutableLiveData<List<Post>> posts = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<Resource<Boolean>> loading = new MutableLiveData<>();
    private final MutableLiveData<CommunityModels.Author> author = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> message = new MutableLiveData<>();
    private final MutableLiveData<Event<ApiError>> error = new MutableLiveData<>();

    public Mode mode = Mode.FEED;
    @Nullable public Integer topic;
    @Nullable public String authorId;
    @Nullable public String mineStatus;
    @Nullable private CommunityModels.Cursor next;
    private boolean busy, hasMore = true, replacing;
    private int request;
    private long seenVersion = com.example.nutrisnap.data.CommunityChanges.current();

    public boolean onCommunityChanged(long version) {
        if (version == seenVersion) return false;
        seenVersion = version;
        refresh();
        return true;
    }

    public CommunityViewModel() { this(ServiceLocator.community()); }
    public CommunityViewModel(CommunityRepository repo) { this.repo = repo; }

    public LiveData<Resource<CommunityModels.Status>> status() { return status; }
    public LiveData<List<Post>> posts() { return posts; }
    public LiveData<Resource<Boolean>> loading() { return loading; }
    public LiveData<CommunityModels.Author> author() { return author; }
    public LiveData<Event<String>> message() { return message; }
    public LiveData<Event<ApiError>> error() { return error; }
    public boolean hasMore() { return hasMore; }

    public void loadStatus() {
        status.setValue(Resource.loading(status.getValue() == null ? null : status.getValue().data));
        repo.status(status::setValue);
    }

    public void acceptRules() {
        repo.acceptRules(r -> {
            if (r.error != null) error.setValue(new Event<>(r.error));
            else { loadStatus(); refresh(); }
        });
    }

    public void setTopic(@Nullable Integer topic) {
        this.topic = topic;
        reset();
    }

    public void setMineStatus(@Nullable String status) {
        this.mineStatus = status;
        reset();
    }

    /** Tải lại từ đầu nhưng GIỮ danh sách cũ trên màn hình tới khi trang mới về (mạng chậm không làm màn hình trống). */
    public void refresh() {
        next = null;
        hasMore = true;
        busy = false;
        request++;
        replacing = true;
        loadMore();
    }

    /** Đổi bộ lọc: nội dung cũ không còn đúng nên xóa ngay. */
    private void reset() {
        refresh();
        loading.setValue(Resource.loading());
        posts.setValue(new ArrayList<>());
    }

    public void loadMore() {
        if (busy || !hasMore) return;
        busy = true;
        int id = request;
        loading.setValue(Resource.loading());
        if (mode == Mode.MINE) {
            int offset = replacing || posts.getValue() == null ? 0 : posts.getValue().size();
            repo.mine(mineStatus, offset, r -> {
                if (id != request) return;
                busy = false;
                if (r.error != null) { replacing = false; loading.setValue(Resource.error(r.error)); return; }
                List<Post> got = r.data == null ? new ArrayList<>() : r.data.items;
                hasMore = got.size() >= 20;
                append(got);
            });
            return;
        }
        if (mode == Mode.SAVED) repo.saved(next, r -> onPage(id, r));
        else if (mode == Mode.AUTHOR) repo.author(authorId, next, r -> onPage(id, r));
        else repo.feed(topic, next, r -> onPage(id, r));
    }

    private void onPage(int id, Resource<? extends CommunityModels.FeedPage> r) {
        if (id != request) return;
        busy = false;
        if (r.error != null) { replacing = false; loading.setValue(Resource.error(r.error)); return; }
        CommunityModels.FeedPage page = r.data;
        if (page == null) { hasMore = false; append(new ArrayList<>()); return; }
        if (page instanceof CommunityModels.AuthorPage) author.setValue(((CommunityModels.AuthorPage) page).author);
        next = page.next;
        hasMore = page.items.size() >= 20 && next != null;
        append(page.items);
    }

    private void append(List<Post> got) {
        List<Post> all = new ArrayList<>(replacing || posts.getValue() == null ? new ArrayList<>() : posts.getValue());
        replacing = false;
        all.addAll(got);
        loading.setValue(Resource.success(true));   // trước posts: màn hình dựa vào trạng thái tải để hiện dòng "trống"
        posts.setValue(all);
    }

    private void replace(Post p) {
        List<Post> all = new ArrayList<>(posts.getValue() == null ? new ArrayList<>() : posts.getValue());
        for (int i = 0; i < all.size(); i++) if (all.get(i).id == p.id) all.set(i, p);
        posts.setValue(all);
    }

    private void remove(long id) {
        List<Post> all = new ArrayList<>(posts.getValue() == null ? new ArrayList<>() : posts.getValue());
        all.removeIf(p -> p.id == id);
        posts.setValue(all);
    }

    /** Bài vừa sửa/xem chi tiết: thay trên danh sách mà không tải lại cả trang. */
    public void updated(Post p) { replace(p); }

    public void toggleLike(Post p) {
        boolean on = !p.liked;
        Post copy = copy(p);
        copy.liked = on;
        copy.likeCount = Math.max(0, p.likeCount + (on ? 1 : -1));
        replace(copy);
        repo.like(p.id, on, r -> {
            if (r.error != null) { replace(p); error.setValue(new Event<>(r.error)); return; }
            if (r.data != null) { Post fixed = copy(copy); fixed.likeCount = r.data.likeCount; replace(fixed); }
        });
    }

    public void toggleSave(Post p) {
        boolean on = !p.saved;
        Post copy = copy(p);
        copy.saved = on;
        if (mode == Mode.SAVED && !on) remove(p.id); else replace(copy);
        repo.save(p.id, on, r -> {
            if (r.error != null) { if (mode == Mode.SAVED) refresh(); else replace(p); error.setValue(new Event<>(r.error)); }
            else message.setValue(new Event<>(on ? "saved" : "unsaved"));
        });
    }

    public void delete(Post p) {
        repo.delete(p.id, r -> {
            if (r.error != null) error.setValue(new Event<>(r.error));
            else { remove(p.id); message.setValue(new Event<>("deleted")); }
        });
    }

    public void block(String userId, boolean on) {
        repo.block(userId, on, r -> {
            if (r.error != null) { error.setValue(new Event<>(r.error)); return; }
            message.setValue(new Event<>(on ? "blocked" : "unblocked"));
            if (mode == Mode.AUTHOR) refresh();
            else if (on) {
                List<Post> all = new ArrayList<>(posts.getValue() == null ? new ArrayList<>() : posts.getValue());
                all.removeIf(p -> userId.equals(p.authorId));
                posts.setValue(all);
            }
        });
    }

    public void report(String type, String targetId, String reason, @Nullable String detail) {
        repo.report(type, targetId, reason, detail, r -> result(r, "reported"));
    }

    public void appeal(String type, long targetId, String reason) {
        repo.appeal(type, targetId, reason, r -> {
            result(r, "appealed");
            if (r.error == null) { if (mode == Mode.MINE) refresh(); if ("restriction".equals(type)) loadStatus(); }
        });
    }

    private void result(Resource<JsonObject> r, String ok) {
        if (r.error != null) error.setValue(new Event<>(r.error));
        else message.setValue(new Event<>(ok));
    }

    static Post copy(Post p) {
        return com.example.nutrisnap.data.remote.ApiClient.GSON.fromJson(
                com.example.nutrisnap.data.remote.ApiClient.GSON.toJson(p), Post.class);
    }
}
