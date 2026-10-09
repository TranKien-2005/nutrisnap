package com.example.nutrisnap.ui.main;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import com.example.nutrisnap.R;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.ui.meal.CaptureActivity;
import com.google.android.material.bottomnavigation.BottomNavigationView;

/**
 * Khung chính: BottomNavigation 4 tab + nút chụp ảnh.
 * Có tab Trang chủ và nút Chụp món (GĐ5); Nhật ký, Thống kê, Tư vấn làm ở GĐ6–8.
 */
public class MainShellActivity extends BaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main_shell);

        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.fragmentContainer, new HomeFragment())
                    .commit();
        }

        BottomNavigationView nav = findViewById(R.id.bottomNav);
        nav.setSelectedItemId(R.id.nav_home);
        nav.setOnItemSelectedListener(item -> {
            if (item.getItemId() == R.id.nav_home) return true;
            Toast.makeText(this, R.string.coming_soon_tab, Toast.LENGTH_SHORT).show();
            return false;
        });
        // U06: chụp / chọn ảnh món ăn
        findViewById(R.id.fabSnap).setOnClickListener(v -> startActivity(new Intent(this, CaptureActivity.class)));
    }
}
