package com.example.nutrisnap.ui.admin;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import androidx.lifecycle.ViewModelProvider;
import com.example.nutrisnap.R;
import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.remote.admin.AdminMemory;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.ui.main.MainShellActivity;
import com.example.nutrisnap.viewmodel.admin.AdminMfaViewModel;
import com.google.android.material.textfield.TextInputEditText;

/**
 * Bước TOTP cho super_admin khi backend trả 403 MFA_REQUIRED. Màn này KHÔNG hiển thị dữ liệu quản trị;
 * xác minh xong mới mở AdminActivity, nơi /admin/me được gọi lại với phiên aal2.
 */
public class AdminMfaActivity extends BaseActivity {
    private AdminMfaViewModel vm;
    private TextInputEditText code;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setContentView(R.layout.activity_admin_mfa);
        if (!ServiceLocator.session().isLoggedIn()) { goToLogin(null); return; }
        if (!AdminMemory.loginVerified) {   // giống BaseAdminActivity: phiên quản trị cần đăng nhập mới
            ServiceLocator.session().clear();
            goToLogin("Vui lòng đăng nhập lại để mở phiên quản trị."); return;
        }
        code = findViewById(R.id.mfaCode);
        // Giãn cách chỉ áp dụng cho các chữ số; chữ gợi ý "Mã 6 số" giữ khoảng cách thường
        code.setLetterSpacing(0f);
        code.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(android.text.Editable s) { code.setLetterSpacing(s.length() > 0 ? 0.4f : 0f); }
        });
        TextView message = findViewById(R.id.mfaMessage);
        View busyRow = findViewById(R.id.mfaBusy);
        TextView busyText = findViewById(R.id.mfaBusyText);
        View verify = findViewById(R.id.mfaVerify), resend = findViewById(R.id.mfaResend);
        vm = new ViewModelProvider(this).get(AdminMfaViewModel.class);
        vm.state().observe(this, s -> {
            if (s == null) return;
            boolean busy = s.step == AdminMfaViewModel.Step.LOADING || s.step == AdminMfaViewModel.Step.VERIFYING;
            busyRow.setVisibility(busy ? View.VISIBLE : View.GONE);
            busyText.setText(s.step == AdminMfaViewModel.Step.VERIFYING ? R.string.admin_mfa_verifying : R.string.admin_mfa_preparing);
            code.setEnabled(!busy && !s.fatal);
            verify.setEnabled(s.step == AdminMfaViewModel.Step.READY);
            resend.setEnabled(!busy && !s.fatal);
            message.setVisibility(s.message != null ? View.VISIBLE : View.GONE);
            message.setText(s.message);
            // Thông báo thường: nền xanh nhạt; lỗi: nền đỏ nhạt kèm biểu tượng (không chỉ dựa vào màu).
            AdminViews.Tone tone = s.notice ? AdminViews.Tone.INFO : AdminViews.Tone.ERROR;
            AdminViews.tone(message, tone);
            message.setCompoundDrawablesRelativeWithIntrinsicBounds(s.notice ? 0 : R.drawable.ic_error_outline, 0, 0, 0);
            androidx.core.widget.TextViewCompat.setCompoundDrawableTintList(message,
                    android.content.res.ColorStateList.valueOf(AdminViews.fg(this, tone)));
            if (s.step == AdminMfaViewModel.Step.VERIFIED) {
                code.setText(null);
                startActivity(new Intent(this, AdminActivity.class));
                finish();
            } else if (s.relogin) {
                ServiceLocator.session().clear();
                goToLogin(s.message);
            } else if (s.message != null && s.step == AdminMfaViewModel.Step.READY) {
                code.setText(null);   // mã đã dùng/sai không giữ lại
            }
        });
        verify.setOnClickListener(b -> vm.verify(code.getText() != null ? code.getText().toString() : ""));
        // Giãn chữ chỉ khi đã có số, để nhãn gợi ý "Mã 6 số" hiển thị bình thường.
        code.setLetterSpacing(0f);
        code.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { code.setLetterSpacing(s.length() == 0 ? 0f : 0.4f); }
            public void afterTextChanged(android.text.Editable e) { }
        });
        code.setOnEditorActionListener((t, action, e) -> {
            if (action != android.view.inputmethod.EditorInfo.IME_ACTION_DONE || !verify.isEnabled()) return false;
            verify.performClick(); return true;
        });
        resend.setOnClickListener(b -> { code.setText(null); vm.resend(); });
        findViewById(R.id.mfaCancel).setOnClickListener(b -> backToUser());
        vm.start();
    }

    private void backToUser() {
        startActivity(new Intent(this, MainShellActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }
}
