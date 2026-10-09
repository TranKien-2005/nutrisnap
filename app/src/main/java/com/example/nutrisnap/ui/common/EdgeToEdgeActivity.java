package com.example.nutrisnap.ui.common;

import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

/**
 * Từ Android 15 (targetSdk 35+) app luôn vẽ tràn viền (edge-to-edge): nội dung nằm dưới thanh trạng thái
 * và thanh điều hướng. Lớp này chừa khoảng trống đúng bằng các thanh hệ thống và bàn phím
 * cho MỌI màn hình, để tiêu đề không bị đè và ô nhập không bị bàn phím che.
 */
public abstract class EdgeToEdgeActivity extends AppCompatActivity {

    @Override
    public void setContentView(int layoutResID) {
        super.setContentView(layoutResID);
        View root = findViewById(android.R.id.content);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            return WindowInsetsCompat.CONSUMED;
        });
    }
}
