package com.example.nutrisnap.ui.profile;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.TextView;

import androidx.lifecycle.ViewModelProvider;

import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.ProfileModels.Goal;
import com.example.nutrisnap.data.model.ProfileModels.MeResponse;
import com.example.nutrisnap.data.model.ProfileModels.Profile;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.ui.common.Navigator;
import com.example.nutrisnap.ui.common.SlowServerNotice;
import com.example.nutrisnap.utils.CalorieCalculator;
import com.example.nutrisnap.utils.CalorieCalculator.ActivityLevel;
import com.example.nutrisnap.utils.CalorieCalculator.Gender;
import com.example.nutrisnap.utils.CalorieCalculator.GoalType;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.utils.Validators;
import com.example.nutrisnap.viewmodel.ProfileSetupViewModel;
import com.example.nutrisnap.viewmodel.ProfileSetupViewModel.Form;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointBackward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * U03 + U04: thiết lập / sửa hồ sơ và mục tiêu. Layout: res/layout/activity_profile_setup.xml
 * Mở với EXTRA_EDIT = true từ màn Hồ sơ để sửa (lưu xong quay lại), ngược lại là thiết lập lần đầu.
 */
public class ProfileSetupActivity extends BaseActivity {

    public static final String EXTRA_EDIT = "edit";
    private static final Locale VI = new Locale("vi", "VN");

    private ProfileSetupViewModel vm;
    private boolean editMode;

