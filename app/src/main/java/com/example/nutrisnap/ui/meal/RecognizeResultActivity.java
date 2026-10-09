package com.example.nutrisnap.ui.meal;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.bumptech.glide.Glide;
import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.MealItemDraft;
import com.example.nutrisnap.data.model.MealModels.MealOut;
import com.example.nutrisnap.data.model.MealModels.RecognizeResponse;
import com.example.nutrisnap.data.remote.ApiClient;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.ui.main.MainShellActivity;
import com.example.nutrisnap.utils.DateUtils;
import com.example.nutrisnap.utils.MealTypes;
import com.example.nutrisnap.utils.NutritionCalculator.Nutrition;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.MealResultViewModel;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointBackward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.slider.Slider;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;

/**
 * U06 (kết quả) + U07 (xác nhận, sửa, lưu) + U08 (tìm / nhập tay món). Layout: activity_recognize_result.xml
 *
 * Mở theo 3 cách: có kết quả nhận diện (resultIntent), nhập thủ công từ đầu (manualIntent),
 * hoặc SỬA một bữa đã lưu từ nhật ký (editIntent, U10: PUT /meals/{id}).
 * Mọi chỉnh sửa nằm trong MealResultViewModel; Activity chỉ vẽ lại.
 */
public class RecognizeResultActivity extends BaseActivity {

    private static final String EXTRA_RESULT = "result_json";
    private static final String EXTRA_MEAL_TYPE = "meal_type";
    private static final String EXTRA_DAY = "day";              // yyyy-MM-dd: ngày đang xem ở nhật ký
    private static final String EXTRA_MEAL = "meal_json";       // bữa đã lưu cần sửa
    private static final String TAG_TIME = "time_picker";
    private static final String TAG_DATE = "date_picker";
    private static final String STATE_PICK_DATE = "pick_date";
    @Nullable private LocalDate pickedDate;                     // ngày vừa chọn, chờ chọn giờ
    private static final float SLIDER_MIN = 10f, SLIDER_MAX = 1500f;
    private static final Locale VI = new Locale("vi", "VN");

    private MealResultViewModel vm;
    private LinearLayout container;
    private View root;

    /** Kết quả nhận diện truyền qua Intent dạng JSON (vài KB, an toàn với giới hạn Intent ~1 MB). */
    public static Intent resultIntent(Context ctx, RecognizeResponse r) {
        return new Intent(ctx, RecognizeResultActivity.class).putExtra(EXTRA_RESULT, ApiClient.GSON.toJson(r));
    }

    public static Intent manualIntent(Context ctx, @Nullable String mealType) {
        return manualIntent(ctx, mealType, null);
    }

    /** Nhập tay cho một ngày cụ thể (nút "Thêm bữa nhập tay" ở nhật ký). */
    public static Intent manualIntent(Context ctx, @Nullable String mealType, @Nullable LocalDate day) {
        return new Intent(ctx, RecognizeResultActivity.class).putExtra(EXTRA_MEAL_TYPE, mealType)
                .putExtra(EXTRA_DAY, day != null ? DateUtils.toApi(day) : null);
    }

    /** Sửa bữa đã lưu (dữ liệu bữa vài KB, an toàn với giới hạn Intent). */
    public static Intent editIntent(Context ctx, MealOut meal) {
        return new Intent(ctx, RecognizeResultActivity.class).putExtra(EXTRA_MEAL, ApiClient.GSON.toJson(meal));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_recognize_result);
        vm = new ViewModelProvider(this).get(MealResultViewModel.class);
        root = findViewById(android.R.id.content);

        if (savedInstanceState != null && savedInstanceState.getString(STATE_PICK_DATE) != null) {
            pickedDate = DateUtils.fromApi(savedInstanceState.getString(STATE_PICK_DATE));
        }
        String json = getIntent().getStringExtra(EXTRA_RESULT);
        String mealJson = getIntent().getStringExtra(EXTRA_MEAL);
        if (mealJson != null) {
            vm.initFromMeal(ApiClient.GSON.fromJson(mealJson, MealOut.class));
        } else {
            RecognizeResponse response = json != null ? ApiClient.GSON.fromJson(json, RecognizeResponse.class) : null;
            if (response == null) {   // nhập thủ công: chưa có món nào, không có ảnh
                response = new RecognizeResponse();
                response.mealType = getIntent().getStringExtra(EXTRA_MEAL_TYPE);
            }
            String day = getIntent().getStringExtra(EXTRA_DAY);
            vm.init(response, day != null ? DateUtils.fromApi(day) : null);
        }

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setTitle(vm.isEditing() ? R.string.edit_meal_title
                : json != null ? R.string.result_title : R.string.manual_entry_title);
        toolbar.setNavigationIcon(R.drawable.ic_chevron_left);
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        ImageView ivMeal = findViewById(R.id.ivMeal);
        String url = vm.imageUrl();
        if (url != null) {
            Glide.with(this).load(url).placeholder(R.drawable.bg_placeholder).into(ivMeal);
        } else {
            ivMeal.setVisibility(View.GONE);
        }

