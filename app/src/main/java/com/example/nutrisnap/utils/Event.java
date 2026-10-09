package com.example.nutrisnap.utils;

import androidx.annotation.Nullable;

/**
 * Sự kiện chỉ xử lý MỘT lần (chuyển màn hình, hiện thông báo).
 * Không có lớp này thì khi xoay màn hình, LiveData phát lại giá trị cũ và app chuyển màn hình lần nữa.
 */
public final class Event<T> {

    private final T content;
    private boolean handled = false;

    public Event(T content) {
        this.content = content;
    }

    /** Trả nội dung lần đầu, các lần sau trả null. */
    @Nullable
    public T getIfNotHandled() {
        if (handled) return null;
        handled = true;
        return content;
    }

    public T peek() {
        return content;
    }
}
