package com.example.nutrisnap.utils;

import com.example.nutrisnap.data.model.AssistantModels.*;
import com.example.nutrisnap.data.remote.ApiError;

/** Chỉ ánh xạ dữ liệu backend, không phân tích nội dung để phán đoán an toàn. */
public final class AssistantDisplay {
    private AssistantDisplay() { }
    public static boolean crisis(Message m) { return "assistant".equals(m.role) && "crisis".equals(m.safety_mode); }
    public static boolean reportable(Message m) { return "assistant".equals(m.role) && !crisis(m) && !m.is_reported; }
    public static String dialNumber(String raw) {
        if (raw == null || !raw.matches("\\+?[0-9][0-9 ()-]{1,24}")) return null;
        String number = raw.replaceAll("[ ()-]", "");
        return number.matches("\\+?[0-9]{2,20}") ? number : null;
    }
    public static String calorieLabel(Insight i) {
        if (i == null || i.data == null || !i.data.has("danh_gia_calo") || i.data.get("danh_gia_calo").isJsonNull()) return "";
        return i.data.get("danh_gia_calo").getAsString();
    }
    public static boolean uncertain(ApiError e) {
        return e.httpStatus == 0 || e.kind == ApiError.Kind.SERVER_WAKING || e.is("REQUEST_IN_PROGRESS")
                || (e.httpStatus >= 500 && e.code == null) || e.is("INTERNAL_ERROR");
    }
}
