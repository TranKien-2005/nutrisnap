package com.example.nutrisnap.viewmodel;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.ViewModel;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.model.MealItemDraft;
import com.example.nutrisnap.data.model.MealModels.FoodItem;
import com.example.nutrisnap.data.model.MealModels.FoodSearchResponse;
import com.example.nutrisnap.data.model.MealModels.MealCreate;
import com.example.nutrisnap.data.model.MealModels.MealOut;
import com.example.nutrisnap.data.model.MealModels.RecognizeResponse;
import com.example.nutrisnap.data.model.MealModels.RecognizedItem;
import com.example.nutrisnap.data.remote.ApiClient;
import com.example.nutrisnap.utils.Event;
import com.example.nutrisnap.utils.MealTypes;
import com.example.nutrisnap.utils.NutritionCalculator.Nutrition;
import com.example.nutrisnap.utils.Resource;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import retrofit2.Call;

/**
 * Màn kết quả nhận diện / xác nhận bữa ăn (U07) và tìm món (U08).
 *
 * Danh sách món đang sửa được ghi vào SavedStateHandle (dạng JSON) sau MỖI thay đổi, nên xoay màn hình,
 * mở hộp tìm món, hay app bị tắt ngầm đều không mất phần đã sửa.
 * Số calo trên màn hình chỉ để xem trước; POST /meals tự tính lại từ CSDL.
 */
public class MealResultViewModel extends ViewModel {

    private static final String KEY_ITEMS = "items_json";
    private static final String KEY_MEAL_TYPE = "meal_type";
    private static final String KEY_EATEN_AT = "eaten_at";
    private static final String KEY_IMAGE_PATH = "image_path";
    private static final String KEY_IMAGE_URL = "image_url";
    private static final String KEY_AI_REQUEST = "ai_request_id";
    private static final Type ITEM_LIST = new TypeToken<ArrayList<MealItemDraft>>() { }.getType();

    /** Tổng + số món chưa có dữ liệu, hiển thị ở đầu màn hình. */
    public static final class Summary {
        public final Nutrition total;
        public final int unresolved;
        public final int count;

        Summary(Nutrition total, int unresolved, int count) {
            this.total = total;
            this.unresolved = unresolved;
            this.count = count;
        }
    }

    private final SavedStateHandle state;
    private final List<MealItemDraft> items;

    private final MutableLiveData<List<MealItemDraft>> itemsLive = new MutableLiveData<>();
    private final MutableLiveData<Summary> summary = new MutableLiveData<>();
    private final MutableLiveData<Resource<MealOut>> saveState = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> message = new MutableLiveData<>();
    private final MutableLiveData<Resource<List<FoodItem>>> searchResults = new MutableLiveData<>();
    @Nullable private Call<FoodSearchResponse> searchCall;
    @Nullable private String lastQuery;

    public MealResultViewModel(@NonNull SavedStateHandle state) {
        this.state = state;
        String json = state.get(KEY_ITEMS);
        List<MealItemDraft> restored = json != null ? ApiClient.GSON.fromJson(json, ITEM_LIST) : null;
        items = restored != null ? restored : new ArrayList<>();
        if (restored != null) publish(true);   // chưa có trạng thái: chờ init() (không ghi KEY_ITEMS trước)
    }

    /** Gọi một lần khi mở màn hình. Đã có trạng thái lưu (xoay màn hình / khôi phục) thì bỏ qua. */
    public void init(@Nullable RecognizeResponse r) {
        if (state.contains(KEY_ITEMS)) return;
        Calendar now = Calendar.getInstance();
        state.set(KEY_EATEN_AT, now.getTimeInMillis());
        state.set(KEY_MEAL_TYPE, r != null && r.mealType != null
                ? r.mealType : MealTypes.byHour(now.get(Calendar.HOUR_OF_DAY)));
        if (r != null) {
            state.set(KEY_IMAGE_PATH, r.imagePath);
            state.set(KEY_IMAGE_URL, r.imageUrl);
            state.set(KEY_AI_REQUEST, r.aiRequestId);
            if (r.items != null) for (RecognizedItem it : r.items) items.add(MealItemDraft.fromRecognized(it));
        }
        publish(true);
    }

    public LiveData<List<MealItemDraft>> items() { return itemsLive; }
    public LiveData<Summary> summary() { return summary; }
    public LiveData<String> mealType() { return state.getLiveData(KEY_MEAL_TYPE); }
    public LiveData<Long> eatenAt() { return state.getLiveData(KEY_EATEN_AT); }
    public LiveData<Resource<MealOut>> saveState() { return saveState; }
    public LiveData<Event<String>> message() { return message; }
    public LiveData<Resource<List<FoodItem>>> searchResults() { return searchResults; }
    @Nullable public String imageUrl() { return state.get(KEY_IMAGE_URL); }
    public boolean hasImage() { return state.get(KEY_IMAGE_PATH) != null; }

    @Nullable
    public MealItemDraft item(int index) {
        return index >= 0 && index < items.size() ? items.get(index) : null;
    }

    /** Có thay đổi gì chưa lưu (để hỏi trước khi thoát). */
    public boolean hasItems() {
        return !items.isEmpty();
    }

    // ---------- Sửa món ----------

    /** Đổi số gam: không vẽ lại danh sách (ô đang gõ không mất focus), chỉ cập nhật tổng. */
    public void setGrams(int index, double grams) {
        MealItemDraft d = item(index);
        if (d == null || d.grams == grams) return;
        d.grams = grams;
        publish(false);
    }

    public void removeItem(int index) {
        if (item(index) == null) return;
        items.remove(index);
        publish(true);
    }

