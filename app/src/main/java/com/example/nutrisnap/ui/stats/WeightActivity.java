package com.example.nutrisnap.ui.stats;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.lifecycle.ViewModelProvider;

import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.StatsModels.GoalSuggestion;
import com.example.nutrisnap.data.model.StatsModels.WeightLog;
import com.example.nutrisnap.data.model.StatsModels.WeightRange;
import com.example.nutrisnap.data.model.StatsModels.WeightSaved;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.utils.ChartData;
import com.example.nutrisnap.utils.DateUtils;
import com.example.nutrisnap.viewmodel.WeightViewModel;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointBackward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.time.LocalDate;
import java.util.Locale;

/**
 * Cân nặng (U14). Chênh bất thường -> hỏi "có nhập nhầm không?". Gợi ý tính lại mục tiêu -> hộp thoại số cũ / số mới,
 * người dùng tự quyết; KHÔNG tự đổi mục tiêu. Giọng văn trung tính, không có phép tính thúc ép.
 */
public class WeightActivity extends BaseActivity {

    private static final String STATE_DATE = "weight_date";
    private static final String TAG_DATE = "weight_date_picker";
    private static final Locale VI = new Locale("vi", "VN");

    private WeightViewModel vm;
    private View root;
    private LocalDate date = DateUtils.today();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_weight);
        vm = new ViewModelProvider(this).get(WeightViewModel.class);
        root = findViewById(android.R.id.content);
        if (savedInstanceState != null && savedInstanceState.getString(STATE_DATE) != null) {
            date = DateUtils.fromApi(savedInstanceState.getString(STATE_DATE));
        }

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationIcon(R.drawable.ic_chevron_left);
        toolbar.setNavigationOnClickListener(v -> finish());
        TextInputLayout til = findViewById(R.id.tilWeight);
        TextInputEditText et = findViewById(R.id.etWeight);
        MaterialButton btnDate = findViewById(R.id.btnWeightDate);
        MaterialButton btnSave = findViewById(R.id.btnSaveWeight);
        renderDate(btnDate);

        btnDate.setOnClickListener(v -> {
            MaterialDatePicker<Long> p = MaterialDatePicker.Builder.datePicker()
                    .setSelection(DateUtils.toPickerMillis(date))
                    .setCalendarConstraints(new CalendarConstraints.Builder().setValidator(DateValidatorPointBackward.now()).build())
                    .build();
            p.addOnPositiveButtonClickListener(sel -> { date = DateUtils.fromPickerMillis(sel); renderDate(btnDate); });
            p.show(getSupportFragmentManager(), TAG_DATE);
        });
        @SuppressWarnings("unchecked")
        MaterialDatePicker<Long> restored = (MaterialDatePicker<Long>) getSupportFragmentManager().findFragmentByTag(TAG_DATE);
        if (restored != null) restored.addOnPositiveButtonClickListener(sel -> { date = DateUtils.fromPickerMillis(sel); renderDate(btnDate); });

        btnSave.setOnClickListener(v -> {
            Double kg = parse(et);
            if (kg == null || kg < 25 || kg > 300) {
                til.setError(getString(R.string.err_weight_range));
                return;
            }
            til.setError(null);
            vm.save(null, kg, date, false);
        });

        MaterialButtonToggleGroup toggle = findViewById(R.id.toggleWeightRange);
        toggle.check(vm.days() == 90 ? R.id.btnWeight90 : R.id.btnWeight30);
        toggle.addOnButtonCheckedListener((g, id, checked) -> { if (checked) vm.setDays(id == R.id.btnWeight90 ? 90 : 30); });

        vm.saving().observe(this, s -> btnSave.setEnabled(!Boolean.TRUE.equals(s)));
        vm.range().observe(this, r -> {
            if (r == null) return;
            if (r.error != null) Snackbar.make(root, r.error.message, Snackbar.LENGTH_LONG).show();
            if (r.data != null) render(r.data);
        });
        vm.message().observe(this, e -> {
            String m = e.getIfNotHandled();
            if (m != null) Snackbar.make(root, m, Snackbar.LENGTH_LONG).show();
        });
        // Chênh bất thường: hỏi lại, KHÔNG chặn cứng
        vm.askConfirm().observe(this, e -> {
            WeightViewModel.Pending p = e.getIfNotHandled();
            if (p == null) return;
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.weight_unusual_title)
                    .setMessage(p.reason)
                    .setPositiveButton(R.string.action_weight_correct, (d, w) -> vm.save(p.editId, p.kg, p.date, true))
                    .setNegativeButton(R.string.action_reenter, null)
                    .show();
        });
        vm.saved().observe(this, e -> {
            WeightSaved s = e.getIfNotHandled();
            if (s == null) return;
            et.setText(null);
            Snackbar.make(root, savedText(s), Snackbar.LENGTH_LONG).show();
            GoalSuggestion g = s.goalSuggestion;
            if (g != null && g.shouldRecalculate && g.currentKcal != null && g.suggestedKcal != null) showSuggestion(g);
        });
        vm.loadIfNeeded();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(STATE_DATE, DateUtils.toApi(date));
    }

    /** Gợi ý tính lại mục tiêu: cho xem số cũ / số mới, người dùng tự quyết (backend không tự đổi). */
    private void showSuggestion(GoalSuggestion g) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.goal_suggest_title)
                .setMessage(getString(R.string.goal_suggest_body, fmt(g.currentKcal), fmt(g.suggestedKcal)))
                .setPositiveButton(R.string.action_update_goal, (d, w) -> vm.recalculateGoal())
                .setNegativeButton(R.string.action_later, null)
                .show();
    }

    /** "Đã lưu 55,6 kg · thay đổi −0,3 kg so với lần trước": chỉ số liệu, không đánh giá. */
    private String savedText(WeightSaved s) {
        String base = getString(R.string.weight_saved, ChartData.dec1(s.entry.weightKg));
        if (s.change != null && s.change.changeKg != null) {
            base += " · " + getString(R.string.weight_change_prev, signed(s.change.changeKg));
        }
        return base;
    }

    private void render(WeightRange w) {
        LocalDate today = DateUtils.today();
        LocalDate from = today.minusDays(vm.days() - 1);
        Charts.weight(findViewById(R.id.chartWeightFull), ChartData.weight(w.days, from, today, w.targetWeightKg), this);
        TextView summary = findViewById(R.id.tvWeightSummary);
        if (w.firstKg != null && w.lastKg != null && w.changeKg != null) {
            String t = getString(R.string.weight_range_summary, vm.days(), ChartData.dec1(w.firstKg), ChartData.dec1(w.lastKg), signed(w.changeKg));
            if (w.targetWeightKg != null) t += "\n" + getString(R.string.weight_target_ref, ChartData.dec1(w.targetWeightKg));
            summary.setText(t);
        } else {
            summary.setText(R.string.weight_none_in_range);
        }
        if (w.entries != null && !w.entries.isEmpty()) {
            WeightLog last = w.entries.get(w.entries.size() - 1);
            ((TextView) findViewById(R.id.tvWeightLast)).setText(getString(R.string.weight_last, ChartData.dec1(last.weightKg),
                    DateUtils.localDateOf(last.loggedAt).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM", VI))));
        }
        LinearLayout box = findViewById(R.id.containerWeightLogs);
        box.removeAllViews();
        boolean empty = w.entries == null || w.entries.isEmpty();
        findViewById(R.id.tvWeightEmpty).setVisibility(empty ? View.VISIBLE : View.GONE);
        if (empty) return;
        LayoutInflater inf = LayoutInflater.from(this);
        for (int i = w.entries.size() - 1; i >= 0; i--) {           // mới nhất lên đầu
            WeightLog e = w.entries.get(i);
            View row = inf.inflate(R.layout.item_log_row, box, false);
            ((TextView) row.findViewById(R.id.tvLogMain)).setText(String.format(VI, "%.1f kg", e.weightKg));
            LocalDate d = DateUtils.localDateOf(e.loggedAt);
            ((TextView) row.findViewById(R.id.tvLogTime)).setText(DateUtils.dayLabel(d, today) + " " + DateUtils.timeOf(e.loggedAt));
            row.findViewById(R.id.btnLogEdit).setOnClickListener(v -> editDialog(e));
            row.findViewById(R.id.btnLogDelete).setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.weight_delete_title)
                    .setMessage(getString(R.string.weight_delete_body, ChartData.dec1(e.weightKg), DateUtils.dayLabel(d, today)))
                    .setPositiveButton(R.string.action_delete, (dlg, x) -> vm.delete(e.id))
                    .setNegativeButton(R.string.action_cancel, null)
                    .show());
            box.addView(row);
        }
    }

    private void editDialog(WeightLog e) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_number_input, null);
        TextInputLayout til = view.findViewById(R.id.tilNumber);
        TextInputEditText et = view.findViewById(R.id.etNumber);
        til.setHint(R.string.hint_weight);
        til.setSuffixText("kg");
        et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        et.setText(String.format(Locale.US, "%.1f", e.weightKg));
        et.setSelectAllOnFocus(true);
        et.selectAll();
        LocalDate d = DateUtils.localDateOf(e.loggedAt);
        new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.weight_edit_title, DateUtils.dayLabel(d, DateUtils.today())))
                .setView(view)
                .setPositiveButton(R.string.action_save, (dlg, w) -> {
                    Double kg = parse(et);
                    if (kg == null) return;
                    vm.save(e.id, kg, d, false);
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void renderDate(MaterialButton b) {
        b.setText(date.equals(DateUtils.today()) ? getString(R.string.today) : DateUtils.dayLabel(date, DateUtils.today()));
    }

    private static Double parse(TextInputEditText et) {
        String s = et.getText() == null ? "" : et.getText().toString().trim().replace(',', '.');
        try {
            return s.isEmpty() ? null : Double.parseDouble(s);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String signed(double v) {
        return ChartData.signedKg(v);
    }

    private static String fmt(Double v) {
        return String.format(VI, "%,.0f", v);
    }
}
