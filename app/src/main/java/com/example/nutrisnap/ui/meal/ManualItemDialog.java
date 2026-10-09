package com.example.nutrisnap.ui.meal;

import android.app.Dialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.MealItemDraft;
import com.example.nutrisnap.viewmodel.MealResultViewModel;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.Locale;

/**
 * Nhập tay calo / macro cho CẢ phần ăn: dùng cho món "Chưa có dữ liệu" (no_data, not_found)
 * hoặc món không có trong CSDL (index = -1: thêm món mới).
 */
public class ManualItemDialog extends DialogFragment {

    public static final String TAG = "manual_item";
    private static final String ARG_INDEX = "index";
    private static final String ARG_NAME = "name";

    public static ManualItemDialog newInstance(int index, @Nullable String name) {
        ManualItemDialog d = new ManualItemDialog();
        Bundle b = new Bundle();
        b.putInt(ARG_INDEX, index);
        b.putString(ARG_NAME, name);
        d.setArguments(b);
        return d;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        MealResultViewModel vm = new ViewModelProvider(requireActivity()).get(MealResultViewModel.class);
        int index = requireArguments().getInt(ARG_INDEX);
        MealItemDraft item = vm.item(index);
        View view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_manual_item, null);

        TextInputLayout tilName = view.findViewById(R.id.tilName);
        TextInputLayout tilGrams = view.findViewById(R.id.tilManualGrams);
        TextInputLayout tilKcal = view.findViewById(R.id.tilKcal);
        TextInputEditText etName = view.findViewById(R.id.etName);
        TextInputEditText etGrams = view.findViewById(R.id.etManualGrams);
        TextInputEditText etKcal = view.findViewById(R.id.etKcal);
        TextInputEditText etProtein = view.findViewById(R.id.etProtein);
        TextInputEditText etCarb = view.findViewById(R.id.etCarb);
        TextInputEditText etFat = view.findViewById(R.id.etFat);
        MaterialCheckBox cbSave = view.findViewById(R.id.cbSaveAsMine);

        // Món có trong CSDL (no_data) giữ tên CSDL; món nhập tay / không tìm thấy thì cho sửa tên
        boolean editableName = item == null || item.foodId == null;
        tilName.setVisibility(editableName ? View.VISIBLE : View.GONE);
        cbSave.setVisibility(editableName ? View.VISIBLE : View.GONE);
        if (savedInstanceState == null) {
            String name = item != null ? item.name : requireArguments().getString(ARG_NAME);
            etName.setText(name);
            etGrams.setText(item != null ? num(item.grams) : "100");
            if (item != null && item.manualKcal != null) {
                etKcal.setText(num(item.manualKcal));
                etProtein.setText(num(item.manualProtein));
                etCarb.setText(num(item.manualCarb));
                etFat.setText(num(item.manualFat));
            }
        }

        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(item != null ? getString(R.string.manual_title_for, item.name) : getString(R.string.manual_title_new))
                .setView(view)
                .setPositiveButton(R.string.action_save, null)   // gắn lại ở dưới để KHÔNG tự đóng khi nhập sai
                .setNegativeButton(R.string.action_cancel, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = text(etName);
            Double grams = parse(etGrams);
            Double kcal = parse(etKcal);
            boolean ok = true;
            tilName.setError(null);
            tilGrams.setError(null);
            tilKcal.setError(null);
            if (editableName && name.isEmpty()) { tilName.setError(getString(R.string.err_required)); ok = false; }
            if (grams == null || grams <= 0 || grams > 5000) { tilGrams.setError(getString(R.string.err_grams_range)); ok = false; }
            if (kcal == null || kcal < 0 || kcal > 10000) { tilKcal.setError(getString(R.string.err_kcal_range)); ok = false; }
            if (!ok) return;
            if (editableName && cbSave.isChecked()) {
                vm.saveManualAsCustom(index, name, grams, kcal, parse(etProtein), parse(etCarb), parse(etFat));
            } else {
                vm.setManual(index, editableName ? name : null, grams, kcal, parse(etProtein), parse(etCarb), parse(etFat));
            }
            dismiss();
        }));
        return dialog;
    }

    private static String text(TextInputEditText et) {
        return et.getText() == null ? "" : et.getText().toString().trim();
    }

    /** Ô trống / không phải số -> null. Chấp nhận cả dấu phẩy thập phân ("12,5"). */
    @Nullable
    private static Double parse(TextInputEditText et) {
        String s = text(et).replace(',', '.');
        if (s.isEmpty()) return null;
        try {
            double v = Double.parseDouble(s);
            return v < 0 ? null : v;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String num(@Nullable Double v) {
        if (v == null) return "";
        return v == Math.rint(v) ? String.valueOf(v.longValue()) : String.format(Locale.US, "%.1f", v);
    }
}