    /** Chọn món từ ô tìm kiếm: index = -1 là thêm món bị sót, ngược lại là đổi món đó. */
    public void chooseFood(int index, @NonNull FoodItem food) {
        MealItemDraft d = item(index);
        if (d == null) {
            items.add(MealItemDraft.fromFood(food));
        } else {
            d.applyFood(food);
        }
        publish(true);
        if (food.kcal100g == null) message.setValue(new Event<>("Món \"" + food.nameVi + "\" chưa có dữ liệu dinh dưỡng, hãy nhập calo cho phần ăn này."));
    }

    /**
     * Nhập tay calo / macro của CẢ phần ăn. index = -1: thêm món mới không có trong CSDL.
     * Món trong CSDL nhưng chưa có số liệu (no_data): giữ food_id, chỉ thêm số nhập tay.
     */
    public void setManual(int index, @Nullable String name, double grams, double kcal,
                          @Nullable Double protein, @Nullable Double carb, @Nullable Double fat) {
        MealItemDraft d = item(index);
        if (d == null) {
            items.add(MealItemDraft.manual(name != null ? name : "Món nhập tay", grams, kcal, protein, carb, fat));
        } else {
            if (d.foodId == null && name != null && !name.isEmpty()) d.name = name;
            if (d.hasDatabaseNutrition()) {       // món có số liệu mà người dùng muốn tự nhập: tách khỏi CSDL
                d.foodId = null;
                d.kcal100g = d.protein100g = d.carb100g = d.fat100g = null;
            }
            d.grams = grams;
            d.lowConfidence = false;
            d.setManual(kcal, protein, carb, fat);
        }
        publish(true);
    }

    public void setMealType(String code) {
        state.set(KEY_MEAL_TYPE, code);
    }

    public void setEatenTime(int hour, int minute) {
        Calendar c = Calendar.getInstance();
        Long current = state.get(KEY_EATEN_AT);
        if (current != null) c.setTimeInMillis(current);
        c.set(Calendar.HOUR_OF_DAY, hour);
        c.set(Calendar.MINUTE, minute);
        c.set(Calendar.SECOND, 0);
        if (c.getTimeInMillis() > System.currentTimeMillis()) {
            message.setValue(new Event<>("Giờ ăn không được ở tương lai"));
            return;
        }
        state.set(KEY_EATEN_AT, c.getTimeInMillis());
    }

    // ---------- Tìm món (GET /foods?q=, gõ không dấu được) ----------

    public void search(@Nullable String query) {
        String q = query == null ? "" : query.trim();
        if (q.equals(lastQuery)) return;
        lastQuery = q;
        if (searchCall != null) searchCall.cancel();   // bỏ kết quả của từ khóa cũ
        if (q.length() < 2) {
            searchResults.setValue(Resource.success(Collections.emptyList()));
            return;
        }
        searchResults.setValue(Resource.loading());
        searchCall = ServiceLocator.meals().searchFoods(q, r -> {
            if (!q.equals(lastQuery)) return;
            if (r.status == Resource.Status.SUCCESS) {
                List<FoodItem> list = r.data != null && r.data.items != null ? r.data.items : Collections.emptyList();
                searchResults.setValue(Resource.success(list));
            } else {
                searchResults.setValue(Resource.error(r.error));
            }
        });
    }

    public void resetSearch() {
        lastQuery = null;
        if (searchCall != null) searchCall.cancel();
        searchResults.setValue(Resource.success(Collections.emptyList()));
    }

    // ---------- Lưu bữa ăn ----------

    public void save() {
        Resource<MealOut> s = saveState.getValue();
        if (s != null && (s.isLoading() || s.status == Resource.Status.SUCCESS)) return;   // chặn lưu 2 lần
        if (items.isEmpty()) {
            message.setValue(new Event<>("Hãy thêm ít nhất một món trước khi lưu"));
            return;
        }
        int unresolved = MealItemDraft.unresolvedCount(items);
        if (unresolved > 0) {
            message.setValue(new Event<>("Còn " + unresolved + " món chưa có dữ liệu. Hãy nhập calo hoặc chọn món khác (món có viền đỏ)."));
            return;
        }

        MealCreate body = new MealCreate();
        body.mealType = state.get(KEY_MEAL_TYPE);
        Long eatenAt = state.get(KEY_EATEN_AT);
        body.eatenAt = isoTime(eatenAt != null ? eatenAt : System.currentTimeMillis());
        body.imagePath = state.get(KEY_IMAGE_PATH);
        body.aiRequestId = state.get(KEY_AI_REQUEST);
        body.items = new ArrayList<>();
        for (MealItemDraft d : items) body.items.add(d.toRequest());
        saveState.setValue(Resource.loading());
        ServiceLocator.meals().createMeal(body, saveState::setValue);
    }

    /** ISO 8601 có múi giờ của máy, ví dụ 2026-10-09T12:15:00+07:00 (backend lưu kiểu timestamptz). */
    static String isoTime(long millis) {
        return new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(new Date(millis));
    }

    // ---------- Nội bộ ----------

    /** Ghi trạng thái vào SavedStateHandle; structural = true thì vẽ lại danh sách. */
    private void publish(boolean structural) {
        state.set(KEY_ITEMS, ApiClient.GSON.toJson(items, ITEM_LIST));
        if (structural) itemsLive.setValue(new ArrayList<>(items));
        summary.setValue(new Summary(MealItemDraft.total(items), MealItemDraft.unresolvedCount(items), items.size()));
    }

    @Override
    protected void onCleared() {
        if (searchCall != null) searchCall.cancel();
    }
}
