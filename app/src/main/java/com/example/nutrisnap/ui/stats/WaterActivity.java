package com.example.nutrisnap.ui.stats;

import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.lifecycle.ViewModelProvider;

import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.StatsModels.WaterDay;
import com.example.nutrisnap.data.model.StatsModels.WaterLog;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.utils.ChartData;
import com.example.nutrisnap.utils.DateUtils;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.WaterViewModel;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.Locale;

/** Nước uống (U13). Tổng hiển thị cập nhật lạc quan (WaterViewModel + WaterTally), đồng bộ lại với backend. */
public class WaterActivity extends BaseActivity {

    private static final Locale VI = new Locale("vi", "VN");
    private WaterViewModel vm;
    private View root;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_water);
        vm = new ViewModelProvider(this).get(WaterViewModel.class);
        root = findViewById(android.R.id.content);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationIcon(R.drawable.ic_chevron_left);
        toolbar.setNavigationOnClickListener(v -> finish());

        findViewById(R.id.btnWaterPrev).setOnClickListener(v -> vm.setDate(vm.date().minusDays(1)));
        findViewById(R.id.btnWaterNext).setOnClickListener(v -> vm.setDate(vm.date().plusDays(1)));
        findViewById(R.id.btnAdd200).setOnClickListener(v -> vm.add(200));
        findViewById(R.id.btnAdd500).setOnClickListener(v -> vm.add(500));
        findViewById(R.id.btnAddCustom).setOnClickListener(v -> askNumber(R.string.water_custom_title, R.string.hint_water_ml, null, vm::add));
        findViewById(R.id.btnWaterGoal).setOnClickListener(v -> {
            Resource<WaterDay> d = vm.day().getValue();
            Integer cur = d != null && d.data != null && d.data.goal != null ? d.data.goal.goalMl : null;
            askNumber(R.string.water_goal_title, R.string.hint_water_goal, cur, vm::setGoal);
        });

        vm.displayTotal().observe(this, total -> renderTotal());
        vm.day().observe(this, r -> {
            if (r == null) return;
            if (r.status == Resource.Status.ERROR && r.error != null) Snackbar.make(root, r.error.message, Snackbar.LENGTH_LONG).show();
            renderDay(r.data);
        });
        vm.week().observe(this, r -> {
            if (r != null && r.data != null && r.data.days != null) {
                Charts.water(findViewById(R.id.chartWaterWeek), ChartData.water(r.data.days), this);
            }
        });
        vm.message().observe(this, e -> {
            String m = e.getIfNotHandled();
            if (m != null) Snackbar.make(root, m, Snackbar.LENGTH_LONG).show();
        });
        // Thêm thành công: cho Hoàn tác (xóa đúng lần ghi vừa thêm)
        vm.added().observe(this, e -> {
            WaterViewModel.Added a = e.getIfNotHandled();
            if (a == null) return;
            Snackbar.make(root, getString(R.string.water_added, a.ml), 5000)        // 5 giây để kịp Hoàn tác
                    .setAction(R.string.action_undo, b -> vm.delete(a.logId, a.ml)).show();
        });
        vm.loadIfNeeded();
    }

    private void renderTotal() {
        Resource<WaterDay> r = vm.day().getValue();
        WaterDay d = r != null ? r.data : null;
        int total = vm.displayTotal().getValue() != null ? vm.displayTotal().getValue() : 0;
        Integer goal = d != null && d.goal != null ? d.goal.goalMl : null;
        ((TextView) findViewById(R.id.tvWaterTotal)).setText(goal != null
                ? getString(R.string.water_progress, fmt(total), fmt(goal)) : getString(R.string.water_only, fmt(total)));
        LinearProgressIndicator bar = findViewById(R.id.barWater);
        bar.setProgress(goal != null && goal > 0 ? Math.min(100, Math.round(total * 100f / goal)) : 0);
        String src = d == null || d.goal == null || d.goal.source == null ? getString(R.string.water_goal_none)
                : "goal".equals(d.goal.source) ? getString(R.string.water_goal_from_profile)
                : getString(R.string.water_goal_suggested);
        String remain = goal != null ? getString(R.string.water_remaining, fmt(Math.max(goal - total, 0))) + " · " : "";
        ((TextView) findViewById(R.id.tvWaterGoalSource)).setText(remain + src);
    }

    private void renderDay(WaterDay d) {
        ((TextView) findViewById(R.id.tvWaterDate)).setText(DateUtils.dayLabel(vm.date(), DateUtils.today()));
        findViewById(R.id.btnWaterNext).setEnabled(!vm.isToday());
        findViewById(R.id.layoutWaterButtons).setVisibility(vm.isToday() ? View.VISIBLE : View.GONE);
        renderTotal();
        if (d == null) return;
        ((TextView) findViewById(R.id.tvWaterNote)).setText(d.goal != null ? d.goal.note : "");
        LinearLayout box = findViewById(R.id.containerWaterLogs);
        box.removeAllViews();
        boolean empty = d.entries == null || d.entries.isEmpty();
        findViewById(R.id.tvWaterEmpty).setVisibility(empty ? View.VISIBLE : View.GONE);
        if (empty) return;
        LayoutInflater inf = LayoutInflater.from(this);
        for (int i = d.entries.size() - 1; i >= 0; i--) {         // mới nhất lên đầu
            WaterLog e = d.entries.get(i);
            View row = inf.inflate(R.layout.item_log_row, box, false);
            ((TextView) row.findViewById(R.id.tvLogMain)).setText(getString(R.string.water_entry, fmt(e.amountMl)));
            ((TextView) row.findViewById(R.id.tvLogTime)).setText(DateUtils.timeOf(e.loggedAt));
            row.findViewById(R.id.btnLogEdit).setVisibility(View.GONE);
            row.findViewById(R.id.btnLogDelete).setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.water_delete_title)
                    .setMessage(getString(R.string.water_delete_body, fmt(e.amountMl), DateUtils.timeOf(e.loggedAt)))
                    .setPositiveButton(R.string.action_delete, (dlg, w) -> vm.delete(e.id, e.amountMl))
                    .setNegativeButton(R.string.action_cancel, null)
                    .show());
            box.addView(row);
        }
    }

    interface IntAction { void run(int value); }

    private void askNumber(int titleRes, int hintRes, Integer current, IntAction action) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_number_input, null);
        TextInputLayout til = view.findViewById(R.id.tilNumber);
        TextInputEditText et = view.findViewById(R.id.etNumber);
        til.setHint(hintRes);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        if (current != null) {
            et.setText(String.valueOf(current));
            et.setSelectAllOnFocus(true);
            et.selectAll();                                    // gõ số mới là thay luôn số cũ
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(titleRes)
                .setView(view)
                .setPositiveButton(R.string.action_save, (d, w) -> {
                    try {
                        action.run(Integer.parseInt(et.getText() == null ? "" : et.getText().toString().trim()));
                    } catch (NumberFormatException ex) {
                        Snackbar.make(root, R.string.err_number, Snackbar.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private static String fmt(int v) {
        return String.format(VI, "%,d", v);
    }
}
