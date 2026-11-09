package com.example.nutrisnap.data.repository;

import com.example.nutrisnap.data.SessionManager;
import com.example.nutrisnap.data.model.AuthModels.ChangePasswordRequest;
import com.example.nutrisnap.data.model.AuthModels.ForgotPasswordRequest;
import com.example.nutrisnap.data.model.AuthModels.LoginRequest;
import com.example.nutrisnap.data.model.AuthModels.MessageResponse;
import com.example.nutrisnap.data.model.AuthModels.RegisterRequest;
import com.example.nutrisnap.data.model.AuthModels.RegisterResponse;
import com.example.nutrisnap.data.model.AuthModels.ResetPasswordRequest;
import com.example.nutrisnap.data.model.TokenResponse;
import com.example.nutrisnap.data.remote.ApiCall;
import com.example.nutrisnap.data.remote.ApiService;
import com.example.nutrisnap.utils.Resource;

import okhttp3.ResponseBody;
import retrofit2.Call;

/**
 * Nghiệp vụ tài khoản (U01, U02, U05 đổi mật khẩu). ViewModel không gọi Retrofit trực tiếp
 * mà qua lớp này; lớp này cũng lưu token sau khi đăng nhập thành công.
 */
public class AuthRepository {

    private final ApiService api;
    private final SessionManager session;

    public AuthRepository(ApiService api, SessionManager session) {
        this.api = api;
        this.session = session;
    }

    public boolean isLoggedIn() {
        return session.isLoggedIn();
    }

    /** Gọi /health để đánh thức máy chủ Render trước khi người dùng thao tác. */
    public void wakeUp(ApiCall.Listener<ResponseBody> listener) {
        ApiCall.enqueue(api.health(), listener);
    }

    public Call<TokenResponse> login(String email, String password, ApiCall.Listener<TokenResponse> listener) {
        Call<TokenResponse> call = api.login(new LoginRequest(email.trim(), password));
        return ApiCall.enqueue(call, result -> {
            if (!call.isCanceled() && result.status == Resource.Status.SUCCESS && result.data != null) {
                session.saveSession(result.data);
                com.example.nutrisnap.data.remote.admin.AdminMemory.loginVerified = true;
            }
            listener.onResult(result);
        });
    }

    public void register(String email, String password, boolean acceptedTerms,
                         ApiCall.Listener<RegisterResponse> listener) {
        ApiCall.enqueue(api.register(new RegisterRequest(email.trim(), password, acceptedTerms, null)), result -> {
            if (result.status == Resource.Status.SUCCESS && result.data != null && result.data.session != null) {
                session.saveSession(result.data.session);
            }
            listener.onResult(result);
        });
    }

    public void forgotPassword(String email, ApiCall.Listener<MessageResponse> listener) {
        ApiCall.enqueue(api.forgotPassword(new ForgotPasswordRequest(email.trim())), listener);
    }

    public void resetPassword(String email, String code, String newPassword, ApiCall.Listener<MessageResponse> listener) {
        ApiCall.enqueue(api.resetPassword(new ResetPasswordRequest(email.trim(), code.trim(), newPassword)), listener);
    }

    public void changePassword(String current, String newPassword, ApiCall.Listener<MessageResponse> listener) {
        ApiCall.enqueue(api.changePassword(new ChangePasswordRequest(current, newPassword)), listener);
    }

    /** Đăng xuất: báo server thu hồi refresh token (không bắt buộc thành công), rồi xóa token cục bộ. */
    public void logout(Runnable done) {
        com.example.nutrisnap.data.remote.admin.AdminMemory.clear();
        ApiCall.enqueue(api.logout(), result -> {
            session.clear();
            done.run();
        });
    }
}
