package com.example.nutrisnap.viewmodel;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.model.AuthModels.MessageResponse;
import com.example.nutrisnap.data.model.ProfileModels.MeResponse;
import com.example.nutrisnap.data.model.ProfileModels.ProfileUpdate;
import com.example.nutrisnap.utils.Event;
import com.example.nutrisnap.utils.ImageUtils;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.utils.Validators;

import java.io.File;

/** Màn hồ sơ cá nhân (U05) và trang chủ: xem hồ sơ, đổi mật khẩu, đăng xuất. */
public class ProfileViewModel extends ViewModel {

    private final MutableLiveData<Resource<MeResponse>> me = new MutableLiveData<>();
    private final MutableLiveData<Resource<MessageResponse>> passwordState = new MutableLiveData<>();
    private final MutableLiveData<Event<Boolean>> loggedOut = new MutableLiveData<>();
    private final MutableLiveData<String> passwordFormError = new MutableLiveData<>();

    private final MutableLiveData<Boolean> avatarBusy = new MutableLiveData<>(false);
    private final MutableLiveData<Event<String>> avatarError = new MutableLiveData<>();

    public LiveData<Boolean> avatarBusy() { return avatarBusy; }
    public LiveData<Event<String>> avatarError() { return avatarError; }
    public LiveData<Resource<MeResponse>> me() { return me; }
    public LiveData<Resource<MessageResponse>> passwordState() { return passwordState; }
    public LiveData<Event<Boolean>> loggedOut() { return loggedOut; }
    public LiveData<String> passwordFormError() { return passwordFormError; }

    public void load() {
        Resource<MeResponse> current = me.getValue();
        if (current != null && current.isLoading()) return;
        // Giữ dữ liệu cũ trên màn hình trong lúc tải lại (không xóa trắng)
        me.setValue(current != null && current.data != null ? current : Resource.loading());
        ServiceLocator.profile().getMe(result -> {
            if (result.status == Resource.Status.ERROR && current != null && current.data != null) {
                me.setValue(Resource.error(result.error));
                me.setValue(Resource.success(current.data));   // lỗi khi tải lại: vẫn giữ dữ liệu cũ
            } else {
                me.setValue(result);
            }
        });
    }

    /** Gửi ảnh đã cắt; file tạm luôn được xóa sau khi gửi. */
    public void uploadAvatar(File jpeg) {
        if (Boolean.TRUE.equals(avatarBusy.getValue())) {
            ImageUtils.deleteQuietly(jpeg);
            return;
        }
        avatarBusy.setValue(true);
        ServiceLocator.profile().uploadAvatar(jpeg, r -> {
            ImageUtils.deleteQuietly(jpeg);
            onAvatarResult(r);
        });
    }

    public void deleteAvatar() {
        if (Boolean.TRUE.equals(avatarBusy.getValue())) return;
        avatarBusy.setValue(true);
        ServiceLocator.profile().deleteAvatar(this::onAvatarResult);
    }

    private void onAvatarResult(Resource<MeResponse> r) {
        avatarBusy.setValue(false);
        if (r.status == Resource.Status.SUCCESS) me.setValue(r);
        else if (r.error != null) avatarError.setValue(new Event<>(r.error.message));
    }

    public void setShareImages(boolean share) {
        ProfileUpdate u = new ProfileUpdate();
        u.shareImagesForTraining = share;
        ServiceLocator.profile().updateProfile(u, result -> {
            if (result.status == Resource.Status.SUCCESS) me.setValue(result);
        });
    }

    public void changePassword(String current, String newPw, String confirm) {
        Resource<MessageResponse> s = passwordState.getValue();
        if (s != null && s.isLoading()) return;
        if (current == null || current.isEmpty()) { passwordFormError.setValue("Vui lòng nhập mật khẩu hiện tại"); return; }
        String err = Validators.passwordError(newPw);
        if (err != null) { passwordFormError.setValue(err); return; }
        if (!newPw.equals(confirm)) { passwordFormError.setValue("Mật khẩu xác nhận không khớp"); return; }
        passwordFormError.setValue(null);
        passwordState.setValue(Resource.loading());
        ServiceLocator.auth().changePassword(current, newPw, passwordState::setValue);
    }

    public void logout() {
        ServiceLocator.auth().logout(() -> loggedOut.setValue(new Event<>(true)));
    }
}
