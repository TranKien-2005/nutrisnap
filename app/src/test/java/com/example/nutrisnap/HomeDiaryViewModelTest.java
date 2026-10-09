package com.example.nutrisnap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import androidx.lifecycle.SavedStateHandle;

import com.example.nutrisnap.data.MealChanges;
import com.example.nutrisnap.data.model.MealModels.DailyStats;
import com.example.nutrisnap.data.model.MealModels.MealListResponse;
import com.example.nutrisnap.data.model.MealModels.MealOut;
import com.example.nutrisnap.data.model.MealModels.Nutrients;
import com.example.nutrisnap.data.remote.ApiCall;
import com.example.nutrisnap.data.remote.ApiError;
import com.example.nutrisnap.data.repository.MealRepository;
import com.example.nutrisnap.utils.DateUtils;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.DiaryViewModel;
import com.example.nutrisnap.viewmodel.HomeViewModel;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;

/** Trạng thái đang tải / rỗng / lỗi / thành công của trang chủ và nhật ký, không gọi mạng thật. */
public class HomeDiaryViewModelTest {

    @Rule public InstantTaskExecutorRule instant = new InstantTaskExecutorRule();   // LiveData chạy đồng bộ

    /** Repository giả: giữ lại callback để test tự quyết định khi nào / trả gì. */
    static final class FakeRepo extends MealRepository {
        final List<ApiCall.Listener<DailyStats>> statsCalls = new ArrayList<>();
        final List<ApiCall.Listener<MealListResponse>> mealCalls = new ArrayList<>();
        final List<String> mealDates = new ArrayList<>();

        FakeRepo() { super(null); }

        @Override
        public Call<DailyStats> dailyStats(String date, ApiCall.Listener<DailyStats> l) {
            statsCalls.add(l);
            return null;
        }

        @Override
        public Call<MealListResponse> mealsOfDay(String date, ApiCall.Listener<MealListResponse> l) {
            mealDates.add(date);
            mealCalls.add(l);
            return null;
        }
    }

    private FakeRepo repo;

    @Before
    public void setUp() {
        repo = new FakeRepo();
        ServiceLocator.setForTest(repo, null);
    }

    private static DailyStats stats(int mealCount, double kcal) {
        DailyStats s = new DailyStats();
        s.mealCount = mealCount;
        s.consumed = new Nutrients();
        s.consumed.kcal = kcal;
        return s;
    }

    private static MealListResponse list(int n) {
        MealListResponse r = new MealListResponse();
        r.meals = new ArrayList<>();
        for (int i = 0; i < n; i++) r.meals.add(new MealOut());
        r.totals = new Nutrients();
        return r;
    }

    private static ApiError networkError() {
        return new ApiError(ApiError.Kind.NETWORK, 0, null, "Không có kết nối mạng");
    }

    // ---------- Trang chủ ----------

    @Test
    public void home_loadingThenSuccess_usesBackendNumbers() {
        HomeViewModel vm = new HomeViewModel();
        vm.refreshIfStale();
        assertTrue(vm.state().getValue().isLoading());
        repo.statsCalls.get(0).onResult(Resource.success(stats(2, 724)));
        assertTrue(vm.state().getValue().isLoading());               // còn chờ danh sách bữa
        repo.mealCalls.get(0).onResult(Resource.success(list(2)));
        Resource<HomeViewModel.HomeData> r = vm.state().getValue();
        assertEquals(Resource.Status.SUCCESS, r.status);
        assertEquals(724, r.data.stats.consumed.kcal, 0);
        assertFalse(r.data.isEmpty());
    }

    @Test
    public void home_empty_whenNoMeals() {
        HomeViewModel vm = new HomeViewModel();
        vm.refresh();
        repo.statsCalls.get(0).onResult(Resource.success(stats(0, 0)));
        repo.mealCalls.get(0).onResult(Resource.success(list(0)));
        assertTrue(vm.state().getValue().data.isEmpty());
    }

    @Test
    public void home_errorWithoutData_thenRetryKeepsOldDataOnError() {
        HomeViewModel vm = new HomeViewModel();
        vm.refresh();
        repo.statsCalls.get(0).onResult(Resource.error(networkError()));
        repo.mealCalls.get(0).onResult(Resource.success(list(0)));
        Resource<HomeViewModel.HomeData> r = vm.state().getValue();
        assertEquals(Resource.Status.ERROR, r.status);
        assertEquals(null, r.data);                                  // chưa có gì: hiện thẻ lỗi + Thử lại

        vm.refresh();
        repo.statsCalls.get(1).onResult(Resource.success(stats(1, 312)));
        repo.mealCalls.get(1).onResult(Resource.success(list(1)));
        HomeViewModel.HomeData ok = vm.state().getValue().data;

        vm.refresh();                                                // kéo để làm mới nhưng mất mạng
        assertSame(ok, vm.state().getValue().data);                  // đang tải vẫn giữ số cũ
        repo.statsCalls.get(2).onResult(Resource.error(networkError()));
        repo.mealCalls.get(2).onResult(Resource.error(networkError()));
        assertEquals(Resource.Status.ERROR, vm.state().getValue().status);
        assertSame(ok, vm.state().getValue().data);                  // lỗi vẫn giữ số cũ
    }

    @Test
    public void home_refreshIfStale_noExtraCallUntilMealsChange() {
        HomeViewModel vm = new HomeViewModel();
        vm.refreshIfStale();
        repo.statsCalls.get(0).onResult(Resource.success(stats(1, 312)));
        repo.mealCalls.get(0).onResult(Resource.success(list(1)));
        vm.refreshIfStale();                                         // chuyển tab qua lại
        assertEquals(1, repo.statsCalls.size());                     // không gọi mạng thừa
        MealChanges.notifyChanged();                                 // vừa thêm / sửa / xóa bữa
        vm.refreshIfStale();
        assertEquals(2, repo.statsCalls.size());
    }

    // ---------- Nhật ký ----------

    @Test
    public void diary_startsToday_cannotGoToFuture_andSendsVietnamDate() {
        DiaryViewModel vm = new DiaryViewModel(new SavedStateHandle());
        vm.refreshIfStale();
        assertEquals(DateUtils.toApi(DateUtils.today()), repo.mealDates.get(0));
        assertFalse(vm.canGoNext());
        vm.nextDay();
        assertEquals(1, repo.mealDates.size());                      // không có ngày mai
        vm.previousDay();
        assertEquals(DateUtils.toApi(DateUtils.today().minusDays(1)), repo.mealDates.get(1));
        assertTrue(vm.canGoNext());
    }

    @Test
    public void diary_ignoresStaleResponseOfPreviousDay() {
        DiaryViewModel vm = new DiaryViewModel(new SavedStateHandle());
        vm.refreshIfStale();                                         // hôm nay
        vm.previousDay();                                            // bấm nhanh sang hôm qua
        repo.mealCalls.get(1).onResult(Resource.success(list(3)));   // hôm qua về trước
        repo.mealCalls.get(0).onResult(Resource.success(list(1)));   // kết quả hôm nay về SAU
        assertEquals(3, vm.meals().getValue().data.meals.size());    // vẫn hiện đúng hôm qua
    }

    @Test
    public void diary_keepsDateAcrossRecreation() {
        SavedStateHandle handle = new SavedStateHandle();
        DiaryViewModel vm = new DiaryViewModel(handle);
        vm.setDate(DateUtils.today().minusDays(5));
        DiaryViewModel recreated = new DiaryViewModel(handle);      // giả lập app bị tắt ngầm rồi mở lại
        assertEquals(DateUtils.today().minusDays(5), recreated.currentDate());
    }
}
