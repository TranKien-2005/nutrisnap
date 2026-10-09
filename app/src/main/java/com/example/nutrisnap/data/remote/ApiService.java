package com.example.nutrisnap.data.remote;

import com.example.nutrisnap.data.model.AuthModels.ChangePasswordRequest;
import com.example.nutrisnap.data.model.AuthModels.ForgotPasswordRequest;
import com.example.nutrisnap.data.model.AuthModels.LoginRequest;
import com.example.nutrisnap.data.model.AuthModels.MessageResponse;
import com.example.nutrisnap.data.model.AuthModels.RefreshRequest;
import com.example.nutrisnap.data.model.AuthModels.RegisterRequest;
import com.example.nutrisnap.data.model.AuthModels.RegisterResponse;
import com.example.nutrisnap.data.model.AuthModels.ResetPasswordRequest;
import com.example.nutrisnap.data.model.MealModels.FoodSearchResponse;
import com.example.nutrisnap.data.model.MealModels.MealCreate;
import com.example.nutrisnap.data.model.MealModels.MealOut;
import com.example.nutrisnap.data.model.MealModels.RecognizeResponse;
import com.example.nutrisnap.data.model.ProfileModels.GoalUpdate;
import com.example.nutrisnap.data.model.ProfileModels.MeResponse;
import com.example.nutrisnap.data.model.ProfileModels.ProfileUpdate;
import com.example.nutrisnap.data.model.TokenResponse;

import okhttp3.MultipartBody;
import okhttp3.RequestBody;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.Headers;
import retrofit2.http.Multipart;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Part;
import retrofit2.http.Query;

/**
 * Các API của backend NutriSnap. Xem Swagger: {BASE_URL}docs
 * Header "No-Auth: true" đánh dấu API không cần token (AuthInterceptor sẽ không gắn token).
 */
public interface ApiService {

    String NO_AUTH = "No-Auth: true";
    /** Gọi AI có thể lâu (Render khởi động ~1 phút + Gemini tới 50 s): nới thời gian chờ đọc lên 120 s. */
    String SLOW_CALL = "Read-Timeout-Seconds: 120";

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

    // ---------- Nhận diện món, tìm món, lưu bữa ăn (U06, U07, U08) ----------
    @Multipart
    @POST("ai/recognize")
    @Headers(SLOW_CALL)
    Call<RecognizeResponse> recognize(@Part MultipartBody.Part image, @Part("meal_type") RequestBody mealType);

    @GET("foods")
    Call<FoodSearchResponse> searchFoods(@Query("q") String query, @Query("page_size") int pageSize);

    @POST("meals")
    Call<MealOut> createMeal(@Body MealCreate body);
}
