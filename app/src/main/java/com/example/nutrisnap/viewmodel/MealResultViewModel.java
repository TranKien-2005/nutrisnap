package com.example.nutrisnap.viewmodel;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.ViewModel;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.MealChanges;
import com.example.nutrisnap.data.model.MealItemDraft;
import com.example.nutrisnap.data.model.MealModels;
import com.example.nutrisnap.data.model.MealModels.CustomFoodIn;
import com.example.nutrisnap.data.model.MealModels.FoodDetail;
import com.example.nutrisnap.data.model.MealModels.FoodItem;
import com.example.nutrisnap.data.model.MealModels.FoodSearchResponse;
import com.example.nutrisnap.data.model.MealModels.MealCreate;
import com.example.nutrisnap.data.model.MealModels.MealItemOut;
import com.example.nutrisnap.data.model.MealModels.MealOut;
import com.example.nutrisnap.data.model.MealModels.MealUpdate;
import com.example.nutrisnap.data.model.MealModels.RecognizeResponse;
import com.example.nutrisnap.data.model.MealModels.RecognizedItem;
import com.example.nutrisnap.data.remote.ApiClient;
import com.example.nutrisnap.utils.DateUtils;
import com.example.nutrisnap.utils.Event;
import com.example.nutrisnap.utils.MealTypes;
import com.example.nutrisnap.utils.NutritionCalculator.Nutrition;
import com.example.nutrisnap.utils.Resource;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import retrofit2.Call;

