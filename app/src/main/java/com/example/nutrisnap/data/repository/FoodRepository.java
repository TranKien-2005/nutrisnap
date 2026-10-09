package com.example.nutrisnap.data.repository;

import com.example.nutrisnap.data.model.MealModels.CustomFoodIn;
import com.example.nutrisnap.data.model.MealModels.CustomFoodResult;
import com.example.nutrisnap.data.model.MealModels.MyFood;
import com.example.nutrisnap.data.model.MealModels.SuggestIn;
import com.example.nutrisnap.data.remote.ApiCall;
import com.example.nutrisnap.data.remote.ApiService;

import java.util.List;

import retrofit2.Call;

/** Món tự tạo và đề xuất món (U09). Món riêng chỉ người tạo thấy (RLS ở backend). */
public class FoodRepository {

    private final ApiService api;

    public FoodRepository(ApiService api) {
        this.api = api;
    }

    /** kind: all | custom | suggestion */
    public Call<List<MyFood>> myFoods(String kind, ApiCall.Listener<List<MyFood>> listener) {
        return ApiCall.enqueue(api.myFoods(kind), listener);
    }

    public Call<CustomFoodResult> create(CustomFoodIn body, ApiCall.Listener<CustomFoodResult> listener) {
        return ApiCall.enqueue(api.createCustomFood(body), listener);
    }

    public Call<CustomFoodResult> update(long id, CustomFoodIn body, ApiCall.Listener<CustomFoodResult> listener) {
        return ApiCall.enqueue(api.updateCustomFood(id, body), listener);
    }

    public Call<Void> delete(long id, ApiCall.Listener<Void> listener) {
        return ApiCall.enqueue(api.deleteCustomFood(id), listener);
    }

    public Call<CustomFoodResult> suggest(SuggestIn body, ApiCall.Listener<CustomFoodResult> listener) {
        return ApiCall.enqueue(api.suggestFood(body), listener);
    }
}
