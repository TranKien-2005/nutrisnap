package com.example.nutrisnap.utils;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Tổng nước hiển thị với CẬP NHẬT LẠC QUAN (U13), Java thuần để unit test.
 *
 * Hiển thị = tổng backend đã xác nhận + các lần ghi / xóa đang chờ. Bấm "+200 ml" thì số tăng NGAY;
 * backend trả lời thì lấy tổng của backend làm chuẩn (confirm); lỗi mạng thì bỏ phần đang chờ (revert),
 * số quay về đúng như trước khi bấm.
 * Chặn bấm liên tiếp: cùng một lượng trong vòng DEBOUNCE_MS thì bỏ qua (tránh ghi trùng do chạm 2 lần).
 */
public final class WaterTally {

    public static final long DEBOUNCE_MS = 800;

    private int serverTotal;
    private final Map<Long, Integer> pending = new LinkedHashMap<>();   // id tạm (âm) -> ml (dương: thêm, âm: xóa)
    private long nextLocalId = -1;
    private long lastAddAt = Long.MIN_VALUE / 2;
    private int lastAddMl = -1;

    public WaterTally(int serverTotal) {
        this.serverTotal = serverTotal;
    }

    public int displayTotal() {
        int sum = serverTotal;
        for (int v : pending.values()) sum += v;
        return Math.max(sum, 0);
    }

    public int serverTotal() {
        return serverTotal;
    }

    public boolean hasPending() {
        return !pending.isEmpty();
    }

    /** Có nhận lần bấm này không (chặn bấm trùng cùng lượng trong 0,8 giây). */
    public boolean canAdd(int ml, long nowMs) {
        return !(ml == lastAddMl && nowMs - lastAddAt < DEBOUNCE_MS);
    }

    /** Ghi tạm một lần thêm; trả id tạm để xác nhận / hoàn nguyên sau. */
    public long addPending(int ml, long nowMs) {
        lastAddAt = nowMs;
        lastAddMl = ml;
        long id = nextLocalId--;
        pending.put(id, ml);
        return id;
    }

    /** Ghi tạm một lần xóa (trừ ngay khỏi tổng hiển thị). */
    public long removePending(int ml) {
        long id = nextLocalId--;
        pending.put(id, -ml);
        return id;
    }

    /** Backend đã nhận: bỏ phần chờ, lấy tổng của backend (nguồn chuẩn). */
    public void confirm(long localId, int newServerTotal) {
        pending.remove(localId);
        serverTotal = newServerTotal;
    }

    /** Backend đã xóa nhưng không trả tổng mới: tự trừ vào tổng đã xác nhận. */
    public void confirmRemoval(long localId) {
        Integer v = pending.remove(localId);
        if (v != null) serverTotal = Math.max(serverTotal + v, 0);
    }

    /** Lỗi (mất mạng, server lỗi): hoàn nguyên đúng phần đã cộng / trừ tạm. */
    public void revert(long localId) {
        pending.remove(localId);
    }

    /** Tải lại dữ liệu ngày từ backend: tổng mới làm chuẩn, giữ các phần đang chờ. */
    public void resetServerTotal(int total) {
        serverTotal = total;
    }
}
