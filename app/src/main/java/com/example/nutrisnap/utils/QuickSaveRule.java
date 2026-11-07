package com.example.nutrisnap.utils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.nutrisnap.data.model.MealItemDraft;
import com.example.nutrisnap.data.model.MealModels.MealCreate;
import com.example.nutrisnap.data.model.MealModels.MealItemIn;
import com.example.nutrisnap.data.model.MealModels.RecognizeResponse;
import com.example.nutrisnap.data.model.MealModels.RecognizedItem;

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

    private QuickSaveRule() { }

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
