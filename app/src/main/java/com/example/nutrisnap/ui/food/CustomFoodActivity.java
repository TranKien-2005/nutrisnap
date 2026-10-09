package com.example.nutrisnap.ui.food;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;

import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.MealModels.MyFood;
import com.example.nutrisnap.data.remote.ApiClient;
import com.example.nutrisnap.data.remote.ApiError;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.utils.CustomFoodValidator;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.CustomFoodViewModel;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tạo / sửa món riêng (U09). Món riêng chỉ người tạo thấy; có thể gửi đề xuất để quản trị viên duyệt
 * đưa vào cơ sở dữ liệu chung. Trùng tên món có sẵn (409) -> hỏi "Dùng món có sẵn" hay "Vẫn tạo".
 */
public class CustomFoodActivity extends BaseActivity {

    private static final String EXTRA_FOOD = "food_json";

    private CustomFoodViewModel vm;
    @Nullable private Long editId;
    private TextInputEditText etName, etLabel, etGrams, etKcal, etProtein, etCarb, etFat, etSource;
    private MaterialSwitch switchSuggest;

    public static Intent editIntent(Context ctx, MyFood food) {
        return new Intent(ctx, CustomFoodActivity.class).putExtra(EXTRA_FOOD, ApiClient.GSON.toJson(food));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_custom_food);
        vm = new ViewModelProvider(this).get(CustomFoodViewModel.class);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationIcon(R.drawable.ic_chevron_left);
        toolbar.setNavigationOnClickListener(v -> finish());
        etName = findViewById(R.id.etName);
        etLabel = findViewById(R.id.etLabel);
        etGrams = findViewById(R.id.etGrams);
        etKcal = findViewById(R.id.etKcal);
        etProtein = findViewById(R.id.etProtein);
        etCarb = findViewById(R.id.etCarb);
        etFat = findViewById(R.id.etFat);
        etSource = findViewById(R.id.etSource);
        switchSuggest = findViewById(R.id.switchSuggest);
        TextInputLayout tilSource = findViewById(R.id.tilSource);
        TextView tvWarnings = findViewById(R.id.tvWarnings);
        MaterialButton btnSave = findViewById(R.id.btnSaveFood);
        View root = findViewById(android.R.id.content);

        String json = getIntent().getStringExtra(EXTRA_FOOD);
        if (json != null) {
            MyFood f = ApiClient.GSON.fromJson(json, MyFood.class);
            editId = f.id;
            toolbar.setTitle(R.string.custom_food_edit_title);
            switchSuggest.setVisibility(View.GONE);      // đề xuất món đã có: dùng nút ở "Món của tôi"
            if (savedInstanceState == null) fill(f);
        } else if (savedInstanceState == null) {
            etLabel.setText(R.string.serving_default_label);
        }
        switchSuggest.setOnCheckedChangeListener((b, on) -> {
            tilSource.setVisibility(on ? View.VISIBLE : View.GONE);
            btnSave.setText(on ? R.string.action_send_suggestion : R.string.action_save);
        });

