package com.example.nutrisnap.data.repository;

import com.example.nutrisnap.data.model.ProfileModels.MeResponse;
import com.example.nutrisnap.data.model.StatsModels.RangeResponse;
import com.example.nutrisnap.data.model.StatsModels.SummaryResponse;
import com.example.nutrisnap.data.model.StatsModels.WaterDay;
import com.example.nutrisnap.data.model.StatsModels.WaterGoalIn;
import com.example.nutrisnap.data.model.StatsModels.WaterIn;
import com.example.nutrisnap.data.model.StatsModels.WaterRange;
import com.example.nutrisnap.data.model.StatsModels.WeightIn;
import com.example.nutrisnap.data.model.StatsModels.WeightRange;
import com.example.nutrisnap.data.model.StatsModels.WeightSaved;
import com.example.nutrisnap.data.remote.ApiCall;
import com.example.nutrisnap.data.remote.ApiService;

import retrofit2.Call;

/** Thống kê khoảng ngày (U12), nước uống (U13), cân nặng (U14). Không final để unit test thay bằng bản giả. */
public class StatsRepository {

    private final ApiService api;

    public StatsRepository(ApiService api) {
        this.api = api;
    }

    public Call<RangeResponse> range(String from, String to, ApiCall.Listener<RangeResponse> l) {
        return ApiCall.enqueue(api.statsRange(from, to), l);
    }

    public Call<SummaryResponse> summary(String from, String to, ApiCall.Listener<SummaryResponse> l) {
        return ApiCall.enqueue(api.statsSummary(from, to), l);
    }

    public Call<WaterDay> addWater(int ml, ApiCall.Listener<WaterDay> l) {
        return ApiCall.enqueue(api.addWater(new WaterIn(ml)), l);
    }

    public Call<WaterDay> waterOfDay(String date, ApiCall.Listener<WaterDay> l) {
        return ApiCall.enqueue(api.waterOfDay(date), l);
    }

    public Call<Void> deleteWater(long id, ApiCall.Listener<Void> l) {
        return ApiCall.enqueue(api.deleteWater(id), l);
    }

    public Call<WaterRange> waterRange(String from, String to, ApiCall.Listener<WaterRange> l) {
        return ApiCall.enqueue(api.waterRange(from, to), l);
    }

    public Call<MeResponse> setWaterGoal(int ml, ApiCall.Listener<MeResponse> l) {
        return ApiCall.enqueue(api.setWaterGoal(new WaterGoalIn(ml)), l);
    }

    public Call<WeightSaved> addWeight(WeightIn body, ApiCall.Listener<WeightSaved> l) {
        return ApiCall.enqueue(api.addWeight(body), l);
    }

    public Call<WeightRange> weightRange(String from, String to, ApiCall.Listener<WeightRange> l) {
        return ApiCall.enqueue(api.weightRange(from, to), l);
    }

    public Call<WeightSaved> updateWeight(long id, WeightIn body, ApiCall.Listener<WeightSaved> l) {
        return ApiCall.enqueue(api.updateWeight(id, body), l);
    }

    public Call<Void> deleteWeight(long id, ApiCall.Listener<Void> l) {
        return ApiCall.enqueue(api.deleteWeight(id), l);
    }

    public Call<MeResponse> recalculateGoal(ApiCall.Listener<MeResponse> l) {
        return ApiCall.enqueue(api.recalculateGoal(), l);
    }
}
