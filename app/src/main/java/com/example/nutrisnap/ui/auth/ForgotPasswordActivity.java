package com.example.nutrisnap.ui.auth;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import com.example.nutrisnap.ui.common.EdgeToEdgeActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.nutrisnap.R;
import com.example.nutrisnap.ui.common.SlowServerNotice;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.AuthViewModel;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import static com.example.nutrisnap.ui.auth.LoginActivity.text;

/**
 * U02 quên mật khẩu bằng mã OTP 6 số:
 * bước 1 gửi mã về email (POST /auth/forgot) -> bước 2 nhập mã + mật khẩu mới (POST /auth/reset).
 */
public class ForgotPasswordActivity extends EdgeToEdgeActivity {

    public static final String EXTRA_EMAIL = "email";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_forgot_password);
        AuthViewModel vm = new ViewModelProvider(this).get(AuthViewModel.class);

        TextInputLayout tilEmail = findViewById(R.id.tilEmail);
        TextInputLayout tilCode = findViewById(R.id.tilCode);
        TextInputLayout tilPassword = findViewById(R.id.tilPassword);
        TextInputLayout tilConfirm = findViewById(R.id.tilConfirm);
        TextInputEditText etEmail = findViewById(R.id.etEmail);
        TextInputEditText etCode = findViewById(R.id.etCode);
        TextInputEditText etPassword = findViewById(R.id.etPassword);
        TextInputEditText etConfirm = findViewById(R.id.etConfirm);
        MaterialButton btnSend = findViewById(R.id.btnSendCode);
        MaterialButton btnReset = findViewById(R.id.btnReset);
        View groupReset = findViewById(R.id.groupReset);
        TextView tvHint = findViewById(R.id.tvStepHint);
        TextView tvError = findViewById(R.id.tvError);
        View progress = findViewById(R.id.progress);
        SlowServerNotice notice = new SlowServerNotice(findViewById(R.id.tvNotice));

        String prefill = getIntent().getStringExtra(EXTRA_EMAIL);
        if (savedInstanceState == null && prefill != null) etEmail.setText(prefill);

        btnSend.setOnClickListener(v -> vm.sendResetCode(text(etEmail)));
        btnReset.setOnClickListener(v ->
                vm.resetPassword(text(etEmail), text(etCode), text(etPassword), text(etConfirm)));

        vm.fieldErrors().observe(this, e -> {
            tilEmail.setError(e.get(AuthViewModel.F_EMAIL));
            tilCode.setError(e.get(AuthViewModel.F_CODE));
            tilPassword.setError(e.get(AuthViewModel.F_PASSWORD));
            tilConfirm.setError(e.get(AuthViewModel.F_CONFIRM));
        });

        vm.forgotState().observe(this, r -> {
            if (r == null) return;
            render(r, btnSend, progress, notice, tvError);
            if (r.status == Resource.Status.SUCCESS) {
                // Sang bước 2 (trạng thái nằm trong ViewModel nên xoay màn hình vẫn giữ)
                groupReset.setVisibility(View.VISIBLE);
                tvHint.setText(r.data != null ? r.data.message : getString(R.string.forgot_step2_hint));
                btnSend.setText(R.string.action_resend_code);
            }
        });

        vm.resetState().observe(this, r -> {
            if (r == null) return;
            render(r, btnReset, progress, notice, tvError);
            if (r.status == Resource.Status.SUCCESS) {
                Toast.makeText(this, R.string.reset_success, Toast.LENGTH_LONG).show();
                finish();   // quay về màn đăng nhập
            }
        });
    }

    private static void render(Resource<?> r, MaterialButton button, View progress,
                               SlowServerNotice notice, TextView tvError) {
        boolean loading = r.isLoading();
        button.setEnabled(!loading);
        progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        notice.setLoading(loading);
        boolean failed = r.status == Resource.Status.ERROR && r.error != null;
        tvError.setVisibility(failed ? View.VISIBLE : View.GONE);
        if (failed) tvError.setText(r.error.message);
    }
}
