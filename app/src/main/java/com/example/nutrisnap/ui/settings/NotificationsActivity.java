package com.example.nutrisnap.ui.settings;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.lifecycle.ViewModelProvider;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.example.nutrisnap.R;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.AccountViewModel;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Thông báo từ hệ thống, ví dụ kết quả duyệt món đề xuất (U19). */
public class NotificationsActivity extends BaseActivity {
    private AccountViewModel vm;
    private LinearLayout list;
    private TextView status;
    private SwipeRefreshLayout refresh;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_notifications);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        list = findViewById(R.id.notificationList);
        status = findViewById(R.id.notificationStatus);
        refresh = findViewById(R.id.notificationRefresh);
        vm = new ViewModelProvider(this).get(AccountViewModel.class);
        refresh.setOnRefreshListener(vm::loadNotifications);
        vm.notifications().observe(this, this::render);
        vm.loadNotifications();
    }

    private void render(Resource<JsonObject> r) {
        refresh.setRefreshing(r.status == Resource.Status.LOADING);
        if (r.error != null) { status.setText(r.error.message); status.setVisibility(View.VISIBLE); return; }
        if (r.data == null) return;
        list.removeAllViews();
        int count = 0;
        for (JsonElement e : r.data.getAsJsonArray("items")) { addRow(e.getAsJsonObject()); count++; }
        status.setText(R.string.notifications_empty);
        status.setCompoundDrawablesRelativeWithIntrinsicBounds(0, R.drawable.spot_bell, 0, 0);
        status.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
    }

    private void addRow(JsonObject item) {
        View row = LayoutInflater.from(this).inflate(R.layout.item_notification, list, false);
        boolean unread = item.get("read_at").isJsonNull();
        ((TextView) row.findViewById(R.id.notificationTitle)).setText(item.get("title").getAsString());
        ((TextView) row.findViewById(R.id.notificationBody)).setText(item.get("body").isJsonNull() ? "" : item.get("body").getAsString());
        row.findViewById(R.id.notificationUnread).setVisibility(unread ? View.VISIBLE : View.GONE);
        if (unread) row.setOnClickListener(v -> vm.markRead(item.get("id").getAsLong()));
        list.addView(row);
    }
}
