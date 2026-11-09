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

    /** Màn có nền tràn lên thanh trạng thái trả về true. */
    protected boolean drawsUnderStatusBar() {
        return false;
    }

    @Override
    public void setContentView(int layoutResID) {
        super.setContentView(layoutResID);
        View root = findViewById(android.R.id.content);
        boolean underStatusBar = drawsUnderStatusBar();
        View hero = underStatusBar ? findViewById(R.id.heroInset) : null;
        int heroTopPadding = hero == null ? 0 : hero.getPaddingTop();
        if (underStatusBar) {
            WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
            getWindow().setStatusBarColor(Color.TRANSPARENT);
            WindowCompat.getInsetsController(getWindow(), root)
                    .setAppearanceLightStatusBars(getResources().getBoolean(R.bool.light_system_bars));
        }
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, underStatusBar ? 0 : bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            if (hero != null) {
                hero.setPaddingRelative(hero.getPaddingStart(), heroTopPadding + bars.top,
                        hero.getPaddingEnd(), hero.getPaddingBottom());
            }
            return WindowInsetsCompat.CONSUMED;
        });
    }
}
