package com.example.nutrisnap.ui.settings;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.StringRes;
import androidx.lifecycle.ViewModelProvider;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.example.nutrisnap.R;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.AccountViewModel;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Chuỗi ngày ghi bữa ăn và huy hiệu (U22). Server tính, app chỉ hiển thị. */
public class BadgesActivity extends BaseActivity {
    private LinearLayout list;
    private TextView status;
    private SwipeRefreshLayout refresh;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_notifications);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setTitle(R.string.badges_title);
        toolbar.setNavigationOnClickListener(v -> finish());
        list = findViewById(R.id.notificationList);
        status = findViewById(R.id.notificationStatus);
        refresh = findViewById(R.id.notificationRefresh);
        AccountViewModel vm = new ViewModelProvider(this).get(AccountViewModel.class);
        refresh.setOnRefreshListener(vm::loadStreak);
        vm.streak().observe(this, this::render);
        vm.loadStreak();
    }

    private void render(Resource<JsonObject> r) {
        refresh.setRefreshing(r.status == Resource.Status.LOADING);
        if (r.error != null) { status.setText(r.error.message); status.setVisibility(View.VISIBLE); return; }
        status.setVisibility(View.GONE);
        if (r.data == null) return;
        list.removeAllViews();
        add(getString(R.string.streak_current, r.data.get("current_streak").getAsInt()),
                getString(R.string.streak_longest, r.data.get("longest_streak").getAsInt()), false);
        for (JsonElement e : r.data.getAsJsonArray("badges")) {
            JsonObject badge = e.getAsJsonObject();
            String id = badge.get("id").getAsString();
            boolean earned = badge.get("earned").getAsBoolean();
            String body = getString(description(id));
            if (!earned) body += "\n" + getString(R.string.badge_progress, badge.get("progress").getAsInt(), badge.get("target").getAsInt());
            add(getString(title(id)), body, earned);
        }
    }

    private void add(String title, String body, boolean earned) {
        View row = LayoutInflater.from(this).inflate(R.layout.item_notification, list, false);
        ((TextView) row.findViewById(R.id.notificationTitle)).setText(title);
        ((TextView) row.findViewById(R.id.notificationBody)).setText(body);
        TextView label = row.findViewById(R.id.notificationUnread);
        label.setText(R.string.badge_earned);
        label.setVisibility(earned ? View.VISIBLE : View.GONE);
        list.addView(row);
    }

    private static @StringRes int title(String id) {
        switch (id) {
            case "first_meal": return R.string.badge_first_meal;
            case "streak_7": return R.string.badge_streak_7;
            case "streak_30": return R.string.badge_streak_30;
            case "protein_7": return R.string.badge_protein_7;
            default: return R.string.badge_water_7;
        }
    }

    private static @StringRes int description(String id) {
        switch (id) {
            case "first_meal": return R.string.badge_first_meal_desc;
            case "streak_7": return R.string.badge_streak_7_desc;
            case "streak_30": return R.string.badge_streak_30_desc;
            case "protein_7": return R.string.badge_protein_7_desc;
            default: return R.string.badge_water_7_desc;
        }
    }
}
