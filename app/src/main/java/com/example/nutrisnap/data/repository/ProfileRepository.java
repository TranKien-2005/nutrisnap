package com.example.nutrisnap.data.repository;

import com.example.nutrisnap.data.model.ProfileModels.GoalUpdate;
import com.example.nutrisnap.data.model.ProfileModels.MeResponse;
import com.example.nutrisnap.data.model.ProfileModels.ProfileUpdate;
import com.example.nutrisnap.data.remote.ApiCall;
import com.example.nutrisnap.data.remote.ApiService;
import com.example.nutrisnap.utils.Resource;

import java.io.File;

import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;

/** Hồ sơ và mục tiêu (U03, U04, U05). */
public class ProfileRepository {

    private final ApiService api;

    public ProfileRepository(ApiService api) {
        this.api = api;
    }

    public void getMe(ApiCall.Listener<MeResponse> listener) {
        ApiCall.enqueue(api.getMe(), listener);
    }

    /** RequestBody đọc từ file nên gửi lại được khi token hết hạn hoặc Render đang khởi động. */
    public void uploadAvatar(File jpeg, ApiCall.Listener<MeResponse> listener) {
        ApiCall.enqueue(api.uploadAvatar(MultipartBody.Part.createFormData("image", "avatar.jpg",
                RequestBody.create(jpeg, MediaType.get("image/jpeg")))), listener);
    }

    public void deleteAvatar(ApiCall.Listener<MeResponse> listener) {
        ApiCall.enqueue(api.deleteAvatar(), listener);
    }

    public void updateProfile(ProfileUpdate update, ApiCall.Listener<MeResponse> listener) {
        ApiCall.enqueue(api.updateMe(update), listener);
    }

    /** Lưu hồ sơ rồi lưu mục tiêu (2 bước nối tiếp); lỗi ở bước nào thì dừng và báo lỗi bước đó. */
    public void saveProfileAndGoal(ProfileUpdate profile, GoalUpdate goal, ApiCall.Listener<MeResponse> listener) {
        ApiCall.enqueue(api.updateMe(profile), first -> {
            if (first.status != Resource.Status.SUCCESS) {
                listener.onResult(first);
                return;
            }
            ApiCall.enqueue(api.setGoal(goal), listener);
        });
    }
}
