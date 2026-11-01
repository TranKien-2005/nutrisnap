package com.example.nutrisnap.data.repository;

import com.example.nutrisnap.data.remote.ApiCall;
import com.example.nutrisnap.data.remote.ApiService;
import com.google.gson.JsonObject;

import okhttp3.ResponseBody;

/** Thông báo (U19), xuất dữ liệu và xóa tài khoản (U21). */
public class AccountRepository {

    private final ApiService api;

    public AccountRepository(ApiService api) {
        this.api = api;
    }

    public void notifications(ApiCall.Listener<JsonObject> listener) {
        ApiCall.enqueue(api.notifications(), listener);
    }

    public void markRead(long id, ApiCall.Listener<JsonObject> listener) {
        ApiCall.enqueue(api.markNotificationRead(id), listener);
    }

    public void streak(ApiCall.Listener<JsonObject> listener) {
        ApiCall.enqueue(api.streak(), listener);
    }

    public void export(ApiCall.Listener<ResponseBody> listener) {
        ApiCall.enqueue(api.exportMe(), listener);
    }

    public void deleteAccount(String password, ApiCall.Listener<JsonObject> listener) {
        JsonObject body = new JsonObject();
        body.addProperty("password", password);
        ApiCall.enqueue(api.deleteMe(body), listener);
    }
}
