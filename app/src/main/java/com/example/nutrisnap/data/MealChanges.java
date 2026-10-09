package com.example.nutrisnap.data;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

/**
 * "Phiên bản" dữ liệu bữa ăn: tăng 1 sau MỖI lần lưu / sửa / xóa / sao chép bữa thành công.
 * Trang chủ và nhật ký quan sát số này: khác số đã tải thì tải lại từ backend, giống thì không gọi mạng
 * (tránh dữ liệu cũ mà cũng tránh gọi thừa khi chỉ chuyển tab).
 */
public final class MealChanges {

    private static final MutableLiveData<Long> VERSION = new MutableLiveData<>(0L);

    private MealChanges() { }

    public static LiveData<Long> version() {
        return VERSION;
    }

    public static long current() {
        Long v = VERSION.getValue();
        return v == null ? 0 : v;
    }

    /** Gọi trên luồng giao diện (callback Retrofit đã ở luồng chính). */
    public static void notifyChanged() {
        VERSION.setValue(current() + 1);
    }
}
