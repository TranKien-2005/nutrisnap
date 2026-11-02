package com.example.nutrisnap.ui.profile;

import android.view.View;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.model.GlideUrl;
import com.example.nutrisnap.data.model.ProfileModels.MeResponse;

/** Hiện ảnh đại diện đè lên chữ cái đầu tên; chưa có ảnh hoặc tải lỗi thì vẫn thấy chữ cái. */
final class AvatarLoader {

    private AvatarLoader() { }

    static void show(@NonNull ImageView image, @Nullable MeResponse me) {
        String url = me != null ? me.avatarUrl : null;
        String path = me != null && me.profile != null ? me.profile.avatarPath : null;
        if (url == null || path == null) {
            Glide.with(image).clear(image);
            image.setVisibility(View.GONE);
            return;
        }
        image.setVisibility(View.VISIBLE);
        // Link ký đổi mỗi lần gọi /me; khóa cache theo đường dẫn để không tải lại cùng một ảnh
        Glide.with(image).load(new GlideUrl(url) {
            @Override public String getCacheKey() { return path; }
        }).circleCrop().into(image);
    }
}
