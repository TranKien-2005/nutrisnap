package com.example.nutrisnap.viewmodel;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.BodyChanges;
import com.example.nutrisnap.data.MealChanges;
import com.example.nutrisnap.data.model.MealModels.DailyStats;
import com.example.nutrisnap.data.model.MealModels.MealListResponse;
import com.example.nutrisnap.data.model.MealModels.MealOut;
import com.example.nutrisnap.data.model.StatsModels.WaterLog;
import com.example.nutrisnap.data.remote.ApiError;
import com.example.nutrisnap.utils.DateUtils;
import com.example.nutrisnap.utils.Event;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.utils.WaterTally;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

/**
 * Trang chủ "Hôm nay" (U11).
 * - Con số (đã ăn, còn lại, vượt, macro) lấy NGUYÊN từ GET /stats/daily: app không tự cộng.
 * - Danh sách bữa hôm nay lấy từ GET /meals?date= (chỉ để hiển thị món, ảnh).
 * Chỉ tải lại khi dữ liệu bữa ăn / nước / cân nặng đã đổi (MealChanges, BodyChanges), sang ngày mới, hoặc kéo để làm mới.
 * Thẻ nước có nút thêm nhanh với CẬP NHẬT LẠC QUAN (WaterTally): số tăng ngay, lỗi thì hoàn nguyên.
 */
public class HomeViewModel extends ViewModel {

    public static final class HomeData {
        @NonNull public final LocalDate date;
        @NonNull public final DailyStats stats;
        @NonNull public final List<MealOut> meals;

        HomeData(@NonNull LocalDate date, @NonNull DailyStats stats, @NonNull List<MealOut> meals) {
            this.date = date;
            this.stats = stats;
            this.meals = meals;
        }

        public boolean isEmpty() {
            return stats.mealCount == 0;
        }
    }

    /** Thêm nước thành công: Snackbar "Đã thêm 200 ml" + Hoàn tác. */
    public static final class WaterAdded {
        public final int ml;
        public final long logId;

        WaterAdded(int ml, long logId) {
            this.ml = ml;
            this.logId = logId;
        }
    }

    private final MutableLiveData<Resource<HomeData>> state = new MutableLiveData<>();
    private final MutableLiveData<Integer> waterDisplay = new MutableLiveData<>();
    private final MutableLiveData<Event<WaterAdded>> waterAdded = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> message = new MutableLiveData<>();
    private WaterTally water = new WaterTally(0);
    private long loadedVersion = -1;
    private long loadedBodyVersion = -1;
    @Nullable private LocalDate loadedDate;
    private int requestId = 0;

    public LiveData<Resource<HomeData>> state() { return state; }
    public LiveData<Integer> waterDisplay() { return waterDisplay; }
    public LiveData<Event<WaterAdded>> waterAdded() { return waterAdded; }
    public LiveData<Event<String>> message() { return message; }

    /** Gọi khi màn hình hiện / MealChanges đổi: chỉ gọi mạng nếu dữ liệu đang hiển thị đã cũ. */
    public void refreshIfStale() {
        Resource<HomeData> cur = state.getValue();
        if (cur != null && cur.isLoading()) return;
        boolean fresh = cur != null && cur.status == Resource.Status.SUCCESS
                && loadedVersion == MealChanges.current() && loadedBodyVersion == BodyChanges.current()
                && DateUtils.today().equals(loadedDate);
        if (!fresh) load();
    }

    /** Kéo để làm mới / nút Thử lại: luôn tải lại. */
    public void refresh() {
        load();
    }

    private void load() {
        final int myId = ++requestId;
        final LocalDate day = DateUtils.today();
        final long version = MealChanges.current();
        final long bodyVersion = BodyChanges.current();
        Resource<HomeData> cur = state.getValue();
        final HomeData old = cur != null ? cur.data : null;
        state.setValue(Resource.loading(old));

        // Gọi song song 2 API, gộp khi cả hai xong
        final DailyStats[] stats = new DailyStats[1];
        final MealListResponse[] meals = new MealListResponse[1];
        final ApiError[] error = new ApiError[1];
        final int[] pending = {2};
        Runnable done = () -> {
            if (--pending[0] > 0 || myId != requestId) return;   // chưa xong cả hai, hoặc đã có lần tải mới hơn
            if (error[0] != null || stats[0] == null) {
                ApiError e = error[0] != null ? error[0]
                        : new ApiError(ApiError.Kind.UNKNOWN, 0, null, "Máy chủ trả dữ liệu rỗng");
                state.setValue(Resource.error(e, old));
                return;
            }
            List<MealOut> list = meals[0] != null && meals[0].meals != null ? meals[0].meals : Collections.emptyList();
            loadedVersion = version;
            loadedBodyVersion = bodyVersion;
            loadedDate = day;
            water.resetServerTotal(stats[0].waterMl);      // tổng nước của backend làm chuẩn
            waterDisplay.setValue(water.displayTotal());
            state.setValue(Resource.success(new HomeData(day, stats[0], list)));
        };
        String d = DateUtils.toApi(day);
        ServiceLocator.meals().dailyStats(d, r -> {
            if (r.status == Resource.Status.SUCCESS) stats[0] = r.data; else error[0] = r.error;
            done.run();
        });
        ServiceLocator.meals().mealsOfDay(d, r -> {
            if (r.status == Resource.Status.SUCCESS) meals[0] = r.data; else if (error[0] == null) error[0] = r.error;
            done.run();
        });
    }

    // ---------- Nước: thêm nhanh từ trang chủ (U13) ----------

    public void addWater(int ml) {
        long now = System.currentTimeMillis();
        if (!water.canAdd(ml, now)) return;            // chạm 2 lần liên tiếp: bỏ qua
        final WaterTally t = water;
        final long localId = t.addPending(ml, now);
        waterDisplay.setValue(t.displayTotal());
        ServiceLocator.stats().addWater(ml, r -> {
            if (r.status == Resource.Status.SUCCESS && r.data != null) {
                t.confirm(localId, r.data.totalMl);
                waterDisplay.setValue(t.displayTotal());
                long id = -1;
                if (r.data.entries != null) for (WaterLog e : r.data.entries) id = Math.max(id, e.id);
                waterAdded.setValue(new Event<>(new WaterAdded(ml, id)));
                BodyChanges.notifyChanged();
            } else {
                t.revert(localId);                     // mất mạng: trả số về như trước khi bấm
                waterDisplay.setValue(t.displayTotal());
                message.setValue(new Event<>(r.error != null ? r.error.message : "Không ghi được nước, vui lòng thử lại"));
            }
        });
    }

    /** Hoàn tác lần thêm vừa rồi (Snackbar). */
    public void undoWater(long logId, int ml) {
        if (logId < 0) return;
        final WaterTally t = water;
        final long localId = t.removePending(ml);
        waterDisplay.setValue(t.displayTotal());
        ServiceLocator.stats().deleteWater(logId, r -> {
            if (r.status == Resource.Status.SUCCESS) {
                t.confirmRemoval(localId);
                BodyChanges.notifyChanged();
            } else {
                t.revert(localId);
                message.setValue(new Event<>(r.error != null ? r.error.message : "Không hoàn tác được"));
            }
            waterDisplay.setValue(t.displayTotal());
        });
    }
}
