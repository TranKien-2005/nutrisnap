package com.example.nutrisnap.data.repository;

import com.example.nutrisnap.data.model.MealModels.FoodSearchResponse;
import com.example.nutrisnap.data.model.MealModels.MealCreate;
import com.example.nutrisnap.data.model.MealModels.MealOut;
import com.example.nutrisnap.data.model.MealModels.RecognizeResponse;
import com.example.nutrisnap.data.remote.ApiCall;
import com.example.nutrisnap.data.remote.ApiService;

import java.io.File;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;
import retrofit2.Call;

/** Nhận diện món (U06), tìm món (U08), lưu bữa ăn (U07). Trả về Call để màn hình hủy được. */
public class MealRepository {

    private static final MediaType JPEG = MediaType.get("image/jpeg");
    private static final MediaType TEXT = MediaType.get("text/plain");

    private final ApiService api;

    public MealRepository(ApiService api) {
        this.api = api;
    }

    /** Đánh thức máy chủ Render (đang ngủ) trong lúc người dùng chụp ảnh. */
    public void wakeUp() {
        ApiCall.enqueue(api.health(), r -> { });
    }

    /**
     * Gửi ảnh đã nén (multipart). RequestBody đọc từ file nên gửi lại được khi token hết hạn
     * (TokenAuthenticator gửi lại request) hoặc khi Render đang khởi động (RetryInterceptor).
     * Tổng thời gian tối đa 180 s cho riêng request này (mặc định của app là 150 s).
     */
    public Call<RecognizeResponse> recognize(File jpeg, String mealType, ApiCall.Listener<RecognizeResponse> listener) {
        MultipartBody.Part image = MultipartBody.Part.createFormData(
                "image", "meal.jpg", RequestBody.create(jpeg, JPEG));
        Call<RecognizeResponse> call = api.recognize(image, RequestBody.create(mealType, TEXT));
        call.timeout().timeout(180, TimeUnit.SECONDS);
        return ApiCall.enqueue(call, listener);
    }

    public Call<FoodSearchResponse> searchFoods(String query, ApiCall.Listener<FoodSearchResponse> listener) {
        return ApiCall.enqueue(api.searchFoods(query, 20), listener);
    }

    public Call<MealOut> createMeal(MealCreate body, ApiCall.Listener<MealOut> listener) {
        return ApiCall.enqueue(api.createMeal(body), listener);
    }
}
