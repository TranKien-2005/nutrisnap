package com.example.nutrisnap.data.remote;

import com.example.nutrisnap.BuildConfig;
import com.example.nutrisnap.data.SessionManager;
import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.Interceptor;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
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

    /** Không log cả URL admin vì query có thể chứa email hoặc mã người dùng. */
    public static com.example.nutrisnap.data.remote.admin.AdminApi createAdmin(SessionManager session) {
        OkHttpClient base = adminHttpClient();
        ApiService refresh = retrofit(base).create(ApiService.class);
        return retrofit(base.newBuilder().addInterceptor(new AuthInterceptor(session.tokens()))
                .authenticator(new TokenAuthenticator(session, refresh)).build())
                .create(com.example.nutrisnap.data.remote.admin.AdminApi.class);
    }

    /** OkHttp của khu quản trị: timeout cho Render ngủ, không tự gửi lại thao tác ghi; GET gặp kết nối cũ đã đóng thì gửi lại một lần. */
    public static OkHttpClient adminHttpClient() {
        // Bỏ kết nối rảnh trước mốc keep-alive 5 giây của uvicorn: pool có nhiều kết nối cũ thì một lần gửi lại vẫn có thể trúng kết nối chết.
        return new OkHttpClient.Builder().retryOnConnectionFailure(false)
                .connectionPool(new okhttp3.ConnectionPool(5, 4, TimeUnit.SECONDS))
                .addInterceptor(new IdempotentRetryInterceptor())
                .connectTimeout(30, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS).callTimeout(150, TimeUnit.SECONDS).build();
    }

    /**
     * Client gọi Supabase Auth cho bước TOTP của admin: chỉ gắn publishable key (công khai) và token của
     * chính người dùng. Không log URL/body (có mã TOTP, token).
     */
    public static com.example.nutrisnap.data.remote.admin.MfaApi createMfa(SessionManager session) {
        OkHttpClient client = new OkHttpClient.Builder().retryOnConnectionFailure(false)
                .connectTimeout(20, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
                .callTimeout(60, TimeUnit.SECONDS)
                .addInterceptor(chain -> chain.proceed(chain.request().newBuilder()
                        .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY).build()))
                .addInterceptor(new AuthInterceptor(session.tokens()))
                .build();
        return new Retrofit.Builder()
                .baseUrl(BuildConfig.SUPABASE_URL.endsWith("/") ? BuildConfig.SUPABASE_URL : BuildConfig.SUPABASE_URL + "/")
                .client(client)
                .addConverterFactory(GsonConverterFactory.create(GSON))
                .build()
                .create(com.example.nutrisnap.data.remote.admin.MfaApi.class);
    }

    private static OkHttpClient.Builder baseClient() {
        OkHttpClient.Builder b = new OkHttpClient.Builder()
                .retryOnConnectionFailure(false) // POST chỉ gửi lại có chủ đích với client_message_id.
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .callTimeout(150, TimeUnit.SECONDS)      // tổng cả các lần thử lại
                .addInterceptor(ApiClient::perRequestReadTimeout)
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

    /**
     * Request có header "Read-Timeout-Seconds" (ApiService.SLOW_CALL, ví dụ nhận diện AI) được chờ đọc lâu hơn
     * mức chung 60 s. Header chỉ dùng trong app, bị gỡ trước khi gửi lên server.
     */
    private static Response perRequestReadTimeout(Interceptor.Chain chain) throws IOException {
        Request request = chain.request();
        String seconds = request.header("Read-Timeout-Seconds");
        if (seconds == null) return chain.proceed(request);
        Request stripped = request.newBuilder().removeHeader("Read-Timeout-Seconds").build();
        return chain.withReadTimeout(Integer.parseInt(seconds), TimeUnit.SECONDS).proceed(stripped);
    }

    private static Retrofit retrofit(OkHttpClient client) {
        return new Retrofit.Builder()
                .baseUrl(BuildConfig.BASE_URL)
                .client(client)
                .addConverterFactory(GsonConverterFactory.create(GSON))
                .build();
    }
}
