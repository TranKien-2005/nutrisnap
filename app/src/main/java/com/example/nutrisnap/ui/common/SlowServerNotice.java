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

    public SlowServerNotice(TextView view) {
        this.view = view;
        this.show = () -> {
            view.setText(R.string.server_waking);
            view.setVisibility(View.VISIBLE);
        };
    }

    /** Gọi mỗi khi trạng thái loading thay đổi. */
    public void setLoading(boolean loading) {
        handler.removeCallbacks(show);
        if (loading) {
            handler.postDelayed(show, DELAY_MS);
        } else {
            view.setVisibility(View.GONE);
        }
    }
}
