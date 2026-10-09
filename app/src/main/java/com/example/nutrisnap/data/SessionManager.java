package com.example.nutrisnap.data;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.nutrisnap.data.local.TokenStore;
import com.example.nutrisnap.data.model.TokenResponse;
import com.example.nutrisnap.utils.Event;

/**
 * Quản lý phiên đăng nhập: lưu / xóa token và phát sự kiện "phiên hết hạn"
 * để màn hình đang mở đưa người dùng về trang đăng nhập (BaseActivity lắng nghe).
 */
public final class SessionManager {

    private final TokenStore tokenStore;
    private final MutableLiveData<Event<String>> sessionExpired = new MutableLiveData<>();

    public SessionManager(TokenStore tokenStore) {
        this.tokenStore = tokenStore;
    }

    public TokenStore tokens() {
        return tokenStore;
    }

    public boolean isLoggedIn() {
        return tokenStore.hasSession();
    }

    public void saveSession(TokenResponse t) {
        tokenStore.save(t.accessToken, t.refreshToken, t.expiresIn,
                t.user != null ? t.user.id : null, t.user != null ? t.user.email : null);
    }

    /** Đăng xuất chủ động: chỉ xóa token cục bộ. */
    public void clear() {
        tokenStore.clear();
    }

    /** Gọi từ luồng mạng khi refresh token cũng hết hạn / bị thu hồi. */
    public void expire(String reason) {
        tokenStore.clear();
        sessionExpired.postValue(new Event<>(reason));
    }

    public LiveData<Event<String>> sessionExpired() {
        return sessionExpired;
    }
}
