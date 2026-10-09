package com.example.nutrisnap.viewmodel;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.MealChanges;
import com.example.nutrisnap.data.model.MealModels.MealCopy;
import com.example.nutrisnap.utils.DateUtils;
import com.example.nutrisnap.utils.Event;
import com.example.nutrisnap.utils.Resource;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Xóa và sao chép bữa ăn (U10), dùng chung cho trang chủ và nhật ký (phạm vi Activity khung chính).
 * Thành công -> MealChanges.notifyChanged(): cả trang chủ và nhật ký tự tải lại số liệu từ backend.
 */
public class MealActionsViewModel extends ViewModel {

    private final MutableLiveData<Boolean> busy = new MutableLiveData<>(false);
    private final MutableLiveData<Event<String>> message = new MutableLiveData<>();

    public LiveData<Boolean> busy() { return busy; }
    public LiveData<Event<String>> message() { return message; }

    public void delete(long mealId) {
        if (isBusy()) return;
        busy.setValue(true);
        ServiceLocator.meals().deleteMeal(mealId, r -> {
            busy.setValue(false);
            if (r.status == Resource.Status.SUCCESS) {
                MealChanges.notifyChanged();
                message.setValue(new Event<>("Đã xóa bữa ăn"));
            } else if (r.error != null) {
                message.setValue(new Event<>(r.error.message));
            }
        });
    }

    /** Sao chép sang ngày / giờ khác (giờ Việt Nam). Backend tính lại theo số liệu hiện tại. */
    public void copy(long mealId, @NonNull LocalDate day, @NonNull LocalTime time, @Nullable String mealType) {
        if (isBusy()) return;
        if (DateUtils.toEpochMillis(day, time) > System.currentTimeMillis() + 60_000) {
            message.setValue(new Event<>("Không sao chép sang thời điểm ở tương lai"));
            return;
        }
        MealCopy body = new MealCopy();
        body.eatenAt = DateUtils.toIso(day, time);
        body.mealType = mealType;
        busy.setValue(true);
        ServiceLocator.meals().copyMeal(mealId, body, r -> {
            busy.setValue(false);
            if (r.status == Resource.Status.SUCCESS) {
                MealChanges.notifyChanged();
                message.setValue(new Event<>("Đã sao chép sang " + DateUtils.dayLabel(day, DateUtils.today())));
            } else if (r.error != null) {
                message.setValue(new Event<>(r.error.message));
            }
        });
    }

    private boolean isBusy() {
        return Boolean.TRUE.equals(busy.getValue());
    }
}
