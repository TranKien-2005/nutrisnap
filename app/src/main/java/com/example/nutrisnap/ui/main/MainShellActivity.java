package com.example.nutrisnap.ui.main;

import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.ViewModelProvider;

import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.MealModels.MealOut;
import com.example.nutrisnap.data.remote.ApiClient;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.ui.diary.DiaryFragment;
import com.example.nutrisnap.ui.diary.MealActionHost;
import com.example.nutrisnap.ui.meal.RecognizeResultActivity;
import com.example.nutrisnap.ui.profile.MeFragment;
import com.example.nutrisnap.utils.DateUtils;
import com.example.nutrisnap.utils.HomeNotice;
import com.example.nutrisnap.viewmodel.MealActionsViewModel;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointBackward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.Locale;

/**
 * Khung chính: thanh điều hướng dưới có chữ (Hôm nay, Nhật ký, Hồ sơ). Phần 1: chụp món nằm ngay đầu tab
 * Hôm nay (SnapPanelFragment), không còn nút chụp nổi; Thống kê mở từ tab Hồ sơ (StatsActivity).
 *
 * Giữ trạng thái từng tab: 3 fragment được THÊM một lần rồi chỉ ẩn / hiện (không replace), nên chuyển tab
 * không tạo lại màn hình, không gọi mạng lại, giữ vị trí cuộn. Tab đang chọn lưu trong savedInstanceState.
 * Xử lý chung Sửa / Sao chép / Xóa bữa ăn cho trang chủ và nhật ký (MealActionHost).
 */
public class MainShellActivity extends BaseActivity implements MealActionHost {

    private static final Locale VI = new Locale("vi", "VN");
    private static final String STATE_TAB = "tab";
    private static final String STATE_COPY_MEAL = "copy_meal";
    private static final String STATE_COPY_DATE = "copy_date";
    private static final String TAG_COPY_DATE = "copy_date_picker";
    private static final String TAG_COPY_TIME = "copy_time_picker";
    private static final int[] TAB_IDS = {R.id.nav_home, R.id.nav_diary, R.id.nav_profile};
    private static final String[] TAB_TAGS = {"tab_home", "tab_diary", "tab_profile"};

