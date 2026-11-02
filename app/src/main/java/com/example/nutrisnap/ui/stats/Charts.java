package com.example.nutrisnap.ui.stats;

import android.content.Context;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Typeface;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.StatsModels.MacroPct;
import com.example.nutrisnap.utils.ChartData;
import com.github.mikephil.charting.charts.Chart;
import com.github.mikephil.charting.charts.CombinedChart;
import com.github.mikephil.charting.charts.LineChart;
import com.github.mikephil.charting.charts.PieChart;
import com.github.mikephil.charting.components.AxisBase;
import com.github.mikephil.charting.components.Legend;
import com.github.mikephil.charting.components.LegendEntry;
import com.github.mikephil.charting.components.LimitLine;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.components.YAxis;
import com.github.mikephil.charting.data.BarData;
import com.github.mikephil.charting.data.BarDataSet;
import com.github.mikephil.charting.data.BarEntry;
import com.github.mikephil.charting.data.CombinedData;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.data.LineData;
import com.github.mikephil.charting.data.LineDataSet;
import com.github.mikephil.charting.data.PieData;
import com.github.mikephil.charting.data.PieDataSet;
import com.github.mikephil.charting.data.PieEntry;
import com.github.mikephil.charting.formatter.ValueFormatter;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Cấu hình MPAndroidChart thống nhất cho mọi biểu đồ: chữ 12sp, nhãn ngày tiếng Việt, chú thích (legend) có
 * nhãn chữ (không chỉ dựa vào màu), tắt phóng to (dễ dùng trên điện thoại). Dữ liệu đầu vào đã được ChartData
 * chuyển thành điểm; ở đây chỉ đổi sang Entry của thư viện.
 */
public final class Charts {

    private static final float TEXT_SP = 12f;
    private static final Locale VI = new Locale("vi", "VN");

    private Charts() { }

    private static int color(Context c, int res) {
        return ContextCompat.getColor(c, res);
    }

    /** Font chung của app cho chữ trên biểu đồ. */
    private static Typeface font(Context c) {
        return ResourcesCompat.getFont(c, R.font.be_vietnam_pro_regular);
    }

    private static void base(Chart<?> chart, Context ctx) {
        chart.getDescription().setEnabled(false);
        chart.setNoDataTextTypeface(font(ctx));
        chart.getLegend().setTypeface(font(ctx));
        chart.getLegend().setForm(Legend.LegendForm.CIRCLE);
        chart.setNoDataText(ctx.getString(R.string.chart_no_data));
        chart.setNoDataTextColor(color(ctx, R.color.placeholder_stroke));
        chart.getLegend().setTextSize(TEXT_SP);
        chart.getLegend().setTextColor(color(ctx, R.color.chart_text));
        chart.getLegend().setWordWrapEnabled(true);
        chart.setExtraBottomOffset(4f);
    }

    /** Trục x theo vị trí ngày: nhãn "T6 09" (≤ 10 ngày) hoặc "09/10". */
    private static void dayAxis(XAxis x, Context ctx, List<LocalDate> dates) {
        x.setPosition(XAxis.XAxisPosition.BOTTOM);
        x.setDrawGridLines(false);
        x.setDrawAxisLine(false);
        x.setTypeface(font(ctx));
        x.setGranularity(1f);
        x.setTextSize(TEXT_SP);
        x.setTextColor(color(ctx, R.color.chart_text));
        x.setAxisMinimum(-0.5f);
        x.setAxisMaximum(dates.size() - 0.5f);
        x.setLabelCount(Math.min(dates.size(), 7));
        final int n = dates.size();
        x.setValueFormatter(new ValueFormatter() {
            @Override
            public String getAxisLabel(float value, AxisBase axis) {
                int i = Math.round(value);
                return i >= 0 && i < n ? ChartData.dayLabel(dates.get(i), n) : "";
            }
        });
    }

