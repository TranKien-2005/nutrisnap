package com.example.nutrisnap.data.remote;

import androidx.annotation.NonNull;

import java.io.IOException;
import java.io.InterruptedIOException;

import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Gửi lại MỘT lần cho GET khi kết nối giữ sẵn trong pool đã bị server đóng (hết keep-alive), ví dụ gọi lại
 * /admin/me sau khi người dùng mất một lúc nhập mã TOTP. Lần gửi lại dùng kết nối mới.
 * Không áp dụng cho POST/PUT/DELETE (không tự lặp thao tác ghi), cho timeout (Render đang khởi động,
 * tránh chờ gấp đôi) hoặc call đã hủy.
 */
public class IdempotentRetryInterceptor implements Interceptor {

    @NonNull
    @Override
    public Response intercept(@NonNull Chain chain) throws IOException {
        Request request = chain.request();
        try {
            return chain.proceed(request);
        } catch (IOException e) {
            if (!"GET".equals(request.method()) || e instanceof InterruptedIOException
                    || chain.call().isCanceled()) {
                throw e;
            }
            return chain.proceed(request);
        }
    }
}