    private MealActionsViewModel actions;
    private BottomNavigationView nav;
    private int currentTab = R.id.nav_home;
    private boolean leftApp;
    @Nullable private String copyMealJson;      // bữa đang sao chép (giữ qua xoay màn hình)
    @Nullable private LocalDate copyDate;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main_shell);
        if (savedInstanceState == null) HomeNotice.countOpen(this);
        actions = new ViewModelProvider(this).get(MealActionsViewModel.class);

        if (savedInstanceState != null) {
            currentTab = savedInstanceState.getInt(STATE_TAB, R.id.nav_home);
            if (indexOfTab(currentTab) < 0) currentTab = R.id.nav_home;   // trạng thái cũ còn tab Thống kê
            copyMealJson = savedInstanceState.getString(STATE_COPY_MEAL);
            String d = savedInstanceState.getString(STATE_COPY_DATE);
            copyDate = d != null ? DateUtils.fromApi(d) : null;
        }
        // Bản cũ có tab Thống kê: fragment đó có thể được khôi phục từ trạng thái lưu, bỏ đi để không đè lên tab khác
        Fragment oldStats = getSupportFragmentManager().findFragmentByTag("tab_stats");
        if (oldStats != null) getSupportFragmentManager().beginTransaction().remove(oldStats).commitNow();
        nav = findViewById(R.id.bottomNav);
        nav.setOnItemSelectedListener(item -> {
            showTab(item.getItemId());
            return true;
        });
        nav.setSelectedItemId(currentTab);
        showTab(currentTab);

        actions.message().observe(this, e -> {
            String msg = e.getIfNotHandled();
            if (msg != null) Snackbar.make(findViewById(R.id.fragmentContainer), msg, Snackbar.LENGTH_LONG)
                    .setAnchorView(R.id.bottomNav).show();
        });
        reattachCopyPickers();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        nav.setSelectedItemId(R.id.nav_home);     // vừa lưu bữa ăn xong: về tab Hôm nay
    }

    /** Người dùng rời app (nút Home, đa nhiệm), không tính khi mở màn con trong app. */
    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        leftApp = true;
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (leftApp) HomeNotice.countOpen(this);   // quay lại app cũng tính là một lần mở
        leftApp = false;
    }

    @Override protected void onResume() {
        super.onResume();
        new ViewModelProvider(this).get(com.example.nutrisnap.viewmodel.admin.AdminGateViewModel.class).refresh();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(STATE_TAB, currentTab);
        out.putString(STATE_COPY_MEAL, copyMealJson);
        out.putString(STATE_COPY_DATE, copyDate != null ? DateUtils.toApi(copyDate) : null);
    }

    private void showTab(int id) {
        currentTab = id;
        FragmentManager fm = getSupportFragmentManager();
        FragmentTransaction tx = fm.beginTransaction().setReorderingAllowed(true);
        for (int i = 0; i < TAB_IDS.length; i++) {
            Fragment f = fm.findFragmentByTag(TAB_TAGS[i]);
            if (TAB_IDS[i] == id) {
                if (f == null) tx.add(R.id.fragmentContainer, createTab(i), TAB_TAGS[i]);
                else tx.show(f);
            } else if (f != null) {
                tx.hide(f);
            }
        }
        tx.commitNow();
    }

    private static Fragment createTab(int i) {
        switch (i) {
            case 1: return new DiaryFragment();
            case 2: return new MeFragment();
            default: return new HomeFragment();
        }
    }

    private static int indexOfTab(int id) {
        for (int i = 0; i < TAB_IDS.length; i++) if (TAB_IDS[i] == id) return i;
        return -1;
    }

    /** Từ trang chủ: mở nhật ký ở hôm nay. */
    public void openDiary() {
        nav.setSelectedItemId(R.id.nav_diary);
    }

    // ---------- Sửa / Sao chép / Xóa bữa (U10) ----------

    @Override
    public void onEditMeal(@NonNull MealOut meal) {
        startActivity(RecognizeResultActivity.editIntent(this, meal));
    }

    @Override
    public void onDeleteMeal(@NonNull MealOut meal) {
        // Bắt buộc hỏi xác nhận (U10)
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.delete_meal_title)
                .setMessage(getString(R.string.delete_meal_body, String.format(VI, "%,.0f", meal.totalKcal)))
                .setPositiveButton(R.string.action_delete, (d, w) -> actions.delete(meal.id))
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    /** Sao chép: chọn ngày (lịch) rồi chọn giờ; mặc định cùng giờ với bữa gốc. */
    @Override
    public void onCopyMeal(@NonNull MealOut meal) {
        copyMealJson = ApiClient.GSON.toJson(meal);
        MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText(R.string.copy_meal_pick_date)
                .setSelection(DateUtils.toPickerMillis(DateUtils.today()))
                .setCalendarConstraints(new CalendarConstraints.Builder()
                        .setValidator(DateValidatorPointBackward.now()).build())
                .build();
        attachCopyDate(picker);
        picker.show(getSupportFragmentManager(), TAG_COPY_DATE);
    }

    private void attachCopyDate(MaterialDatePicker<Long> picker) {
        picker.addOnPositiveButtonClickListener(sel -> {
            copyDate = DateUtils.fromPickerMillis(sel);
            MealOut meal = copyMeal();
            if (meal == null) return;
            ZonedDateTime orig = DateUtils.parse(meal.eatenAt);
            MaterialTimePicker tp = new MaterialTimePicker.Builder()
                    .setTimeFormat(TimeFormat.CLOCK_24H)
                    .setHour(orig.getHour()).setMinute(orig.getMinute())
                    .setTitleText(R.string.copy_meal_pick_time)
                    .build();
            attachCopyTime(tp);
            tp.show(getSupportFragmentManager(), TAG_COPY_TIME);
        });
    }

    private void attachCopyTime(MaterialTimePicker picker) {
        picker.addOnPositiveButtonClickListener(v -> {
            MealOut meal = copyMeal();
            if (meal != null && copyDate != null) {
                actions.copy(meal.id, copyDate, LocalTime.of(picker.getHour(), picker.getMinute()), null);
            }
            copyMealJson = null;
            copyDate = null;
        });
    }

    @SuppressWarnings("unchecked")
    private void reattachCopyPickers() {
        FragmentManager fm = getSupportFragmentManager();
        Fragment d = fm.findFragmentByTag(TAG_COPY_DATE);
        if (d instanceof MaterialDatePicker) attachCopyDate((MaterialDatePicker<Long>) d);
        Fragment t = fm.findFragmentByTag(TAG_COPY_TIME);
        if (t instanceof MaterialTimePicker) attachCopyTime((MaterialTimePicker) t);
    }

    @Nullable
    private MealOut copyMeal() {
        return copyMealJson != null ? ApiClient.GSON.fromJson(copyMealJson, MealOut.class) : null;
    }
}
