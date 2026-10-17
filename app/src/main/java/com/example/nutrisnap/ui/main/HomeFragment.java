package com.example.nutrisnap.ui.main;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.example.nutrisnap.R;
import com.example.nutrisnap.data.BodyChanges;
import com.example.nutrisnap.data.MealChanges;
import com.example.nutrisnap.data.model.MealModels.DailyStats;
import com.example.nutrisnap.data.model.MealModels.MealOut;
import com.example.nutrisnap.data.model.ProfileModels.MeResponse;
import com.example.nutrisnap.ui.common.SlowServerNotice;
import com.example.nutrisnap.ui.diary.MealAdapter;
import com.example.nutrisnap.ui.diary.MealDetailSheet;
import com.example.nutrisnap.ui.profile.ProfileActivity;
import com.example.nutrisnap.ui.stats.WaterActivity;
import com.example.nutrisnap.utils.DateUtils;
import com.example.nutrisnap.utils.HomeInsight;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.HomeViewModel;
import com.example.nutrisnap.viewmodel.ProfileViewModel;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.snackbar.Snackbar;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;

/**
 * Trang chủ "Hôm nay" (U11). Số liệu lấy NGUYÊN từ GET /stats/daily (backend cộng); app chỉ hiển thị.
 * Tự tải lại khi có bữa ăn mới / sửa / xóa (MealChanges) hoặc khi kéo để làm mới.
 */
public class HomeFragment extends Fragment {

    private static final Locale VI = new Locale("vi", "VN");
    private static final int UNDO_MS = 5000;
    private HomeViewModel vm;
    private ProfileViewModel profileVm;
    private MealAdapter adapter;
    @Nullable private ColorStateList defaultBigColor;   // màu chữ số lớn ban đầu (để trả lại khi hết vượt)

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        view.findViewById(R.id.btnHomeAi).setOnClickListener(v -> startActivity(new Intent(requireContext(), com.example.nutrisnap.ui.assistant.AssistantActivity.class)));
        vm = new ViewModelProvider(this).get(HomeViewModel.class);
        profileVm = new ViewModelProvider(requireActivity()).get(ProfileViewModel.class);

        SwipeRefreshLayout swipe = view.findViewById(R.id.swipeHome);
        defaultBigColor = ((TextView) view.findViewById(R.id.tvKcalRemaining)).getTextColors();
        View content = view.findViewById(R.id.layoutHomeContent);
        View loading = view.findViewById(R.id.layoutHomeLoading);
        View errorCard = view.findViewById(R.id.cardHomeError);
        TextView tvError = view.findViewById(R.id.tvHomeError);
        SlowServerNotice slow = new SlowServerNotice(view.findViewById(R.id.tvHomeSlow));

        adapter = new MealAdapter(false, meal -> MealDetailSheet.newInstance(meal)
                .show(getParentFragmentManager(), MealDetailSheet.TAG));
        ((RecyclerView) view.findViewById(R.id.rvTodayMeals)).setAdapter(adapter);

