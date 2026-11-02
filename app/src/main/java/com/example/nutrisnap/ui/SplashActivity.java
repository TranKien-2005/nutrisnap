package com.example.nutrisnap.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import com.example.nutrisnap.ui.common.EdgeToEdgeActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.nutrisnap.R;
import com.example.nutrisnap.ui.auth.LoginActivity;
import com.example.nutrisnap.ui.common.Navigator;
import com.example.nutrisnap.ui.common.SlowServerNotice;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.SplashViewModel;

/** Màn khởi động (launcher): quyết định vào Đăng nhập / Thiết lập hồ sơ / Trang chủ. */
public class SplashActivity extends EdgeToEdgeActivity {

    @Override
    protected boolean drawsUnderStatusBar() {
        return true;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);

        View progress = findViewById(R.id.progress);
        TextView tvError = findViewById(R.id.tvError);
        Button btnRetry = findViewById(R.id.btnRetry);
        SlowServerNotice notice = new SlowServerNotice(findViewById(R.id.tvNotice));

        SplashViewModel vm = new ViewModelProvider(this).get(SplashViewModel.class);
        btnRetry.setOnClickListener(v -> vm.retry());

        vm.state().observe(this, r -> {
            boolean loading = r != null && r.isLoading();
            notice.setLoading(loading);
            progress.setVisibility(loading || r == null ? View.VISIBLE : View.GONE);
            boolean failed = r != null && r.status == Resource.Status.ERROR && r.error != null
                    && r.error.httpStatus != 401;
            tvError.setVisibility(failed ? View.VISIBLE : View.GONE);
            btnRetry.setVisibility(failed ? View.VISIBLE : View.GONE);
            if (failed) tvError.setText(r.error.message);
        });

        vm.route().observe(this, route -> {
            if (route == null) return;
            if (route == SplashViewModel.Route.LOGIN) {
                startActivity(new Intent(this, LoginActivity.class));
                finish();
            } else {
                Navigator.afterLogin(this, route == SplashViewModel.Route.MAIN);
            }
        });

        vm.start();
    }
}
