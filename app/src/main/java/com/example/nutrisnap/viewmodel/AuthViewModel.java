package com.example.nutrisnap.viewmodel;

import android.os.Handler;
import android.os.Looper;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.model.AuthModels.MessageResponse;
import com.example.nutrisnap.data.model.AuthModels.RegisterResponse;
import com.example.nutrisnap.data.model.TokenResponse;
import com.example.nutrisnap.data.remote.ApiError;
import com.example.nutrisnap.data.repository.AuthRepository;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.utils.Validators;

import java.net.SocketTimeoutException;
import java.util.HashMap;
import java.util.Map;

import retrofit2.Call;

/**
 * ViewModel cho 3 màn: đăng nhập, đăng ký, quên mật khẩu (U01, U02).
 * - Kiểm tra đầu vào trước khi gọi server (lỗi theo từng ô nhập: fieldErrors).
 * - Đang chạy thì bỏ qua lần bấm tiếp theo (chặn bấm nhiều lần).
 * - Sống sót qua xoay màn hình: kết quả vẫn còn trong LiveData.
 */
public class AuthViewModel extends ViewModel {

    public static final String F_EMAIL = "email";
    public static final String F_PASSWORD = "password";
    public static final String F_CONFIRM = "confirm";
    public static final String F_TERMS = "terms";
    public static final String F_CODE = "code";

    // Chừa thời gian để máy chủ khởi động, nhưng không để DNS giữ màn hình chờ vô hạn.
    private static final long LOGIN_TIMEOUT_MS = 65_000;

    private final AuthRepository repo = ServiceLocator.auth();

    private final MutableLiveData<Map<String, String>> fieldErrors = new MutableLiveData<>(new HashMap<>());
    private final MutableLiveData<Resource<TokenResponse>> loginState = new MutableLiveData<>();
    private final MutableLiveData<Resource<RegisterResponse>> registerState = new MutableLiveData<>();
    private final MutableLiveData<Resource<MessageResponse>> forgotState = new MutableLiveData<>();
    private final MutableLiveData<Resource<MessageResponse>> resetState = new MutableLiveData<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable loginTimeout = this::onLoginTimeout;
    private Call<TokenResponse> loginCall;
    private long loginAttempt;

    public LiveData<Map<String, String>> fieldErrors() { return fieldErrors; }
    public LiveData<Resource<TokenResponse>> loginState() { return loginState; }
    public LiveData<Resource<RegisterResponse>> registerState() { return registerState; }
    public LiveData<Resource<MessageResponse>> forgotState() { return forgotState; }
    public LiveData<Resource<MessageResponse>> resetState() { return resetState; }

    /** Đánh thức máy chủ ngay khi mở màn đăng nhập, để lúc bấm nút không phải chờ lâu. */
    public void warmUpServer() {
        repo.wakeUp(result -> { });
    }

    public void login(String email, String password) {
        if (isBusy(loginState)) return;
        Map<String, String> errors = new HashMap<>();
        if (!Validators.isValidEmail(email)) errors.put(F_EMAIL, "Email không đúng định dạng");
        if (password == null || password.isEmpty()) errors.put(F_PASSWORD, "Vui lòng nhập mật khẩu");
        fieldErrors.setValue(errors);
        if (!errors.isEmpty()) return;

        loginState.setValue(Resource.loading());
        long attempt = ++loginAttempt;
        handler.postDelayed(loginTimeout, LOGIN_TIMEOUT_MS);
        loginCall = repo.login(email, password, result -> {
            if (attempt != loginAttempt) return;
            handler.removeCallbacks(loginTimeout);
            loginCall = null;
            loginState.setValue(result);
        });
    }

    public void cancelLogin() {
        if (!isBusy(loginState)) return;
        stopLoginRequest();
        loginState.setValue(null);
    }

    private void onLoginTimeout() {
        if (!isBusy(loginState)) return;
        stopLoginRequest();
        loginState.setValue(Resource.error(ApiError.fromThrowable(new SocketTimeoutException())));
    }

    private void stopLoginRequest() {
        loginAttempt++;
        handler.removeCallbacks(loginTimeout);
        if (loginCall != null) loginCall.cancel();
        loginCall = null;
    }

    @Override
    protected void onCleared() {
        stopLoginRequest();
        super.onCleared();
    }

    public void register(String email, String password, String confirm, boolean acceptedTerms) {
        if (isBusy(registerState)) return;
        Map<String, String> errors = new HashMap<>();
        if (!Validators.isValidEmail(email)) errors.put(F_EMAIL, "Email không đúng định dạng");
        String pwError = Validators.passwordError(password);
        if (pwError != null) errors.put(F_PASSWORD, pwError);
        if (confirm == null || !confirm.equals(password)) errors.put(F_CONFIRM, "Mật khẩu xác nhận không khớp");
        if (!acceptedTerms) errors.put(F_TERMS, "Bạn cần đồng ý điều khoản để tiếp tục");
        fieldErrors.setValue(errors);
        if (!errors.isEmpty()) return;

        registerState.setValue(Resource.loading());
        repo.register(email, password, true, registerState::setValue);
    }

    public void sendResetCode(String email) {
        if (isBusy(forgotState)) return;
        Map<String, String> errors = new HashMap<>();
        if (!Validators.isValidEmail(email)) errors.put(F_EMAIL, "Email không đúng định dạng");
        fieldErrors.setValue(errors);
        if (!errors.isEmpty()) return;

        forgotState.setValue(Resource.loading());
        repo.forgotPassword(email, forgotState::setValue);
    }

    public void resetPassword(String email, String code, String password, String confirm) {
        if (isBusy(resetState)) return;
        Map<String, String> errors = new HashMap<>();
        // Độ dài mã theo cài đặt "Email OTP length" của Supabase (6–10 chữ số)
        if (code == null || !code.trim().matches("\\d{6,10}")) errors.put(F_CODE, "Nhập đủ mã số trong email (6–10 chữ số)");
        String pwError = Validators.passwordError(password);
        if (pwError != null) errors.put(F_PASSWORD, pwError);
        if (confirm == null || !confirm.equals(password)) errors.put(F_CONFIRM, "Mật khẩu xác nhận không khớp");
        fieldErrors.setValue(errors);
        if (!errors.isEmpty()) return;

        resetState.setValue(Resource.loading());
        repo.resetPassword(email, code, password, resetState::setValue);
    }

    private static boolean isBusy(LiveData<? extends Resource<?>> state) {
        Resource<?> r = state.getValue();
        return r != null && r.isLoading();
    }
}
