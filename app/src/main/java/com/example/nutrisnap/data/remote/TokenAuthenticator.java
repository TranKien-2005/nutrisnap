package com.example.nutrisnap.data.remote;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.nutrisnap.data.SessionManager;
import com.example.nutrisnap.data.model.AuthModels.RefreshRequest;
import com.example.nutrisnap.data.model.TokenResponse;

import java.io.IOException;

import okhttp3.Authenticator;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.Route;

/**
 * Xử lý token hết hạn (luồng ở docs/diagrams/seq_u01_u02_xac_thuc.puml):
 * OkHttp gọi authenticate() khi server trả 401. Ta dùng refresh token lấy access token mới
 * rồi gửi lại request cũ. Nếu refresh cũng hết hạn -> xóa phiên, báo về màn hình đăng nhập.
 *
 * synchronized: nhiều request cùng hết hạn một lúc thì chỉ refresh MỘT lần, các request sau
 * thấy token đã đổi thì dùng luôn token mới.
 */
public class TokenAuthenticator implements Authenticator {

    private final SessionManager session;
    private final ApiService refreshApi;   // Retrofit riêng, KHÔNG có authenticator (tránh vòng lặp)

    public TokenAuthenticator(SessionManager session, ApiService refreshApi) {
        this.session = session;
        this.refreshApi = refreshApi;
    }

    @Nullable
    @Override
    public Request authenticate(@Nullable Route route, @NonNull Response response) throws IOException {
        String sentAuth = response.request().header("Authorization");
        if (sentAuth == null) return null;            // request không cần đăng nhập (đăng nhập sai mật khẩu...)
        if (responseCount(response) >= 2) {           // đã thử với token mới mà vẫn 401
            session.expire("Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại.");
            return null;
        }

        // Client thường và client admin dùng chung một khóa, tránh refresh đồng thời.
        synchronized (session.refreshLock()) {
            long generation = session.generation();
            String current = session.tokens().getAccessToken();
            if (current != null && !sentAuth.equals("Bearer " + current)) {
                return withToken(response.request(), current);   // luồng khác vừa làm mới xong
            }
            String refreshToken = session.tokens().getRefreshToken();
            if (refreshToken == null) {
                session.expire("Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại.");
                return null;
            }

            retrofit2.Response<TokenResponse> r = refreshApi.refresh(new RefreshRequest(refreshToken)).execute();
            if (session.generation() != generation) return null;
            if (r.isSuccessful() && r.body() != null) {
                if (!session.saveRefreshedSession(r.body(), generation)) return null;
                return withToken(response.request(), r.body().accessToken);
            }
            if (r.code() == 401 || r.code() == 403) {
                // Refresh token hết hạn / bị thu hồi (đã đăng xuất ở máy khác) / tài khoản bị khóa
                ApiError err = ApiError.fromResponse(r.code(), r.errorBody());
                session.expire(r.code() == 403 ? err.message : "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại.");
            }
            return null;   // lỗi khác (mạng, 5xx): giữ phiên, trả 401 cho màn hình tự xử lý
        }
    }

    private static Request withToken(Request request, String token) {
        return request.newBuilder().header("Authorization", "Bearer " + token).build();
    }

    private static int responseCount(Response response) {
        int count = 1;
        while ((response = response.priorResponse()) != null) count++;
        return count;
    }
}
