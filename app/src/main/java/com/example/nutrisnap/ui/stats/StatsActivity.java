package com.example.nutrisnap.ui.stats;

import android.os.Bundle;

import com.example.nutrisnap.R;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.google.android.material.appbar.MaterialToolbar;

/** Thống kê (U12–U14) mở từ tab Hồ sơ; vị trí tab dưới dành cho Cộng đồng. */
public class StatsActivity extends BaseActivity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_stats);
        MaterialToolbar bar = findViewById(R.id.toolbar);
        bar.setNavigationOnClickListener(v -> finish());
        if (state == null) getSupportFragmentManager().beginTransaction().add(R.id.statsContainer, new StatsFragment()).commit();
    }
}