        container = findViewById(R.id.containerItems);
        TextView tvTotalKcal = findViewById(R.id.tvTotalKcal);
        TextView tvTotalMacros = findViewById(R.id.tvTotalMacros);
        TextView tvUnresolved = findViewById(R.id.tvUnresolved);
        TextView tvEmpty = findViewById(R.id.tvEmptyItems);
        MaterialButton btnSave = findViewById(R.id.btnSaveMeal);
        MaterialButton btnRetake = findViewById(R.id.btnRetake);

        findViewById(R.id.btnAddItem).setOnClickListener(v ->
                FoodSearchDialog.newInstance(-1, null).show(getSupportFragmentManager(), FoodSearchDialog.TAG));
        btnRetake.setText(json != null && !vm.isEditing() ? R.string.action_retake : R.string.action_cancel);
        btnRetake.setOnClickListener(v -> confirmDiscard());
        btnSave.setOnClickListener(v -> vm.save());

        vm.items().observe(this, this::renderItems);
        vm.summary().observe(this, s -> {
            tvTotalKcal.setText(getString(R.string.kcal_value, String.format(VI, "%,.0f", s.total.kcal)));
            tvTotalMacros.setText(getString(R.string.macros_short, s.total.protein, s.total.carb, s.total.fat));
            tvUnresolved.setVisibility(s.unresolved > 0 ? View.VISIBLE : View.GONE);
            tvUnresolved.setText(getString(R.string.result_unresolved, s.unresolved));
            tvEmpty.setVisibility(s.count == 0 ? View.VISIBLE : View.GONE);
        });

        setupMealTypeAndTime();

        vm.saveState().observe(this, r -> {
            if (r == null) return;
            boolean loading = r.isLoading();
            btnSave.setEnabled(!loading && r.status != Resource.Status.SUCCESS);
            btnSave.setText(loading ? R.string.saving : R.string.action_save_meal);
            if (r.status == Resource.Status.SUCCESS && r.data != null) {
                if (vm.isEditing()) {
                    Toast.makeText(this, getString(R.string.meal_updated, String.format(VI, "%,.0f", r.data.totalKcal)),
                            Toast.LENGTH_LONG).show();
                    finish();     // quay về nhật ký; nhật ký + trang chủ tự tải lại (MealChanges)
                } else {
                    goHome(r.data);
                }
            } else if (r.status == Resource.Status.ERROR && r.error != null) {
                Snackbar.make(root, r.error.message, Snackbar.LENGTH_LONG).show();
            }
        });

