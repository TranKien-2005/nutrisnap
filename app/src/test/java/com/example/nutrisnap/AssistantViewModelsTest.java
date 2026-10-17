package com.example.nutrisnap;

import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import androidx.lifecycle.SavedStateHandle;
import com.example.nutrisnap.data.model.AssistantModels.*;
import com.example.nutrisnap.data.remote.*;
import com.example.nutrisnap.data.repository.AssistantRepository;
import com.example.nutrisnap.utils.*;
import com.example.nutrisnap.viewmodel.*;
import org.junit.*;
import static org.junit.Assert.*;

/** Callback giữ lại để mô phỏng mạng chậm/timeout; không gọi Retrofit/Gemini. */
public class AssistantViewModelsTest {
    @Rule public InstantTaskExecutorRule rule=new InstantTaskExecutorRule();
    private Fake repo;
    @Before public void setup(){repo=new Fake();}
    static class Fake extends AssistantRepository {
        int sends, menus, insights, pages, accepts; ChatIn sent; MenuIn requested;
        ApiCall.Listener<ChatReply> chatCb; ApiCall.Listener<MenuPlan> menuCb;
        ApiCall.Listener<Insight> insightCb; ApiCall.Listener<Consent> consentCb;
        Fake(){super(null);}
        @Override public void history(Long before,ApiCall.Listener<History> cb){
            pages++;History h=new History();h.enabled=true;h.max_chars=1000;h.remaining=30;h.limit=30;
            cb.onResult(Resource.success(h));
        }
        @Override public void send(ChatIn body,ApiCall.Listener<ChatReply> cb){sends++;sent=body;chatCb=cb;}
        @Override public void suggest(MenuIn body,ApiCall.Listener<MenuPlan> cb){menus++;requested=body;menuCb=cb;}
        @Override public void menus(ApiCall.Listener<java.util.List<MenuSummary>> cb){cb.onResult(Resource.success(new java.util.ArrayList<>()));}
        @Override public void insight(boolean week,boolean refresh,ApiCall.Listener<Insight> cb){insights++;insightCb=cb;}
        @Override public void checkInsight(boolean week,ApiCall.Listener<Insight> cb){insights++;insightCb=cb;}
        @Override public void consent(ApiCall.Listener<Consent> cb){consentCb=cb;}
        @Override public void accept(String version,ApiCall.Listener<Consent> cb){accepts++;consentCb=cb;}
        @Override public void revoke(ApiCall.Listener<Consent> cb){consentCb=cb;}
    }
    private ChatViewModel chat(){ChatViewModel vm=new ChatViewModel(new SavedStateHandle(),repo);vm.loadIfNeeded();vm.setDraft("Ăn sáng gì?");return vm;}
    private Message message(long id,String role,String mode){Message m=new Message();m.id=id;m.role=role;m.content="nội dung";m.safety_mode=mode;return m;}
    private ChatReply reply(String mode){ChatReply r=new ChatReply();r.user_message=message(1,"user",mode);r.reply=message(2,"assistant",mode);r.safety_mode=mode;r.remaining=29;r.limit=30;return r;}
    private ApiError error(String code,int status){return new ApiError(ApiError.Kind.HTTP,status,code,"lỗi");}
    @Test public void sendBlocksDoubleAndOnlyShowsConfirmedPair(){
        ChatViewModel vm=chat();assertTrue(vm.send(true));assertFalse(vm.send(true));assertEquals(1,repo.sends);
        assertTrue(vm.messages().getValue().isEmpty());repo.chatCb.onResult(Resource.success(reply("normal")));
        assertEquals(2,vm.messages().getValue().size());assertEquals("",vm.draft());assertFalse(vm.pending());
    }
    @Test public void networkRetryKeepsIdDraftNoDuplicate(){
        ChatViewModel vm=chat();vm.send(true);String id=repo.sent.client_message_id;
        repo.chatCb.onResult(Resource.error(new ApiError(ApiError.Kind.NETWORK,0,null,"mất mạng")));
        assertEquals("Ăn sáng gì?",vm.draft());assertTrue(vm.messages().getValue().isEmpty());assertTrue(vm.pending());
        vm.send(true);assertEquals(id,repo.sent.client_message_id);
        repo.chatCb.onResult(Resource.success(reply("normal")));assertEquals(2,vm.messages().getValue().size());
    }
    @Test public void restoredPendingKeepsRequestId(){
        SavedStateHandle saved=new SavedStateHandle();ChatViewModel a=new ChatViewModel(saved,repo);
        a.loadIfNeeded();a.setDraft("hello");a.send(true);String id=repo.sent.client_message_id;
        ChatViewModel restored=new ChatViewModel(saved,repo);restored.loadIfNeeded();restored.send(true);
        assertEquals(id,repo.sent.client_message_id);
    }
    @Test public void personalQuotaKeepsDraftReleasesId(){
        ChatViewModel vm=chat();vm.send(true);repo.chatCb.onResult(Resource.error(error("CHAT_LIMIT_REACHED",429)));
        assertFalse(vm.pending());assertEquals("Ăn sáng gì?",vm.draft());assertEquals("CHAT_LIMIT_REACHED",vm.error().getValue().code);
    }
    @Test public void confirmedAiFailureAllowsEditingAndNewAttempt(){
        ChatViewModel vm=chat();vm.send(true);String oldId=repo.sent.client_message_id;
        ApiError failure=ApiError.fromResponse(503,okhttp3.ResponseBody.create(
                okhttp3.MediaType.parse("application/json"),
                "{\"error\":{\"code\":\"AI_UNAVAILABLE\",\"message\":\"AI đang bận\"}}"));
        repo.chatCb.onResult(Resource.error(failure));
        assertFalse(vm.pending());assertEquals("Ăn sáng gì?",vm.draft());
        vm.setDraft("Gợi ý bữa sáng");assertTrue(vm.send(true));
        assertNotEquals(oldId,repo.sent.client_message_id);
        assertTrue(vm.messages().getValue().isEmpty());assertEquals(30,vm.history().getValue().remaining);
    }
    @Test public void systemBudgetDistinctFromPersonalQuota(){
        ChatViewModel vm=chat();vm.send(true);repo.chatCb.onResult(Resource.error(error("AI_BUDGET_EXHAUSTED",503)));
        assertEquals("AI_BUDGET_EXHAUSTED",vm.error().getValue().code);assertFalse(vm.pending());
    }
    @Test public void processingKeepsIdAndLocksEditing(){
        ChatViewModel vm=chat();vm.send(true);repo.chatCb.onResult(Resource.error(error("REQUEST_IN_PROGRESS",409)));
        vm.setDraft("khác");assertEquals("Ăn sáng gì?",vm.draft());assertTrue(vm.pending());
    }
    @Test public void noConsentNoSendNoExtraHistory(){
        ChatViewModel vm=chat();assertFalse(vm.send(false));vm.loadIfNeeded();assertEquals(1,repo.pages);assertEquals(0,repo.sends);
    }
    @Test public void crisisUsesModeNeverKeyword(){
        Message normal=message(1,"assistant","normal");normal.content="tự tử 115";assertFalse(AssistantDisplay.crisis(normal));
        ChatViewModel vm=chat();vm.send(true);repo.chatCb.onResult(Resource.success(reply("crisis")));
        assertTrue(AssistantDisplay.crisis(vm.messages().getValue().get(1)));assertFalse(AssistantDisplay.reportable(vm.messages().getValue().get(1)));
    }
    @Test public void riskUsesRegularBubble(){assertFalse(AssistantDisplay.crisis(message(1,"assistant","risk")));assertTrue(AssistantDisplay.reportable(message(1,"assistant","risk")));}
    @Test public void phoneAllowsOnlyStructuredNumericInput(){
        assertEquals("115",AssistantDisplay.dialNumber("115"));assertEquals("+842812345678",AssistantDisplay.dialNumber("+84 (28) 1234-5678"));
        for(String s:new String[]{null,"https://115","tel:115","115#123","*123#","115;911","115?x=1","abc"})assertNull(AssistantDisplay.dialNumber(s));
    }
    @Test public void calorieLabelUsesBackendField(){
        Insight i=new Insight();i.data=new com.google.gson.JsonObject();i.data.addProperty("danh_gia_calo","thấp hơn mục tiêu");
        i.data.addProperty("calo_so_voi_muc_tieu_pct",110);assertEquals("thấp hơn mục tiêu",AssistantDisplay.calorieLabel(i));
    }
    @Test public void unicodeLengthMatchesPython(){
        assertEquals("😀",CodePointLimit.fit("😀x","",0,0,1));assertEquals("",CodePointLimit.fit("x","ab",0,0,2));
        assertEquals("😀",CodePointLimit.fit("😀","ab",0,1,2));
    }
    @Test public void menuLoadingBlocksDoubleSuccess(){
        MenuViewModel vm=new MenuViewModel(new SavedStateHandle(),repo);vm.setDays(7);vm.create(true);vm.create(true);
        assertEquals(1,repo.menus);assertEquals(7,repo.requested.days);assertTrue(vm.plan().getValue().isLoading());
        MenuPlan p=new MenuPlan();p.id=4;repo.menuCb.onResult(Resource.success(p));assertSame(p,vm.plan().getValue().data);assertFalse(vm.pending());
    }
    @Test public void menuTimeoutKeepsIdAndDays(){
        MenuViewModel vm=new MenuViewModel(new SavedStateHandle(),repo);vm.create(true);String id=repo.requested.client_message_id;
        repo.menuCb.onResult(Resource.error(new ApiError(ApiError.Kind.TIMEOUT,0,null,"timeout")));
        vm.setDays(7);vm.create(true);assertEquals(id,repo.requested.client_message_id);assertEquals(1,repo.requested.days);
    }
    @Test public void menuEmptyNoConsentAndError(){
        MenuViewModel vm=new MenuViewModel(new SavedStateHandle(),repo);assertNull(vm.plan().getValue());vm.create(false);assertEquals(0,repo.menus);
        vm.create(true);repo.menuCb.onResult(Resource.error(error("MENU_LIMIT_REACHED",429)));assertEquals(Resource.Status.ERROR,vm.plan().getValue().status);assertFalse(vm.pending());
    }
    @Test public void insightLoadingSuccessNoExtraCalls(){
        InsightsViewModel vm=new InsightsViewModel(repo);vm.loadIfNeeded(false,true);vm.loadIfNeeded(false,true);assertEquals(1,repo.insights);
        Insight i=new Insight();i.status="ok";repo.insightCb.onResult(Resource.success(i));vm.loadIfNeeded(false,true);assertEquals(1,repo.insights);assertSame(i,vm.state(false).getValue().data);
    }
    @Test public void insightInsufficientAndErrorPreservesOld(){
        InsightsViewModel vm=new InsightsViewModel(repo);vm.load(false,false,true);Insight i=new Insight();i.status="insufficient_data";
        repo.insightCb.onResult(Resource.success(i));assertEquals("insufficient_data",vm.state(false).getValue().data.status);
        vm.load(false,false,true);repo.insightCb.onResult(Resource.error(error("AI_UNAVAILABLE",503)));assertSame(i,vm.state(false).getValue().data);assertEquals(Resource.Status.ERROR,vm.state(false).getValue().status);
    }
    @Test public void refreshOnlyIfBackendAllows(){
        InsightsViewModel vm=new InsightsViewModel(repo);vm.load(false,true,true);assertEquals(0,repo.insights);
        vm.load(false,false,true);Insight i=new Insight();i.can_refresh=false;repo.insightCb.onResult(Resource.success(i));
        vm.load(false,true,true);assertEquals(1,repo.insights);i.can_refresh=true;vm.load(false,true,true);assertEquals(2,repo.insights);
    }
    @Test public void onlyServerCanUnlockConsent(){
        AiConsentViewModel vm=new AiConsentViewModel(repo);vm.loadIfNeeded();assertFalse(vm.accepted());
        Consent c=new Consent();c.accepted=false;c.required_version="v1";repo.consentCb.onResult(Resource.success(c));
        vm.accept();assertFalse(vm.accepted());c.accepted=true;repo.consentCb.onResult(Resource.success(c));assertTrue(vm.accepted());
        vm.revoke();assertFalse(vm.accepted());c.accepted=false;repo.consentCb.onResult(Resource.success(c));assertFalse(vm.accepted());
    }
    @Test public void neverAcceptsVersionDifferentFromDisplayedPolicy(){
        AiConsentViewModel vm=new AiConsentViewModel(repo);vm.load();Consent c=new Consent();c.required_version="new";
        repo.consentCb.onResult(Resource.success(c));vm.accept("old");assertEquals(0,repo.accepts);assertFalse(vm.accepted());
    }
    @Test public void policyChangedOnServerReloadsWithoutAutoAccepting(){
        AiConsentViewModel vm=new AiConsentViewModel(repo);vm.load();Consent c=new Consent();c.required_version="old";
        repo.consentCb.onResult(Resource.success(c));vm.accept("old");
        repo.consentCb.onResult(Resource.error(error("AI_POLICY_CHANGED",409)));
        assertTrue(vm.busy());assertEquals(1,repo.accepts);assertFalse(vm.accepted());
    }
}
