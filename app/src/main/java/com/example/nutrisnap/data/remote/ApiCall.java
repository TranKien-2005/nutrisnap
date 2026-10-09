package com.example.nutrisnap.data.remote;

import androidx.annotation.NonNull;

import com.example.nutrisnap.utils.Resource;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/** Chạy một Call của Retrofit ở luồng nền và trả kết quả dạng Resource về luồng giao diện. */
public final class ApiCall {

    public interface Listener<T> {
        void onResult(@NonNull Resource<T> result);
    }

    private ApiCall() { }

    public static <T> Call<T> enqueue(Call<T> call, Listener<T> listener) {
        call.enqueue(new Callback<T>() {
            @Override
            public void onResponse(@NonNull Call<T> c, @NonNull Response<T> response) {
                if (response.isSuccessful()) {
                    listener.onResult(Resource.success(response.body()));
                } else {
                    listener.onResult(Resource.error(ApiError.fromResponse(response.code(), response.errorBody())));
                }
            }

            @Override
            public void onFailure(@NonNull Call<T> c, @NonNull Throwable t) {
                if (c.isCanceled()) return;   // người dùng rời màn hình: bỏ qua
                listener.onResult(Resource.error(ApiError.fromThrowable(t)));
            }
        });
        return call;
    }
}
