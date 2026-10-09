package com.example.nutrisnap.utils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.nutrisnap.data.remote.ApiError;

/**
 * Lớp bọc kết quả của một thao tác bất đồng bộ: ĐANG TẢI / THÀNH CÔNG / LỖI.
 * ViewModel đưa Resource vào LiveData, Activity chỉ cần xét status để hiển thị.
 */
public final class Resource<T> {

    public enum Status { LOADING, SUCCESS, ERROR }

    @NonNull public final Status status;
    @Nullable public final T data;
    @Nullable public final ApiError error;

    private Resource(@NonNull Status status, @Nullable T data, @Nullable ApiError error) {
        this.status = status;
        this.data = data;
        this.error = error;
    }

    public static <T> Resource<T> loading() {
        return new Resource<>(Status.LOADING, null, null);
    }

    public static <T> Resource<T> success(@Nullable T data) {
        return new Resource<>(Status.SUCCESS, data, null);
    }

    public static <T> Resource<T> error(@NonNull ApiError error) {
        return new Resource<>(Status.ERROR, null, error);
    }

    /** Đang tải lại nhưng vẫn giữ dữ liệu cũ trên màn hình (kéo để làm mới không làm trắng màn hình). */
    public static <T> Resource<T> loading(@Nullable T oldData) {
        return new Resource<>(Status.LOADING, oldData, null);
    }

    /** Tải lại lỗi nhưng còn dữ liệu cũ: màn hình giữ dữ liệu, chỉ báo lỗi nhỏ. */
    public static <T> Resource<T> error(@NonNull ApiError error, @Nullable T oldData) {
        return new Resource<>(Status.ERROR, oldData, error);
    }

    public boolean isLoading() {
        return status == Status.LOADING;
    }
}
