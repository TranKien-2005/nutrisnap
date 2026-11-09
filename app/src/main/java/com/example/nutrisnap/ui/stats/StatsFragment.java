package com.example.nutrisnap.ui.stats;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.util.Pair;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.example.nutrisnap.R;
import com.example.nutrisnap.data.BodyChanges;
import com.example.nutrisnap.data.MealChanges;
import com.example.nutrisnap.data.model.StatsModels.DayStat;
import com.example.nutrisnap.data.model.StatsModels.SummaryResponse;
import com.example.nutrisnap.data.model.StatsModels.TopFood;
import com.example.nutrisnap.data.model.StatsModels.WaterRangeDay;
import com.example.nutrisnap.data.model.StatsModels.WeightRange;
import com.example.nutrisnap.ui.common.SlowServerNotice;
import com.example.nutrisnap.utils.ChartData;
import com.example.nutrisnap.utils.DateUtils;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.StatsViewModel;
import com.github.mikephil.charting.charts.CombinedChart;
import com.github.mikephil.charting.charts.LineChart;
import com.github.mikephil.charting.charts.PieChart;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointBackward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.snackbar.Snackbar;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Tab Thống kê (U12): biểu đồ calo theo ngày + đường mục tiêu của từng ngày, tỷ lệ macro, thẻ số liệu, món hay ăn,
 * biểu đồ nước (U13) và cân nặng (U14). Mọi con số lấy NGUYÊN từ backend; app chỉ vẽ.
 */
public class StatsFragment extends Fragment {

    private static final String TAG_RANGE = "stats_range_picker";
    private static final Locale VI = new Locale("vi", "VN");
    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy", VI);
    private static final DateTimeFormatter DM = DateTimeFormatter.ofPattern("dd/MM", VI);

    private StatsViewModel vm;
    private boolean syncingToggle;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_stats, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        vm = new ViewModelProvider(this).get(StatsViewModel.class);
        SwipeRefreshLayout swipe = v.findViewById(R.id.swipeStats);
        View loading = v.findViewById(R.id.layoutStatsLoading);
        View errorCard = v.findViewById(R.id.cardStatsError);
        TextView tvError = v.findViewById(R.id.tvStatsError);
        View empty = v.findViewById(R.id.tvStatsEmpty);
        View content = v.findViewById(R.id.layoutStatsContent);
        SlowServerNotice slow = new SlowServerNotice(v.findViewById(R.id.tvStatsSlow));
        MaterialButtonToggleGroup toggle = v.findViewById(R.id.toggleRange);

