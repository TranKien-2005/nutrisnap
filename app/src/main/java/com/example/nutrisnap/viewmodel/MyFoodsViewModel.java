package com.example.nutrisnap.viewmodel;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.ViewModel;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.model.MealModels.MyFood;
import com.example.nutrisnap.data.model.MealModels.SuggestIn;
import com.example.nutrisnap.utils.Event;
import com.example.nutrisnap.utils.Resource;

import java.util.List;

/** "Món của tôi" (U09): món riêng + đề xuất kèm trạng thái; xóa; gửi đề xuất cho quản trị viên. */
public class MyFoodsViewModel extends ViewModel {

    private static final String KEY_KIND = "kind";      // all | custom | suggestion

    private final SavedStateHandle saved;
    private final MutableLiveData<Resource<List<MyFood>>> foods = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> message = new MutableLiveData<>();
    private int requestId = 0;

    public MyFoodsViewModel(@NonNull SavedStateHandle saved) {
        this.saved = saved;
    }

    public LiveData<Resource<List<MyFood>>> foods() { return foods; }
    public LiveData<Event<String>> message() { return message; }

    @NonNull
    public String kind() {
        String k = saved.get(KEY_KIND);
        return k != null ? k : "all";
    }

    public void setKind(@NonNull String kind) {
        if (kind.equals(kind()) && foods.getValue() != null) return;
        saved.set(KEY_KIND, kind);
        load();
    }

    /** Lần đầu mở màn hình (xoay màn hình thì đã có dữ liệu, không gọi lại). */
    public void loadIfNeeded() {
        if (foods.getValue() == null) load();
    }

    public void load() {
        final int myId = ++requestId;
        Resource<List<MyFood>> cur = foods.getValue();
        foods.setValue(Resource.loading(cur != null ? cur.data : null));
        ServiceLocator.foods().myFoods(kind(), r -> {
            if (myId == requestId) foods.setValue(r);
        });
    }

    public void delete(long id) {
        ServiceLocator.foods().delete(id, r -> {
            if (r.status == Resource.Status.SUCCESS) {
                message.setValue(new Event<>("Đã xóa món"));
                load();
            } else if (r.error != null) {
                message.setValue(new Event<>(r.error.message));
            }
        });
    }

    public void suggest(long id, @Nullable String sourceRef) {
        SuggestIn body = new SuggestIn();
        body.fromFoodId = id;
        body.sourceRef = sourceRef == null || sourceRef.trim().isEmpty() ? null : sourceRef.trim();
        ServiceLocator.foods().suggest(body, r -> {
            if (r.status == Resource.Status.SUCCESS) {
                message.setValue(new Event<>("Đã gửi đề xuất, chờ quản trị viên duyệt"));
                load();
            } else if (r.error != null) {
                message.setValue(new Event<>(r.error.message));
            }
        });
    }
}
