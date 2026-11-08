package com.example.nutrisnap.viewmodel.admin;

import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.remote.admin.AdminMemory;
import com.example.nutrisnap.data.remote.admin.AdminRepository;
import com.example.nutrisnap.utils.Event;
import com.example.nutrisnap.utils.Resource;
import com.google.gson.JsonObject;

import java.util.HashMap;
import java.util.Map;

/** Quản trị cộng đồng: thẻ đang mở, bộ lọc, trang dữ liệu. Chỉ ở RAM và bị xóa cùng phiên quản trị. */
public class AdminCommunityViewModel extends ViewModel {
    private final AdminRepository repository;
    public String tab = "overview";
    public String status = "";
    public String query = "";
    public int offset;
    public boolean writing;
    public final MutableLiveData<Resource<JsonObject>> page = new MutableLiveData<>();
    public final MutableLiveData<Event<Resource<JsonObject>>> mutation = new MutableLiveData<>();
    private int request;
    private final Runnable cleaner = () -> {
        request++; cancelAll();
        page.postValue(null); mutation.postValue(null);
        status = ""; query = ""; offset = 0; writing = false;
    };

    private void cancelAll() { repository.cancel(); }
    public AdminCommunityViewModel() { this(ServiceLocator.admin()); }
    public AdminCommunityViewModel(AdminRepository repository) { this.repository = repository; AdminMemory.register(cleaner); }

    /** Bộ lọc mặc định khi chuyển thẻ: việc đang chờ trước. */
    public void open(String tab) {
        this.tab = tab;
        offset = 0;
        query = "";
        status = "reports".equals(tab) || "appeals".equals(tab) ? "open" : "";
        load();
    }

    public void load() {
        int id = ++request;
        page.setValue(Resource.loading());
        Map<String, String> q = new HashMap<>();
        String path = tab;
        switch (tab) {
            case "posts": case "comments":
                q.put("page_size", "20"); q.put("offset", String.valueOf(offset));
                if (!status.isEmpty()) q.put("status", status);
                if (!query.trim().isEmpty()) q.put("q", query.trim());
                break;
            case "reports": case "appeals":
                q.put("page_size", "20"); q.put("offset", String.valueOf(offset));
                if (!status.isEmpty()) q.put("status", status);
                break;
            case "restrictions":
                q.put("page_size", "20"); q.put("offset", String.valueOf(offset));
                if ("active".equals(status)) q.put("active", "true");
                break;
            case "ai": q.put("days", status.isEmpty() ? "7" : status); break;
            default:
        }
        repository.execute(repository.api.communityGet(path, q), r -> { if (id == request) page.setValue(r); });
    }

    /** Không tự gửi lại thao tác ghi; thành công mới tải lại thẻ hiện tại. */
    public void post(String path, JsonObject body) {
        if (writing) return;
        writing = true;
        repository.execute(repository.api.communityPost(path, body), this::done);
    }

    public void put(String path, JsonObject body) {
        if (writing) return;
        writing = true;
        repository.execute(repository.api.communityPut(path, body), this::done);
    }

    private void done(Resource<JsonObject> r) {
        writing = false;
        mutation.setValue(new Event<>(r));
        if (r.status == Resource.Status.SUCCESS) load();
    }
}
