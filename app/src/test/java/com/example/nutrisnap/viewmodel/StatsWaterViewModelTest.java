package com.example.nutrisnap.viewmodel;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import androidx.lifecycle.SavedStateHandle;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.MealChanges;
import com.example.nutrisnap.data.model.MealModels.Nutrients;
import com.example.nutrisnap.data.model.StatsModels.RangeResponse;
import com.example.nutrisnap.data.model.StatsModels.SummaryResponse;
import com.example.nutrisnap.data.model.StatsModels.WaterDay;
import com.example.nutrisnap.data.model.StatsModels.WaterLog;
import com.example.nutrisnap.data.model.StatsModels.WaterRange;
import com.example.nutrisnap.data.model.StatsModels.WeightRange;
import com.example.nutrisnap.data.remote.ApiCall;
import com.example.nutrisnap.data.remote.ApiError;
import com.example.nutrisnap.data.repository.StatsRepository;
import com.example.nutrisnap.utils.DateUtils;
import com.example.nutrisnap.utils.Resource;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;

/** ViewModel Thống kê (đang tải / rỗng / lỗi / thành công) và Nước (cập nhật lạc quan, hoàn nguyên khi lỗi). */
public class StatsWaterViewModelTest {

    @Rule public InstantTaskExecutorRule instant = new InstantTaskExecutorRule();

    /** Repository giả: giữ callback để test tự trả kết quả. */
    static final class FakeStats extends StatsRepository {
        final List<ApiCall.Listener<RangeResponse>> ranges = new ArrayList<>();
        final List<ApiCall.Listener<SummaryResponse>> summaries = new ArrayList<>();
        final List<ApiCall.Listener<WeightRange>> weights = new ArrayList<>();
        final List<ApiCall.Listener<WaterDay>> waterAdds = new ArrayList<>();
        final List<ApiCall.Listener<WaterDay>> waterDays = new ArrayList<>();
        final List<String> rangeFrom = new ArrayList<>();

        FakeStats() { super(null); }

        @Override public Call<RangeResponse> range(String f, String t, ApiCall.Listener<RangeResponse> l) { rangeFrom.add(f); ranges.add(l); return null; }
        @Override public Call<SummaryResponse> summary(String f, String t, ApiCall.Listener<SummaryResponse> l) { summaries.add(l); return null; }
        @Override public Call<WeightRange> weightRange(String f, String t, ApiCall.Listener<WeightRange> l) { weights.add(l); return null; }
        @Override public Call<WaterDay> addWater(int ml, ApiCall.Listener<WaterDay> l) { waterAdds.add(l); return null; }
        @Override public Call<WaterDay> waterOfDay(String d, ApiCall.Listener<WaterDay> l) { waterDays.add(l); return null; }
        @Override public Call<WaterRange> waterRange(String f, String t, ApiCall.Listener<WaterRange> l) { return null; }
    }

    private FakeStats repo;

    @Before
    public void setUp() {
        repo = new FakeStats();
        ServiceLocator.setStatsForTest(repo);
    }

    private static RangeResponse range(String from, String to) {
        RangeResponse r = new RangeResponse();
        r.fromDate = from;
        r.toDate = to;
        r.days = new ArrayList<>();
        return r;
    }

    private static SummaryResponse summary(int logged) {
        SummaryResponse s = new SummaryResponse();
        s.daysLogged = logged;
        s.daysTotal = 7;
        s.totals = new Nutrients();
        return s;
    }

    private static ApiError net() {
        return new ApiError(ApiError.Kind.NETWORK, 0, null, "Không có kết nối mạng");
    }

    private void answerAll(int i, int logged, LocalDate[] r) {
        repo.ranges.get(i).onResult(Resource.success(range(DateUtils.toApi(r[0]), DateUtils.toApi(r[1]))));
        repo.summaries.get(i).onResult(Resource.success(summary(logged)));
        repo.weights.get(i).onResult(Resource.success(new WeightRange()));
    }

    // ---------- Thống kê ----------

    @Test
    public void stats_loadingThenSuccess_andEmpty() {
        StatsViewModel vm = new StatsViewModel(new SavedStateHandle());
        vm.refreshIfStale();
        assertTrue(vm.state().getValue().isLoading());
        assertEquals(DateUtils.toApi(DateUtils.today().minusDays(6)), repo.rangeFrom.get(0));   // mặc định 7 ngày
        answerAll(0, 0, vm.range());
        Resource<StatsViewModel.StatsData> r = vm.state().getValue();
        assertEquals(Resource.Status.SUCCESS, r.status);
        assertTrue(r.data.isEmpty());                                    // "Chưa đủ dữ liệu để thống kê"
    }

