package com.example.nutrisnap.ui.common;

import android.graphics.Color;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.nutrisnap.R;

/**
 * Từ Android 15 (targetSdk 35+) app luôn vẽ tràn viền (edge-to-edge): nội dung nằm dưới thanh trạng thái
 * và thanh điều hướng. Lớp này chừa khoảng trống đúng bằng các thanh hệ thống và bàn phím
 * cho MỌI màn hình, để tiêu đề không bị đè và ô nhập không bị bàn phím che.
 */
public abstract class EdgeToEdgeActivity extends AppCompatActivity {

    /** Màn có mảng minh hoạ tràn lên thanh trạng thái (đăng nhập, đăng ký, khởi động) trả về true. */
    protected boolean drawsUnderStatusBar() {
        return false;
    }

    @Override
    public void setContentView(int layoutResID) {
        super.setContentView(layoutResID);
        View root = findViewById(android.R.id.content);
        boolean underStatusBar = drawsUnderStatusBar();
        if (underStatusBar) {
            // Mảng màu tràn lên thanh trạng thái; các mảng này đều sáng nên dùng biểu tượng tối ở cả 2 chế độ
            WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
            getWindow().setStatusBarColor(Color.TRANSPARENT);
            WindowCompat.getInsetsController(getWindow(), root).setAppearanceLightStatusBars(true);
        }
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, underStatusBar ? 0 : bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            View hero = findViewById(R.id.heroInset);
            if (underStatusBar && hero != null) hero.setPadding(0, bars.top, 0, 0);
            return WindowInsetsCompat.CONSUMED;
        });
    }
}
