package com.example.nutrisnap.ui.diary;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.example.nutrisnap.R;
import com.example.nutrisnap.data.MealChanges;
import com.example.nutrisnap.data.model.MealModels.MealListResponse;
import com.example.nutrisnap.ui.meal.RecognizeResultActivity;
import com.example.nutrisnap.utils.DateUtils;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.DiaryViewModel;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointBackward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.snackbar.Snackbar;

import java.util.Collections;
import java.util.Locale;

/**
 * Nhật ký ăn uống theo ngày (U10). Ngày lưu trong DiaryViewModel (SavedStateHandle).
 * Sau mỗi lần thêm / sửa / xóa / sao chép bữa (MealChanges đổi), tự tải lại ngày đang xem.
 */
public class DiaryFragment extends Fragment {

    private static final String TAG_DATE = "diary_date_picker";
    private static final Locale VI = new Locale("vi", "VN");
    private DiaryViewModel vm;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_diary, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        vm = new ViewModelProvider(this).get(DiaryViewModel.class);

        MaterialButton btnDate = view.findViewById(R.id.btnPickDate);
        MaterialButton btnNext = view.findViewById(R.id.btnNextDay);
        TextView tvTotal = view.findViewById(R.id.tvDayTotal);
        SwipeRefreshLayout swipe = view.findViewById(R.id.swipeDiary);
        View progress = view.findViewById(R.id.progressDiary);
        View msgBox = view.findViewById(R.id.layoutDiaryMessage);
        TextView tvMsg = view.findViewById(R.id.tvEmpty);
        View btnRetry = view.findViewById(R.id.btnDiaryRetry);
        RecyclerView rv = view.findViewById(R.id.rvMeals);
        MealAdapter adapter = new MealAdapter(true, meal -> MealDetailSheet.newInstance(meal)
                .show(getParentFragmentManager(), MealDetailSheet.TAG));
        rv.setAdapter(adapter);
        String[] typeLabels = getResources().getStringArray(R.array.meal_types);

        view.findViewById(R.id.btnPrevDay).setOnClickListener(v -> vm.previousDay());
        btnNext.setOnClickListener(v -> vm.nextDay());
        btnDate.setOnClickListener(v -> openCalendar());
        swipe.setOnRefreshListener(() -> vm.refresh());
        btnRetry.setOnClickListener(v -> vm.refresh());
        view.findViewById(R.id.btnAddManual).setOnClickListener(v ->
                startActivity(RecognizeResultActivity.manualIntent(requireContext(), null, vm.currentDate())));

        vm.date().observe(getViewLifecycleOwner(), day -> {
            btnDate.setText(DateUtils.dayLabel(day, DateUtils.today()));
            btnNext.setEnabled(vm.canGoNext());
        });

        vm.meals().observe(getViewLifecycleOwner(), r -> {
            if (r == null) return;
            MealListResponse data = r.data;
            boolean hasData = data != null;
            progress.setVisibility(r.isLoading() && !hasData ? View.VISIBLE : View.GONE);
            swipe.setRefreshing(r.isLoading() && hasData);
            adapter.submit(hasData && data.meals != null ? data.meals : Collections.emptyList(), typeLabels);

            boolean empty = hasData && (data.meals == null || data.meals.isEmpty());
            boolean errorNoData = r.status == Resource.Status.ERROR && !hasData;
            msgBox.setVisibility(empty || errorNoData ? View.VISIBLE : View.GONE);
            btnRetry.setVisibility(errorNoData ? View.VISIBLE : View.GONE);
            if (errorNoData && r.error != null) tvMsg.setText(r.error.message);
            else tvMsg.setText(R.string.empty_meals_day);
            if (r.status == Resource.Status.ERROR && hasData && r.error != null) {
                Snackbar.make(view, r.error.message, Snackbar.LENGTH_LONG).show();
            }

            // Tổng ngày: lấy `totals` do backend cộng (bằng /stats/daily), không tự cộng ở app
            if (hasData && data.totals != null) {
                tvTotal.setText(getString(R.string.day_total, String.format(VI, "%,.0f", data.totals.kcal),
                        data.totals.protein, data.totals.carb, data.totals.fat));
            } else if (r.isLoading()) {
                tvTotal.setText(R.string.loading_short);
            }
        });

        MealChanges.version().observe(getViewLifecycleOwner(), v -> {
            if (!isHidden()) vm.refreshIfStale();
        });

        // Xoay màn hình khi lịch đang mở: gắn lại listener
        @SuppressWarnings("unchecked")
        MaterialDatePicker<Long> restored = (MaterialDatePicker<Long>) getChildFragmentManager().findFragmentByTag(TAG_DATE);
        if (restored != null) restored.addOnPositiveButtonClickListener(sel -> vm.setDate(DateUtils.fromPickerMillis(sel)));
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isHidden()) vm.refreshIfStale();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) vm.refreshIfStale();
    }

    private void openCalendar() {
        MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText(R.string.pick_day)
                .setSelection(DateUtils.toPickerMillis(vm.currentDate()))
                .setCalendarConstraints(new CalendarConstraints.Builder()
                        .setValidator(DateValidatorPointBackward.now()).build())
                .build();
        picker.addOnPositiveButtonClickListener(sel -> vm.setDate(DateUtils.fromPickerMillis(sel)));
        picker.show(getChildFragmentManager(), TAG_DATE);
    }
}
