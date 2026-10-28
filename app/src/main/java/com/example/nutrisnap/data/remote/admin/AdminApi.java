package com.example.nutrisnap.data.remote.admin;

import com.google.gson.JsonObject;
import java.util.Map;
import okhttp3.MultipartBody;
import retrofit2.Call;
import retrofit2.http.*;

/** Hợp đồng Đợt 1, đối chiếu backend/app/api/routes/admin.py. */
public interface AdminApi {
    @GET("admin/me") Call<AdminModels.Access> me();
    @GET("admin/{section}") Call<JsonObject> list(@Path("section") String section, @QueryMap Map<String, String> filters);
    @GET("admin/stats/overview") Call<JsonObject> overview(@Query("from") String from, @Query("to") String to);
    @GET("admin/foods/{id}") Call<JsonObject> food(@Path("id") long id);
    @POST("admin/foods") Call<JsonObject> create(@Body JsonObject food);
    @PUT("admin/foods/{id}") Call<JsonObject> update(@Path("id") long id, @Body JsonObject food);
    @DELETE("admin/foods/{id}") Call<JsonObject> delete(@Path("id") long id);
    @POST("admin/foods/{id}/restore") Call<JsonObject> restore(@Path("id") long id);
    @POST("admin/foods/{id}/aliases") Call<JsonObject> alias(@Path("id") long id, @Body JsonObject body);
    @DELETE("admin/foods/{id}/aliases/{alias}") Call<JsonObject> deleteAlias(@Path("id") long id, @Path("alias") long alias);
    @GET("admin/users/{id}") Call<JsonObject> user(@Path("id") String id);
    @PUT("admin/users/{id}/{operation}") Call<JsonObject> changeUser(@Path("id") String id,
            @Path("operation") String operation, @Body JsonObject body);
    /** Supabase gửi email chứa mã; server không trả liên kết khôi phục. */
    @POST("admin/users/{id}/reset-password") Call<JsonObject> resetPassword(@Path("id") String id, @Body JsonObject body);
    @Multipart @POST("admin/foods/import/preview") Call<JsonObject> preview(@Part MultipartBody.Part file);
    @POST("admin/foods/import/commit") Call<JsonObject> commit(@Body JsonObject body);
}