        vm.message().observe(this, e -> {
            String msg = e.getIfNotHandled();
            if (msg != null) Snackbar.make(root, msg, Snackbar.LENGTH_LONG).show();
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                confirmDiscard();
            }
        });
    }

    // ---------- Danh sách món ----------

    /** Vẽ lại toàn bộ danh sách (chỉ khi thêm / xóa / đổi món; đổi số gam thì không vẽ lại). */
    private void renderItems(List<MealItemDraft> items) {
        container.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        for (int i = 0; i < items.size(); i++) {
            View row = inflater.inflate(R.layout.item_recognized_food, container, false);
            bindRow(row, i, items.get(i));
            container.addView(row);
        }
    }

    private void bindRow(View row, int index, MealItemDraft d) {
        MaterialCardView card = row.findViewById(R.id.cardItem);
        TextView tvName = row.findViewById(R.id.tvFoodName);
        Chip chip = row.findViewById(R.id.chipConfidence);
        TextView tvAiName = row.findViewById(R.id.tvAiName);
        View tvLow = row.findViewById(R.id.tvLowConfidence);
        View layoutNoData = row.findViewById(R.id.layoutNoData);
        Slider slider = row.findViewById(R.id.sliderGrams);
        TextInputLayout tilGrams = row.findViewById(R.id.tilGrams);
        TextInputEditText etGrams = row.findViewById(R.id.etGrams);
        TextView tvServing = row.findViewById(R.id.tvServingHint);
        TextView tvNutrition = row.findViewById(R.id.tvItemNutrition);

        tvName.setText(getString(R.string.food_name_editable, d.name));
        tvName.setOnClickListener(v -> openSearch(index, d));
        row.findViewById(R.id.btnRemove).setOnClickListener(v -> vm.removeItem(index));

        chip.setVisibility(d.aiConfidence != null ? View.VISIBLE : View.GONE);
        if (d.aiConfidence != null) chip.setText(getString(R.string.ai_confidence, Math.round(d.aiConfidence * 100)));
        boolean renamed = d.aiName != null && !d.aiName.equalsIgnoreCase(d.name);
        tvAiName.setVisibility(renamed ? View.VISIBLE : View.GONE);
        tvAiName.setText(getString(R.string.ai_recognized_as, d.aiName));

        // AI không chắc chắn (confidence < 0.6): tô vàng để người dùng kiểm tra kỹ
        if (d.lowConfidence) {
            card.setCardBackgroundColor(ContextCompat.getColor(this, R.color.status_warning_bg));
            card.setStrokeColor(ContextCompat.getColor(this, R.color.status_warning));
            card.setStrokeWidth(dp(2));
        }
        tvLow.setVisibility(d.lowConfidence ? View.VISIBLE : View.GONE);

        // Chưa có dữ liệu dinh dưỡng: viền đỏ + nút nhập tay / chọn món khác
        boolean noData = d.needsData();
        layoutNoData.setVisibility(noData ? View.VISIBLE : View.GONE);
        if (noData) {
            card.setStrokeColor(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.status_over)));
            card.setStrokeWidth(dp(2));
        }
        row.findViewById(R.id.btnEnterManual).setOnClickListener(v -> openManual(index, d));
        row.findViewById(R.id.btnPickOther).setOnClickListener(v -> openSearch(index, d));
        // Món nhập tay: bấm vào dòng dinh dưỡng để sửa số đã nhập
        tvNutrition.setOnClickListener(d.hasManualNutrition() ? v -> openManual(index, d) : null);

        if (d.defaultServingG != null && d.hasDatabaseNutrition()) {
            String label = d.servingLabel != null ? d.servingLabel : getString(R.string.serving_default_label);
            tvServing.setVisibility(View.VISIBLE);
            tvServing.setText(getString(R.string.serving_hint, label, d.defaultServingG));
            tvServing.setOnClickListener(v -> etGrams.setText(formatGrams(d.defaultServingG)));
        }

        // ----- Số gam: ô nhập và thanh trượt đồng bộ hai chiều -----
        final boolean[] syncing = {false};
        etGrams.setText(formatGrams(d.grams));
        slider.setValue(sliderValue(d.grams));
        updateNutrition(tvNutrition, d);

        etGrams.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                if (syncing[0]) return;
                Double g = parseGrams(s.toString());
                if (g == null) {
                    tilGrams.setError(" ");   // viền đỏ, không chèn chữ (ô hẹp)
                    return;
                }
                tilGrams.setError(null);
                vm.setGrams(index, g);
                syncing[0] = true;
                slider.setValue(sliderValue(g));
                syncing[0] = false;
                updateNutrition(tvNutrition, d);
            }
        });
        slider.addOnChangeListener((s, value, fromUser) -> {
            if (!fromUser || syncing[0]) return;
            vm.setGrams(index, value);
            syncing[0] = true;
            etGrams.setText(formatGrams(value));
            tilGrams.setError(null);
            syncing[0] = false;
            updateNutrition(tvNutrition, d);
        });
    }

    private void updateNutrition(TextView tv, MealItemDraft d) {
        Nutrition n = d.nutrition();
        if (n == null) {
            tv.setText(R.string.result_no_data_short);
            return;
        }
        String text = getString(R.string.item_nutrition, n.kcal, n.protein, n.carb, n.fat);
        tv.setText(d.hasManualNutrition() ? getString(R.string.item_manual_suffix, text) : text);
    }

    private void openSearch(int index, MealItemDraft d) {
        String q = d.aiName != null ? d.aiName : d.name;
        FoodSearchDialog.newInstance(index, q).show(getSupportFragmentManager(), FoodSearchDialog.TAG);
    }

    private void openManual(int index, MealItemDraft d) {
        ManualItemDialog.newInstance(index, d.name).show(getSupportFragmentManager(), ManualItemDialog.TAG);
    }

    // ---------- Loại bữa, giờ ăn ----------

    private void setupMealTypeAndTime() {
        MaterialAutoCompleteTextView actMealType = findViewById(R.id.actMealType);
        String[] labels = getResources().getStringArray(R.array.meal_types);
        vm.mealType().observe(this, code -> actMealType.setText(labels[MealTypes.indexOf(code)], false));
        actMealType.setOnItemClickListener((parent, view, position, id) -> vm.setMealType(MealTypes.codeAt(position)));

        TextInputEditText etEatenAt = findViewById(R.id.etEatenAt);
        vm.eatenAt().observe(this, millis -> {
            if (millis != null) etEatenAt.setText(DateUtils.timeAndDate(millis));
        });
        // Chọn NGÀY rồi GIỜ: sửa bữa sang ngày khác được (U10). Không cho chọn ngày tương lai.
        etEatenAt.setOnClickListener(v -> {
            MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                    .setTitleText(R.string.label_eaten_at)
                    .setSelection(DateUtils.toPickerMillis(vm.eatenAtValue().toLocalDate()))
                    .setCalendarConstraints(new CalendarConstraints.Builder()
                            .setValidator(DateValidatorPointBackward.now()).build())
                    .build();
            attachDateListener(picker);
            picker.show(getSupportFragmentManager(), TAG_DATE);
        });
        // Xoay màn hình khi hộp chọn đang mở: hệ thống tạo lại hộp, phải gắn lại listener
        @SuppressWarnings("unchecked")
        MaterialDatePicker<Long> restoredDate = (MaterialDatePicker<Long>) getSupportFragmentManager().findFragmentByTag(TAG_DATE);
        if (restoredDate != null) attachDateListener(restoredDate);
        MaterialTimePicker restored = (MaterialTimePicker) getSupportFragmentManager().findFragmentByTag(TAG_TIME);
        if (restored != null) attachTimeListener(restored);
    }

    private void attachDateListener(MaterialDatePicker<Long> picker) {
        picker.addOnPositiveButtonClickListener(sel -> {
            pickedDate = DateUtils.fromPickerMillis(sel);
            ZonedDateTime cur = vm.eatenAtValue();
            MaterialTimePicker tp = new MaterialTimePicker.Builder()
                    .setTimeFormat(TimeFormat.CLOCK_24H)
                    .setHour(cur.getHour())
                    .setMinute(cur.getMinute())
                    .setTitleText(R.string.label_eaten_at)
                    .build();
            attachTimeListener(tp);
            tp.show(getSupportFragmentManager(), TAG_TIME);
        });
    }

    private void attachTimeListener(MaterialTimePicker picker) {
        picker.addOnPositiveButtonClickListener(v -> {
            LocalDate day = pickedDate != null ? pickedDate : vm.eatenAtValue().toLocalDate();
            vm.setEatenAt(day, picker.getHour(), picker.getMinute());
            pickedDate = null;
        });
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        if (pickedDate != null) out.putString(STATE_PICK_DATE, DateUtils.toApi(pickedDate));
    }

    // ---------- Thoát, lưu ----------

    private void confirmDiscard() {
        Resource<MealOut> s = vm.saveState().getValue();
        if (!vm.hasItems() || (s != null && s.status == Resource.Status.SUCCESS)) {
            finish();
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.discard_title)
                .setMessage(R.string.discard_body)
                .setPositiveButton(R.string.action_discard, (d, w) -> finish())
                .setNegativeButton(R.string.action_keep_editing, null)
                .show();
    }

    /** Lưu xong: báo tổng calo DO BACKEND TÍNH, đóng màn chụp + kết quả, về trang chủ. */
    private void goHome(MealOut meal) {
        Toast.makeText(this, getString(R.string.meal_saved, String.format(VI, "%,.0f", meal.totalKcal)),
                Toast.LENGTH_LONG).show();
        Intent i = new Intent(this, MainShellActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(i);
        finish();
    }

    // ---------- Tiện ích ----------

    @Nullable
    static Double parseGrams(String s) {
        try {
            double g = Double.parseDouble(s.trim().replace(',', '.'));
            return g > 0 && g <= 5000 ? g : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Slider chỉ nhận giá trị trong [10, 1500] và đúng bước 10, nếu không sẽ báo lỗi. */
    static float sliderValue(double grams) {
        float v = Math.round(grams / 10.0) * 10f;
        return Math.max(SLIDER_MIN, Math.min(SLIDER_MAX, v));
    }

    static String formatGrams(double g) {
        return g == Math.rint(g) ? String.valueOf((long) g) : String.format(Locale.US, "%.1f", g);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