    /** Trục Y gọn: bỏ đường trục, lưới nét đứt mảnh. */
    private static void softYAxis(YAxis y, Context ctx) {
        y.setDrawAxisLine(false);
        y.setTypeface(font(ctx));
        y.setGridLineWidth(1f);
        y.enableGridDashedLine(8f, 8f, 0f);
    }

    private static void leftAxis(YAxis y, Context ctx, float max) {
        softYAxis(y, ctx);
        y.setAxisMinimum(0f);
        y.setAxisMaximum(max <= 0 ? 100f : max * 1.15f);
        y.setTextSize(TEXT_SP);
        y.setTextColor(color(ctx, R.color.chart_text));
        y.setGridColor(color(ctx, R.color.chart_grid));
        y.setValueFormatter(new ValueFormatter() {        // trục Y cũng theo kiểu Việt Nam: 2.500
            @Override
            public String getFormattedValue(float value) {
                return ChartData.int0(value);
            }
        });
    }

    private static List<LineDataSet> goalLines(Context ctx, ChartData.BarSeries s, String label) {
        List<LineDataSet> sets = new ArrayList<>();
        boolean first = true;
        for (List<ChartData.Point> seg : s.goalSegments) {
            List<Entry> e = new ArrayList<>();
            for (ChartData.Point p : seg) e.add(new Entry(p.x, p.y));
            LineDataSet ds = new LineDataSet(e, first ? label : "");
            ds.setColor(color(ctx, R.color.chart_goal));
            ds.setLineWidth(1.5f);
            ds.enableDashedLine(12f, 8f, 0f);
            ds.setDrawCircles(false);
            ds.setDrawValues(false);
            ds.setHighlightEnabled(false);
            sets.add(ds);
            first = false;
        }
        return sets;
    }

    // ---------- Calo theo ngày + đường mục tiêu của từng ngày ----------

