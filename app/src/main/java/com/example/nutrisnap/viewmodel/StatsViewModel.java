package com.example.nutrisnap.viewmodel;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.ViewModel;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.BodyChanges;
import com.example.nutrisnap.data.MealChanges;
import com.example.nutrisnap.data.model.StatsModels.RangeResponse;
import com.example.nutrisnap.data.model.StatsModels.SummaryResponse;
import com.example.nutrisnap.data.model.StatsModels.WeightRange;
import com.example.nutrisnap.data.remote.ApiError;
import com.example.nutrisnap.utils.DateUtils;
import com.example.nutrisnap.utils.Resource;

import java.time.LocalDate;

/**
 * Tab Thống kê (U12). Mọi con số lấy NGUYÊN từ backend (/stats/range, /stats/summary, /weight), app không tự cộng.
 * Khoảng đang chọn lưu trong SavedStateHandle; chỉ tải lại khi khoảng đổi, sang ngày mới, hoặc bữa ăn / nước /
 * cân nặng vừa đổi (MealChanges, BodyChanges) -> chuyển tab qua lại không gọi mạng thừa.
 */
public class StatsViewModel extends ViewModel {

    public static final String PRESET_7 = "7", PRESET_30 = "30", PRESET_CUSTOM = "custom";
    private static final String KEY_PRESET = "preset", KEY_FROM = "from", KEY_TO = "to";

    public static final class StatsData {
        @NonNull public final RangeResponse range;
        @NonNull public final SummaryResponse summary;
        @Nullable public final WeightRange weight;      // lỗi tải cân nặng không làm hỏng cả màn hình

        StatsData(@NonNull RangeResponse range, @NonNull SummaryResponse summary, @Nullable WeightRange weight) {
            this.range = range;
            this.summary = summary;
            this.weight = weight;
        }

        /** Chưa ghi bữa nào trong khoảng -> "Chưa đủ dữ liệu để thống kê". */
        public boolean isEmpty() {
            return summary.daysLogged == 0;
        }
    }

    private final SavedStateHandle saved;
    private final MutableLiveData<Resource<StatsData>> state = new MutableLiveData<>();
    private String loadedKey;
    private int requestId = 0;

    public StatsViewModel(@NonNull SavedStateHandle saved) {
        this.saved = saved;
        if (!saved.contains(KEY_PRESET)) saved.set(KEY_PRESET, PRESET_7);
    }

    public LiveData<Resource<StatsData>> state() { return state; }

    @NonNull
    public String preset() {
        String p = saved.get(KEY_PRESET);
        return p != null ? p : PRESET_7;
    }

    /** Khoảng đang xem [from, to] (giờ Việt Nam). */
    @NonNull
    public LocalDate[] range() {
        LocalDate today = DateUtils.today();
        switch (preset()) {
            case PRESET_30:
                return new LocalDate[]{today.minusDays(29), today};
            case PRESET_CUSTOM:
                String f = saved.get(KEY_FROM), t = saved.get(KEY_TO);
                if (f != null && t != null) return new LocalDate[]{DateUtils.fromApi(f), DateUtils.fromApi(t)};
                // fallthrough: chưa chọn thì như 7 ngày
            default:
                return new LocalDate[]{today.minusDays(6), today};
        }
    }

    public void setPreset(@NonNull String preset) {
        if (preset.equals(preset()) && state.getValue() != null) return;
        saved.set(KEY_PRESET, preset);
        load();
    }

    /** Khoảng tùy chọn (từ lịch). Không quá 366 ngày, không vượt hôm nay (backend cũng kiểm tra). */
    public void setCustom(@NonNull LocalDate from, @NonNull LocalDate to) {
        LocalDate today = DateUtils.today();
        if (to.isAfter(today)) to = today;
        if (from.isAfter(to)) from = to;
        if (from.isBefore(to.minusDays(365))) from = to.minusDays(365);
        saved.set(KEY_FROM, DateUtils.toApi(from));
        saved.set(KEY_TO, DateUtils.toApi(to));
        saved.set(KEY_PRESET, PRESET_CUSTOM);
        load();
    }

    private String currentKey() {
        LocalDate[] r = range();
        return r[0] + "|" + r[1] + "|" + MealChanges.current() + "|" + BodyChanges.current();
    }

    public void refreshIfStale() {
        Resource<StatsData> cur = state.getValue();
        if (cur != null && cur.isLoading()) return;
        if (cur == null || cur.status != Resource.Status.SUCCESS || !currentKey().equals(loadedKey)) load();
    }

    public void refresh() {
        load();
    }

    private void load() {
        final int myId = ++requestId;
        final String key = currentKey();
        LocalDate[] r = range();
        final String from = DateUtils.toApi(r[0]), to = DateUtils.toApi(r[1]);
        Resource<StatsData> cur = state.getValue();
        final StatsData old = cur != null && cur.data != null && from.equals(cur.data.range.fromDate)
                && to.equals(cur.data.range.toDate) ? cur.data : null;   // khoảng khác: không hiện số cũ
        state.setValue(Resource.loading(old));

        final RangeResponse[] range = new RangeResponse[1];
        final SummaryResponse[] summary = new SummaryResponse[1];
        final WeightRange[] weight = new WeightRange[1];
        final ApiError[] error = new ApiError[1];
        final int[] pending = {3};
        Runnable done = () -> {
            if (--pending[0] > 0 || myId != requestId) return;
            if (error[0] != null || range[0] == null || summary[0] == null) {
                ApiError e = error[0] != null ? error[0] : new ApiError(ApiError.Kind.UNKNOWN, 0, null, "Máy chủ trả dữ liệu rỗng");
                state.setValue(Resource.error(e, old));
                return;
            }
            loadedKey = key;
            state.setValue(Resource.success(new StatsData(range[0], summary[0], weight[0])));
        };
        ServiceLocator.stats().range(from, to, res -> {
            if (res.status == Resource.Status.SUCCESS) range[0] = res.data; else error[0] = res.error;
            done.run();
        });
        ServiceLocator.stats().summary(from, to, res -> {
            if (res.status == Resource.Status.SUCCESS) summary[0] = res.data; else if (error[0] == null) error[0] = res.error;
            done.run();
        });
        ServiceLocator.stats().weightRange(from, to, res -> {
            if (res.status == Resource.Status.SUCCESS) weight[0] = res.data;   // lỗi: bỏ thẻ cân nặng, không báo lỗi cả màn
            done.run();
        });
    }
}
