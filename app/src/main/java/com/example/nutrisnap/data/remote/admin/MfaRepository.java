package com.example.nutrisnap.data.remote.admin;

import androidx.annotation.NonNull;
import com.example.nutrisnap.data.model.TokenResponse;
import com.example.nutrisnap.data.remote.*;
import com.example.nutrisnap.utils.Resource;
import com.google.gson.*;
import retrofit2.*;

/**
 * Bọc API MFA của Supabase và đổi lỗi Supabase ({error_code, msg}) sang mã ổn định của app.
 * Không ghi log mã TOTP hay token.
 */
public class MfaRepository {
    public static final String NOT_CONFIGURED = "MFA_NOT_CONFIGURED";
    public static final String NOT_ENROLLED = "MFA_NOT_ENROLLED";
    public static final String CODE_INVALID = "MFA_CODE_INVALID";
    public static final String CHALLENGE_EXPIRED = "MFA_CHALLENGE_EXPIRED";

    /** Challenge đang chờ: id và thời điểm hết hạn (giây Unix, theo server). */
    public static final class Challenge {
        public final String id; public final long expiresAt;
        public Challenge(String id, long expiresAt) { this.id = id; this.expiresAt = expiresAt; }
    }

    private final MfaApi api;
    private final boolean configured;
    public MfaRepository(MfaApi api, boolean configured) { this.api = api; this.configured = configured; }
    public boolean configured() { return configured; }

    /** Lấy factor TOTP đã xác minh; đăng ký lần đầu làm bằng script ngoài app. */
    public void verifiedFactor(ApiCall.Listener<String> listener) {
        if (!configured) { listener.onResult(Resource.error(err(NOT_CONFIGURED,
                "Bản cài đặt chưa cấu hình xác thực TOTP. Liên hệ nhóm phát triển."))); return; }
        enqueue(api.user(), r -> {
            if (r.error != null) { listener.onResult(Resource.error(r.error)); return; }
            JsonArray factors = r.data != null && r.data.has("factors") && r.data.get("factors").isJsonArray()
                    ? r.data.getAsJsonArray("factors") : new JsonArray();
            for (JsonElement e : factors) {
                JsonObject f = e.getAsJsonObject();
                if ("totp".equals(str(f, "factor_type")) && "verified".equals(str(f, "status"))) {
                    listener.onResult(Resource.success(str(f, "id"))); return;
                }
            }
            listener.onResult(Resource.error(err(NOT_ENROLLED,
                    "Tài khoản chưa đăng ký TOTP. Hãy đăng ký bằng script quản trị trước.")));
        });
    }

    public void challenge(String factorId, ApiCall.Listener<Challenge> listener) {
        enqueue(api.challenge(factorId, new JsonObject()), r -> {
            if (r.error != null || r.data == null) { listener.onResult(Resource.error(r.error != null ? r.error
                    : err("MFA_ERROR", "Không tạo được phiên xác thực."))); return; }
            long exp = r.data.has("expires_at") ? r.data.get("expires_at").getAsLong() : 0;
            listener.onResult(Resource.success(new Challenge(str(r.data, "id"), exp)));
        });
    }

    public void verify(String factorId, String challengeId, String code, ApiCall.Listener<TokenResponse> listener) {
        JsonObject body = new JsonObject();
        body.addProperty("challenge_id", challengeId);
        body.addProperty("code", code);
        enqueue(api.verify(factorId, body), listener);
    }

    private <T> void enqueue(Call<T> call, ApiCall.Listener<T> listener) {
        call.enqueue(new Callback<T>() {
            @Override public void onResponse(@NonNull Call<T> c, @NonNull Response<T> response) {
                if (response.isSuccessful()) { listener.onResult(Resource.success(response.body())); return; }
                String code = null;
                try {
                    okhttp3.ResponseBody b = response.errorBody();
                    if (b != null) {
                        JsonObject o = JsonParser.parseString(b.string()).getAsJsonObject();
                        code = o.has("error_code") ? o.get("error_code").getAsString() : null;
                    }
                } catch (Exception ignored) { }
                listener.onResult(Resource.error(map(response.code(), code)));
            }
            @Override public void onFailure(@NonNull Call<T> c, @NonNull Throwable t) {
                if (!c.isCanceled()) listener.onResult(Resource.error(ApiError.fromThrowable(t)));
            }
        });
    }

    /** Ánh xạ lỗi Supabase Auth sang thông báo tiếng Việt. */
    static ApiError map(int status, String supabaseCode) {
        if ("mfa_verification_failed".equals(supabaseCode) || "mfa_verification_rejected".equals(supabaseCode))
            return new ApiError(ApiError.Kind.HTTP, status, CODE_INVALID,
                    "Mã không đúng. Kiểm tra giờ điện thoại tự động và nhập mã mới.");
        if ("mfa_challenge_expired".equals(supabaseCode))
            return new ApiError(ApiError.Kind.HTTP, status, CHALLENGE_EXPIRED, "Phiên xác thực đã hết hạn.");
        if ("mfa_factor_not_found".equals(supabaseCode))
            return new ApiError(ApiError.Kind.HTTP, status, NOT_ENROLLED, "Không tìm thấy TOTP đã đăng ký.");
        if (status == 429)
            return new ApiError(ApiError.Kind.HTTP, status, "RATE_LIMITED", "Thử quá nhiều lần, vui lòng đợi vài phút.");
        if (status == 401 || status == 403)
            return new ApiError(ApiError.Kind.HTTP, 401, "SESSION_EXPIRED", "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại.");
        return new ApiError(ApiError.Kind.HTTP, status, "MFA_ERROR", "Không xác thực được, vui lòng thử lại.");
    }

    private static ApiError err(String code, String msg) { return new ApiError(ApiError.Kind.HTTP, 0, code, msg); }
    private static String str(JsonObject o, String k) { return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : null; }
}
