package com.example.nutrisnap.viewmodel.admin;

import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.remote.ApiCall;
import com.example.nutrisnap.data.remote.admin.*;
import com.example.nutrisnap.utils.Event;
import com.example.nutrisnap.utils.Resource;
import com.google.gson.JsonObject;
import java.time.LocalDate;
import java.time.ZoneId;
import okhttp3.ResponseBody;
import retrofit2.Call;

/** Trạng thái các mục Đợt 2. Dữ liệu chỉ ở RAM và bị xóa cùng phiên quản trị. */
public class AdminSectionViewModel extends ViewModel {
    private final AdminRepository repository;
    public String section = "", status = "pending", group = "week";
    public int offset, days = 30;
    public boolean includeReviewed, writing;
    public final MutableLiveData<Resource<JsonObject>> page = new MutableLiveData<>();
    public final MutableLiveData<Resource<JsonObject>> prompts = new MutableLiveData<>();
    public final MutableLiveData<Event<Resource<JsonObject>>> mutation = new MutableLiveData<>();
    /** Yêu cầu hỗ trợ đang mở (A14); 0: đang xem danh sách. Bản nháp trả lời giữ khi xoay màn hình. */
    public final MutableLiveData<Resource<JsonObject>> ticket = new MutableLiveData<>();
    public long ticketId;
    public String replyDraft = "";
    private int request, ticketRequest;
    private final Runnable cleaner = () -> {
        request++; ticketRequest++; repositoryCancel();
        page.postValue(null); prompts.postValue(null); mutation.postValue(null); ticket.postValue(null);
        ticketId = 0; replyDraft = ""; writing = false;
    };
    public AdminSectionViewModel() { this(ServiceLocator.admin()); }
    public AdminSectionViewModel(AdminRepository repository) { this.repository = repository; AdminMemory.register(cleaner); }
    private void repositoryCancel() { repository.cancel(); }
    public AdminApi api() { return repository.api; }
    public <T> void execute(Call<T> call, ApiCall.Listener<T> listener) { repository.execute(call, listener); }
    public String from() { return LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).minusDays(days - 1).toString(); }
    public String to() { return LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).toString(); }
    public void load() {
        int id = ++request;
        page.setValue(Resource.loading());
        ApiCall.Listener<JsonObject> listener = r -> { if (id == request) page.setValue(r); };
        switch (section) {
            case "tickets": repository.execute(repository.api.tickets(status, 20, offset), listener); break;
            case "suggestions": repository.execute(repository.api.suggestions(20, offset), listener); break;
            case "feedback": repository.execute(repository.api.feedback(status, 20, offset), listener); break;
            case "ai": repository.execute(repository.api.aiUsage(from(), to()), listener); break;
            case "chat": repository.execute(repository.api.chatReported(includeReviewed, 20, offset), listener); break;
            case "settings":
                repository.execute(repository.api.settings(), listener);
                repository.execute(repository.api.prompts(), r -> { if (id == request) prompts.setValue(r); });
                break;
            default: repository.execute(repository.api.reports(from(), to(), group), listener);
        }
    }
    public void openTicket(long id) {
        ticketId = id;
        int n = ++ticketRequest;
        ticket.setValue(Resource.loading());
        repository.execute(repository.api.ticket(id), r -> { if (n == ticketRequest) ticket.setValue(r); });
    }
    public void closeTicket() { ticketRequest++; ticketId = 0; replyDraft = ""; ticket.setValue(null); }
    /** Không tự gửi lại thao tác ghi; thành công mới tải lại danh sách (và yêu cầu đang mở). */
    public void write(Call<JsonObject> call) { write(call, false); }
    /** clearDraft: xóa bản nháp trả lời khi gửi thành công (lỗi thì giữ để gửi lại). */
    public void write(Call<JsonObject> call, boolean clearDraft) {
        if (writing) return;
        writing = true;
        repository.execute(call, r -> {
            writing = false;
            if (r.status == Resource.Status.SUCCESS && clearDraft) replyDraft = "";
            mutation.setValue(new Event<>(r));
            if (r.status == Resource.Status.SUCCESS) { load(); if (ticketId != 0) openTicket(ticketId); }
        });
    }
    public Call<ResponseBody> exportCall() {
        return section.equals("feedback") ? repository.api.exportTraining() : repository.api.exportReport(from(), to(), group);
    }
    @Override protected void onCleared() { request++; ticketRequest++; AdminMemory.remove(cleaner); }
}
