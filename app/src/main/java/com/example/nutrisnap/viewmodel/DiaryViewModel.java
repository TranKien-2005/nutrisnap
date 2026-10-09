package com.example.nutrisnap.viewmodel;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.Transformations;
import androidx.lifecycle.ViewModel;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.MealChanges;
import com.example.nutrisnap.data.model.MealModels.MealListResponse;
import com.example.nutrisnap.utils.DateUtils;
import com.example.nutrisnap.utils.Resource;

import java.time.LocalDate;

/**
 * Nhật ký theo ngày (U10). Ngày đang xem lưu trong SavedStateHandle (dạng yyyy-MM-dd) nên giữ nguyên
 * khi xoay màn hình, chuyển tab, hoặc app bị hệ thống tắt ngầm.
 * Tổng ngày hiển thị là `totals` do backend cộng (bằng /stats/daily), app không tự cộng.
 */
public class DiaryViewModel extends ViewModel {

    private static final String KEY_DATE = "diary_date";

    private final SavedStateHandle saved;
    private final MutableLiveData<Resource<MealListResponse>> meals = new MutableLiveData<>();
    private long loadedVersion = -1;
    @Nullable private LocalDate loadedDate;
    private int requestId = 0;

    public DiaryViewModel(@NonNull SavedStateHandle saved) {
        this.saved = saved;
        if (!saved.contains(KEY_DATE)) saved.set(KEY_DATE, DateUtils.toApi(DateUtils.today()));
    }

    public LiveData<LocalDate> date() {
        return Transformations.map(saved.<String>getLiveData(KEY_DATE), DateUtils::fromApi);
    }

    public LiveData<Resource<MealListResponse>> meals() { return meals; }

    @NonNull
    public LocalDate currentDate() {
        String s = saved.get(KEY_DATE);
        return s != null ? DateUtils.fromApi(s) : DateUtils.today();
    }

    public boolean canGoNext() {
        return currentDate().isBefore(DateUtils.today());
    }

    public void setDate(@NonNull LocalDate day) {
        if (day.isAfter(DateUtils.today())) day = DateUtils.today();   // không xem ngày tương lai
        if (day.equals(currentDate()) && meals.getValue() != null) return;
        saved.set(KEY_DATE, DateUtils.toApi(day));
        load();
    }

    public void previousDay() { setDate(currentDate().minusDays(1)); }

    public void nextDay() { if (canGoNext()) setDate(currentDate().plusDays(1)); }

    /** Chỉ gọi mạng khi dữ liệu đang hiển thị đã cũ (bữa ăn vừa đổi, hoặc chưa tải ngày này). */
    public void refreshIfStale() {
        Resource<MealListResponse> cur = meals.getValue();
        if (cur != null && cur.isLoading()) return;
        boolean fresh = cur != null && cur.status == Resource.Status.SUCCESS
                && loadedVersion == MealChanges.current() && currentDate().equals(loadedDate);
        if (!fresh) load();
    }

    public void refresh() {
        load();
    }

    private void load() {
        final int myId = ++requestId;
        final LocalDate day = currentDate();
        final long version = MealChanges.current();
        Resource<MealListResponse> cur = meals.getValue();
        // Cùng ngày: giữ danh sách cũ khi tải lại; ngày khác: xóa để không hiện nhầm bữa của ngày trước
        final MealListResponse old = cur != null && day.equals(loadedDate) ? cur.data : null;
        meals.setValue(Resource.loading(old));
        ServiceLocator.meals().mealsOfDay(DateUtils.toApi(day), r -> {
            if (myId != requestId) return;     // người dùng đã chuyển sang ngày khác: bỏ kết quả cũ
            if (r.status == Resource.Status.SUCCESS) {
                loadedVersion = version;
                loadedDate = day;
                meals.setValue(r);
            } else if (r.error != null) {
                meals.setValue(Resource.error(r.error, old));
            }
        });
    }
}
