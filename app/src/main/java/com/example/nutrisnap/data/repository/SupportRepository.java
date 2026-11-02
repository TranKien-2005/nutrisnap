package com.example.nutrisnap.data.repository;

import com.example.nutrisnap.data.remote.ApiCall;
import com.example.nutrisnap.data.remote.ApiService;
import com.google.gson.JsonObject;

/** Yêu cầu hỗ trợ và trao đổi với admin (U20). */
public class SupportRepository {

    private final ApiService api;

    public SupportRepository(ApiService api) {
        this.api = api;
    }

    public void tickets(ApiCall.Listener<JsonObject> listener) {
        ApiCall.enqueue(api.supportTickets(), listener);
    }

    public void create(String type, String content, ApiCall.Listener<JsonObject> listener) {
        JsonObject body = new JsonObject();
        body.addProperty("type", type);
        body.addProperty("content", content);
        ApiCall.enqueue(api.createSupportTicket(body), listener);
    }

    public void detail(long id, ApiCall.Listener<JsonObject> listener) {
        ApiCall.enqueue(api.supportTicket(id), listener);
    }

    public void send(long id, String content, ApiCall.Listener<JsonObject> listener) {
        JsonObject body = new JsonObject();
        body.addProperty("content", content);
        ApiCall.enqueue(api.sendSupportMessage(id, body), listener);
    }
}