    public static void calories(@NonNull CombinedChart chart, @NonNull ChartData.BarSeries s, @NonNull Context ctx) {
        base(chart, ctx);
        List<BarEntry> entries = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        for (ChartData.Bar b : s.bars) {
            entries.add(new BarEntry(b.x, b.value));
            colors.add(statusColor(ctx, b.status));
        }
        BarDataSet bars = new BarDataSet(entries, "kcal");
        bars.setColors(colors);
        bars.setValueTextSize(10f);
        bars.setValueTextColor(color(ctx, R.color.chart_text));
        bars.setDrawValues(s.dates.size() <= ChartData.SHORT_RANGE_DAYS);   // khoảng ngắn: ghi số trên cột (cả cột 0)
        bars.setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                return String.format(VI, "%,.0f", value);
            }
        });
        BarData barData = new BarData(bars);
        barData.setBarWidth(0.55f);

        CombinedData data = new CombinedData();
        data.setData(barData);
        LineData lines = new LineData();
        for (LineDataSet ds : goalLines(ctx, s, ctx.getString(R.string.legend_goal))) lines.addDataSet(ds);
        data.setData(lines);

        chart.setDrawOrder(new CombinedChart.DrawOrder[]{CombinedChart.DrawOrder.BAR, CombinedChart.DrawOrder.LINE});
        chart.setData(data);
        dayAxis(chart.getXAxis(), ctx, s.dates);
        leftAxis(chart.getAxisLeft(), ctx, s.maxY);
        chart.getAxisRight().setEnabled(false);
        chart.setScaleEnabled(false);
        chart.setDoubleTapToZoomEnabled(false);
        // Chú thích bằng chữ: mỗi màu có nhãn (không chỉ dựa vào màu)
        Legend legend = chart.getLegend();
        legend.setCustom(new LegendEntry[]{
                entry(ctx.getString(R.string.status_on_target), statusColor(ctx, "on_target"), Legend.LegendForm.CIRCLE),
                entry(ctx.getString(R.string.status_over), statusColor(ctx, "over"), Legend.LegendForm.CIRCLE),
                entry(ctx.getString(R.string.status_under), statusColor(ctx, "under"), Legend.LegendForm.CIRCLE),
                entry(ctx.getString(R.string.legend_goal), color(ctx, R.color.chart_goal), Legend.LegendForm.LINE),
        });
        // Tính lại bố cục chú thích theo danh sách mới; thiếu bước này LegendRenderer đọc vượt mảng và app crash.
        chart.notifyDataSetChanged();
        chart.invalidate();
    }

    private static int statusColor(Context ctx, String status) {
        if ("on_target".equals(status)) return color(ctx, R.color.good);
        if ("over".equals(status)) return color(ctx, R.color.status_over);
        if ("under".equals(status)) return color(ctx, R.color.macro_carb);
        return color(ctx, R.color.placeholder_stroke);    // chưa có mục tiêu
    }

    private static LegendEntry entry(String label, int color, Legend.LegendForm form) {
        LegendEntry e = new LegendEntry();
        e.label = label;
        e.formColor = color;
        e.form = form;
        e.formSize = 10f;
        e.formLineWidth = 2f;
        if (form == Legend.LegendForm.LINE) e.formLineDashEffect = new DashPathEffect(new float[]{8f, 6f}, 0f);
        return e;
    }

    // ---------- Nước theo ngày ----------

    public static void water(@NonNull CombinedChart chart, @NonNull ChartData.BarSeries s, @NonNull Context ctx) {
        base(chart, ctx);
        List<BarEntry> entries = new ArrayList<>();
        for (ChartData.Bar b : s.bars) entries.add(new BarEntry(b.x, b.value));
        BarDataSet bars = new BarDataSet(entries, ctx.getString(R.string.legend_water));
        bars.setColor(color(ctx, R.color.water));
        bars.setValueTextSize(10f);
        bars.setValueTextColor(color(ctx, R.color.chart_text));
        bars.setDrawValues(s.dates.size() <= ChartData.SHORT_RANGE_DAYS);
        bars.setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                return String.format(VI, "%,.0f", value);
            }
        });
        BarData barData = new BarData(bars);
        barData.setBarWidth(0.55f);
        CombinedData data = new CombinedData();
        data.setData(barData);
        LineData lines = new LineData();
        for (LineDataSet ds : goalLines(ctx, s, ctx.getString(R.string.legend_goal))) lines.addDataSet(ds);
        data.setData(lines);
        chart.setDrawOrder(new CombinedChart.DrawOrder[]{CombinedChart.DrawOrder.BAR, CombinedChart.DrawOrder.LINE});
        chart.setData(data);
        dayAxis(chart.getXAxis(), ctx, s.dates);
        leftAxis(chart.getAxisLeft(), ctx, s.maxY);
        chart.getAxisRight().setEnabled(false);
        chart.setScaleEnabled(false);
        chart.setDoubleTapToZoomEnabled(false);
        chart.getLegend().setCustom(new LegendEntry[]{
                entry(ctx.getString(R.string.legend_water_ml), color(ctx, R.color.water), Legend.LegendForm.CIRCLE),
                entry(ctx.getString(R.string.legend_goal), color(ctx, R.color.chart_goal), Legend.LegendForm.LINE)});
        chart.notifyDataSetChanged();
        chart.invalidate();
    }

    // ---------- Tỷ lệ macro (% năng lượng, backend tính, cộng = 100) ----------

    public static void macros(@NonNull PieChart chart, @NonNull MacroPct m, @NonNull Context ctx) {
        base(chart, ctx);
        List<PieEntry> entries = new ArrayList<>();
        entries.add(new PieEntry((float) m.protein, ctx.getString(R.string.macro_protein)));
        entries.add(new PieEntry((float) m.carb, ctx.getString(R.string.macro_carb)));
        entries.add(new PieEntry((float) m.fat, ctx.getString(R.string.macro_fat)));
        PieDataSet ds = new PieDataSet(entries, "");
        ds.setColors(color(ctx, R.color.macro_protein), color(ctx, R.color.macro_carb), color(ctx, R.color.macro_fat));
        ds.setDrawValues(false);                      // vòng mảnh: số % nằm ở dòng chữ bên dưới biểu đồ
        ds.setSliceSpace(3f);
        ds.setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                return String.format(VI, "%.1f%%", value);    // số % từ backend, không tính lại
            }
        });
        chart.setData(new PieData(ds));
        chart.setUsePercentValues(false);
        chart.setDrawEntryLabels(false);              // tên macro nằm ở chú thích + dòng chữ bên dưới
        chart.setHoleRadius(72f);
        chart.setTransparentCircleRadius(0f);
        chart.setHoleColor(Color.TRANSPARENT);
        chart.setCenterText(ctx.getString(R.string.chart_macro_center));
        chart.setCenterTextSize(TEXT_SP);
        chart.setCenterTextTypeface(font(ctx));
        chart.setCenterTextColor(color(ctx, R.color.chart_text));
        chart.setRotationEnabled(false);
        chart.getLegend().setHorizontalAlignment(Legend.LegendHorizontalAlignment.CENTER);
        chart.invalidate();
    }

    // ---------- Cân nặng theo thời gian + đường cân nặng mục tiêu ----------

    public static void weight(@NonNull LineChart chart, @NonNull ChartData.WeightSeries s, @NonNull Context ctx) {
        base(chart, ctx);
        if (s.points.isEmpty()) {
            chart.clear();
            return;
        }
        List<Entry> entries = new ArrayList<>();
        for (ChartData.Point p : s.points) entries.add(new Entry(p.x, p.y));
        LineDataSet ds = new LineDataSet(entries, ctx.getString(R.string.legend_weight));
        ds.setColor(color(ctx, R.color.good));
        ds.setCircleColor(color(ctx, R.color.good));
        ds.setLineWidth(2.5f);
        ds.setCircleRadius(4f);
        ds.setCircleHoleColor(color(ctx, R.color.ns_card));
        ds.setMode(LineDataSet.Mode.HORIZONTAL_BEZIER);
        ds.setDrawFilled(true);
        ds.setFillColor(color(ctx, R.color.good));
        ds.setFillAlpha(36);
        ds.setValueTextSize(10f);
        ds.setDrawValues(s.points.size() <= ChartData.SHORT_RANGE_DAYS);
        ds.setValueTextColor(color(ctx, R.color.chart_text));
        ds.setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                return String.format(VI, "%.1f", value);
            }
        });
        chart.setData(new LineData(ds));
        dayAxis(chart.getXAxis(), ctx, s.dates);
        YAxis y = chart.getAxisLeft();
        y.removeAllLimitLines();
        softYAxis(y, ctx);
        y.setAxisMinimum(s.minY);
        y.setAxisMaximum(s.maxY);
        y.setTextSize(TEXT_SP);
        y.setTextColor(color(ctx, R.color.chart_text));
        y.setGridColor(color(ctx, R.color.chart_grid));
        y.setValueFormatter(new ValueFormatter() {        // 56,7 thay vì 56.7
            @Override
            public String getFormattedValue(float value) {
                return ChartData.dec1(value);
            }
        });
        if (s.target != null) {   // chỉ hiện mục tiêu như một mốc tham chiếu, không kèm phép tính thúc ép
            LimitLine ll = new LimitLine(s.target, ctx.getString(R.string.chart_target_weight, ChartData.dec1(s.target)));
            ll.setLineColor(color(ctx, R.color.chart_goal));
            ll.enableDashedLine(12f, 8f, 0f);
            ll.setTextSize(TEXT_SP);
            ll.setTextColor(color(ctx, R.color.chart_text));
            y.addLimitLine(ll);
        }
        chart.getAxisRight().setEnabled(false);
        chart.setScaleEnabled(false);
        chart.setDoubleTapToZoomEnabled(false);
        chart.invalidate();
    }
}
