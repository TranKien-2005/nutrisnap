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
import com.example.nutrisnap.data.repository.StatsRepository;

/**
 * Nơi tạo và giữ các đối tượng dùng chung (một bản duy nhất cho cả app).
 * Đơn giản hơn thư viện tiêm phụ thuộc (Hilt/Dagger), đủ cho quy mô đồ án.
 */
public final class ServiceLocator {

    private static com.example.nutrisnap.data.repository.AssistantRepository assistantRepository;
    private static SessionManager session;
    private static AuthRepository authRepository;
    private static ProfileRepository profileRepository;
    private static MealRepository mealRepository;
    private static FoodRepository foodRepository;
    private static StatsRepository statsRepository;
    private static com.example.nutrisnap.data.repository.AccountRepository accountRepository;
    private static com.example.nutrisnap.data.repository.SupportRepository supportRepository;
    private static com.example.nutrisnap.data.repository.CommunityRepository communityRepository;
    private static com.example.nutrisnap.data.remote.admin.AdminRepository adminRepository;
    private static com.example.nutrisnap.data.remote.admin.MfaRepository mfaRepository;

    private ServiceLocator() { }

    public static synchronized void init(Context context) {
        if (session != null) return;
        session = new SessionManager(new TokenStore(context));
        ApiService api = ApiClient.create(session);
        adminRepository = new com.example.nutrisnap.data.remote.admin.AdminRepository(ApiClient.createAdmin(session));
        mfaRepository = new com.example.nutrisnap.data.remote.admin.MfaRepository(ApiClient.createMfa(session),
                !com.example.nutrisnap.BuildConfig.SUPABASE_PUBLISHABLE_KEY.isEmpty());
        authRepository = new AuthRepository(api, session);
        profileRepository = new ProfileRepository(api);
        mealRepository = new MealRepository(api);
        foodRepository = new FoodRepository(api);
        statsRepository = new StatsRepository(api);
        accountRepository = new com.example.nutrisnap.data.repository.AccountRepository(api);
        supportRepository = new com.example.nutrisnap.data.repository.SupportRepository(api);
        communityRepository = new com.example.nutrisnap.data.repository.CommunityRepository(api);
        assistantRepository = new com.example.nutrisnap.data.repository.AssistantRepository(api);
    }

    public static com.example.nutrisnap.data.repository.AssistantRepository assistant() { return assistantRepository; }
    /** Chỉ dùng trong kiểm thử giao diện, không gọi API thật. */
    public static void setAssistantForTest(com.example.nutrisnap.data.repository.AssistantRepository repo, ProfileRepository profile) {
        assistantRepository=repo;profileRepository=profile;
    }

    public static com.example.nutrisnap.data.repository.AccountRepository account() { return accountRepository; }
    public static com.example.nutrisnap.data.repository.SupportRepository support() { return supportRepository; }
    public static com.example.nutrisnap.data.repository.CommunityRepository community() { return communityRepository; }
    /** Nguồn dữ liệu cục bộ cho kiểm thử giao diện cộng đồng, không gọi API thật. */
    public static void setCommunityForTest(com.example.nutrisnap.data.repository.CommunityRepository repository) { communityRepository = repository; }
    /** Chỉ dùng trong kiểm thử giao diện, không gọi API thật. */
    public static void setAccountForTest(com.example.nutrisnap.data.repository.AccountRepository repository) { accountRepository = repository; }

    public static SessionManager session() {
        return session;
    }

    public static com.example.nutrisnap.data.remote.admin.AdminRepository admin() { return adminRepository; }
    public static com.example.nutrisnap.data.remote.admin.MfaRepository mfa() { return mfaRepository; }
    /** Chỉ thay nguồn dữ liệu giao diện trong instrumentation; backend vẫn kiểm quyền độc lập. */
    public static void setAdminForTest(com.example.nutrisnap.data.remote.admin.AdminRepository repository) { adminRepository = repository; }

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

    public static StatsRepository stats() {
        return statsRepository;
    }

    /** Chỉ dùng trong unit test. */
    public static void setStatsForTest(StatsRepository stats) {
        statsRepository = stats;
    }

    /** Chỉ dùng trong unit test: thay repository thật bằng bản giả (không gọi mạng). */
    public static void setForTest(MealRepository meals, FoodRepository foods) {
        mealRepository = meals;
        foodRepository = foods;
    }
}
