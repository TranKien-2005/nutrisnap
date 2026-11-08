package com.example.nutrisnap.data.remote.admin;

import com.google.gson.JsonObject;
import java.util.Map;
import okhttp3.MultipartBody;
import okhttp3.ResponseBody;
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

    // Đợt 2, đối chiếu backend/app/api/routes/admin_dot2.py.
    @GET("admin/suggestions") Call<JsonObject> suggestions(@Query("page_size") int size, @Query("offset") int offset);
    @POST("admin/suggestions/{id}/approve") Call<JsonObject> approveSuggestion(@Path("id") long id, @Body JsonObject body);
    @POST("admin/suggestions/{id}/reject") Call<JsonObject> rejectSuggestion(@Path("id") long id, @Body JsonObject body);
    @POST("admin/suggestions/{id}/merge") Call<JsonObject> mergeSuggestion(@Path("id") long id, @Body JsonObject body);
    @GET("admin/feedback") Call<JsonObject> feedback(@Query("status") String status, @Query("page_size") int size, @Query("offset") int offset);
    @PUT("admin/feedback/{id}") Call<JsonObject> reviewFeedback(@Path("id") long id, @Body JsonObject body);
    @GET("admin/feedback/{id}/image") Call<JsonObject> feedbackImage(@Path("id") long id);
    @GET("admin/feedback/export") Call<ResponseBody> exportTraining();
    @GET("admin/ai-usage") Call<JsonObject> aiUsage(@Query("from") String from, @Query("to") String to);
    @GET("admin/tickets") Call<JsonObject> tickets(@Query("status") String status, @Query("page_size") int size, @Query("offset") int offset);
    @GET("admin/tickets/{id}") Call<JsonObject> ticket(@Path("id") long id);
    @POST("admin/tickets/{id}/reply") Call<JsonObject> replyTicket(@Path("id") long id, @Body JsonObject body);
    @PUT("admin/tickets/{id}/status") Call<JsonObject> setTicketStatus(@Path("id") long id, @Body JsonObject body);
    @GET("admin/chat/reported") Call<JsonObject> chatReported(@Query("include_reviewed") boolean all, @Query("page_size") int size, @Query("offset") int offset);
    @POST("admin/chat/reported/{id}/review") Call<JsonObject> reviewChat(@Path("id") long id);
    @GET("admin/settings") Call<JsonObject> settings();
    @PUT("admin/settings/{key}") Call<JsonObject> saveSetting(@Path("key") String key, @Body JsonObject body);
    @GET("admin/prompts") Call<JsonObject> prompts();
    @POST("admin/prompts/preview") Call<JsonObject> previewPrompt(@Body JsonObject body);
    @POST("admin/prompts/{id}/restore") Call<JsonObject> restorePrompt(@Path("id") long id);
    @GET("admin/reports") Call<JsonObject> reports(@Query("from") String from, @Query("to") String to, @Query("group") String group);
    @GET("admin/reports/export") Call<ResponseBody> exportReport(@Query("from") String from, @Query("to") String to, @Query("group") String group);

    // Cộng đồng, đối chiếu backend/app/api/routes/admin_community.py. path: "posts", "posts/12/hide", "review/post/3"...
    @GET("admin/community/{path}") Call<JsonObject> communityGet(@Path(value = "path", encoded = true) String path,
            @QueryMap Map<String, String> query);
    @POST("admin/community/{path}") Call<JsonObject> communityPost(@Path(value = "path", encoded = true) String path, @Body JsonObject body);
    @PUT("admin/community/{path}") Call<JsonObject> communityPut(@Path(value = "path", encoded = true) String path, @Body JsonObject body);
}
