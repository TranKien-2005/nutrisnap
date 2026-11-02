package com.example.nutrisnap.viewmodel;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.repository.SupportRepository;
import com.example.nutrisnap.utils.Event;
import com.example.nutrisnap.utils.Resource;
import com.google.gson.JsonObject;

/** Trạng thái màn Hỗ trợ. Không tự gửi lại khi lỗi để tránh tạo trùng yêu cầu. */
public class SupportViewModel extends ViewModel {
    private final SupportRepository repository;
    private final MutableLiveData<Resource<JsonObject>> tickets = new MutableLiveData<>();
    private final MutableLiveData<Resource<JsonObject>> thread = new MutableLiveData<>();
    private final MutableLiveData<Event<Resource<JsonObject>>> created = new MutableLiveData<>();
    private final MutableLiveData<Event<Resource<JsonObject>>> sent = new MutableLiveData<>();
    private boolean sending;

    public SupportViewModel() { this(ServiceLocator.support()); }
    public SupportViewModel(SupportRepository repository) { this.repository = repository; }

    public LiveData<Resource<JsonObject>> tickets() { return tickets; }
    public LiveData<Resource<JsonObject>> thread() { return thread; }
    public LiveData<Event<Resource<JsonObject>>> created() { return created; }
    public LiveData<Event<Resource<JsonObject>>> sent() { return sent; }

    public void loadTickets() {
        tickets.setValue(Resource.loading(tickets.getValue() == null ? null : tickets.getValue().data));
        repository.tickets(tickets::setValue);
    }

    public void loadThread(long id) {
        thread.setValue(Resource.loading(thread.getValue() == null ? null : thread.getValue().data));
        repository.detail(id, thread::setValue);
    }

    public void create(String type, String content) {
        if (sending) return;
        sending = true;
        repository.create(type, content, r -> {
            sending = false;
            created.setValue(new Event<>(r));
        });
    }

    public void send(long id, String content) {
        if (sending) return;
        sending = true;
        repository.send(id, content, r -> {
            sending = false;
            sent.setValue(new Event<>(r));
            if (r.status == Resource.Status.SUCCESS) loadThread(id);
        });
    }
}
