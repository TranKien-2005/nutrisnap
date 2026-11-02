package com.example.nutrisnap.viewmodel.admin;

import androidx.lifecycle.*;
import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.remote.*;
import com.example.nutrisnap.data.remote.admin.*;
import com.example.nutrisnap.utils.*;
import com.google.gson.*;
import java.time.*;
import java.util.*;
import okhttp3.*;
import retrofit2.Call;

/** Bộ lọc, trang và kết quả chỉ sống trong ViewModel; xoay giữ được, logout xóa hết. */
public class AdminListViewModel extends ViewModel {
    public static final int MAX_CSV_BYTES = 2 * 1024 * 1024;
    public static final int MAX_CSV_ROWS = 1000;
    private final AdminRepository repository;
    public String section = "dashboard", query = "", filter = "", category = "", deleted = "false";
    public String actor = "", entity = "", from = "", to = "";
    public int offset, days = 7;
    public final MutableLiveData<Resource<JsonObject>> page = new MutableLiveData<>();
    public final MutableLiveData<Resource<JsonObject>> detail = new MutableLiveData<>();
    public final MutableLiveData<Resource<JsonObject>> preview = new MutableLiveData<>();
    public final MutableLiveData<Event<Resource<JsonObject>>> mutation = new MutableLiveData<>();
    /** Số việc đang chờ ở từng mục Đợt 2/hỗ trợ, đọc từ trường total của API danh sách sẵn có. */
    public final MutableLiveData<Map<String,Resource<Integer>>> pending = new MutableLiveData<>();
    public boolean writing, readingCsv;
    public String previewQuery = "", previewFilter = "all";
    /** Bảng bộ lọc đang mở (chỉ là trạng thái hiển thị, giữ khi xoay màn hình). */
    public boolean filtersOpen;
    public String selectedUserId = "";
    private String commitKey;
    private long previewExpires;
    private int request, detailRequest, previewRequest, pendingRequest;
    private final Runnable cleaner = () -> {
        request++; detailRequest++; previewRequest++; pendingRequest++; repositoryCancel();
        page.postValue(null); detail.postValue(null); preview.postValue(null); mutation.postValue(null); pending.postValue(null);
        query = filter = category = actor = entity = from = to = previewQuery = "";
        selectedUserId = "";
        commitKey = null; writing = readingCsv = false;
    };
    public AdminListViewModel() { this(ServiceLocator.admin()); }
    public AdminListViewModel(AdminRepository repository) { this.repository = repository; AdminMemory.register(cleaner); }
    private void repositoryCancel() { repository.cancel(); }
    public void select(String value) {
        if (!section.equals(value)) {
            section = value; offset = 0; query = filter = category = "";
            // Đưa trang về loading trước khi xóa chi tiết: observer không được vẽ dữ liệu của mục cũ.
            load(); detail.setValue(null); return;
        }
        load();
    }
    public void load() {
        int id = ++request;
        if (section.equals("more")) { page.setValue(null); return; }  // Chỉ là danh sách lối vào, không gọi mạng.
        page.setValue(Resource.loading());
        ApiCall.Listener<JsonObject> listener = r -> { if (id == request) page.setValue(r); };
        if (section.equals("dashboard")) {
            LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
            repository.execute(repository.api.overview(today.minusDays(days-1).toString(), today.toString()), listener);
            return;
        }
        Map<String,String> filters = new HashMap<>();
        filters.put("offset", String.valueOf(offset)); filters.put("page_size", "20");
        if (section.equals("audit-logs")) {
            put(filters, "action", query); put(filters, "actor_id", actor); put(filters, "entity", entity);
            put(filters, "from", from); put(filters, "to", to);
        } else {
            put(filters,"q",query);
            if (section.equals("foods")) {
                put(filters,"status",filter); put(filters,"category",category); filters.put("is_deleted",deleted);
            } else {
                put(filters,"role",filter); put(filters,"is_locked",category);
            }
        }
        repository.execute(repository.api.list(section, filters), listener);
    }
    /** sections: các mục vai trò hiện tại được mở (Access.moreSections); mục khác không gọi mạng. */
    public void loadPending(List<String> sections) {
        int id = ++pendingRequest;
        List<String> keys = new ArrayList<>();
        for (String k : new String[]{"tickets", "suggestions", "feedback", "chat"}) if (sections.contains(k)) keys.add(k);
        Map<String,Resource<Integer>> state = new LinkedHashMap<>();
        for (String key : keys) state.put(key, Resource.loading());
        pending.setValue(keys.isEmpty() ? null : state);
        for (String key : keys) {
            repository.execute(pendingCall(key), r -> {
                if (id != pendingRequest) return;
                Map<String,Resource<Integer>> now = pending.getValue() == null ? new LinkedHashMap<>() : new LinkedHashMap<>(pending.getValue());
                JsonElement total = r.data == null ? null : r.data.get("total");
                now.put(key, r.error != null ? Resource.error(r.error)
                        : total != null && total.isJsonPrimitive() ? Resource.success(total.getAsInt())
                        : Resource.error(new ApiError(ApiError.Kind.HTTP, 0, null, "")));
                pending.setValue(now);
            });
        }
    }
    /** Chỉ lấy 1 dòng: cần trường total, không cần nội dung. */
    private Call<JsonObject> pendingCall(String key) {
        switch (key) {
            case "tickets": return repository.api.tickets("open", 1, 0);
            case "suggestions": return repository.api.suggestions(1, 0);
            case "feedback": return repository.api.feedback("pending", 1, 0);
            default: return repository.api.chatReported(false, 1, 0);
        }
    }
    private static void put(Map<String,String> m, String k, String v) { if (!v.trim().isEmpty()) m.put(k,v.trim()); }
    public void user(String id) {
        selectedUserId = id;
        int n = ++detailRequest; detail.setValue(Resource.loading());
        repository.execute(repository.api.user(id), r -> { if (n == detailRequest) detail.setValue(r); });
    }
    public void write(Call<JsonObject> call) {
        if (writing) return;
        writing = true;
        repository.execute(call, r -> {
            writing = false;
            mutation.setValue(new Event<>(r));
            if (r.status == Resource.Status.SUCCESS) { detail.setValue(null); load(); }
        });
    }
    public AdminApi api() { return repository.api; }
    public void clearPreview() { ++previewRequest; preview.setValue(null); commitKey = null; previewExpires = 0; }
    public void csv(byte[] bytes) {
        readingCsv = false;
        clearPreview();
        int id = ++previewRequest;
        preview.setValue(Resource.loading());
        if (bytes.length > MAX_CSV_BYTES) {
            preview.setValue(Resource.error(new ApiError(ApiError.Kind.HTTP,413,"CSV_TOO_LARGE","CSV tối đa 2 MiB"))); return;
        }
        MultipartBody.Part part = MultipartBody.Part.createFormData("file", "foods.csv",
                RequestBody.create(MediaType.parse("text/csv"), bytes));
        repository.execute(repository.api.preview(part), r -> {
            if (id != previewRequest) return;
            if (r.data != null && AdminModels.rows(r.data,"rows").size() > MAX_CSV_ROWS) {
                preview.setValue(Resource.error(new ApiError(ApiError.Kind.HTTP,422,"CSV_TOO_MANY_ROWS","CSV tối đa 1.000 dòng"))); return;
            }
            if (r.data != null && AdminModels.canCommit(r.data)) {
                commitKey = UUID.randomUUID().toString();
                previewExpires = System.nanoTime() + 900_000_000_000L;
            }
            preview.setValue(r);
        });
    }
    public boolean canCommit() {
        Resource<JsonObject> r = preview.getValue();
        return !writing && commitKey != null && System.nanoTime() < previewExpires && r != null
                && r.status == Resource.Status.SUCCESS && AdminModels.canCommit(r.data);
    }
    public void commit() {
        if (!canCommit()) return;
        JsonObject body = new JsonObject();
        body.addProperty("preview_token", preview.getValue().data.get("preview_token").getAsString());
        body.addProperty("idempotency_key", commitKey);
        writing = true;
        repository.execute(repository.api.commit(body), r -> {
            writing = false;
            if (r.status == Resource.Status.SUCCESS) { clearPreview(); load(); }
            // Giữ cùng khóa khi lỗi mạng để thử lại không ghi hai lần.
            mutation.setValue(new Event<>(r));
        });
    }
    @Override protected void onCleared() { request++; detailRequest++; previewRequest++; pendingRequest++; AdminMemory.remove(cleaner); }
}