        syncToggle(toggle);
        toggle.addOnButtonCheckedListener((g, id, checked) -> {
            if (!checked || syncingToggle) return;
            if (id == R.id.btnRange7) vm.setPreset(StatsViewModel.PRESET_7);
            else if (id == R.id.btnRange30) vm.setPreset(StatsViewModel.PRESET_30);
        });
        // Bấm "Tùy chọn" (kể cả khi đang chọn) luôn mở lịch chọn khoảng
        v.findViewById(R.id.btnRangeCustom).setOnClickListener(b -> openRangePicker());
        swipe.setOnRefreshListener(() -> vm.refresh());
        v.findViewById(R.id.btnStatsRetry).setOnClickListener(b -> vm.refresh());
        com.google.android.material.card.MaterialCardView lead = v.findViewById(R.id.tileAvg);
        lead.setCardBackgroundColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.studio_panel));
        TextView leadValue = lead.findViewById(R.id.tvTileValue);
        leadValue.setTextColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.studio_on_panel));
        leadValue.setTextSize(38);
        ((TextView) lead.findViewById(R.id.tvTileLabel)).setTextColor(
                androidx.core.content.ContextCompat.getColor(requireContext(), R.color.studio_panel_muted));
        v.findViewById(R.id.btnChartDetails).setOnClickListener(b -> {
            View note = v.findViewById(R.id.tvKcalNote);
            boolean show = note.getVisibility() != View.VISIBLE;
            note.setVisibility(show ? View.VISIBLE : View.GONE);
            ((com.google.android.material.button.MaterialButton) b).setText(
                    show ? R.string.refresh_chart_less : R.string.refresh_chart_details);
        });
        v.findViewById(R.id.btnOpenWater).setOnClickListener(b -> startActivity(new Intent(requireContext(), WaterActivity.class)));
        v.findViewById(R.id.btnOpenWeight).setOnClickListener(b -> startActivity(new Intent(requireContext(), WeightActivity.class)));

        vm.state().observe(getViewLifecycleOwner(), r -> {
            if (r == null) return;
            boolean hasData = r.data != null;
            loading.setVisibility(r.isLoading() && !hasData ? View.VISIBLE : View.GONE);
            slow.setLoading(r.isLoading() && !hasData);
            swipe.setRefreshing(r.isLoading() && hasData);
            errorCard.setVisibility(r.status == Resource.Status.ERROR && !hasData ? View.VISIBLE : View.GONE);
            if (r.status == Resource.Status.ERROR && r.error != null) {
                tvError.setText(r.error.message);
                if (hasData) Snackbar.make(v, r.error.message, Snackbar.LENGTH_LONG).show();
            }
            LocalDate[] range = vm.range();
            ((TextView) v.findViewById(R.id.tvRangeLabel)).setText(range[0].format(DM) + " – " + range[1].format(DMY));
            syncToggle(toggle);
            boolean isEmpty = hasData && r.data.isEmpty();
            empty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
            content.setVisibility(hasData && !isEmpty ? View.VISIBLE : View.GONE);   // tránh cả màn số "–" và biểu đồ rỗng
            if (hasData) render(v, r.data);
        });

        MealChanges.version().observe(getViewLifecycleOwner(), x -> { if (!isHidden()) vm.refreshIfStale(); });
        BodyChanges.version().observe(getViewLifecycleOwner(), x -> { if (!isHidden()) vm.refreshIfStale(); });

        @SuppressWarnings("unchecked")
        MaterialDatePicker<Pair<Long, Long>> restored =
                (MaterialDatePicker<Pair<Long, Long>>) getChildFragmentManager().findFragmentByTag(TAG_RANGE);
        if (restored != null) attachRange(restored);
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

    private void syncToggle(MaterialButtonToggleGroup toggle) {
        syncingToggle = true;
        String p = vm.preset();
        toggle.check(StatsViewModel.PRESET_30.equals(p) ? R.id.btnRange30
                : StatsViewModel.PRESET_CUSTOM.equals(p) ? R.id.btnRangeCustom : R.id.btnRange7);
        syncingToggle = false;
    }

    private void openRangePicker() {
        LocalDate[] r = vm.range();
        MaterialDatePicker<Pair<Long, Long>> picker = MaterialDatePicker.Builder.dateRangePicker()
                .setTitleText(R.string.range_custom_title)
                .setSelection(new Pair<>(DateUtils.toPickerMillis(r[0]), DateUtils.toPickerMillis(r[1])))
                .setCalendarConstraints(new CalendarConstraints.Builder().setValidator(DateValidatorPointBackward.now()).build())
                .build();
        attachRange(picker);
        picker.addOnNegativeButtonClickListener(b -> syncToggle(requireView().findViewById(R.id.toggleRange)));
        picker.show(getChildFragmentManager(), TAG_RANGE);
    }

    private void attachRange(MaterialDatePicker<Pair<Long, Long>> picker) {
        picker.addOnPositiveButtonClickListener(sel -> {
            if (sel.first != null && sel.second != null) {
                vm.setCustom(DateUtils.fromPickerMillis(sel.first), DateUtils.fromPickerMillis(sel.second));
            }
        });
    }

    // ---------- Vẽ ----------

    private void render(View v, StatsViewModel.StatsData data) {
        SummaryResponse s = data.summary;
        List<DayStat> days = data.range.days;

        // Thẻ số liệu (trung bình chỉ chia cho ngày CÓ ghi: số backend tính)
        tile(v, R.id.tileAvg, s.averagePerLoggedDay != null ? String.format(VI, "%,.0f kcal", s.averagePerLoggedDay.kcal) : "—",
                getString(R.string.tile_avg));
        tile(v, R.id.tileLogged, s.daysLogged + "/" + s.daysTotal, getString(R.string.tile_logged));
        tile(v, R.id.tileOnTarget, s.daysWithGoal > 0 ? s.daysOnTarget + "/" + s.daysWithGoal : "—",
                getString(R.string.tile_on_target, Math.round(s.tolerancePct)));
        tile(v, R.id.tileGoal, s.averageGoalKcal != null ? String.format(VI, "%,.0f kcal", s.averageGoalKcal) : "—",
                getString(R.string.tile_goal));

        // Calo theo ngày + đường mục tiêu của từng ngày
        ChartData.BarSeries kcal = ChartData.calories(days);
        CombinedChart chartKcal = v.findViewById(R.id.chartKcal);
        Charts.calories(chartKcal, kcal, requireContext());
        String note = getString(R.string.kcal_note_status, s.daysOnTarget, s.daysOver, s.daysUnder);
        ((TextView) v.findViewById(R.id.tvKcalSummary)).setText(note);
        if (!kcal.notLogged.isEmpty()) note += "\n" + getString(R.string.kcal_note_not_logged, ChartData.dateList(kcal.notLogged, kcal.dates));
        if (!kcal.zeroLogged.isEmpty()) note += "\n" + getString(R.string.kcal_note_zero, ChartData.dateList(kcal.zeroLogged, kcal.dates));
        ((TextView) v.findViewById(R.id.tvKcalNote)).setText(note);
        chartKcal.setContentDescription(getString(R.string.cd_chart_kcal, days.size(), s.daysLogged, note));

        // Macro (% năng lượng từ backend)
        PieChart pie = v.findViewById(R.id.chartMacro);
        TextView tvMacro = v.findViewById(R.id.tvMacroText);
        if (s.macroEnergyPct != null) {
            Charts.macros(pie, s.macroEnergyPct, requireContext());
            String txt = getString(R.string.macro_pct_text, ChartData.dec1(s.macroEnergyPct.protein), ChartData.dec1(s.macroEnergyPct.carb), ChartData.dec1(s.macroEnergyPct.fat));
            tvMacro.setText(txt);
            pie.setContentDescription(txt);
        } else {
            pie.clear();
            tvMacro.setText(R.string.chart_no_data);
        }

        // Món hay ăn
        LinearLayout box = v.findViewById(R.id.containerTopFoods);
        while (box.getChildCount() > 1) box.removeViewAt(1);
        if (s.topFoods == null || s.topFoods.isEmpty()) {
            box.addView(line(getString(R.string.chart_no_data)));
        } else {
            int i = 1;
            for (TopFood t : s.topFoods) {
                box.addView(line(getString(R.string.top_food_line, i++, t.name, t.times, t.days)));
            }
        }

        // Nước theo ngày (lấy luôn water_ml trong /stats/range, mục tiêu nước của từng ngày)
        List<WaterRangeDay> water = new ArrayList<>();
        for (DayStat d : days) {
            WaterRangeDay w = new WaterRangeDay();
            w.date = d.date;
            w.totalMl = d.waterMl;
            w.goalMl = d.goal != null ? d.goal.waterMl : null;
            water.add(w);
        }
        Charts.water(v.findViewById(R.id.chartWater), ChartData.water(water), requireContext());

        // Cân nặng
        WeightRange wr = data.weight;
        LineChart chartWeight = v.findViewById(R.id.chartWeight);
        TextView tvWeight = v.findViewById(R.id.tvWeightNote);
        LocalDate[] range = vm.range();
        if (wr != null && wr.days != null && !wr.days.isEmpty()) {
            Charts.weight(chartWeight, ChartData.weight(wr.days, range[0], range[1], wr.targetWeightKg), requireContext());
            tvWeight.setText(getString(R.string.weight_note, ChartData.dec1(wr.firstKg), ChartData.dec1(wr.lastKg), ChartData.signedKg(wr.changeKg)));
        } else {
            chartWeight.clear();
            tvWeight.setText(R.string.weight_none_in_range);
        }
    }

    private void tile(View root, int id, String value, String label) {
        View t = root.findViewById(id);
        ((TextView) t.findViewById(R.id.tvTileValue)).setText(value);
        ((TextView) t.findViewById(R.id.tvTileLabel)).setText(label);
        t.setContentDescription(label + ": " + value);
    }

    private TextView line(String text) {
        TextView tv = new TextView(requireContext());
        tv.setTextAppearance(R.style.TextAppearance_NutriSnap_BodyMedium);
        tv.setPadding(0, 6, 0, 6);
        tv.setText(text);
        return tv;
    }
}
