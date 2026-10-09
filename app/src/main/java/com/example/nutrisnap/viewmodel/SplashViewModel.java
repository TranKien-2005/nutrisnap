package com.example.nutrisnap.viewmodel;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.model.ProfileModels.MeResponse;
import com.example.nutrisnap.utils.Resource;

/** Màn khởi động: đã đăng nhập chưa? đã có hồ sơ chưa? -> quyết định màn hình tiếp theo. */
public class SplashViewModel extends ViewModel {

    public enum Route { LOGIN, PROFILE_SETUP, MAIN }

    private final MutableLiveData<Resource<MeResponse>> state = new MutableLiveData<>();
    private final MutableLiveData<Route> route = new MutableLiveData<>();

    public LiveData<Resource<MeResponse>> state() { return state; }
    public LiveData<Route> route() { return route; }

    public void start() {
        if (route.getValue() != null || (state.getValue() != null && state.getValue().isLoading())) return;
        if (!ServiceLocator.auth().isLoggedIn()) {
            route.setValue(Route.LOGIN);
            return;
        }
        state.setValue(Resource.loading());
        ServiceLocator.profile().getMe(result -> {
            state.setValue(result);
            if (result.status == Resource.Status.SUCCESS && result.data != null) {
                route.setValue(result.data.profileCompleted ? Route.MAIN : Route.PROFILE_SETUP);
            } else if (result.error != null && result.error.httpStatus == 401) {
                route.setValue(Route.LOGIN);   // token không còn dùng được
            }
            // Lỗi mạng / server: ở lại màn khởi động, hiện nút "Thử lại"
        });
    }

    public void retry() {
        state.setValue(null);
        start();
    }
}
