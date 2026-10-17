package com.example.nutrisnap.data.remote;

import androidx.annotation.NonNull;

import java.io.IOException;
import java.net.ConnectException;

import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Tự thử lại khi máy chủ Render gói free đang "thức dậy".
 *
 * - Proxy 502 / 503 / 504: chỉ tự thử lại GET. POST có thể đã tới backend trước khi proxy lỗi.
 * - Lỗi kết nối (ConnectException): request chưa được gửi đi -> thử lại.
 * - Quá thời gian chờ đọc: chỉ thử lại với GET (POST có thể đã được xử lý, thử lại sẽ thành 2 lần).
 * Tối đa 2 lần thử lại, chờ 3 giây rồi 6 giây.
 */
public class RetryInterceptor implements Interceptor {

    private static final int MAX_RETRIES = 2;
    private static final long BASE_DELAY_MS = 3000;

    @NonNull
    @Override
    public Response intercept(@NonNull Chain chain) throws IOException {
        Request request = chain.request();
        // GET nhận xét có thể tạo AI lần đầu; cũng không được tự lặp khi timeout/proxy lỗi.
        if (!"GET".equals(request.method()) || request.url().encodedPath().startsWith("/insights/")) {
            return chain.proceed(request);
        }
        IOException lastError = null;

        for (int attempt = 0; attempt <= MAX_RETRIES; attempt++) {
            if (attempt > 0) sleep(BASE_DELAY_MS * attempt);
            try {
                Response response = chain.proceed(request);
                int code = response.code();
                boolean wakingUp = code == 502 || code == 503 || code == 504;
                if (!wakingUp || attempt == MAX_RETRIES || !isRenderWakeUp(response)) {
                    return response;
                }
                response.close();
            } catch (ConnectException e) {
                lastError = e;
            } catch (IOException e) {
                lastError = e;
                if (!"GET".equals(request.method()) || chain.call().isCanceled()) throw e;
            }
        }
        throw lastError != null ? lastError : new IOException("Không kết nối được máy chủ");
    }

    /**
     * Backend tự trả 503 (JSON {"error": ...}) khi Supabase gặp sự cố: lỗi thật, không thử lại.
     * Proxy của Render trả trang HTML / văn bản -> đang khởi động.
     */
    private static boolean isRenderWakeUp(Response response) {
        String type = response.header("Content-Type", "");
        return type == null || !type.contains("application/json");
    }

    private static void sleep(long ms) throws IOException {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Đã hủy", e);
        }
    }
}
