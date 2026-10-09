package com.example.nutrisnap.ui.meal;

import android.app.Dialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;

import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.MealModels.FoodItem;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.MealResultViewModel;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Hộp tìm món trong CSDL (GET /foods?q=), dùng để ĐỔI món AI nhận sai (index ≥ 0) hoặc THÊM món bị sót (index = -1).
 * Là DialogFragment nên tự được tạo lại khi xoay màn hình; kết quả tìm nằm trong ViewModel của Activity.
 */
public class FoodSearchDialog extends DialogFragment {

    public static final String TAG = "food_search";
    private static final String ARG_INDEX = "index";
    private static final String ARG_QUERY = "query";
    private static final long DEBOUNCE_MS = 350;   // chờ người dùng ngừng gõ rồi mới gọi API

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable pendingSearch;

    public static FoodSearchDialog newInstance(int index, @Nullable String query) {
        FoodSearchDialog d = new FoodSearchDialog();
        Bundle b = new Bundle();
        b.putInt(ARG_INDEX, index);
        b.putString(ARG_QUERY, query);
        d.setArguments(b);
        return d;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        MealResultViewModel vm = new ViewModelProvider(requireActivity()).get(MealResultViewModel.class);
        int index = requireArguments().getInt(ARG_INDEX);
        View view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_food_search, null);

        TextInputEditText etQuery = view.findViewById(R.id.etQuery);
        View progress = view.findViewById(R.id.progressSearch);
        TextView tvStatus = view.findViewById(R.id.tvSearchStatus);
        RecyclerView rv = view.findViewById(R.id.rvResults);
        FoodAdapter adapter = new FoodAdapter(food -> {
            if (food.kcal100g != null) {
                // Có số liệu: chọn khẩu phần + số lượng, xem trước dinh dưỡng (U08)
                ServingPickerDialog.newInstance(index, food).show(getParentFragmentManager(), ServingPickerDialog.TAG);
            } else {
                vm.chooseFood(index, food);   // chưa có số liệu: thêm luôn, màn kết quả yêu cầu nhập tay
            }
            dismiss();
        });
        rv.setAdapter(adapter);

        if (savedInstanceState == null) {
            vm.resetSearch();
            String q = requireArguments().getString(ARG_QUERY);
            if (q != null) {
                etQuery.setText(q);
                etQuery.setSelection(q.length());
                vm.search(q);
            }
        }
        etQuery.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                if (pendingSearch != null) handler.removeCallbacks(pendingSearch);
                String q = s.toString();
                pendingSearch = () -> vm.search(q);
                handler.postDelayed(pendingSearch, DEBOUNCE_MS);
            }
        });

        // Quan sát bằng Activity (dialog không có view lifecycle riêng khi dùng onCreateDialog)
        vm.searchResults().observe(this, r -> {
            if (r == null) return;
            progress.setVisibility(r.isLoading() ? View.VISIBLE : View.INVISIBLE);
            if (r.status == Resource.Status.ERROR) {
                tvStatus.setVisibility(View.VISIBLE);
                tvStatus.setText(r.error != null ? r.error.message : getString(R.string.search_error));
                return;
            }
            if (r.status != Resource.Status.SUCCESS) return;
            List<FoodItem> list = r.data != null ? r.data : new ArrayList<>();
            adapter.submit(list);
            String q = etQuery.getText() == null ? "" : etQuery.getText().toString().trim();
            tvStatus.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
            tvStatus.setText(q.length() < 2 ? R.string.search_type_more : R.string.search_no_result);
        });

        view.findViewById(R.id.btnManualEntry).setOnClickListener(v -> {
            String q = etQuery.getText() == null ? null : etQuery.getText().toString().trim();
            ManualItemDialog.newInstance(index, q).show(getParentFragmentManager(), ManualItemDialog.TAG);
            dismiss();
        });

        return new MaterialAlertDialogBuilder(requireContext())
                .setTitle(index < 0 ? R.string.search_title_add : R.string.search_title_change)
                .setView(view)
                .setNegativeButton(R.string.action_cancel, null)
                .create();
    }

    @Override
    public void onDestroy() {
        if (pendingSearch != null) handler.removeCallbacks(pendingSearch);
        super.onDestroy();
    }

    /** Danh sách kết quả tìm. */
    private static final class FoodAdapter extends RecyclerView.Adapter<FoodAdapter.Holder> {

        interface OnPick { void pick(FoodItem food); }

        private final List<FoodItem> items = new ArrayList<>();
        private final OnPick onPick;

        FoodAdapter(OnPick onPick) {
            this.onPick = onPick;
        }

        @SuppressWarnings("NotifyDataSetChanged")   // ≤ 20 dòng, đổi cả danh sách mỗi lần tìm
        void submit(List<FoodItem> list) {
            items.clear();
            items.addAll(list);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_food_search, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            FoodItem f = items.get(position);
            h.name.setText(f.nameVi);
            h.detail.setText(describe(h.itemView, f));
            h.itemView.setOnClickListener(v -> onPick.pick(f));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        private static String describe(View v, FoodItem f) {
            if (f.kcal100g == null) return v.getContext().getString(R.string.search_item_no_data);
            String s = String.format(Locale.US, "%.0f kcal / 100 g", f.kcal100g);
            if (f.defaultServingG != null) {
                String label = f.servingLabel != null ? f.servingLabel : v.getContext().getString(R.string.serving_default_label);
                s += String.format(Locale.US, " · %s = %.0f g", label, f.defaultServingG);
            }
            return s;
        }

        static final class Holder extends RecyclerView.ViewHolder {
            final TextView name, detail;

            Holder(View v) {
                super(v);
                name = v.findViewById(R.id.tvName);
                detail = v.findViewById(R.id.tvDetail);
            }
        }
    }
}
