package com.example.nutrisnap.ui.admin;

import android.content.Intent;
import android.os.*;
import android.view.*;
import android.widget.Toast;
import androidx.lifecycle.ViewModelProvider;
import com.example.nutrisnap.R;
import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.remote.admin.*;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.ui.main.MainShellActivity;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.admin.AdminGateViewModel;

/** Bảo vệ mọi Activity quản trị, kể cả Intent nội bộ hoặc khôi phục sau process death. */
public abstract class BaseAdminActivity extends BaseActivity {
    protected AdminModels.Access access;
    private AdminGateViewModel gate;
    private final Handler timer = new Handler(Looper.getMainLooper());
    private boolean leaving;
    private boolean checking;
    private final java.util.List<androidx.appcompat.app.AlertDialog> dialogs = new java.util.ArrayList<>();
    private final Runnable timeout = this::checkTimeout;
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        gate = new ViewModelProvider(this).get(AdminGateViewModel.class);
        gate.access().observe(this, r -> {
            if (r == null || leaving || !checking) return;
            if (r.status == Resource.Status.LOADING) { shield(); return; }
            if (r.error != null) {
                if (r.error.httpStatus == 403 && r.error.is("MFA_REQUIRED")) needMfa();
                else if (r.error.httpStatus == 403) denied();
                else if (r.error.httpStatus == 401) { ServiceLocator.session().clear(); goToLogin(r.error.message); }
                else trackDialog(new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                        .setMessage(r.error.message).setCancelable(false)
                        .setPositiveButton("Thử lại", (d,w) -> gate.refresh())
                        .setNegativeButton("Về ứng dụng", (d,w) -> backToUser()).show());
                return;
            }
            if (r.data == null || !r.data.isAdmin() || !hasScreenPermission(r.data)) { denied(); return; }
            access = r.data;
            findViewById(R.id.adminContent).setVisibility(View.VISIBLE);
            onAuthorized();
        });
    }
    protected abstract void onAuthorized();
    protected boolean hasScreenPermission(AdminModels.Access a) { return true; }
    private void shield() {
        access = null;
        View status = findViewById(R.id.adminGuardStatus);
        if (status != null) status.setVisibility(View.VISIBLE);
        View v = findViewById(R.id.adminContent);
        if (v != null) v.setVisibility(View.INVISIBLE);
    }
    @Override protected void onResume() {
        super.onResume();
        shield();
        checking = true;
        if (!ServiceLocator.session().isLoggedIn()) { goToLogin(null); return; }
        if (!AdminMemory.loginVerified) {
            leaving = true;
            ServiceLocator.session().clear();
            goToLogin("Vui lòng đăng nhập lại để mở phiên quản trị."); return;
        }
        if (AdminMemory.lastInteraction == 0) AdminMemory.lastInteraction = SystemClock.elapsedRealtime();
        checkTimeout();
        if (!leaving) gate.refresh();
    }
    @Override protected void onPause() {
        checking = false;
        shield();
        java.util.List<androidx.appcompat.app.AlertDialog> closing = new java.util.ArrayList<>(dialogs);
        dialogs.clear();
        for (androidx.appcompat.app.AlertDialog dialog : closing) dialog.dismiss();
        timer.removeCallbacks(timeout); super.onPause();
    }
    protected void trackDialog(androidx.appcompat.app.AlertDialog dialog) {
        dialogs.add(dialog);
        dialog.setOnDismissListener(d -> dialogs.remove(dialog));
        android.view.Window window = dialog.getWindow();
        if (window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            Window.Callback original = window.getCallback();
            window.setCallback((Window.Callback) java.lang.reflect.Proxy.newProxyInstance(
                    Window.Callback.class.getClassLoader(), new Class<?>[]{Window.Callback.class}, (proxy, method, args) -> {
                        if (method.getName().equals("dispatchTouchEvent") || method.getName().equals("dispatchKeyEvent")) onUserInteraction();
                        try { return method.invoke(original, args); }
                        catch (java.lang.reflect.InvocationTargetException error) { throw error.getCause(); }
                    }));
        }
    }
    @Override public void onUserInteraction() {
        super.onUserInteraction();
        // Kiểm tra trước khi gia hạn: chạm sau khi quá hạn không mở lại phiên.
        if (SystemClock.elapsedRealtime() - AdminMemory.lastInteraction >= timeoutMillis()) checkTimeout();
        else { AdminMemory.lastInteraction = SystemClock.elapsedRealtime(); timer.removeCallbacks(timeout); timer.postDelayed(timeout,timeoutMillis()); }
    }
    private long timeoutMillis() { return getResources().getInteger(R.integer.admin_idle_minutes) * 60_000L; }
    private void checkTimeout() {
        if (leaving) return;
        long remaining = timeoutMillis() - (SystemClock.elapsedRealtime() - AdminMemory.lastInteraction);
        if (remaining <= 0) {
            leaving = true; shield(); ServiceLocator.session().clear();
            goToLogin("Phiên quản trị đã khóa do không hoạt động. Vui lòng đăng nhập lại.");
        } else { timer.removeCallbacks(timeout); timer.postDelayed(timeout,remaining); }
    }
    protected boolean handleError(Resource<?> r) {
        if (r != null && r.error != null && r.error.httpStatus == 403) {
            if (r.error.is("MFA_REQUIRED")) needMfa(); else denied();
            return true;
        }
        if (r != null && r.error != null && r.error.httpStatus == 401) {
            ServiceLocator.session().clear(); goToLogin(r.error.message); return true;
        }
        return false;
    }
    /** Phiên aal1 của super_admin: chuyển sang bước TOTP, không hiển thị nội dung quản trị. */
    private void needMfa() {
        leaving = true; shield();
        startActivity(new Intent(this, AdminMfaActivity.class));
        finish();
    }
    private void denied() { Toast.makeText(this,"Không đủ quyền quản trị",Toast.LENGTH_LONG).show(); backToUser(); }
    private void backToUser() {
        leaving = true; shield(); AdminMemory.clear();
        startActivity(new Intent(this,MainShellActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }
    @Override protected void onDestroy() { timer.removeCallbacks(timeout); super.onDestroy(); }
}
