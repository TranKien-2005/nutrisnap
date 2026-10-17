package com.example.nutrisnap.data.remote;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

import okhttp3.ResponseBody;

/**
 * Lỗi đã được chuẩn hóa + thông báo tiếng Việt cho người dùng.
 * Backend trả lỗi dạng {"error": {"code": "...", "message": "..."}} (backend/app/core/errors.py).
 */
public final class ApiError {

    public enum Kind { NETWORK, TIMEOUT, SERVER_WAKING, HTTP, UNKNOWN }

    @NonNull public final Kind kind;
    public final int httpStatus;          // 0 nếu không có phản hồi HTTP
    @Nullable public final String code;   // mã ổn định từ backend: INVALID_CREDENTIALS, EMAIL_TAKEN...
    @NonNull public final String message; // câu tiếng Việt để hiển thị
    @Nullable public final JsonObject details;  // thông tin thêm, ví dụ món trùng tên khi 409 DUPLICATE_FOOD

    public ApiError(@NonNull Kind kind, int httpStatus, @Nullable String code, @NonNull String message) {
        this(kind, httpStatus, code, message, null);
    }

    public ApiError(@NonNull Kind kind, int httpStatus, @Nullable String code, @NonNull String message,
                    @Nullable JsonObject details) {
        this.kind = kind;
        this.httpStatus = httpStatus;
        this.code = code;
        this.message = message;
        this.details = details;
    }

    public boolean is(String errorCode) {
        return errorCode.equals(code);
    }

    /** Lỗi không có phản hồi: mất mạng, quá thời gian chờ... */
    public static ApiError fromThrowable(Throwable t) {
        if (t instanceof UnknownHostException || t instanceof ConnectException) {
            return new ApiError(Kind.NETWORK, 0, null,
                    "Không có kết nối mạng. Vui lòng kiểm tra Wi-Fi hoặc dữ liệu di động.");
        }
        if (t instanceof SocketTimeoutException || t instanceof InterruptedIOException) {
            return new ApiError(Kind.TIMEOUT, 0, null,
                    "Máy chủ phản hồi quá lâu (có thể đang khởi động). Vui lòng thử lại.");
        }
        if (t instanceof IOException) {
            return new ApiError(Kind.NETWORK, 0, null, "Kết nối bị gián đoạn. Vui lòng thử lại.");
        }
        return new ApiError(Kind.UNKNOWN, 0, null, "Đã có lỗi không mong muốn. Vui lòng thử lại.");
    }

    /** Lỗi có phản hồi HTTP (4xx, 5xx). */
    public static ApiError fromResponse(int status, @Nullable ResponseBody body) {
        String code = null;
        String serverMessage = null;
        JsonObject details = null;
        try {
            if (body != null) {
                JsonObject err = JsonParser.parseString(body.string()).getAsJsonObject().getAsJsonObject("error");
                if (err != null) {
                    code = err.has("code") ? err.get("code").getAsString() : null;
                    serverMessage = err.has("message") ? err.get("message").getAsString() : null;
                    details = err.has("details") && err.get("details").isJsonObject() ? err.getAsJsonObject("details") : null;
                }
            }
        } catch (Exception ignored) {
            // Phản hồi không phải JSON (ví dụ trang lỗi của Render khi đang khởi động)
        }

        if (status == 502 || status == 503 || status == 504) {
            // Render gói free trả 502/503 khi dịch vụ đang "thức dậy"; backend trả 503 khi Supabase gặp sự cố
            String msg = serverMessage != null ? serverMessage
                    : "Máy chủ đang khởi động, vui lòng chờ khoảng 1 phút rồi thử lại.";
            // Có mã lỗi của backend: request đã đến ứng dụng, không phải trang khởi động Render.
            return new ApiError(code == null ? Kind.SERVER_WAKING : Kind.HTTP, status, code, msg, details);
        }
        if (status >= 500) {
            return new ApiError(Kind.HTTP, status, code, "Máy chủ đang gặp sự cố, vui lòng thử lại sau.");
        }
        return new ApiError(Kind.HTTP, status, code, messageFor(status, code, serverMessage), details);
    }

    /** Thông báo tiếng Việt theo mã lỗi; backend đã gửi tiếng Việt nên dùng lại khi phù hợp. */
    private static String messageFor(int status, @Nullable String code, @Nullable String serverMessage) {
        if (code != null) {
            switch (code) {
                case "INVALID_CREDENTIALS": return "Email hoặc mật khẩu không đúng.";
                case "EMAIL_TAKEN": return "Email này đã được dùng để đăng ký. Hãy đăng nhập hoặc dùng email khác.";
                case "EMAIL_NOT_CONFIRMED": return "Bạn cần bấm link xác nhận trong email trước khi đăng nhập.";
                case "RATE_LIMITED": return "Bạn thao tác quá nhiều lần. Vui lòng thử lại sau ít phút.";
                case "INVALID_CODE": return "Mã xác nhận không đúng hoặc đã hết hạn.";
                case "WRONG_PASSWORD": return "Mật khẩu hiện tại không đúng.";
                case "TOKEN_EXPIRED":
                case "REFRESH_INVALID":
                case "MISSING_TOKEN":
                case "INVALID_TOKEN": return "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại.";
                default: break;   // ACCOUNT_LOCKED, VALIDATION_ERROR, GOAL_NOT_ALLOWED...: dùng câu của server
            }
        }
        if (serverMessage != null && !serverMessage.isEmpty()) return serverMessage;
        if (status == 404) return "Không tìm thấy dữ liệu.";
        return "Yêu cầu không hợp lệ (mã " + status + ").";
    }
}
