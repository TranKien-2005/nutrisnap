package com.example.nutrisnap.viewmodel;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.ViewModel;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.BodyChanges;
import com.example.nutrisnap.data.model.StatsModels.WeightIn;
import com.example.nutrisnap.data.model.StatsModels.WeightRange;
import com.example.nutrisnap.data.model.StatsModels.WeightSaved;
import com.example.nutrisnap.data.remote.ApiCall;
import com.example.nutrisnap.utils.DateUtils;
import com.example.nutrisnap.utils.Event;
import com.example.nutrisnap.utils.Resource;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Cân nặng (U14): ghi / sửa / xóa, biểu đồ 30 hoặc 90 ngày.
 * - Backend báo chênh bất thường (409 WEIGHT_UNUSUAL) -> sự kiện askConfirm để màn hình hỏi "có nhập nhầm không?".
 * - Backend gợi ý tính lại mục tiêu -> sự kiện suggestion; CHỈ gọi recalculate khi người dùng bấm đồng ý.
 */
public class WeightViewModel extends ViewModel {

    private static final String KEY_DAYS = "weight_days";

    /** Lần ghi đang chờ người dùng xác nhận vì chênh bất thường. */
    public static final class Pending {
        @Nullable public final Long editId;
        public final double kg;
        @NonNull public final LocalDate date;
        @NonNull public final String reason;

        Pending(@Nullable Long editId, double kg, @NonNull LocalDate date, @NonNull String reason) {
            this.editId = editId;
            this.kg = kg;
            this.date = date;
            this.reason = reason;
        }
    }

    private final SavedStateHandle saved;
    private final MutableLiveData<Resource<WeightRange>> range = new MutableLiveData<>();
    private final MutableLiveData<Boolean> saving = new MutableLiveData<>(false);
    private final MutableLiveData<Event<Pending>> askConfirm = new MutableLiveData<>();
    private final MutableLiveData<Event<WeightSaved>> savedEvent = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> message = new MutableLiveData<>();

    public WeightViewModel(@NonNull SavedStateHandle saved) {
        this.saved = saved;
        if (!saved.contains(KEY_DAYS)) saved.set(KEY_DAYS, 30);
    }

    public LiveData<Resource<WeightRange>> range() { return range; }
    public LiveData<Boolean> saving() { return saving; }
    public LiveData<Event<Pending>> askConfirm() { return askConfirm; }
    public LiveData<Event<WeightSaved>> saved() { return savedEvent; }
    public LiveData<Event<String>> message() { return message; }

    public int days() {
        Integer d = saved.get(KEY_DAYS);
        return d != null ? d : 30;
    }

    public void setDays(int days) {
        if (days == days() && range.getValue() != null) return;
        saved.set(KEY_DAYS, days);
        load();
    }

    public void loadIfNeeded() {
        if (range.getValue() == null) load();
    }

    public void load() {
        LocalDate today = DateUtils.today();
        Resource<WeightRange> cur = range.getValue();
        range.setValue(Resource.loading(cur != null ? cur.data : null));
        ServiceLocator.stats().weightRange(DateUtils.toApi(today.minusDays(days() - 1)), DateUtils.toApi(today), range::setValue);
    }

    /** editId null = ghi mới. confirmed = người dùng đã xác nhận số chênh bất thường là đúng. */
    public void save(@Nullable Long editId, double kg, @NonNull LocalDate date, boolean confirmed) {
        if (Boolean.TRUE.equals(saving.getValue())) return;     // chặn bấm Lưu 2 lần
        if (kg < 25 || kg > 300) {
            message.setValue(new Event<>("Cân nặng từ 25 đến 300 kg"));
            return;
        }
        WeightIn in = new WeightIn();
        in.weightKg = kg;
        in.confirmUnusual = confirmed;
        // Ngày hôm nay: để backend lấy giờ hiện tại; ngày cũ: 07:00 sáng ngày đó (giờ Việt Nam)
        in.loggedAt = date.equals(DateUtils.today()) ? null : DateUtils.toIso(date, LocalTime.of(7, 0));
        saving.setValue(true);
        ApiCall.Listener<WeightSaved> cb = r -> {
            saving.setValue(false);
            if (r.status == Resource.Status.SUCCESS && r.data != null) {
                BodyChanges.notifyChanged();
                savedEvent.setValue(new Event<>(r.data));
                load();
            } else if (r.error != null && r.error.is("WEIGHT_UNUSUAL")) {
                askConfirm.setValue(new Event<>(new Pending(editId, kg, date, r.error.message)));
            } else if (r.error != null) {
                message.setValue(new Event<>(r.error.message));
            }
        };
        if (editId == null) ServiceLocator.stats().addWeight(in, cb);
        else ServiceLocator.stats().updateWeight(editId, in, cb);
    }

    public void delete(long id) {
        ServiceLocator.stats().deleteWeight(id, r -> {
            if (r.status == Resource.Status.SUCCESS) {
                BodyChanges.notifyChanged();
                message.setValue(new Event<>("Đã xóa lần ghi"));
                load();
            } else if (r.error != null) {
                message.setValue(new Event<>(r.error.message));
            }
        });
    }

    /** CHỈ gọi sau khi người dùng bấm đồng ý ở hộp thoại gợi ý. */
    public void recalculateGoal() {
        ServiceLocator.stats().recalculateGoal(r -> {
            if (r.status == Resource.Status.SUCCESS && r.data != null && r.data.goal != null) {
                message.setValue(new Event<>("Đã cập nhật mục tiêu: " + Math.round(r.data.goal.dailyKcal) + " kcal/ngày"));
                BodyChanges.notifyChanged();     // trang chủ / thống kê tải lại mục tiêu mới
            } else if (r.error != null) {
                message.setValue(new Event<>(r.error.message));
            }
        });
    }

}