/**
 * Màn kết quả nhận diện / xác nhận bữa ăn (U07), nhập tay và tìm món (U08), SỬA bữa đã lưu (U10).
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
    private static final String KEY_MEAL_ID = "meal_id";            // có: đang SỬA bữa đã lưu (U10)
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
    private final MutableLiveData<Resource<FoodDetail>> foodDetail = new MutableLiveData<>();
    @Nullable private Call<FoodSearchResponse> searchCall;
    @Nullable private Call<FoodDetail> foodCall;
    @Nullable private String lastQuery;
    private boolean savingCustom;

    public MealResultViewModel(@NonNull SavedStateHandle state) {
        this.state = state;
        String json = state.get(KEY_ITEMS);
        List<MealItemDraft> restored = json != null ? ApiClient.GSON.fromJson(json, ITEM_LIST) : null;
        items = restored != null ? restored : new ArrayList<>();
        if (restored != null) publish(true);   // chưa có trạng thái: chờ init() (không ghi KEY_ITEMS trước)
    }

    /** Gọi một lần khi mở màn hình. Đã có trạng thái lưu (xoay màn hình / khôi phục) thì bỏ qua. */
    public void init(@Nullable RecognizeResponse r) {
        init(r, null);
    }

    /**
     * day: ngày đang xem ở nhật ký khi bấm "Thêm bữa nhập tay" (null = hôm nay).
     * Ngày khác hôm nay: giờ ăn mặc định 12:00 của ngày đó, người dùng sửa được.
     */
    public void init(@Nullable RecognizeResponse r, @Nullable LocalDate day) {
        if (state.contains(KEY_ITEMS)) return;
        ZonedDateTime now = ZonedDateTime.now(DateUtils.VN);
        long eaten = day == null || day.equals(now.toLocalDate())
                ? now.toInstant().toEpochMilli() : DateUtils.toEpochMillis(day, LocalTime.NOON);
        state.set(KEY_EATEN_AT, eaten);
        state.set(KEY_MEAL_TYPE, r != null && r.mealType != null
                ? r.mealType : MealTypes.byHour(DateUtils.fromEpochMillis(eaten).getHour()));
        if (r != null) {
            state.set(KEY_IMAGE_PATH, r.imagePath);
            state.set(KEY_IMAGE_URL, r.imageUrl);
            state.set(KEY_AI_REQUEST, r.aiRequestId);
            if (r.items != null) for (RecognizedItem it : r.items) items.add(MealItemDraft.fromRecognized(it));
        }
        publish(true);
    }

    /** Mở bữa ĐÃ LƯU để sửa (từ nhật ký). */
    public void initFromMeal(@NonNull MealOut meal) {
        if (state.contains(KEY_ITEMS)) return;
        state.set(KEY_MEAL_ID, meal.id);
        state.set(KEY_MEAL_TYPE, meal.mealType);
        state.set(KEY_EATEN_AT, DateUtils.parse(meal.eatenAt).toInstant().toEpochMilli());
        state.set(KEY_IMAGE_URL, meal.imageUrl);
        if (meal.items != null) for (MealItemOut it : meal.items) items.add(MealItemDraft.fromMealItem(it));
        publish(true);
    }

    public boolean isEditing() { return state.get(KEY_MEAL_ID) != null; }
    public LiveData<Resource<FoodDetail>> foodDetail() { return foodDetail; }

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
        chooseFood(index, food, null);
    }

    /** grams: số gam từ hộp chọn khẩu phần × số lượng (null = khẩu phần mẫu / giữ số gam cũ). */
    public void chooseFood(int index, @NonNull FoodItem food, @Nullable Double grams) {
        MealItemDraft d = item(index);
        if (d == null) {
            items.add(grams != null ? MealItemDraft.fromFood(food, grams) : MealItemDraft.fromFood(food));
        } else {
            d.applyFood(food);
            if (grams != null) d.grams = grams;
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

    /** Đổi ngày + giờ ăn (giờ Việt Nam). Được đổi sang ngày khác; không được ở tương lai. */
    public void setEatenAt(@NonNull LocalDate day, int hour, int minute) {
        long millis = DateUtils.toEpochMillis(day, LocalTime.of(hour, minute));
        if (millis > System.currentTimeMillis() + 60_000) {
            message.setValue(new Event<>("Giờ ăn không được ở tương lai"));
            return;
        }
        state.set(KEY_EATEN_AT, millis);
    }

    @NonNull
    public ZonedDateTime eatenAtValue() {
        Long v = state.get(KEY_EATEN_AT);
        return DateUtils.fromEpochMillis(v != null ? v : System.currentTimeMillis());
    }

    // ---------- Khẩu phần (U08): tải chi tiết món để có danh sách chén / tô / đĩa ----------

    public void loadFood(long foodId) {
        Resource<FoodDetail> cur = foodDetail.getValue();
        if (cur != null && cur.data != null && cur.data.id == foodId) return;   // đã có: không gọi lại khi xoay
        if (foodCall != null) foodCall.cancel();
        foodDetail.setValue(Resource.loading());
        foodCall = ServiceLocator.meals().getFood(foodId, foodDetail::setValue);
    }

    // ---------- "Lưu thành món của tôi" cho món nhập tay (U08 + U09) ----------

    /** Tạo món riêng từ số nhập tay rồi gắn món đó vào bữa (lần sau tìm được ngay). */
    public void saveManualAsCustom(int index, @NonNull String name, double grams, double kcal,
                                   @Nullable Double protein, @Nullable Double carb, @Nullable Double fat) {
        if (savingCustom) return;
        CustomFoodIn in = new CustomFoodIn();
        in.nameVi = name;
        in.servingLabel = "1 phần";
        in.servingG = grams;
        in.kcal = kcal;
        in.protein = protein;
        in.carb = carb;
        in.fat = fat;
        savingCustom = true;
        ServiceLocator.foods().create(in, r -> {
            savingCustom = false;
            if (r.status == Resource.Status.SUCCESS && r.data != null && r.data.food != null) {
                chooseFood(index, r.data.food.toFoodItem(), grams);
                message.setValue(new Event<>("Đã lưu \"" + name + "\" vào Món của tôi"));
            } else {
                // Vẫn giữ số nhập tay trong bữa này; chỉ báo không lưu được thành món riêng
                setManual(index, name, grams, kcal, protein, carb, fat);
                String why = r.error != null && r.error.is("DUPLICATE_FOOD")
                        ? "đã có món trùng tên, hãy tìm và chọn món đó"
                        : r.error != null ? r.error.message : "lỗi không xác định";
                message.setValue(new Event<>("Chưa lưu được thành món của tôi: " + why));
            }
        });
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

        String mealType = state.get(KEY_MEAL_TYPE);
        Long eatenAt = state.get(KEY_EATEN_AT);
        String eatenIso = DateUtils.toIso(eatenAt != null ? eatenAt : System.currentTimeMillis());
        List<MealModels.MealItemIn> list = new ArrayList<>();
        for (MealItemDraft d : items) list.add(d.toRequest());
        saveState.setValue(Resource.loading());

        Long mealId = state.get(KEY_MEAL_ID);
        if (mealId != null) {     // SỬA: gửi danh sách món mới đầy đủ (món cũ kèm id), backend tính lại
            MealUpdate body = new MealUpdate();
            body.mealType = mealType;
            body.eatenAt = eatenIso;
            body.items = list;
            ServiceLocator.meals().updateMeal(mealId, body, this::onSaved);
            return;
        }
        MealCreate body = new MealCreate();
        body.mealType = mealType;
        body.eatenAt = eatenIso;
        body.imagePath = state.get(KEY_IMAGE_PATH);
        body.aiRequestId = state.get(KEY_AI_REQUEST);
        body.items = list;
        ServiceLocator.meals().createMeal(body, this::onSaved);
    }

    private void onSaved(Resource<MealOut> r) {
        if (r.status == Resource.Status.SUCCESS) MealChanges.notifyChanged();   // trang chủ, nhật ký tải lại
        saveState.setValue(r);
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
        if (foodCall != null) foodCall.cancel();
    }
}
