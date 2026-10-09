package com.example.nutrisnap.data;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

/**
 * "Phiên bản" dữ liệu nước uống / cân nặng (giống MealChanges của GĐ6): tăng sau mỗi lần ghi / xóa thành công.
 * Trang chủ (thẻ nước) và tab Thống kê so phiên bản đã tải để biết khi nào cần tải lại.
 */
public final class BodyChanges {

    private static final MutableLiveData<Long> VERSION = new MutableLiveData<>(0L);

    private BodyChanges() { }

    public static LiveData<Long> version() {
        return VERSION;
    }

    public static long current() {
        Long v = VERSION.getValue();
        return v == null ? 0 : v;
    }

    /** Gọi trên luồng giao diện. */
    public static void notifyChanged() {
        VERSION.setValue(current() + 1);
    }
}
