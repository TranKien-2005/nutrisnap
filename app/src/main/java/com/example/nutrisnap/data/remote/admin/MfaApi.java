package com.example.nutrisnap.data.remote.admin;

import com.example.nutrisnap.data.model.TokenResponse;
import com.google.gson.JsonObject;
import retrofit2.Call;
import retrofit2.http.*;

/** Supabase Auth MFA (TOTP) cho admin. Chỉ dùng publishable key + token của chính người dùng. */
public interface MfaApi {
    @GET("auth/v1/user") Call<JsonObject> user();
    @POST("auth/v1/factors/{id}/challenge") Call<JsonObject> challenge(@Path("id") String factorId, @Body JsonObject empty);
    @POST("auth/v1/factors/{id}/verify") Call<TokenResponse> verify(@Path("id") String factorId, @Body JsonObject body);
}
