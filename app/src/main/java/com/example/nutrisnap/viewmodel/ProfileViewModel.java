package com.example.nutrisnap.viewmodel;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.model.AuthModels.MessageResponse;
import com.example.nutrisnap.data.model.ProfileModels.MeResponse;
import com.example.nutrisnap.data.model.ProfileModels.ProfileUpdate;
import com.example.nutrisnap.utils.Event;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.utils.Validators;

/** Màn hồ sơ cá nhân (U05) và trang chủ: xem hồ sơ, đổi mật khẩu, đăng xuất. */
public class ProfileViewModel extends ViewModel {

    private final MutableLiveData<Resource<MeResponse>> me = new MutableLiveData<>();
    private final MutableLiveData<Resource<MessageResponse>> passwordState = new MutableLiveData<>();
    private final MutableLiveData<Event<Boolean>> loggedOut = new MutableLiveData<>();
    private final MutableLiveData<String> passwordFormError = new MutableLiveData<>();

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
