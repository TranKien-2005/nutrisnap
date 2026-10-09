package com.example.nutrisnap.ui.food;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.MealModels.MyFood;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.MyFoodsViewModel;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * "Món của tôi" (U09): món riêng (chỉ mình thấy) và đề xuất kèm trạng thái theo dõi
 * (chờ duyệt / đã duyệt / bị từ chối + lý do). Sửa, xóa, gửi đề xuất cho quản trị viên.
 */
public class MyFoodsActivity extends BaseActivity {

    private static final Locale VI = new Locale("vi", "VN");
    private MyFoodsViewModel vm;
    private final FoodAdapter adapter = new FoodAdapter();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_my_foods);
        vm = new ViewModelProvider(this).get(MyFoodsViewModel.class);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationIcon(R.drawable.ic_chevron_left);
        toolbar.setNavigationOnClickListener(v -> finish());

        RecyclerView rv = findViewById(R.id.rvFoods);
        rv.setAdapter(adapter);
        SwipeRefreshLayout swipe = findViewById(R.id.swipeFoods);
        TextView tvMsg = findViewById(R.id.tvFoodsMessage);
        ChipGroup chips = findViewById(R.id.chipKind);
        View root = findViewById(android.R.id.content);

        String kind = vm.kind();
        chips.check(kind.equals("custom") ? R.id.chipCustom : kind.equals("suggestion") ? R.id.chipSuggestion : R.id.chipAll);
        chips.setOnCheckedStateChangeListener((g, ids) -> {
            if (ids.isEmpty()) return;
            int id = ids.get(0);
            vm.setKind(id == R.id.chipCustom ? "custom" : id == R.id.chipSuggestion ? "suggestion" : "all");
        });
        swipe.setOnRefreshListener(() -> vm.load());
        findViewById(R.id.fabNewFood).setOnClickListener(v ->
                startActivity(new Intent(this, CustomFoodActivity.class)));

        vm.foods().observe(this, r -> {
            if (r == null) return;
            swipe.setRefreshing(r.isLoading());
            List<MyFood> list = r.data != null ? r.data : new ArrayList<>();
            adapter.submit(list);
            boolean showMsg = (r.status == Resource.Status.SUCCESS && list.isEmpty())
                    || (r.status == Resource.Status.ERROR && r.data == null);
            tvMsg.setVisibility(showMsg ? View.VISIBLE : View.GONE);
            tvMsg.setText(r.status == Resource.Status.ERROR && r.error != null ? r.error.message
                    : getString(R.string.my_foods_empty));
        });
        vm.message().observe(this, e -> {
            String m = e.getIfNotHandled();
            if (m != null) Snackbar.make(root, m, Snackbar.LENGTH_LONG).show();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        vm.load();     // quay lại từ màn tạo / sửa món: tải lại để thấy món mới
    }

    private void confirmDelete(MyFood f) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.delete_food_title)
                .setMessage(getString(R.string.delete_food_body, f.nameVi))
                .setPositiveButton(R.string.action_delete, (d, w) -> vm.delete(f.id))
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    /** Gửi đề xuất: hỏi nguồn số liệu (không bắt buộc) để quản trị viên kiểm tra. */
    private void askSuggest(MyFood f) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_suggest_source, null);
        EditText et = view.findViewById(R.id.etSource);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.suggest_title)
                .setMessage(getString(R.string.suggest_body, f.nameVi))
                .setView(view)
                .setPositiveButton(R.string.action_send, (d, w) -> vm.suggest(f.id, et.getText().toString()))
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private final class FoodAdapter extends RecyclerView.Adapter<FoodAdapter.Holder> {
        private final List<MyFood> items = new ArrayList<>();

        @SuppressWarnings("NotifyDataSetChanged")
        void submit(List<MyFood> list) {
            items.clear();
            items.addAll(list);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_my_food, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            MyFood f = items.get(position);
            h.name.setText(f.nameVi);
            String detail = f.kcal100g != null ? String.format(VI, "%.0f kcal / 100 g", f.kcal100g) : "";
            if (f.defaultServingG != null) {
                detail += String.format(VI, " · %s = %.0f g", f.servingLabel != null ? f.servingLabel : "1 phần", f.defaultServingG);
            }
            h.detail.setText(detail);

            // Trạng thái: món riêng (dùng ngay) / chờ duyệt / đã duyệt / bị từ chối kèm lý do
            boolean suggestion = "suggestion".equals(f.kind);
            int label;
            int color;
            if (!suggestion) { label = R.string.status_custom; color = R.color.brand_primary_container; }
            else if ("pending".equals(f.status)) { label = R.string.status_pending; color = R.color.status_warning_bg; }
            else if ("rejected".equals(f.status)) { label = R.string.status_rejected; color = R.color.status_rejected_bg; }
            else { label = R.string.status_approved; color = R.color.brand_primary_container; }
            h.status.setText(label);
            h.status.setChipBackgroundColor(ContextCompat.getColorStateList(MyFoodsActivity.this, color));
            boolean rejected = suggestion && "rejected".equals(f.status);
            h.reason.setVisibility(rejected ? View.VISIBLE : View.GONE);
            if (rejected) h.reason.setText(getString(R.string.reject_reason, f.rejectReason != null ? f.rejectReason : "—"));

            // Gửi đề xuất được với món riêng chưa đề xuất, hoặc đề xuất đã bị từ chối (gửi lại sau khi sửa)
            h.suggest.setVisibility(!suggestion || rejected ? View.VISIBLE : View.GONE);
            h.suggest.setText(rejected ? R.string.action_resuggest : R.string.action_suggest);
            h.suggest.setOnClickListener(v -> askSuggest(f));
            h.edit.setOnClickListener(v -> startActivity(CustomFoodActivity.editIntent(MyFoodsActivity.this, f)));
            h.delete.setOnClickListener(v -> confirmDelete(f));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            final TextView name, detail, reason;
            final Chip status;
            final View edit, delete;
            final MaterialButton suggest;

            Holder(View v) {
                super(v);
                name = v.findViewById(R.id.tvFoodName);
                detail = v.findViewById(R.id.tvFoodDetail);
                reason = v.findViewById(R.id.tvRejectReason);
                status = v.findViewById(R.id.chipStatus);
                edit = v.findViewById(R.id.btnFoodEdit);
                suggest = v.findViewById(R.id.btnFoodSuggest);
                delete = v.findViewById(R.id.btnFoodDelete);
            }
        }
    }
}
