package com.example.nutrisnap.viewmodel;

import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.model.MealModels.CustomFoodIn;
import com.example.nutrisnap.data.model.MealModels.CustomFoodResult;
import com.example.nutrisnap.data.model.MealModels.SuggestIn;
import com.example.nutrisnap.utils.CustomFoodValidator;
import com.example.nutrisnap.utils.Resource;

import java.util.Map;

/**
 * Tạo / sửa món riêng, gửi đề xuất (U09). Kiểm tra form ngay trên app (CustomFoodValidator),
 * backend kiểm tra lại và trả 409 DUPLICATE_FOOD nếu trùng tên món đã có.
 */
public class CustomFoodViewModel extends ViewModel {

    private final MutableLiveData<Map<String, String>> fieldErrors = new MutableLiveData<>();
    private final MutableLiveData<Resource<CustomFoodResult>> saveState = new MutableLiveData<>();

    public LiveData<Map<String, String>> fieldErrors() { return fieldErrors; }
    public LiveData<Resource<CustomFoodResult>> saveState() { return saveState; }

    /**
     * @param editId    null = tạo mới
     * @param suggest   true = gửi đề xuất cho quản trị viên (chỉ khi tạo mới)
     * @return kết quả kiểm tra (có cảnh báo để màn hình hiện), null nếu đang lưu
     */
    @Nullable
    public CustomFoodValidator.Result save(@Nullable Long editId, String name, String label, @Nullable Double grams,
                                           @Nullable Double kcal, @Nullable Double protein, @Nullable Double carb,
                                           @Nullable Double fat, boolean suggest, @Nullable String sourceRef,
                                           boolean allowDuplicate) {
        Resource<CustomFoodResult> cur = saveState.getValue();
        if (cur != null && cur.isLoading()) return null;
        CustomFoodValidator.Result v = CustomFoodValidator.validate(name, label, grams, kcal, protein, carb, fat);
        fieldErrors.setValue(v.errors);
        if (!v.ok()) return v;

        CustomFoodIn in = new CustomFoodIn();
        in.nameVi = name.trim();
        in.servingLabel = label.trim();
        in.servingG = grams;
        in.kcal = kcal;
        in.protein = protein;
        in.carb = carb;
        in.fat = fat;
        in.allowDuplicate = allowDuplicate;
        saveState.setValue(Resource.loading());
        if (editId != null) {
            ServiceLocator.foods().update(editId, in, saveState::setValue);
        } else if (suggest) {
            SuggestIn body = new SuggestIn();
            body.food = in;
            body.sourceRef = sourceRef == null || sourceRef.trim().isEmpty() ? null : sourceRef.trim();
            ServiceLocator.foods().suggest(body, saveState::setValue);
        } else {
            ServiceLocator.foods().create(in, saveState::setValue);
        }
        return v;
    }
}
