package com.example.nutrisnap;

import android.content.Context;

import com.example.nutrisnap.data.SessionManager;
import com.example.nutrisnap.data.local.TokenStore;
import com.example.nutrisnap.data.remote.ApiClient;
import com.example.nutrisnap.data.remote.ApiService;
import com.example.nutrisnap.data.repository.AuthRepository;
import com.example.nutrisnap.data.repository.FoodRepository;
import com.example.nutrisnap.data.repository.MealRepository;
import com.example.nutrisnap.data.repository.ProfileRepository;

/**
 * Nơi tạo và giữ các đối tượng dùng chung (một bản duy nhất cho cả app).
 * Đơn giản hơn thư viện tiêm phụ thuộc (Hilt/Dagger), đủ cho quy mô đồ án.
 */
public final class ServiceLocator {

    private static SessionManager session;
    private static AuthRepository authRepository;
    private static ProfileRepository profileRepository;
    private static MealRepository mealRepository;
    private static FoodRepository foodRepository;

    private ServiceLocator() { }

    public static synchronized void init(Context context) {
        if (session != null) return;
        session = new SessionManager(new TokenStore(context));
        ApiService api = ApiClient.create(session);
        authRepository = new AuthRepository(api, session);
        profileRepository = new ProfileRepository(api);
        mealRepository = new MealRepository(api);
        foodRepository = new FoodRepository(api);
    }

    public static SessionManager session() {
        return session;
    }

    public static AuthRepository auth() {
        return authRepository;
    }

    public static ProfileRepository profile() {
        return profileRepository;
    }

    public static MealRepository meals() {
        return mealRepository;
    }

    public static FoodRepository foods() {
        return foodRepository;
    }

    /** Chỉ dùng trong unit test: thay repository thật bằng bản giả (không gọi mạng). */
    public static void setForTest(MealRepository meals, FoodRepository foods) {
        mealRepository = meals;
        foodRepository = foods;
    }
}
