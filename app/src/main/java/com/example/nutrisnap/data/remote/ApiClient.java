package com.example.nutrisnap.data.remote;

import com.example.nutrisnap.BuildConfig;
import com.example.nutrisnap.data.SessionManager;
import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.logging.HttpLoggingInterceptor;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

/**
 * Tạo Retrofit / OkHttp dùng chung cả app.
 * Timeout dài vì Render gói free có thể mất ~1 phút để khởi động ở lần gọi đầu.
 */
public final class ApiClient {

    private ApiClient() { }

    /** Gson đổi camelCase (Java) <-> snake_case (API): accessToken <-> access_token. */
    public static final Gson GSON = new GsonBuilder()
            .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
            .create();

    public static ApiService create(SessionManager session) {
        OkHttpClient base = baseClient().build();
        // Retrofit riêng cho việc làm mới token: không có authenticator, không gắn token
        ApiService refreshApi = retrofit(base).create(ApiService.class);

        OkHttpClient client = base.newBuilder()
                .addInterceptor(new AuthInterceptor(session.tokens()))
                .authenticator(new TokenAuthenticator(session, refreshApi))
                .build();
        return retrofit(client).create(ApiService.class);
    }

    private static OkHttpClient.Builder baseClient() {
        OkHttpClient.Builder b = new OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .callTimeout(150, TimeUnit.SECONDS)      // tổng cả các lần thử lại
                .addInterceptor(new RetryInterceptor());
        if (BuildConfig.DEBUG) {
            // Chỉ log dòng "POST /auth/login 200" ở bản debug; KHÔNG log body (có mật khẩu, token)
            HttpLoggingInterceptor logging = new HttpLoggingInterceptor();
            logging.setLevel(HttpLoggingInterceptor.Level.BASIC);
            logging.redactHeader("Authorization");
            b.addInterceptor(logging);
        }
        return b;
    }

    private static Retrofit retrofit(OkHttpClient client) {
        return new Retrofit.Builder()
                .baseUrl(BuildConfig.BASE_URL)
                .client(client)
                .addConverterFactory(GsonConverterFactory.create(GSON))
                .build();
    }
}
