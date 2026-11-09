package com.example.nutrisnap.ui.auth;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.TextView;

import com.example.nutrisnap.ui.common.EdgeToEdgeActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.nutrisnap.R;
import com.example.nutrisnap.ui.common.Navigator;
import com.example.nutrisnap.ui.common.SlowServerNotice;
import com.example.nutrisnap.ui.common.UiMotion;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.utils.Validators;
import com.example.nutrisnap.viewmodel.AuthViewModel;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import static com.example.nutrisnap.ui.auth.LoginActivity.text;

/** U01: đăng ký tài khoản. Layout: res/layout/activity_register.xml */
public class RegisterActivity extends EdgeToEdgeActivity {

    @Override
    protected boolean drawsUnderStatusBar() {
        return true;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);
        AuthViewModel vm = new ViewModelProvider(this).get(AuthViewModel.class);

        TextInputLayout tilEmail = findViewById(R.id.tilEmail);
        TextInputLayout tilPassword = findViewById(R.id.tilPassword);
        TextInputLayout tilConfirm = findViewById(R.id.tilConfirm);
        TextInputEditText etEmail = findViewById(R.id.etEmail);
        TextInputEditText etPassword = findViewById(R.id.etPassword);
        TextInputEditText etConfirm = findViewById(R.id.etConfirm);
        MaterialCheckBox cbTerms = findViewById(R.id.cbTerms);
        MaterialButton btnRegister = findViewById(R.id.btnRegister);
        View progress = findViewById(R.id.progress);
        TextView tvError = findViewById(R.id.tvError);
        SlowServerNotice notice = new SlowServerNotice(findViewById(R.id.tvNotice));
        if (savedInstanceState == null) UiMotion.enter(findViewById(R.id.heroInset));
        findViewById(R.id.btnBackToLogin).setOnClickListener(v -> finish());
        etPassword.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                boolean valid = Validators.passwordError(s.toString()) == null;
                if (valid) tilPassword.setError(null);
                tilPassword.setHelperText(getString(valid
                        ? R.string.auth_password_ready : R.string.helper_password));
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        findViewById(R.id.btnViewTerms).setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.terms_title)
                .setMessage(R.string.terms_body)
                .setPositiveButton(R.string.action_agree, (d, w) -> cbTerms.setChecked(true))
                .setNegativeButton(R.string.action_close, null)
                .show());

        btnRegister.setOnClickListener(v ->
                vm.register(text(etEmail), text(etPassword), text(etConfirm), cbTerms.isChecked()));

        vm.fieldErrors().observe(this, errors -> {
            tilEmail.setError(errors.get(AuthViewModel.F_EMAIL));
            tilPassword.setError(errors.get(AuthViewModel.F_PASSWORD));
            tilConfirm.setError(errors.get(AuthViewModel.F_CONFIRM));
            cbTerms.setError(errors.get(AuthViewModel.F_TERMS));
            if (errors.containsKey(AuthViewModel.F_TERMS)) {
                tvError.setText(errors.get(AuthViewModel.F_TERMS));
                tvError.setVisibility(View.VISIBLE);
            }
        });

        vm.registerState().observe(this, r -> {
            if (r == null) return;
            boolean loading = r.isLoading();
            btnRegister.setEnabled(!loading);
            btnRegister.setText(loading ? R.string.auth_creating_account : R.string.action_register);
            progress.setVisibility(loading ? View.VISIBLE : View.GONE);
            notice.setLoading(loading);
            tvError.setVisibility(r.status == Resource.Status.ERROR ? View.VISIBLE : View.GONE);
            if (r.status == Resource.Status.ERROR && r.error != null) {
                tvError.setText(r.error.message);
            } else if (r.status == Resource.Status.SUCCESS && r.data != null) {
                if (r.data.requiresEmailConfirmation) {
                    new MaterialAlertDialogBuilder(this)
                            .setTitle(R.string.register_check_email_title)
                            .setMessage(R.string.register_check_email_body)
                            .setCancelable(false)
                            .setPositiveButton(R.string.action_ok, (d, w) -> finish())
                            .show();
                } else {
                    Navigator.afterLogin(this, false);   // tài khoản mới -> thiết lập hồ sơ
                }
            }
        });
    }
}
