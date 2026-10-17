package com.example.nutrisnap.data.repository;

import com.example.nutrisnap.data.model.AssistantModels.*;
import com.example.nutrisnap.data.model.MealModels.MealOut;
import com.example.nutrisnap.data.remote.ApiCall;
import com.example.nutrisnap.data.remote.ApiService;
import java.util.List;

/** Không ghi log nội dung AI. Có thể thay repository bằng bản giả trong test. */
public class AssistantRepository {
    private final ApiService api;
    public AssistantRepository(ApiService api) { this.api=api; }
    public void history(Long before, ApiCall.Listener<History> cb) { ApiCall.enqueue(api.chatHistory(before, 30), cb); }
    public void send(ChatIn body, ApiCall.Listener<ChatReply> cb) { ApiCall.enqueue(api.sendChat(body), cb); }
    public void clear(ApiCall.Listener<Void> cb) { ApiCall.enqueue(api.clearChat(), cb); }
    public void report(long id, ApiCall.Listener<Message> cb) { ApiCall.enqueue(api.reportChat(id, new ReportIn(null)), cb); }
    public void consent(ApiCall.Listener<Consent> cb) { ApiCall.enqueue(api.aiConsent(), cb); }
    public void accept(String version, ApiCall.Listener<Consent> cb) { ApiCall.enqueue(api.acceptAi(new ConsentIn(version)), cb); }
    public void revoke(ApiCall.Listener<Consent> cb) { ApiCall.enqueue(api.revokeAi(), cb); }
    public void menus(ApiCall.Listener<List<MenuSummary>> cb) { ApiCall.enqueue(api.menus(), cb); }
    public void menu(long id, ApiCall.Listener<MenuPlan> cb) { ApiCall.enqueue(api.menu(id), cb); }
    public void suggest(MenuIn body, ApiCall.Listener<MenuPlan> cb) { ApiCall.enqueue(api.suggestMenu(body), cb); }
    public void swap(long id, SwapIn body, ApiCall.Listener<MenuPlan> cb) { ApiCall.enqueue(api.swapMenu(id, body), cb); }
    public void add(long id, DiaryIn body, ApiCall.Listener<MealOut> cb) { ApiCall.enqueue(api.addMenu(id, body), cb); }
    public void insight(boolean week, boolean refresh, ApiCall.Listener<Insight> cb) {
        ApiCall.enqueue(week ? api.weeklyInsight(refresh,true) : api.dailyInsight(refresh,true), cb);
    }
    public void checkInsight(boolean week, ApiCall.Listener<Insight> cb) {
        ApiCall.enqueue(week ? api.weeklyInsight(false,false) : api.dailyInsight(false,false), cb);
    }
}
