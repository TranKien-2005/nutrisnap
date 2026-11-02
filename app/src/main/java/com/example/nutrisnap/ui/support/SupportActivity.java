package com.example.nutrisnap.ui.support;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.lifecycle.ViewModelProvider;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.example.nutrisnap.R;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.SupportViewModel;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Danh sách yêu cầu hỗ trợ của người dùng và tạo yêu cầu mới (U20). */
public class SupportActivity extends BaseActivity {
    private static final int MIN_CONTENT = 5;

    private SupportViewModel vm;
    private LinearLayout list;
    private TextView status;
    private SwipeRefreshLayout refresh;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_support);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        list = findViewById(R.id.supportList);
        status = findViewById(R.id.supportStatus);
        refresh = findViewById(R.id.supportRefresh);
        vm = new ViewModelProvider(this).get(SupportViewModel.class);
        refresh.setOnRefreshListener(vm::loadTickets);
        findViewById(R.id.btnSupportNew).setOnClickListener(v -> showNewDialog());
        vm.tickets().observe(this, this::render);
        vm.created().observe(this, e -> {
            Resource<JsonObject> r = e.getIfNotHandled();
            if (r == null) return;
            if (r.status == Resource.Status.SUCCESS && r.data != null) openThread(r.data.get("id").getAsLong());
            else if (r.error != null) Snackbar.make(list, r.error.message, Snackbar.LENGTH_LONG).show();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        vm.loadTickets();
    }

    private void render(Resource<JsonObject> r) {
        refresh.setRefreshing(r.status == Resource.Status.LOADING);
        if (r.error != null) {
            status.setText(r.error.message);
            status.setVisibility(View.VISIBLE);
            return;
        }
        if (r.data == null) return;
        list.removeAllViews();
        int count = 0;
        for (JsonElement e : r.data.getAsJsonArray("items")) {
            addRow(e.getAsJsonObject());
            count++;
        }
        status.setText(R.string.support_empty);
        status.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
    }

    private void addRow(JsonObject item) {
        View row = LayoutInflater.from(this).inflate(R.layout.item_support_ticket, list, false);
        long id = item.get("id").getAsLong();
        ((TextView) row.findViewById(R.id.ticketMeta)).setText(getString(R.string.support_ticket_meta,
                getString(typeLabel(item.get("type").getAsString())), getString(statusLabel(item.get("status").getAsString()))));
        ((TextView) row.findViewById(R.id.ticketContent)).setText(item.get("content").getAsString());
        ((TextView) row.findViewById(R.id.ticketTime)).setText(SupportFormat.time(item.get("created_at").getAsString()));
        row.setOnClickListener(v -> openThread(id));
        list.addView(row);
    }

    private void openThread(long id) {
        startActivity(new Intent(this, SupportThreadActivity.class).putExtra(SupportThreadActivity.EXTRA_ID, id));
    }

    private void showNewDialog() {
        View form = LayoutInflater.from(this).inflate(R.layout.dialog_support_new, null);
        ChipGroup type = form.findViewById(R.id.supportType);
        TextInputLayout layout = form.findViewById(R.id.supportContentLayout);
        TextInputEditText content = form.findViewById(R.id.supportContent);
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.support_new)
                .setView(form)
                .setPositiveButton(R.string.support_send, null)
                .setNegativeButton(R.string.action_cancel, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String text = content.getText() == null ? "" : content.getText().toString().trim();
            if (text.length() < MIN_CONTENT) {
                layout.setError(getString(R.string.support_content_short));
                return;
            }
            vm.create(type.getCheckedChipId() == R.id.supportTypeFeedback ? "feedback" : "bug", text);
            dialog.dismiss();
        }));
        dialog.show();
    }

    static int typeLabel(String type) {
        return "feedback".equals(type) ? R.string.support_type_feedback : R.string.support_type_bug;
    }

    static int statusLabel(String status) {
        if ("done".equals(status)) return R.string.support_status_done;
        return "in_progress".equals(status) ? R.string.support_status_progress : R.string.support_status_open;
    }
}
