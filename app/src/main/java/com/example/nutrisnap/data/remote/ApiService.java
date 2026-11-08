package com.example.nutrisnap.data.remote;

import com.example.nutrisnap.data.model.CommunityModels;
import com.google.gson.JsonObject;

import com.example.nutrisnap.data.model.AuthModels.ChangePasswordRequest;
import com.example.nutrisnap.data.model.AuthModels.ForgotPasswordRequest;
import com.example.nutrisnap.data.model.AuthModels.LoginRequest;
import com.example.nutrisnap.data.model.AuthModels.MessageResponse;
import com.example.nutrisnap.data.model.AuthModels.RefreshRequest;
import com.example.nutrisnap.data.model.AuthModels.RegisterRequest;
import com.example.nutrisnap.data.model.AuthModels.RegisterResponse;
import com.example.nutrisnap.data.model.AuthModels.ResetPasswordRequest;
import com.example.nutrisnap.data.model.MealModels.CustomFoodIn;
import com.example.nutrisnap.data.model.MealModels.CustomFoodResult;
import com.example.nutrisnap.data.model.MealModels.DailyStats;
import com.example.nutrisnap.data.model.MealModels.FoodDetail;
import com.example.nutrisnap.data.model.MealModels.FoodSearchResponse;
import com.example.nutrisnap.data.model.MealModels.MealCopy;
import com.example.nutrisnap.data.model.MealModels.MealCreate;
import com.example.nutrisnap.data.model.MealModels.MealListResponse;
import com.example.nutrisnap.data.model.MealModels.MealOut;
import com.example.nutrisnap.data.model.MealModels.MealUpdate;
import com.example.nutrisnap.data.model.MealModels.MyFood;
import com.example.nutrisnap.data.model.MealModels.RecognizeResponse;
import com.example.nutrisnap.data.model.MealModels.SuggestIn;
import com.example.nutrisnap.data.model.ProfileModels.GoalUpdate;
import com.example.nutrisnap.data.model.StatsModels.RangeResponse;
import com.example.nutrisnap.data.model.StatsModels.SummaryResponse;
import com.example.nutrisnap.data.model.StatsModels.WaterDay;
import com.example.nutrisnap.data.model.StatsModels.WaterGoalIn;
import com.example.nutrisnap.data.model.StatsModels.WaterIn;
import com.example.nutrisnap.data.model.StatsModels.WaterRange;
import com.example.nutrisnap.data.model.StatsModels.WeightIn;
import com.example.nutrisnap.data.model.StatsModels.WeightRange;
import com.example.nutrisnap.data.model.StatsModels.WeightSaved;
import com.example.nutrisnap.data.model.ProfileModels.MeResponse;
import com.example.nutrisnap.data.model.ProfileModels.ProfileUpdate;
import com.example.nutrisnap.data.model.TokenResponse;