        view.findViewById(R.id.btnProfile).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), ProfileActivity.class)));
        view.findViewById(R.id.btnOpenDiary).setOnClickListener(v -> {
            if (requireActivity() instanceof MainShellActivity) ((MainShellActivity) requireActivity()).openDiary();
        });
        view.findViewById(R.id.btnHomeRetry).setOnClickListener(v -> vm.refresh());
        view.findViewById(R.id.btnWater200).setOnClickListener(v -> vm.addWater(200));
        view.findViewById(R.id.btnWater500).setOnClickListener(v -> vm.addWater(500));
        view.findViewById(R.id.cardWater).setOnClickListener(v -> startActivity(new Intent(requireContext(), WaterActivity.class)));
        vm.waterDisplay().observe(getViewLifecycleOwner(), ml -> renderWater(view));
        vm.waterAdded().observe(getViewLifecycleOwner(), e -> {
            HomeViewModel.WaterAdded a = e.getIfNotHandled();
            if (a == null) return;
            Snackbar.make(view, getString(R.string.water_added, a.ml), UNDO_MS)    // 5 giây: đủ thời gian bấm Hoàn tác
                    .setAction(R.string.action_undo, b -> vm.undoWater(a.logId, a.ml))
                    .setAnchorView(requireActivity().findViewById(R.id.fabSnap)).show();
        });
        vm.message().observe(getViewLifecycleOwner(), e -> {
            String m = e.getIfNotHandled();
            if (m != null) Snackbar.make(view, m, Snackbar.LENGTH_LONG).show();
        });
        swipe.setOnRefreshListener(() -> {
            vm.refresh();
            profileVm.load();
        });

        profileVm.me().observe(getViewLifecycleOwner(), r -> {
            if (r != null && r.data != null) renderGreeting(view, r.data);
        });

        vm.state().observe(getViewLifecycleOwner(), r -> {
            if (r == null) return;
            boolean hasData = r.data != null;
            // Lần đầu (chưa có dữ liệu): vòng xoay giữa màn hình; tải lại: biểu tượng kéo để làm mới
            loading.setVisibility(r.isLoading() && !hasData ? View.VISIBLE : View.GONE);
            slow.setLoading(r.isLoading() && !hasData);
            swipe.setRefreshing(r.isLoading() && hasData);
            content.setVisibility(hasData ? View.VISIBLE : View.GONE);
            errorCard.setVisibility(r.status == Resource.Status.ERROR && !hasData ? View.VISIBLE : View.GONE);
            if (r.status == Resource.Status.ERROR && r.error != null) {
                tvError.setText(r.error.message);
                if (hasData) Snackbar.make(view, r.error.message, Snackbar.LENGTH_LONG).show();   // giữ số cũ, báo lỗi nhỏ
            }
            if (hasData) render(view, r.data);
        });

        // Có bữa ăn được thêm / sửa / xóa ở bất kỳ màn hình nào -> tải lại (chỉ khi tab đang hiện)
        MealChanges.version().observe(getViewLifecycleOwner(), v -> {
            if (!isHidden()) vm.refreshIfStale();
        });
        BodyChanges.version().observe(getViewLifecycleOwner(), v -> {
            if (!isHidden()) vm.refreshIfStale();
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isHidden()) {
            vm.refreshIfStale();      // sang ngày mới / quay lại từ màn khác
            profileVm.load();
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) vm.refreshIfStale();   // chuyển lại tab: chỉ gọi mạng nếu dữ liệu đã cũ
    }

    private void renderGreeting(View v, MeResponse me) {
        String name = me.profile != null && me.profile.displayName != null && !me.profile.displayName.isEmpty()
                ? me.profile.displayName : getString(R.string.no_name);
        ((TextView) v.findViewById(R.id.tvGreeting)).setText(getString(R.string.home_greeting, name));
    }

    private void render(View v, HomeViewModel.HomeData data) {
        DailyStats s = data.stats;
        ((TextView) v.findViewById(R.id.tvToday)).setText(DateUtils.weekdayLabel(data.date));
        int overColor = ContextCompat.getColor(requireContext(), R.color.status_over);

        TextView tvBig = v.findViewById(R.id.tvKcalRemaining);
        TextView tvBigLabel = v.findViewById(R.id.tvKcalRemainingLabel);
        TextView tvOver = v.findViewById(R.id.tvOverBadge);
        CircularProgressIndicator ring = v.findViewById(R.id.ringCalories);
        ((TextView) v.findViewById(R.id.tvKcalEaten)).setText(getString(R.string.kcal_value, fmt(s.consumed.kcal)));

        if (s.goal == null) {
            ((TextView) v.findViewById(R.id.tvKcalTarget)).setText(R.string.no_goal);
            tvBig.setText(fmt(s.consumed.kcal));
            tvBigLabel.setText(R.string.label_kcal_eaten_short);
            ring.setProgress(0);
            tvOver.setVisibility(View.GONE);
        } else {
            ((TextView) v.findViewById(R.id.tvKcalTarget)).setText(getString(R.string.kcal_value, fmt(s.goal.kcal)));
            int pct = s.kcalPercent != null ? (int) Math.round(s.kcalPercent) : 0;
            ring.setProgress(Math.min(pct, 100));
            if (s.isOverKcal) {
                // Vượt: đổi màu VÀ đổi chữ (không chỉ dựa vào màu)
                ring.setIndicatorColor(overColor);
                tvBig.setTextColor(overColor);
                tvBig.setText(fmt(s.over.kcal));
                tvBigLabel.setText(R.string.label_kcal_over);
                tvOver.setVisibility(View.VISIBLE);
                tvOver.setText(getString(R.string.over_badge, fmt(s.over.kcal)));
            } else {
                ring.setIndicatorColor(ContextCompat.getColor(requireContext(), R.color.brand_primary));
                if (defaultBigColor != null) tvBig.setTextColor(defaultBigColor);
                tvBig.setText(fmt(s.remaining.kcal));
                tvBigLabel.setText(R.string.label_kcal_remaining);
                tvOver.setVisibility(View.GONE);
            }
        }

        setMacro(v, R.id.tvProtein, R.id.barProtein, R.string.macro_protein, s.consumed.protein,
                s.goal != null ? s.goal.protein : null, R.color.macro_protein, overColor);
        setMacro(v, R.id.tvCarb, R.id.barCarb, R.string.macro_carb, s.consumed.carb,
                s.goal != null ? s.goal.carb : null, R.color.macro_carb, overColor);
        setMacro(v, R.id.tvFat, R.id.barFat, R.string.macro_fat, s.consumed.fat,
                s.goal != null ? s.goal.fat : null, R.color.macro_fat, overColor);

        renderWater(v);

        ((TextView) v.findViewById(R.id.tvInsight)).setText(
                HomeInsight.build(s, ZonedDateTime.now(DateUtils.VN).getHour()));

        List<MealOut> meals = data.meals;
        adapter.submit(meals, getResources().getStringArray(R.array.meal_types));
        v.findViewById(R.id.tvEmptyMeals).setVisibility(data.isEmpty() ? View.VISIBLE : View.GONE);
        v.findViewById(R.id.rvTodayMeals).setVisibility(data.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** Nước: tổng hiển thị = số backend + phần đang chờ (cập nhật lạc quan). */
    private void renderWater(View v) {
        Resource<HomeViewModel.HomeData> r = vm.state().getValue();
        if (r == null || r.data == null) return;
        Integer shown = vm.waterDisplay().getValue();
        int total = shown != null ? shown : r.data.stats.waterMl;
        Integer goal = r.data.stats.goal != null ? r.data.stats.goal.waterMl : null;
        ((TextView) v.findViewById(R.id.tvWater)).setText(goal != null
                ? getString(R.string.water_progress, fmt(total), fmt(goal)) : getString(R.string.water_only, fmt(total)));
    }

    /** "Protein 68 / 110 g" + thanh tiến độ; vượt thì thanh đỏ và thêm chữ "(vượt 10 g)". */
    private void setMacro(View v, int textId, int barId, int labelRes, double eaten, @Nullable Double target,
                          int colorRes, int overColor) {
        TextView tv = v.findViewById(textId);
        LinearProgressIndicator bar = v.findViewById(barId);
        String label = getString(labelRes);
        if (target == null || target <= 0) {
            tv.setText(getString(R.string.macro_eaten_only, label, Math.round(eaten)));
            bar.setProgress(0);
            return;
        }
        boolean over = eaten > target;
        String text = getString(R.string.macro_progress, label, (int) Math.round(eaten), (int) Math.round(target));
        tv.setText(over ? text + " " + getString(R.string.macro_over, Math.round(eaten - target)) : text);
        bar.setProgress((int) Math.min(100, Math.round(eaten / target * 100)));
        bar.setIndicatorColor(over ? overColor : ContextCompat.getColor(requireContext(), colorRes));
    }

    private static String fmt(double v) {
        return String.format(VI, "%,d", Math.round(v));
    }
}
