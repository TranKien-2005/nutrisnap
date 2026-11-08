package com.example.nutrisnap.data;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

/** Thông báo cho mọi danh sách khi bài được đăng/sửa/xóa, kể cả chia sẻ từ nhật ký. */
public final class CommunityChanges {
    private static final MutableLiveData<Long> VERSION = new MutableLiveData<>(0L);
    private CommunityChanges() { }
    public static LiveData<Long> version() { return VERSION; }
    public static long current() { Long v = VERSION.getValue(); return v == null ? 0 : v; }
    public static void notifyChanged() { VERSION.setValue(current() + 1); }
}
