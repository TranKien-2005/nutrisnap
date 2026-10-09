package com.example.nutrisnap.ui.common;

import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import com.example.nutrisnap.R;

/**
 * Nếu một thao tác chạy quá 5 giây (thường do máy chủ Render gói free đang "thức dậy"),
 * hiện dòng "Máy chủ đang khởi động, vui lòng chờ..." để người dùng không nghĩ app bị treo.
 */
public final class SlowServerNotice {

    private static final long DELAY_MS = 5000;

    private final TextView view;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable show;
    private final long delayMs;

    public SlowServerNotice(TextView view) {
        this(view, DELAY_MS, R.string.server_waking);
    }

    /** Thao tác vốn đã lâu (nhận diện AI ~6–12 s) thì chờ lâu hơn mới báo, với câu riêng. */
    public SlowServerNotice(TextView view, long delayMs, int textRes) {
        this.view = view;
        this.delayMs = delayMs;
        this.show = () -> {
            view.setText(textRes);
            view.setVisibility(View.VISIBLE);
        };
    }

    /** Gọi mỗi khi trạng thái loading thay đổi. */
    public void setLoading(boolean loading) {
        handler.removeCallbacks(show);
        if (loading) {
            handler.postDelayed(show, delayMs);
        } else {
            view.setVisibility(View.GONE);
        }
    }
}