import okhttp3.MultipartBody;
import okhttp3.RequestBody;
import java.util.List;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.Headers;
import retrofit2.http.Multipart;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Part;
import retrofit2.http.Path;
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

    // ---------- Thông báo, xuất và xóa dữ liệu (U19, U21) ----------
    @GET("notifications")
    Call<com.google.gson.JsonObject> notifications();

    @POST("notifications/{id}/read")
    Call<com.google.gson.JsonObject> markNotificationRead(@Path("id") long id);

    // ---------- Hỗ trợ (U20) ----------
    @GET("support/tickets")
    Call<com.google.gson.JsonObject> supportTickets();

    @POST("support/tickets")
    Call<com.google.gson.JsonObject> createSupportTicket(@Body com.google.gson.JsonObject body);

    @GET("support/tickets/{id}")
    Call<com.google.gson.JsonObject> supportTicket(@Path("id") long id);

    @POST("support/tickets/{id}/messages")
    Call<com.google.gson.JsonObject> sendSupportMessage(@Path("id") long id, @Body com.google.gson.JsonObject body);

    @GET("stats/streak")
    Call<com.google.gson.JsonObject> streak();

    @GET("me/export")
    Call<ResponseBody> exportMe();

    @retrofit2.http.HTTP(method = "DELETE", path = "me", hasBody = true)
    Call<com.google.gson.JsonObject> deleteMe(@Body com.google.gson.JsonObject body);

    // ---------- Hồ sơ (U03, U04, U05) ----------
    @GET("me")
    Call<MeResponse> getMe();

    @PUT("me")
    Call<MeResponse> updateMe(@Body ProfileUpdate body);

    @Multipart
    @POST("me/avatar")
    Call<MeResponse> uploadAvatar(@Part MultipartBody.Part image);

    @DELETE("me/avatar")
    Call<MeResponse> deleteAvatar();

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

    // ---------- Nhật ký, thống kê ngày (U10, U11) ----------
    /** date: yyyy-MM-dd theo giờ Việt Nam (DateUtils.toApi). */
    @GET("meals")
    Call<MealListResponse> mealsOfDay(@Query("date") String date);

    @GET("meals/{id}")
    Call<MealOut> getMeal(@Path("id") long id);

    @PUT("meals/{id}")
    Call<MealOut> updateMeal(@Path("id") long id, @Body MealUpdate body);

    @DELETE("meals/{id}")
    Call<Void> deleteMeal(@Path("id") long id);

    @POST("meals/{id}/copy")
    Call<MealOut> copyMeal(@Path("id") long id, @Body MealCopy body);

    @GET("stats/daily")
    Call<DailyStats> dailyStats(@Query("date") String date);

    // ---------- Chi tiết món, món tự tạo, đề xuất (U08, U09) ----------
    @GET("foods/{id}")
    Call<FoodDetail> getFood(@Path("id") long id);

    @GET("foods/mine")
    Call<List<MyFood>> myFoods(@Query("kind") String kind);

    @POST("foods/custom")
    Call<CustomFoodResult> createCustomFood(@Body CustomFoodIn body);

    @PUT("foods/custom/{id}")
    Call<CustomFoodResult> updateCustomFood(@Path("id") long id, @Body CustomFoodIn body);

    @DELETE("foods/custom/{id}")
    Call<Void> deleteCustomFood(@Path("id") long id);

    @POST("foods/suggest")
    Call<CustomFoodResult> suggestFood(@Body SuggestIn body);

    // ---------- Thống kê, nước, cân nặng (U12, U13, U14) ----------
    /** from / to: yyyy-MM-dd theo giờ Việt Nam. */
    @GET("stats/range")
    Call<RangeResponse> statsRange(@Query("from") String from, @Query("to") String to);

    @GET("stats/summary")
    Call<SummaryResponse> statsSummary(@Query("from") String from, @Query("to") String to);

    @POST("water")
    Call<WaterDay> addWater(@Body WaterIn body);

    @GET("water")
    Call<WaterDay> waterOfDay(@Query("date") String date);

    @DELETE("water/{id}")
    Call<Void> deleteWater(@Path("id") long id);

    @GET("water/range")
    Call<WaterRange> waterRange(@Query("from") String from, @Query("to") String to);

    @PUT("me/goal/water")
    Call<MeResponse> setWaterGoal(@Body WaterGoalIn body);

    @POST("weight")
    Call<WeightSaved> addWeight(@Body WeightIn body);

    @GET("weight")
    Call<WeightRange> weightRange(@Query("from") String from, @Query("to") String to);

    @PUT("weight/{id}")
    Call<WeightSaved> updateWeight(@Path("id") long id, @Body WeightIn body);

    @DELETE("weight/{id}")
    Call<Void> deleteWeight(@Path("id") long id);

    /** Chỉ gọi khi người dùng ĐỒNG Ý với gợi ý tính lại mục tiêu. */
    @POST("me/goal/recalculate")
    Call<MeResponse> recalculateGoal();

    // GĐ8B: luôn gửi client_message_id ở hai POST sinh nội dung.
    @Headers(SLOW_CALL) @POST("chat")
    Call<com.example.nutrisnap.data.model.AssistantModels.ChatReply> sendChat(@Body com.example.nutrisnap.data.model.AssistantModels.ChatIn body);
    @GET("chat/history")
    Call<com.example.nutrisnap.data.model.AssistantModels.History> chatHistory(@Query("before_id") Long before, @Query("limit") int limit);
    @DELETE("chat/history") Call<Void> clearChat();
    @POST("chat/{id}/report")
    Call<com.example.nutrisnap.data.model.AssistantModels.Message> reportChat(@Path("id") long id, @Body com.example.nutrisnap.data.model.AssistantModels.ReportIn body);
    @GET("ai/consent") Call<com.example.nutrisnap.data.model.AssistantModels.Consent> aiConsent();
    @POST("ai/consent") Call<com.example.nutrisnap.data.model.AssistantModels.Consent> acceptAi(@Body com.example.nutrisnap.data.model.AssistantModels.ConsentIn body);
    @DELETE("ai/consent") Call<com.example.nutrisnap.data.model.AssistantModels.Consent> revokeAi();
    @GET("menu") Call<java.util.List<com.example.nutrisnap.data.model.AssistantModels.MenuSummary>> menus();
    @GET("menu/{id}") Call<com.example.nutrisnap.data.model.AssistantModels.MenuPlan> menu(@Path("id") long id);
    @Headers(SLOW_CALL) @POST("menu/suggest")
    Call<com.example.nutrisnap.data.model.AssistantModels.MenuPlan> suggestMenu(@Body com.example.nutrisnap.data.model.AssistantModels.MenuIn body);
    @POST("menu/{id}/swap")
    Call<com.example.nutrisnap.data.model.AssistantModels.MenuPlan> swapMenu(@Path("id") long id, @Body com.example.nutrisnap.data.model.AssistantModels.SwapIn body);
    @POST("menu/{id}/add-to-diary")
    Call<com.example.nutrisnap.data.model.MealModels.MealOut> addMenu(@Path("id") long id, @Body com.example.nutrisnap.data.model.AssistantModels.DiaryIn body);
    @Headers(SLOW_CALL) @GET("insights/daily")
    Call<com.example.nutrisnap.data.model.AssistantModels.Insight> dailyInsight(@Query("refresh") boolean refresh, @Query("auto_refresh") boolean autoRefresh);
    @Headers(SLOW_CALL) @GET("insights/weekly")
    Call<com.example.nutrisnap.data.model.AssistantModels.Insight> weeklyInsight(@Query("refresh") boolean refresh, @Query("auto_refresh") boolean autoRefresh);

    // Cộng đồng (U23–U30), đối chiếu backend/app/api/routes/community.py. Đăng bài/bình luận chờ AI kiểm tra nên dùng SLOW_CALL.
    @GET("community/status") Call<CommunityModels.Status> communityStatus();
    @POST("community/rules/accept") Call<JsonObject> acceptCommunityRules();
    @GET("community/feed") Call<CommunityModels.FeedPage> communityFeed(@Query("topic_id") Integer topicId,
            @Query("before_at") String beforeAt, @Query("before_id") Long beforeId);
    @GET("community/saved") Call<CommunityModels.FeedPage> communitySaved(@Query("before_at") String beforeAt, @Query("before_id") Long beforeId);
    @GET("community/users/{id}") Call<CommunityModels.AuthorPage> communityAuthor(@Path("id") String id,
            @Query("before_at") String beforeAt, @Query("before_id") Long beforeId);
    @GET("community/posts/mine") Call<CommunityModels.Posts> communityMine(@Query("status") String status, @Query("offset") int offset);
    @GET("community/posts/{id}") Call<CommunityModels.Post> communityPost(@Path("id") long id);
    @Headers(SLOW_CALL) @Multipart @POST("community/posts")
    Call<CommunityModels.Post> createCommunityPost(@Part("topic_id") RequestBody topicId, @Part("content") RequestBody content,
            @Part("meal_id") RequestBody mealId, @Part("meal_fields") RequestBody mealFields, @Part List<MultipartBody.Part> images);
    @Headers(SLOW_CALL) @Multipart @PUT("community/posts/{id}")
    Call<CommunityModels.Post> updateCommunityPost(@Path("id") long id, @Part("topic_id") RequestBody topicId,
            @Part("content") RequestBody content, @Part("keep_images") RequestBody keepImages, @Part List<MultipartBody.Part> images);
    @DELETE("community/posts/{id}") Call<JsonObject> deleteCommunityPost(@Path("id") long id);
    @POST("community/meal-preview") Call<CommunityModels.MealPreview> communityMealPreview(@Body JsonObject body);
    @PUT("community/posts/{id}/like") Call<CommunityModels.LikeResult> likePost(@Path("id") long id);
    @DELETE("community/posts/{id}/like") Call<CommunityModels.LikeResult> unlikePost(@Path("id") long id);
    @PUT("community/posts/{id}/save") Call<JsonObject> savePost(@Path("id") long id);
    @DELETE("community/posts/{id}/save") Call<JsonObject> unsavePost(@Path("id") long id);
    @GET("community/posts/{id}/comments") Call<CommunityModels.Comments> communityComments(@Path("id") long id);
    @Headers(SLOW_CALL) @POST("community/posts/{id}/comments")
    Call<CommunityModels.Comment> createComment(@Path("id") long postId, @Body JsonObject body);
    @Headers(SLOW_CALL) @PUT("community/comments/{id}")
    Call<CommunityModels.Comment> updateComment(@Path("id") long id, @Query("post_id") long postId, @Body JsonObject body);
    @DELETE("community/comments/{id}") Call<JsonObject> deleteComment(@Path("id") long id);
    @POST("community/reports") Call<JsonObject> reportCommunity(@Body JsonObject body);
    @POST("community/appeals") Call<JsonObject> appealCommunity(@Body JsonObject body);
    @GET("community/blocks") Call<CommunityModels.BlockedList> communityBlocks();
    @PUT("community/blocks/{id}") Call<JsonObject> blockUser(@Path("id") String id);
    @DELETE("community/blocks/{id}") Call<JsonObject> unblockUser(@Path("id") String id);
}
