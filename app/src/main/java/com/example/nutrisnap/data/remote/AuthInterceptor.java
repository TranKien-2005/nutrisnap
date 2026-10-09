package com.example.nutrisnap.data.remote;

import androidx.annotation.NonNull;

import com.example.nutrisnap.data.local.TokenStore;

import java.io.IOException;

import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Gắn "Authorization: Bearer <access_token>" vào mọi request cần đăng nhập.
 * Request có header "No-Auth" (đăng nhập, đăng ký...) thì bỏ header đó và không gắn token.
 * KHÔNG ghi log token.
 */
public class AuthInterceptor implements Interceptor {

    private final TokenStore tokenStore;

    public AuthInterceptor(TokenStore tokenStore) {
        this.tokenStore = tokenStore;
    }

    @NonNull
    @Override
    public Response intercept(@NonNull Chain chain) throws IOException {
        Request original = chain.request();
        if (original.header("No-Auth") != null) {
            return chain.proceed(original.newBuilder().removeHeader("No-Auth").build());
        }
        String token = tokenStore.getAccessToken();
        if (token == null) {
            return chain.proceed(original);
        }
        return chain.proceed(original.newBuilder().header("Authorization", "Bearer " + token).build());
    }
}
