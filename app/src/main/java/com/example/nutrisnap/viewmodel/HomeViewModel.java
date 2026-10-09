package com.example.nutrisnap.viewmodel;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.MealChanges;
import com.example.nutrisnap.data.model.MealModels.DailyStats;
import com.example.nutrisnap.data.model.MealModels.MealListResponse;
import com.example.nutrisnap.data.model.MealModels.MealOut;
import com.example.nutrisnap.data.remote.ApiError;
import com.example.nutrisnap.utils.DateUtils;
import com.example.nutrisnap.utils.Resource;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

/**
 * Trang chủ "Hôm nay" (U11).
 * - Con số (đã ăn, còn lại, vượt, macro) lấy NGUYÊN từ GET /stats/daily: app không tự cộng.
 * - Danh sách bữa hôm nay lấy từ GET /meals?date= (chỉ để hiển thị món, ảnh).
 * Chỉ tải lại khi dữ liệu bữa ăn đã đổi (MealChanges), sang ngày mới, hoặc người dùng kéo để làm mới.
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

    private final MutableLiveData<Resource<HomeData>> state = new MutableLiveData<>();
    private long loadedVersion = -1;
    @Nullable private LocalDate loadedDate;
    private int requestId = 0;

    public LiveData<Resource<HomeData>> state() { return state; }

    /** Gọi khi màn hình hiện / MealChanges đổi: chỉ gọi mạng nếu dữ liệu đang hiển thị đã cũ. */
    public void refreshIfStale() {
        Resource<HomeData> cur = state.getValue();
        if (cur != null && cur.isLoading()) return;
        boolean fresh = cur != null && cur.status == Resource.Status.SUCCESS
                && loadedVersion == MealChanges.current() && DateUtils.today().equals(loadedDate);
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
            loadedDate = day;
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
}
