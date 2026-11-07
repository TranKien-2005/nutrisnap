package com.example.nutrisnap.ui.stats;

import android.os.Bundle;

import com.example.nutrisnap.R;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.google.android.material.appbar.MaterialToolbar;

/** Thống kê (U12) mở từ tab Hồ sơ (Phần 1 bỏ tab Thống kê). Giữ nguyên StatsFragment, chỉ đổi chỗ chứa. */
public class StatsActivity extends BaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_stats);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .add(R.id.statsContainer, new StatsFragment())
                    .commit();
        }
    }
}
