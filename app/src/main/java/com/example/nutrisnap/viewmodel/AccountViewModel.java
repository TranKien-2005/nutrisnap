package com.example.nutrisnap.viewmodel;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.repository.AccountRepository;
import com.example.nutrisnap.utils.Event;
import com.example.nutrisnap.utils.Resource;
import com.google.gson.JsonObject;

import okhttp3.ResponseBody;

/** Trạng thái màn Thông báo và Cài đặt. */
public class AccountViewModel extends ViewModel {
    private final AccountRepository repository;
    private final MutableLiveData<Resource<JsonObject>> notifications = new MutableLiveData<>();
    private final MutableLiveData<Resource<JsonObject>> streak = new MutableLiveData<>();
    private final MutableLiveData<Event<Resource<ResponseBody>>> exported = new MutableLiveData<>();
    private final MutableLiveData<Event<Resource<JsonObject>>> deleted = new MutableLiveData<>();
    private boolean deleting;

    public AccountViewModel() { this(ServiceLocator.account()); }
    public AccountViewModel(AccountRepository repository) { this.repository = repository; }

    public LiveData<Resource<JsonObject>> notifications() { return notifications; }
    public LiveData<Event<Resource<ResponseBody>>> exported() { return exported; }
    public LiveData<Event<Resource<JsonObject>>> deleted() { return deleted; }

    public void loadNotifications() {
        notifications.setValue(Resource.loading(notifications.getValue() == null ? null : notifications.getValue().data));
        repository.notifications(notifications::setValue);
    }

    public void markRead(long id) {
        repository.markRead(id, r -> { if (r.status == Resource.Status.SUCCESS) loadNotifications(); });
    }

    public LiveData<Resource<JsonObject>> streak() { return streak; }

    public void loadStreak() {
        streak.setValue(Resource.loading(streak.getValue() == null ? null : streak.getValue().data));
        repository.streak(streak::setValue);
    }

    public void export() {
        repository.export(r -> exported.setValue(new Event<>(r)));
    }

    /** Không gửi hai lần khi bấm liên tiếp; lần đầu thành công thì tài khoản đã mất. */
    public void delete(String password) {
        if (deleting) return;
        deleting = true;
        repository.deleteAccount(password, r -> { deleting = false; deleted.setValue(new Event<>(r)); });
    }
}