    private TextInputEditText etDisplayName, etBirthDate, etHeight, etWeight, etTargetWeight, etAllergies;
    private TextInputLayout tilBirthDate, tilHeight, tilWeight, tilActivity, tilTargetWeight;
    private MaterialAutoCompleteTextView actActivity, actDiet;
    private MaterialButtonToggleGroup toggleGender;
    private ChipGroup chipGoal;
    private Chip chipLose;
    private Slider sliderPace;
    private TextView tvPaceLabel, tvBmi, tvBmrTdee, tvTargetKcal, tvMacros, tvWarning, tvGoalError, tvError;
    private MaterialCheckBox cbPregnant, cbCondition;
    private String[] activityItems, dietItems;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_profile_setup);
        vm = new ViewModelProvider(this).get(ProfileSetupViewModel.class);
        editMode = getIntent().getBooleanExtra(EXTRA_EDIT, false);
        bindViews();

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        if (editMode) {
            toolbar.setTitle(R.string.profile_edit_title);
            toolbar.setNavigationIcon(R.drawable.ic_chevron_left);
            toolbar.setNavigationOnClickListener(v -> finish());
        }

        setupInputs();
        observeViewModel();
        vm.loadExisting();
        recompute();
    }

    private void bindViews() {
        etDisplayName = findViewById(R.id.etDisplayName);
        etBirthDate = findViewById(R.id.etBirthDate);
        etHeight = findViewById(R.id.etHeight);
        etWeight = findViewById(R.id.etWeight);
        etTargetWeight = findViewById(R.id.etTargetWeight);
        etAllergies = findViewById(R.id.etAllergies);
        tilBirthDate = findViewById(R.id.tilBirthDate);
        tilHeight = findViewById(R.id.tilHeight);
        tilWeight = findViewById(R.id.tilWeight);
        tilActivity = findViewById(R.id.tilActivity);
        tilTargetWeight = findViewById(R.id.tilTargetWeight);
        actActivity = findViewById(R.id.actActivityLevel);
        actDiet = findViewById(R.id.actDietType);
        toggleGender = findViewById(R.id.toggleGender);
        chipGoal = findViewById(R.id.chipGoal);
        chipLose = findViewById(R.id.chipLose);
        sliderPace = findViewById(R.id.sliderPace);
        tvPaceLabel = findViewById(R.id.tvPaceLabel);
        tvBmi = findViewById(R.id.tvBmi);
        tvBmrTdee = findViewById(R.id.tvBmrTdee);
        tvTargetKcal = findViewById(R.id.tvTargetKcal);
        tvMacros = findViewById(R.id.tvMacros);
        tvWarning = findViewById(R.id.tvWarning);
        tvGoalError = findViewById(R.id.tvGoalError);
        tvError = findViewById(R.id.tvError);
        cbPregnant = findViewById(R.id.cbPregnant);
        cbCondition = findViewById(R.id.cbCondition);
        activityItems = getResources().getStringArray(R.array.activity_levels);
        dietItems = getResources().getStringArray(R.array.diet_types);
    }

    private void setupInputs() {
        // Ngày sinh: chỉ chọn bằng lịch, không gõ tay; không cho chọn ngày trong tương lai
        etBirthDate.setOnClickListener(v -> openDatePicker());
        tilBirthDate.setEndIconOnClickListener(v -> openDatePicker());

        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { recompute(); }
        };
        for (TextView tv : new TextView[]{etBirthDate, etHeight, etWeight, etTargetWeight, actActivity}) {
            tv.addTextChangedListener(watcher);
        }
        toggleGender.addOnButtonCheckedListener((g, id, checked) -> recompute());
        chipGoal.setOnCheckedStateChangeListener((g, ids) -> recompute());
        sliderPace.addOnChangeListener((s, value, fromUser) -> recompute());
        cbPregnant.setOnCheckedChangeListener((b, c) -> recompute());
        cbCondition.setOnCheckedChangeListener((b, c) -> recompute());

        MaterialButton btnSave = findViewById(R.id.btnSave);
        btnSave.setOnClickListener(v -> vm.save(readForm()));
    }

    private void openDatePicker() {
        if (getSupportFragmentManager().findFragmentByTag("birth") != null) return;
        Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        int[] current = parseBirth(text(etBirthDate));
        if (current != null) utc.set(current[0], current[1] - 1, current[2]);
        else utc.set(2000, Calendar.JANUARY, 1);
        MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText(R.string.hint_birth_date)
                .setSelection(utc.getTimeInMillis())
                .setCalendarConstraints(new CalendarConstraints.Builder()
                        .setValidator(DateValidatorPointBackward.now()).build())
                .build();
        picker.addOnPositiveButtonClickListener(millis -> {
            Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            c.setTimeInMillis(millis);
            etBirthDate.setText(String.format(Locale.US, "%02d/%02d/%04d",
                    c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1, c.get(Calendar.YEAR)));
        });
        picker.show(getSupportFragmentManager(), "birth");
    }

    /** Đọc toàn bộ form hiện tại (không lưu trạng thái riêng: view tự giữ khi xoay màn hình). */
    private Form readForm() {
        Form f = new Form();
        f.displayName = text(etDisplayName);
        int genderId = toggleGender.getCheckedButtonId();
        f.gender = genderId == R.id.btnMale ? Gender.MALE : genderId == R.id.btnFemale ? Gender.FEMALE : null;
        f.birthDate = parseBirth(text(etBirthDate));
        f.heightCm = Validators.parseNumber(text(etHeight));
        f.weightKg = Validators.parseNumber(text(etWeight));
        f.targetWeightKg = Validators.parseNumber(text(etTargetWeight));
        int a = Arrays.asList(activityItems).indexOf(actActivity.getText().toString());
        f.activity = a >= 0 ? ActivityLevel.values()[a] : null;
        int goalId = chipGoal.getCheckedChipId();
        f.goal = goalId == R.id.chipLose ? GoalType.LOSE : goalId == R.id.chipMaintain ? GoalType.MAINTAIN
                : goalId == R.id.chipGain ? GoalType.GAIN : goalId == R.id.chipMuscle ? GoalType.MUSCLE : null;
        f.pace = sliderPace.getValue();
        f.dietType = actDiet.getText().toString().trim().isEmpty() ? null : actDiet.getText().toString().trim();
        f.allergiesText = text(etAllergies);
        f.pregnant = cbPregnant.isChecked();
        f.condition = cbCondition.isChecked();
        return f;
    }

    private void recompute() {
        if (vm != null) vm.onFormChanged(readForm());
    }

    private void observeViewModel() {
        SlowServerNotice notice = new SlowServerNotice(findViewById(R.id.tvNotice));
        View progress = findViewById(R.id.progress);
        MaterialButton btnSave = findViewById(R.id.btnSave);

        vm.preview().observe(this, this::renderPreview);

        vm.fieldErrors().observe(this, this::renderErrors);

        vm.loadState().observe(this, r -> {
            if (r == null) return;
            if (r.status == Resource.Status.SUCCESS && r.data != null && vm.takePrefill()) prefill(r.data);
        });

        vm.saveState().observe(this, r -> {
            if (r == null) return;
            boolean loading = r.isLoading();
            btnSave.setEnabled(!loading);
            progress.setVisibility(loading ? View.VISIBLE : View.GONE);
            notice.setLoading(loading);
            boolean failed = r.status == Resource.Status.ERROR && r.error != null;
            tvError.setVisibility(failed ? View.VISIBLE : View.GONE);
            if (failed) tvError.setText(r.error.message);
            if (r.status == Resource.Status.SUCCESS) {
                if (editMode) {
                    setResult(RESULT_OK);
                    finish();
                } else {
                    Navigator.afterLogin(this, true);
                }
            }
        });
    }

    private void renderPreview(ProfileSetupViewModel.Preview p) {
        if (p == null) return;
        // BR10: khóa lựa chọn giảm cân nếu không phù hợp
        chipLose.setEnabled(p.loseAllowed);
        if (!p.loseAllowed && chipLose.isChecked()) chipGoal.check(R.id.chipMaintain);

        boolean lose = chipGoal.getCheckedChipId() == R.id.chipLose;
        boolean maintain = chipGoal.getCheckedChipId() == R.id.chipMaintain;
        sliderPace.setVisibility(lose ? View.VISIBLE : View.GONE);
        tvPaceLabel.setVisibility(lose ? View.VISIBLE : View.GONE);
        tvPaceLabel.setText(getString(R.string.label_pace_value, String.format(VI, "%.2f", sliderPace.getValue())));
        tilTargetWeight.setVisibility(maintain ? View.GONE : View.VISIBLE);

        CalorieCalculator.Result r = p.result;
        if (r == null) {
            tvBmi.setText(p.missingMessage != null ? p.missingMessage : "");
            tvBmrTdee.setText("");
            tvTargetKcal.setText("");
            tvMacros.setText("");
        } else {
            tvBmi.setText(getString(R.string.result_bmi, String.format(VI, "%.1f", r.bmi), CalorieCalculator.bmiCategory(r.bmi)));
            tvBmrTdee.setText(getString(R.string.result_bmr_tdee, fmt(r.bmr), fmt(r.tdee)));
            tvTargetKcal.setText(getString(R.string.result_target, fmt(r.targetKcal)));
            tvMacros.setText(getString(R.string.result_macros, r.proteinG, r.carbG, r.fatG, fmt(r.waterMl)));
        }

        StringBuilder w = new StringBuilder();
        if (!p.loseAllowed) w.append(getString(R.string.warn_lose_not_allowed)).append('\n');
        if (r != null) for (String s : r.warnings) w.append(s).append('\n');
        tvWarning.setVisibility(w.length() > 0 ? View.VISIBLE : View.GONE);
        tvWarning.setText(w.toString().trim());
    }

    private void renderErrors(Map<String, String> e) {
        tilBirthDate.setError(e.get(ProfileSetupViewModel.F_BIRTH));
        tilHeight.setError(e.get(ProfileSetupViewModel.F_HEIGHT));
        tilWeight.setError(e.get(ProfileSetupViewModel.F_WEIGHT));
        tilActivity.setError(e.get(ProfileSetupViewModel.F_ACTIVITY));
        tilTargetWeight.setError(e.get(ProfileSetupViewModel.F_TARGET));
        String goalErr = e.get(ProfileSetupViewModel.F_GOAL);
        String genderErr = e.get(ProfileSetupViewModel.F_GENDER);
        String combined = goalErr != null ? goalErr : genderErr;
        tvGoalError.setVisibility(combined != null ? View.VISIBLE : View.GONE);
        tvGoalError.setText(combined);
        if (!e.isEmpty()) tvError.setVisibility(View.GONE);
    }

    /** Điền dữ liệu đã lưu trên server vào form (lần đầu mở màn hình). */
    private void prefill(MeResponse me) {
        Profile p = me.profile;
        if (p == null) return;
        if (p.displayName != null) etDisplayName.setText(p.displayName);
        if ("male".equals(p.gender)) toggleGender.check(R.id.btnMale);
        if ("female".equals(p.gender)) toggleGender.check(R.id.btnFemale);
        if (p.birthDate != null && p.birthDate.length() >= 10) {
            etBirthDate.setText(p.birthDate.substring(8, 10) + "/" + p.birthDate.substring(5, 7) + "/" + p.birthDate.substring(0, 4));
        }
        if (p.heightCm != null) etHeight.setText(num(p.heightCm));
        if (p.weightKg != null) etWeight.setText(num(p.weightKg));
        ActivityLevel level = ActivityLevel.fromApi(p.activityLevel);
        if (level != null) actActivity.setText(activityItems[level.ordinal()], false);
        if (p.dietType != null) actDiet.setText(p.dietType, false);
        if (p.allergies != null) etAllergies.setText(String.join(", ", p.allergies));
        List<String> flags = p.healthFlags;
        cbPregnant.setChecked(flags != null && (flags.contains("pregnant") || flags.contains("breastfeeding")));
        cbCondition.setChecked(flags != null && flags.contains("chronic_condition"));

        Goal g = me.goal;
        if (g != null) {
            GoalType type = GoalType.fromApi(g.goalType);
            if (type == GoalType.LOSE) chipGoal.check(R.id.chipLose);
            if (type == GoalType.MAINTAIN) chipGoal.check(R.id.chipMaintain);
            if (type == GoalType.GAIN) chipGoal.check(R.id.chipGain);
            if (type == GoalType.MUSCLE) chipGoal.check(R.id.chipMuscle);
            if (g.targetWeightKg != null) etTargetWeight.setText(num(g.targetWeightKg));
            if (g.paceKgPerWeek != null && g.paceKgPerWeek >= 0.25 && g.paceKgPerWeek <= 0.75) {
                sliderPace.setValue((float) (Math.round(g.paceKgPerWeek * 4) / 4.0));
            }
        }
        recompute();
    }

    // ===================== Tiện ích =====================

    private static String text(TextView tv) {
        return tv.getText() == null ? "" : tv.getText().toString();
    }

    /** "15/03/2001" -> {2001, 3, 15}; null nếu sai định dạng. */
    static int[] parseBirth(String s) {
        if (s == null || !s.matches("\\d{2}/\\d{2}/\\d{4}")) return null;
        return new int[]{Integer.parseInt(s.substring(6, 10)), Integer.parseInt(s.substring(3, 5)),
                Integer.parseInt(s.substring(0, 2))};
    }

    private static String num(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    private static String fmt(double v) {
        return String.format(VI, "%,.0f", v);
    }
}