        // Cảnh báo tính lại mỗi khi gõ (calo lệch 4P + 4C + 9F...): chỉ nhắc, không chặn
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                CustomFoodValidator.Result r = CustomFoodValidator.validate(text(etName), text(etLabel), num(etGrams),
                        num(etKcal), num(etProtein), num(etCarb), num(etFat));
                tvWarnings.setVisibility(r.ok() && !r.warnings.isEmpty() ? View.VISIBLE : View.GONE);
                tvWarnings.setText(TextUtils.join("\n", r.warnings));
            }
        };
        for (TextInputEditText et : new TextInputEditText[]{etGrams, etKcal, etProtein, etCarb, etFat}) {
            et.addTextChangedListener(watcher);
        }

        btnSave.setOnClickListener(v -> save(false));

        vm.fieldErrors().observe(this, errors -> {
            setError(R.id.tilName, errors, CustomFoodValidator.F_NAME);
            setError(R.id.tilLabel, errors, CustomFoodValidator.F_LABEL);
            setError(R.id.tilGrams, errors, CustomFoodValidator.F_GRAMS);
            setError(R.id.tilKcal, errors, CustomFoodValidator.F_KCAL);
            setError(R.id.tilProtein, errors, CustomFoodValidator.F_PROTEIN);
            setError(R.id.tilCarb, errors, CustomFoodValidator.F_CARB);
            setError(R.id.tilFat, errors, CustomFoodValidator.F_FAT);
        });

        vm.saveState().observe(this, r -> {
            if (r == null) return;
            btnSave.setEnabled(!r.isLoading());
            if (r.status == Resource.Status.SUCCESS && r.data != null) {
                vm.saveState().removeObservers(this);
                List<String> warn = r.data.warnings != null ? r.data.warnings : new ArrayList<>();
                String msg = switchSuggest.isChecked() ? getString(R.string.suggest_sent) : getString(R.string.food_saved);
                if (warn.isEmpty()) {
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                    finish();
                } else {   // đã lưu, nhưng nhắc người dùng kiểm tra lại số liệu
                    new MaterialAlertDialogBuilder(this)
                            .setTitle(msg)
                            .setMessage(TextUtils.join("\n", warn))
                            .setPositiveButton(R.string.action_ok, (d, w) -> finish())
                            .setCancelable(false)
                            .show();
                }
            } else if (r.status == Resource.Status.ERROR && r.error != null) {
                if (r.error.is("DUPLICATE_FOOD")) showDuplicate(r.error);
                else Snackbar.make(root, r.error.message, Snackbar.LENGTH_LONG).show();
            }
        });
    }

    private void save(boolean allowDuplicate) {
        vm.save(editId, text(etName), text(etLabel), num(etGrams), num(etKcal), num(etProtein), num(etCarb), num(etFat),
                editId == null && switchSuggest.isChecked(), text(etSource), allowDuplicate);
    }

    /** 409: đã có món trùng tên -> gợi ý dùng món sẵn có (tìm ở ô tìm món), hoặc vẫn tạo. */
    private void showDuplicate(ApiError err) {
        List<String> names = new ArrayList<>();
        if (err.details != null && err.details.has("existing") && err.details.get("existing").isJsonArray()) {
            JsonArray arr = err.details.getAsJsonArray("existing");
            for (JsonElement e : arr) names.add("• " + e.getAsJsonObject().get("name_vi").getAsString());
        }
        MaterialAlertDialogBuilder b = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.duplicate_title)
                .setMessage(getString(R.string.duplicate_body, TextUtils.join("\n", names)))
                .setPositiveButton(R.string.action_use_existing, (d, w) -> finish());
        if (!switchSuggest.isChecked()) {      // đề xuất trùng món chung thì không cho gửi
            b.setNegativeButton(R.string.action_create_anyway, (d, w) -> save(true));
        }
        b.show();
    }

    private void fill(MyFood f) {
        double g = f.defaultServingG != null ? f.defaultServingG : 100;
        double factor = g / 100.0;     // backend lưu / 100 g, form nhập theo khẩu phần
        etName.setText(f.nameVi);
        etLabel.setText(f.servingLabel != null ? f.servingLabel : getString(R.string.serving_default_label));
        etGrams.setText(fmt(g));
        if (f.kcal100g != null) etKcal.setText(fmt(f.kcal100g * factor));
        if (f.protein100g != null) etProtein.setText(fmt(f.protein100g * factor));
        if (f.carb100g != null) etCarb.setText(fmt(f.carb100g * factor));
        if (f.fat100g != null) etFat.setText(fmt(f.fat100g * factor));
    }

    private void setError(int tilId, Map<String, String> errors, String key) {
        ((TextInputLayout) findViewById(tilId)).setError(errors != null ? errors.get(key) : null);
    }

    private static String text(TextInputEditText et) {
        return et.getText() == null ? "" : et.getText().toString().trim();
    }

    @Nullable
    private static Double num(TextInputEditText et) {
        String s = text(et).replace(',', '.');
        if (s.isEmpty()) return null;
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String fmt(double v) {
        double r = Math.round(v * 10) / 10.0;
        return r == Math.rint(r) ? String.valueOf((long) r) : String.format(Locale.US, "%.1f", r);
    }
}
