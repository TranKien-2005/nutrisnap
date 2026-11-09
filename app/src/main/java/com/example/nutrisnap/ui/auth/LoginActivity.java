package com.example.nutrisnap.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.TextView;

import com.example.nutrisnap.ui.common.EdgeToEdgeActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.nutrisnap.R;
import com.example.nutrisnap.ui.common.Navigator;
import com.example.nutrisnap.ui.common.SlowServerNotice;
import com.example.nutrisnap.ui.common.UiMotion;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.AuthViewModel;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

/** U02: đăng nhập. Layout: res/layout/activity_login.xml */
public class LoginActivity extends EdgeToEdgeActivity {

    @Override
    protected boolean drawsUnderStatusBar() {
        return true;
    }

    private AuthViewModel vm;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);
        vm = new ViewModelProvider(this).get(AuthViewModel.class);

        TextInputLayout tilEmail = findViewById(R.id.tilEmail);
        TextInputLayout tilPassword = findViewById(R.id.tilPassword);
        TextInputEditText etEmail = findViewById(R.id.etEmail);
        TextInputEditText etPassword = findViewById(R.id.etPassword);
        MaterialButton btnLogin = findViewById(R.id.btnLogin);
        View progress = findViewById(R.id.progress);
        TextView tvError = findViewById(R.id.tvError);
        SlowServerNotice notice = new SlowServerNotice(findViewById(R.id.tvNotice));

        if (savedInstanceState == null) vm.warmUpServer();
        if (savedInstanceState == null) UiMotion.enter(findViewById(R.id.heroInset));

        btnLogin.setOnClickListener(v -> vm.login(text(etEmail), text(etPassword)));
        etPassword.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE || !btnLogin.isEnabled()) return false;
            btnLogin.performClick();
            return true;
        });
        findViewById(R.id.btnGoRegister).setOnClickListener(v ->
                startActivity(new Intent(this, RegisterActivity.class)));
        findViewById(R.id.btnForgot).setOnClickListener(v -> {
            Intent i = new Intent(this, ForgotPasswordActivity.class);
            i.putExtra(ForgotPasswordActivity.EXTRA_EMAIL, text(etEmail));
            startActivity(i);
        });

        vm.fieldErrors().observe(this, errors -> {
            tilEmail.setError(errors.get(AuthViewModel.F_EMAIL));
            tilPassword.setError(errors.get(AuthViewModel.F_PASSWORD));
        });

        vm.loginState().observe(this, r -> {
            if (r == null) return;
            boolean loading = r.isLoading();
            btnLogin.setEnabled(!loading);                 // chặn bấm nhiều lần
            btnLogin.setText(loading ? R.string.auth_signing_in : R.string.action_login);
            progress.setVisibility(loading ? View.VISIBLE : View.GONE);
            notice.setLoading(loading);
            tvError.setVisibility(r.status == Resource.Status.ERROR ? View.VISIBLE : View.GONE);
            if (r.status == Resource.Status.ERROR && r.error != null) {
                tvError.setText(r.error.message);
            } else if (r.status == Resource.Status.SUCCESS && r.data != null) {
                Navigator.afterLogin(this, r.data.profileCompleted);
            }
        });
    }

    static String text(TextInputEditText et) {
        return et.getText() == null ? "" : et.getText().toString();
    }
}
