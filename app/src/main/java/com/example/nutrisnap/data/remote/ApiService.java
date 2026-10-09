package com.example.nutrisnap.data.remote;

import com.example.nutrisnap.data.model.AuthModels.ChangePasswordRequest;
import com.example.nutrisnap.data.model.AuthModels.ForgotPasswordRequest;
import com.example.nutrisnap.data.model.AuthModels.LoginRequest;
import com.example.nutrisnap.data.model.AuthModels.MessageResponse;
import com.example.nutrisnap.data.model.AuthModels.RefreshRequest;
import com.example.nutrisnap.data.model.AuthModels.RegisterRequest;
import com.example.nutrisnap.data.model.AuthModels.RegisterResponse;
import com.example.nutrisnap.data.model.AuthModels.ResetPasswordRequest;
import com.example.nutrisnap.data.model.ProfileModels.GoalUpdate;
import com.example.nutrisnap.data.model.ProfileModels.MeResponse;
import com.example.nutrisnap.data.model.ProfileModels.ProfileUpdate;
import com.example.nutrisnap.data.model.TokenResponse;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.Headers;
import retrofit2.http.POST;
import retrofit2.http.PUT;

/**
 * Các API của backend NutriSnap. Xem Swagger: {BASE_URL}docs
 * Header "No-Auth: true" đánh dấu API không cần token (AuthInterceptor sẽ không gắn token).
 */
public interface ApiService {

    String NO_AUTH = "No-Auth: true";

    @GET("health")
    @Headers(NO_AUTH)
    Call<ResponseBody> health();

    // ---------- Xác thực (U01, U02) ----------
    @POST("auth/register")
    @Headers(NO_AUTH)
    Call<RegisterResponse> register(@Body RegisterRequest body);

    @POST("auth/login")
    @Headers(NO_AUTH)
    Call<TokenResponse> login(@Body LoginRequest body);

    @POST("auth/refresh")
    @Headers(NO_AUTH)
    Call<TokenResponse> refresh(@Body RefreshRequest body);

    @POST("auth/forgot")
    @Headers(NO_AUTH)
    Call<MessageResponse> forgotPassword(@Body ForgotPasswordRequest body);

    @POST("auth/reset")
    @Headers(NO_AUTH)
    Call<MessageResponse> resetPassword(@Body ResetPasswordRequest body);

    @POST("auth/logout")
    Call<MessageResponse> logout();

    @POST("auth/change-password")
    Call<MessageResponse> changePassword(@Body ChangePasswordRequest body);

    // ---------- Hồ sơ (U03, U04, U05) ----------
    @GET("me")
    Call<MeResponse> getMe();

    @PUT("me")
    Call<MeResponse> updateMe(@Body ProfileUpdate body);

    @PUT("me/goal")
    Call<MeResponse> setGoal(@Body GoalUpdate body);
}