    @Test
    public void stats_error_thenWeightFailureDoesNotBreakScreen() {
        StatsViewModel vm = new StatsViewModel(new SavedStateHandle());
        vm.refresh();
        repo.ranges.get(0).onResult(Resource.error(net()));
        repo.summaries.get(0).onResult(Resource.success(summary(3)));
        repo.weights.get(0).onResult(Resource.success(new WeightRange()));
        assertEquals(Resource.Status.ERROR, vm.state().getValue().status);
        assertNull(vm.state().getValue().data);                          // thẻ lỗi + Thử lại

        vm.refresh();
        LocalDate[] r = vm.range();
        repo.ranges.get(1).onResult(Resource.success(range(DateUtils.toApi(r[0]), DateUtils.toApi(r[1]))));
        repo.summaries.get(1).onResult(Resource.success(summary(5)));
        repo.weights.get(1).onResult(Resource.error(net()));             // chỉ cân nặng lỗi
        assertEquals(Resource.Status.SUCCESS, vm.state().getValue().status);
        assertNull(vm.state().getValue().data.weight);
    }

    @Test
    public void stats_noExtraCallUntilDataChanges_andPresetSwitch() {
        StatsViewModel vm = new StatsViewModel(new SavedStateHandle());
        vm.refreshIfStale();
        answerAll(0, 4, vm.range());
        vm.refreshIfStale();                                             // chuyển tab qua lại
        assertEquals(1, repo.ranges.size());
        MealChanges.notifyChanged();                                     // vừa sửa bữa ăn
        vm.refreshIfStale();
        assertEquals(2, repo.ranges.size());
        answerAll(1, 4, vm.range());
        vm.setPreset(StatsViewModel.PRESET_30);
        assertEquals(DateUtils.toApi(DateUtils.today().minusDays(29)), repo.rangeFrom.get(2));
    }

    @Test
    public void stats_customRangeClampedToTodayAndOneYear() {
        StatsViewModel vm = new StatsViewModel(new SavedStateHandle());
        LocalDate today = DateUtils.today();
        vm.setCustom(today.minusDays(800), today.plusDays(5));
        LocalDate[] r = vm.range();
        assertEquals(today, r[1]);
        assertEquals(today.minusDays(365), r[0]);
    }

    // ---------- Nước: cập nhật lạc quan ----------

    private static WaterDay waterDay(int total, long... ids) {
        WaterDay d = new WaterDay();
        d.date = DateUtils.toApi(DateUtils.today());
        d.totalMl = total;
        d.entries = new ArrayList<>();
        for (long id : ids) {
            WaterLog e = new WaterLog();
            e.id = id;
            e.amountMl = 250;
            d.entries.add(e);
        }
        return d;
    }

    @Test
    public void water_optimisticAdd_thenServerTotalWins() {
        WaterViewModel vm = new WaterViewModel(new SavedStateHandle());
        vm.loadIfNeeded();
        repo.waterDays.get(0).onResult(Resource.success(waterDay(1000, 1, 2)));
        assertEquals(1000, (int) vm.displayTotal().getValue());
        vm.setNowForTest(10_000);
        vm.add(200);
        assertEquals(1200, (int) vm.displayTotal().getValue());         // tăng ngay, chưa chờ backend
        repo.waterAdds.get(0).onResult(Resource.success(waterDay(1200, 1, 2, 3)));
        assertEquals(1200, (int) vm.displayTotal().getValue());
        assertEquals(3, vm.added().getValue().peek().logId);             // Hoàn tác xóa đúng lần ghi vừa thêm
    }

    @Test
    public void water_networkError_revertsTotal_andDoubleTapIgnored() {
        WaterViewModel vm = new WaterViewModel(new SavedStateHandle());
        vm.loadIfNeeded();
        repo.waterDays.get(0).onResult(Resource.success(waterDay(800)));
        vm.setNowForTest(20_000);
        vm.add(500);
        vm.setNowForTest(20_300);
        vm.add(500);                                                     // chạm 2 lần: bỏ qua
        assertEquals(1, repo.waterAdds.size());
        assertEquals(1300, (int) vm.displayTotal().getValue());
        repo.waterAdds.get(0).onResult(Resource.error(net()));
        assertEquals(800, (int) vm.displayTotal().getValue());          // hoàn nguyên
        assertEquals("Không có kết nối mạng", vm.message().getValue().peek());
    }
}
