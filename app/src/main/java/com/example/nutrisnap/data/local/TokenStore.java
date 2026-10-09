package com.example.nutrisnap.data.local;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import androidx.annotation.Nullable;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Lưu token đăng nhập AN TOÀN (U02, NF05).
 *
 * Vì sao không dùng EncryptedSharedPreferences: thư viện androidx.security:security-crypto đã bị
 * Google ngừng hỗ trợ từ 1.1.0-alpha07 (04/2025), khuyến nghị dùng trực tiếp Android Keystore.
 *
 * Cách làm:
 * - Khóa AES-256 được tạo và GIỮ TRONG Android Keystore (phần cứng bảo mật nếu máy hỗ trợ);
 *   khóa không bao giờ ra khỏi Keystore, kể cả app cũng không đọc được giá trị khóa.
 * - Token được mã hóa AES/GCM (vừa bí mật vừa chống sửa đổi), lưu dạng Base64(IV + bản mã)
 *   trong SharedPreferences. Mỗi lần mã hóa dùng IV ngẫu nhiên mới.
 * - File này bị loại khỏi sao lưu (res/xml/backup_rules.xml): khóa Keystore không đi theo bản sao lưu
 *   nên bản mã sang máy khác cũng vô dụng.
 */
public final class TokenStore {

    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String KEY_ALIAS = "nutrisnap_session_key";
    private static final String PREFS = "secure_session";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int GCM_TAG_BITS = 128;
    private static final int GCM_IV_BYTES = 12;

    private static final String K_ACCESS = "access_token";
    private static final String K_REFRESH = "refresh_token";
    private static final String K_EXPIRES_AT = "expires_at";   // thời điểm hết hạn (ms), không bí mật
    private static final String K_USER_ID = "user_id";
    private static final String K_EMAIL = "email";

    private final SharedPreferences prefs;
    // Bản giải mã giữ trong bộ nhớ để không phải giải mã ở mỗi request
    private volatile String cachedAccess;
    private volatile String cachedRefresh;

    public TokenStore(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public synchronized void save(String accessToken, String refreshToken, int expiresInSec,
                                  @Nullable String userId, @Nullable String email) {
        prefs.edit()
                .putString(K_ACCESS, encrypt(accessToken))
                .putString(K_REFRESH, encrypt(refreshToken))
                .putLong(K_EXPIRES_AT, System.currentTimeMillis() + expiresInSec * 1000L)
                .putString(K_USER_ID, userId != null ? encrypt(userId) : null)
                .putString(K_EMAIL, email != null ? encrypt(email) : null)
                .apply();
        cachedAccess = accessToken;
        cachedRefresh = refreshToken;
    }

    @Nullable
    public String getAccessToken() {
        if (cachedAccess == null) cachedAccess = read(K_ACCESS);
        return cachedAccess;
    }

    @Nullable
    public String getRefreshToken() {
        if (cachedRefresh == null) cachedRefresh = read(K_REFRESH);
        return cachedRefresh;
    }

    @Nullable
    public String getEmail() {
        return read(K_EMAIL);
    }

    public boolean hasSession() {
        return getRefreshToken() != null;
    }

    public synchronized void clear() {
        prefs.edit().clear().apply();
        cachedAccess = null;
        cachedRefresh = null;
    }

    // ===================== Mã hóa bằng khóa trong Keystore =====================

    @Nullable
    private String read(String key) {
        String stored = prefs.getString(key, null);
        if (stored == null) return null;
        try {
            return decrypt(stored);
        } catch (Exception e) {
            // Khóa bị mất / vô hiệu (đổi khóa màn hình, khôi phục máy...) -> coi như chưa đăng nhập
            clear();
            return null;
        }
    }

    private static SecretKey getOrCreateKey() throws Exception {
        KeyStore ks = KeyStore.getInstance(KEYSTORE);
        ks.load(null);
        if (ks.containsAlias(KEY_ALIAS)) {
            return ((KeyStore.SecretKeyEntry) ks.getEntry(KEY_ALIAS, null)).getSecretKey();
        }
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
        generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return generator.generateKey();
    }

    private static String encrypt(String plain) {
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());      // Keystore tự sinh IV ngẫu nhiên
            byte[] iv = cipher.getIV();
            byte[] cipherText = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            ByteBuffer buf = ByteBuffer.allocate(iv.length + cipherText.length);
            buf.put(iv).put(cipherText);
            return Base64.encodeToString(buf.array(), Base64.NO_WRAP);
        } catch (Exception e) {
            throw new IllegalStateException("Không mã hóa được dữ liệu phiên đăng nhập", e);
        }
    }

    private static String decrypt(String stored) throws Exception {
        byte[] all = Base64.decode(stored, Base64.NO_WRAP);
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(),
                new GCMParameterSpec(GCM_TAG_BITS, all, 0, GCM_IV_BYTES));
        byte[] plain = cipher.doFinal(all, GCM_IV_BYTES, all.length - GCM_IV_BYTES);
        return new String(plain, StandardCharsets.UTF_8);
    }
}
