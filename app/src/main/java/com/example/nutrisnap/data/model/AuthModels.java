package com.example.nutrisnap.data.model;

/** Dữ liệu gửi / nhận của các API /auth/* (khớp backend/app/schemas/auth.py). */
public final class AuthModels {

    private AuthModels() { }

    public static class RegisterRequest {
        public final String email;
        public final String password;
        public final boolean acceptedTerms;
        public final String displayName;

        public RegisterRequest(String email, String password, boolean acceptedTerms, String displayName) {
            this.email = email;
            this.password = password;
            this.acceptedTerms = acceptedTerms;
            this.displayName = displayName;
        }
    }

    public static class RegisterResponse {
        public boolean requiresEmailConfirmation;
        public TokenResponse session;          // null nếu phải xác nhận email trước
    }

    public static class LoginRequest {
        public final String email;
        public final String password;

        public LoginRequest(String email, String password) {
            this.email = email;
            this.password = password;
        }
    }

    public static class RefreshRequest {
        public final String refreshToken;

        public RefreshRequest(String refreshToken) {
            this.refreshToken = refreshToken;
        }
    }

    public static class ForgotPasswordRequest {
        public final String email;

        public ForgotPasswordRequest(String email) {
            this.email = email;
        }
    }

    public static class ResetPasswordRequest {
        public final String email;
        public final String code;
        public final String newPassword;

        public ResetPasswordRequest(String email, String code, String newPassword) {
            this.email = email;
            this.code = code;
            this.newPassword = newPassword;
        }
    }

    public static class ChangePasswordRequest {
        public final String currentPassword;
        public final String newPassword;

        public ChangePasswordRequest(String currentPassword, String newPassword) {
            this.currentPassword = currentPassword;
            this.newPassword = newPassword;
        }
    }

    public static class MessageResponse {
        public String message;
    }
}
