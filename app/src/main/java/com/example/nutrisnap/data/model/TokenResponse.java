package com.example.nutrisnap.data.model;

/** Phản hồi của /auth/login, /auth/refresh và phần session của /auth/register. */
public class TokenResponse {
    public String accessToken;
    public String refreshToken;
    public int expiresIn;
    public String tokenType;
    public AuthUser user;
    public boolean profileCompleted;   // false -> chuyển sang màn thiết lập hồ sơ

    public static class AuthUser {
        public String id;
        public String email;
    }
}
