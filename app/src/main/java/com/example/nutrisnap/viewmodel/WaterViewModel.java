package com.example.nutrisnap.viewmodel;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.ViewModel;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.BodyChanges;
import com.example.nutrisnap.data.model.StatsModels.WaterDay;
import com.example.nutrisnap.data.model.StatsModels.WaterLog;
import com.example.nutrisnap.data.model.StatsModels.WaterRange;
import com.example.nutrisnap.utils.DateUtils;
import com.example.nutrisnap.utils.Event;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.utils.WaterTally;

import java.time.LocalDate;

/**
 * Nước uống (U13): xem theo ngày, thêm nhanh với CẬP NHẬT LẠC QUAN (WaterTally), hoàn tác / xóa, đặt mục tiêu,
 * biểu đồ 7 ngày. Ngày đang xem lưu trong SavedStateHandle.
 */
public class WaterViewModel extends ViewModel {

    private static final String KEY_DATE = "water_date";

    /** Sự kiện sau khi thêm thành công: hiện Snackbar "Đã thêm 200 ml" + Hoàn tác (xóa đúng lần ghi đó). */
    public static final class Added {
        public final int ml;
        public final long logId;

        Added(int ml, long logId) {
            this.ml = ml;
            this.logId = logId;
        }
    }

    private final SavedStateHandle saved;
    private final MutableLiveData<Resource<WaterDay>> day = new MutableLiveData<>();
    private final MutableLiveData<Integer> displayTotal = new MutableLiveData<>(0);
    private final MutableLiveData<Resource<WaterRange>> week = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> message = new MutableLiveData<>();
    private final MutableLiveData<Event<Added>> added = new MutableLiveData<>();
    private WaterTally tally = new WaterTally(0);
    private int requestId = 0;
    private long now = -1;    // chỉ để test: thời điểm giả lập

    public WaterViewModel(@NonNull SavedStateHandle saved) {
        this.saved = saved;
        if (!saved.contains(KEY_DATE)) saved.set(KEY_DATE, DateUtils.toApi(DateUtils.today()));
    }

    public LiveData<Resource<WaterDay>> day() { return day; }
    public LiveData<Integer> displayTotal() { return displayTotal; }
    public LiveData<Resource<WaterRange>> week() { return week; }
    public LiveData<Event<String>> message() { return message; }
    public LiveData<Event<Added>> added() { return added; }

    @NonNull
    public LocalDate date() {
        String s = saved.get(KEY_DATE);
        return s != null ? DateUtils.fromApi(s) : DateUtils.today();
    }

    public boolean isToday() {
        return date().equals(DateUtils.today());
    }

    public void setDate(@NonNull LocalDate d) {
        if (d.isAfter(DateUtils.today())) d = DateUtils.today();
        saved.set(KEY_DATE, DateUtils.toApi(d));
        load();
    }

    public void loadIfNeeded() {
        if (day.getValue() == null) load();
        if (week.getValue() == null) loadWeek();
    }

    public void load() {
        final int myId = ++requestId;
        Resource<WaterDay> cur = day.getValue();
        final WaterDay old = cur != null && cur.data != null && DateUtils.toApi(date()).equals(cur.data.date) ? cur.data : null;
        day.setValue(Resource.loading(old));
        ServiceLocator.stats().waterOfDay(DateUtils.toApi(date()), r -> {
            if (myId != requestId) return;
            if (r.status == Resource.Status.SUCCESS && r.data != null) {
                tally = new WaterTally(r.data.totalMl);
                publishTotal();
                day.setValue(r);
            } else if (r.error != null) {
                day.setValue(Resource.error(r.error, old));
            }
        });
    }

    public void loadWeek() {
        LocalDate today = DateUtils.today();
        week.setValue(Resource.loading(week.getValue() != null ? week.getValue().data : null));
        ServiceLocator.stats().waterRange(DateUtils.toApi(today.minusDays(6)), DateUtils.toApi(today), week::setValue);
    }

    /** Thêm nước (chỉ cho hôm nay). Số tăng ngay; lỗi thì hoàn nguyên và báo. */
    public void add(int ml) {
        if (!isToday()) {
            message.setValue(new Event<>("Chỉ thêm nước cho hôm nay"));
            return;
        }
        long t = now >= 0 ? now : System.currentTimeMillis();
        if (ml < 1 || ml > 2000) {
            message.setValue(new Event<>("Mỗi lần ghi từ 1 đến 2000 ml"));
            return;
        }
        if (!tally.canAdd(ml, t)) return;               // chạm 2 lần liên tiếp: bỏ qua lần sau
        final WaterTally myTally = tally;
        final long localId = myTally.addPending(ml, t);
        publishTotal();
        ServiceLocator.stats().addWater(ml, r -> {
            if (myTally != tally) return;               // đã tải lại ngày khác
            if (r.status == Resource.Status.SUCCESS && r.data != null) {
                myTally.confirm(localId, r.data.totalMl);   // tổng của backend làm chuẩn
                publishTotal();
                day.setValue(Resource.success(r.data));
                added.setValue(new Event<>(new Added(ml, newestId(r.data))));
                BodyChanges.notifyChanged();
                loadWeek();
            } else {
                myTally.revert(localId);                // mất mạng / lỗi: trả số về như cũ
                publishTotal();
                message.setValue(new Event<>(r.error != null ? r.error.message : "Không ghi được, vui lòng thử lại"));
            }
        });
    }

    /** Xóa một lần ghi (nút xóa trong danh sách, hoặc Hoàn tác ở Snackbar). */
    public void delete(long logId, int ml) {
        final WaterTally myTally = tally;
        final long localId = myTally.removePending(ml);
        publishTotal();
        ServiceLocator.stats().deleteWater(logId, r -> {
            if (myTally != tally) return;
            if (r.status == Resource.Status.SUCCESS) {
                myTally.confirmRemoval(localId);
                publishTotal();
                BodyChanges.notifyChanged();
                load();                                  // đồng bộ lại danh sách với backend
                loadWeek();
            } else {
                myTally.revert(localId);
                publishTotal();
                message.setValue(new Event<>(r.error != null ? r.error.message : "Không xóa được, vui lòng thử lại"));
            }
        });
    }

    public void setGoal(int ml) {
        if (ml < 500 || ml > 6000) {
            message.setValue(new Event<>("Mục tiêu nước từ 500 đến 6000 ml"));
            return;
        }
        ServiceLocator.stats().setWaterGoal(ml, r -> {
            if (r.status == Resource.Status.SUCCESS) {
                message.setValue(new Event<>("Đã đặt mục tiêu " + com.example.nutrisnap.utils.ChartData.int0(ml) + " ml/ngày"));
                BodyChanges.notifyChanged();
                load();
                loadWeek();
            } else if (r.error != null) {
                message.setValue(new Event<>(r.error.message));
            }
        });
    }

    private void publishTotal() {
        displayTotal.setValue(tally.displayTotal());
    }

    private static long newestId(WaterDay d) {
        long id = -1;
        if (d.entries != null) for (WaterLog e : d.entries) id = Math.max(id, e.id);
        return id;
    }

    /** Chỉ dùng trong unit test. */
    void setNowForTest(long t) {
        now = t;
    }

    @Nullable
    WaterTally tallyForTest() {
        return tally;
    }
}
