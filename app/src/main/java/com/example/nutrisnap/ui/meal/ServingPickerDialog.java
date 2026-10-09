package com.example.nutrisnap.ui.meal;

import android.app.Dialog;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.MealModels.FoodItem;
import com.example.nutrisnap.data.model.MealModels.Serving;
import com.example.nutrisnap.data.remote.ApiClient;
import com.example.nutrisnap.utils.NutritionCalculator.Nutrition;
import com.example.nutrisnap.utils.PortionCalculator;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.MealResultViewModel;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * U08: sau khi chọn món ở ô tìm kiếm -> chọn khẩu phần (lấy từ GET /foods/{id}: khẩu phần mẫu, các khẩu phần
 * thêm, luôn có 100 g) và số lượng; xem trước dinh dưỡng; thêm vào bữa với số gam = khẩu phần × số lượng.
 */
public class ServingPickerDialog extends DialogFragment {

    public static final String TAG = "serving_picker";
    private static final String ARG_INDEX = "index";
    private static final String ARG_FOOD = "food_json";
    private static final String STATE_SERVING = "serving";
    private static final Locale VI = new Locale("vi", "VN");

    private final List<Serving> servings = new ArrayList<>();
    private int selected = 0;

    public static ServingPickerDialog newInstance(int index, FoodItem food) {
        ServingPickerDialog d = new ServingPickerDialog();
        Bundle b = new Bundle();
        b.putInt(ARG_INDEX, index);
        b.putString(ARG_FOOD, ApiClient.GSON.toJson(food));
        d.setArguments(b);
        return d;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle state) {
        MealResultViewModel vm = new ViewModelProvider(requireActivity()).get(MealResultViewModel.class);
        int index = requireArguments().getInt(ARG_INDEX);
        FoodItem food = ApiClient.GSON.fromJson(requireArguments().getString(ARG_FOOD), FoodItem.class);
        if (state != null) selected = state.getInt(STATE_SERVING, 0);

        View view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_serving_picker, null);
        TextView tvPer100 = view.findViewById(R.id.tvPer100);
        View progress = view.findViewById(R.id.progressServings);
        ChipGroup chips = view.findViewById(R.id.chipServings);
        TextInputLayout tilQty = view.findViewById(R.id.tilQuantity);
        TextInputEditText etQty = view.findViewById(R.id.etQuantity);
        TextView tvPreview = view.findViewById(R.id.tvPreview);

        tvPer100.setText(food.kcal100g != null
                ? String.format(VI, "%.0f kcal / 100 g", food.kcal100g) : getString(R.string.search_item_no_data));
        if (state == null) etQty.setText("1");

        Runnable refresh = () -> updatePreview(food, etQty, tilQty, tvPreview);
        etQty.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { refresh.run(); }
        });
        view.findViewById(R.id.btnMinus).setOnClickListener(v -> step(etQty, -0.5));
        view.findViewById(R.id.btnPlus).setOnClickListener(v -> step(etQty, 0.5));
        chips.setOnCheckedStateChangeListener((g, ids) -> {
            if (!ids.isEmpty()) {
                selected = ids.get(0) - 1;     // id chip = vị trí + 1 (tránh id 0)
                refresh.run();
            }
        });

        // Danh sách khẩu phần từ backend; lỗi mạng thì dùng khẩu phần mẫu + 100 g có sẵn trong kết quả tìm
        setServings(chips, fallbackServings(food));
        refresh.run();
        vm.loadFood(food.id);
        vm.foodDetail().observe(this, r -> {
            if (r == null) return;
            progress.setVisibility(r.isLoading() ? View.VISIBLE : View.GONE);
            if (r.status == Resource.Status.SUCCESS && r.data != null && r.data.id == food.id
                    && r.data.servings != null && !r.data.servings.isEmpty()) {
                setServings(chips, r.data.servings);
                refresh.run();
            }
        });

        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(food.nameVi)
                .setView(view)
                .setPositiveButton(index < 0 ? R.string.action_add : R.string.action_change, null)
                .setNegativeButton(R.string.action_cancel, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            double qty = PortionCalculator.parseQuantity(text(etQty));
            Serving s = current();
            if (s == null || !PortionCalculator.isValidQuantity(qty)
                    || PortionCalculator.grams(s.grams, qty) > PortionCalculator.MAX_GRAMS) {
                tilQty.setError(getString(R.string.err_quantity));
                return;
            }
            vm.chooseFood(index, food, PortionCalculator.grams(s.grams, qty));
            dismiss();
        }));
        return dialog;
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(STATE_SERVING, selected);
    }

    private void setServings(ChipGroup chips, List<Serving> list) {
        servings.clear();
        servings.addAll(list);
        chips.removeAllViews();
        int def = 0;
        for (int i = 0; i < list.size(); i++) {
            Serving s = list.get(i);
            Chip c = new Chip(requireContext());
            c.setId(i + 1);
            c.setCheckable(true);
            c.setText(s.label.equals("100 g") ? s.label : String.format(VI, "%s (%.0f g)", s.label, s.grams));
            chips.addView(c);
            if (s.isDefault) def = i;
        }
        if (selected >= list.size()) selected = def;
        chips.check((selected < list.size() ? selected : def) + 1);
    }

    @Nullable
    private Serving current() {
        return selected >= 0 && selected < servings.size() ? servings.get(selected) : null;
    }

    private void updatePreview(FoodItem food, TextInputEditText etQty, TextInputLayout til, TextView tv) {
        double qty = PortionCalculator.parseQuantity(text(etQty));
        Serving s = current();
        if (s == null) return;
        if (!PortionCalculator.isValidQuantity(qty)) {
            til.setError(" ");
            tv.setText(R.string.err_quantity);
            return;
        }
        til.setError(null);
        double grams = PortionCalculator.grams(s.grams, qty);
        Nutrition n = PortionCalculator.preview(food.kcal100g, food.protein100g, food.carb100g, food.fat100g, s.grams, qty);
        String head = String.format(VI, "%s × %s = %s g", s.label, trim(qty), trim(grams));
        tv.setText(n == null ? head + "\n" + getString(R.string.result_no_data_short)
                : head + "\n" + getString(R.string.item_nutrition, n.kcal, n.protein, n.carb, n.fat));
    }

    private static List<Serving> fallbackServings(FoodItem f) {
        List<Serving> list = new ArrayList<>();
        if (f.defaultServingG != null && f.defaultServingG > 0) {
            Serving s = new Serving();
            s.label = f.servingLabel != null ? f.servingLabel : "1 phần";
            s.grams = f.defaultServingG;
            s.isDefault = true;
            list.add(s);
        }
        Serving g100 = new Serving();
        g100.label = "100 g";
        g100.grams = 100;
        list.add(g100);
        return list;
    }

    private static void step(TextInputEditText et, double delta) {
        double q = PortionCalculator.parseQuantity(text(et));
        if (Double.isNaN(q)) q = 1;
        q = Math.max(PortionCalculator.MIN_QUANTITY, Math.min(PortionCalculator.MAX_QUANTITY, q + delta));
        et.setText(trim(q));
    }

    private static String trim(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.US, "%.2f", v).replaceAll("0+$", "");
    }

    private static String text(TextInputEditText et) {
        return et.getText() == null ? "" : et.getText().toString();
    }
}
