package com.example.nutrisnap.utils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.nutrisnap.data.model.MealItemDraft;
import com.example.nutrisnap.data.model.MealModels.MealCreate;
import com.example.nutrisnap.data.model.MealModels.MealItemIn;
import com.example.nutrisnap.data.model.MealModels.RecognizeResponse;
import com.example.nutrisnap.data.model.MealModels.RecognizedItem;

import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.List;

/**
 * Lưu bữa một chạm từ thẻ kết quả ở khung chụp (Phần 1).
 *
 * Chỉ cho lưu nhanh khi MỌI món đều có số liệu dinh dưỡng từ CSDL và số gam hợp lệ: không tự điền số.
 * Request dựng bằng đúng MealItemDraft như màn chỉnh sửa (U07), nên backend nhận dữ liệu giống hệt
 * trường hợp người dùng mở màn chỉnh sửa rồi bấm Lưu mà không sửa gì.
 */
public final class QuickSaveRule {

    public static final int MAX_DINERS = 12;
    private static final Gson COPY = new Gson();   // chỉ để sao chép sâu (ghi rồi đọc lại cùng một Gson)

    private QuickSaveRule() { }

    /** Có món dùng chung giữa mâm (Phần 2) không. */
    public static boolean hasShared(@Nullable RecognizeResponse r) {
        if (r == null || r.items == null) return false;
        for (RecognizedItem it : r.items) if (it.shared) return true;
        return false;
    }

    /**
     * Phần của MỘT người khi cả mâm có {@code diners} người: món dùng chung chia đều số gam (và số liệu backend
     * đã tính cho cả đĩa); món riêng giữ nguyên. Trả bản sao, không sửa kết quả gốc.
     * Số người do người dùng chọn trên thẻ (mặc định theo số chén / bộ đũa AI đếm), không phải số tự đoán.
     */
    @NonNull
    public static RecognizeResponse forDiners(@NonNull RecognizeResponse r, int diners) {
        int n = Math.max(1, Math.min(MAX_DINERS, diners));
        if (n == 1 || !hasShared(r)) return r;
        RecognizeResponse copy = COPY.fromJson(COPY.toJson(r), RecognizeResponse.class);
        for (RecognizedItem it : copy.items) {
            if (!it.shared) continue;
            it.grams = Math.max(0.1, Math.round(it.grams / n * 10) / 10.0);
            if (it.kcal != null) it.kcal = it.kcal / n;
        }
        return copy;
    }

    /** Các món của kết quả nhận diện dưới dạng bản nháp (rỗng nếu không có món). */
    @NonNull
    public static List<MealItemDraft> drafts(@Nullable RecognizeResponse r) {
        List<MealItemDraft> list = new ArrayList<>();
        if (r == null || r.items == null) return list;
        for (RecognizedItem it : r.items) list.add(MealItemDraft.fromRecognized(it));
        return list;
    }

    /** Được bấm "Lưu bữa" ngay trên thẻ kết quả không. */
    public static boolean canQuickSave(@Nullable RecognizeResponse r) {
        if (r == null || !r.isFood) return false;
        List<MealItemDraft> items = drafts(r);
        if (items.isEmpty()) return false;
        for (MealItemDraft d : items) {
            if (!d.hasDatabaseNutrition() || !d.isResolved()) return false;
        }
        return true;
    }

    /** Số món chưa có số liệu (hiển thị "chưa có số liệu" trên thẻ). */
    public static int missingCount(@Nullable RecognizeResponse r) {
        int n = 0;
        for (MealItemDraft d : drafts(r)) if (!d.hasDatabaseNutrition()) n++;
        return n;
    }

    /** Body POST /meals; gọi sau khi canQuickSave = true. */
    @NonNull
    public static MealCreate build(@NonNull RecognizeResponse r, @NonNull String mealType, long eatenAtMillis) {
        MealCreate body = new MealCreate();
        body.mealType = mealType;
        body.eatenAt = DateUtils.toIso(eatenAtMillis);
        body.imagePath = r.imagePath;
        body.aiRequestId = r.aiRequestId;
        List<MealItemIn> items = new ArrayList<>();
        for (MealItemDraft d : drafts(r)) items.add(d.toRequest());
        body.items = items;
        return body;
    }
}
