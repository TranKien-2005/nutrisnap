package com.example.nutrisnap;

import android.app.Instrumentation;
import android.content.Intent;
import android.content.IntentFilter;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.nutrisnap.data.model.AssistantModels.*;
import com.example.nutrisnap.data.model.MealModels.MealOut;
import com.example.nutrisnap.data.model.ProfileModels.*;
import com.example.nutrisnap.data.remote.*;
import com.example.nutrisnap.data.repository.*;
import com.example.nutrisnap.ui.assistant.AssistantActivity;
import com.example.nutrisnap.utils.*;
import org.junit.*;
import org.junit.runner.RunWith;
import java.util.*;
import static androidx.test.espresso.Espresso.*;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.assertion.ViewAssertions.*;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.hamcrest.Matchers.*;
import static org.junit.Assert.*;

/** Kiểm thử UI trên emulator/điện thoại với repository giả; không tiêu lượt Gemini. */
@RunWith(AndroidJUnit4.class)
public class AssistantScreensTest {
    private Fake repo;
    private AssistantRepository oldAssistant;
    private ProfileRepository oldProfile;
    private ActivityScenario<AssistantActivity> screen;
    private Instrumentation inst;
    @Before public void before(){
        inst=InstrumentationRegistry.getInstrumentation();repo=new Fake();
        oldAssistant=ServiceLocator.assistant();oldProfile=ServiceLocator.profile();
        inst.runOnMainSync(()->ServiceLocator.setAssistantForTest(repo,new ProfileRepository(null){
            @Override public void getMe(ApiCall.Listener<MeResponse> cb){MeResponse me=new MeResponse();me.profile=new Profile();
                me.profile.dietType="Bình thường";me.profile.allergies=Collections.singletonList("tôm");cb.onResult(Resource.success(me));}
        }));
    }
    @After public void after(){if(screen!=null)screen.close();inst.runOnMainSync(()->ServiceLocator.setAssistantForTest(oldAssistant,oldProfile));}
    private void launch(){screen=ActivityScenario.launch(AssistantActivity.class);}
    private void send(){onView(withId(R.id.etMessage)).perform(replaceText("Ăn sáng gì?"),androidx.test.espresso.action.ViewActions.closeSoftKeyboard());onView(withId(R.id.btnSend)).perform(click());}
    private void respond(String mode){inst.runOnMainSync(()->repo.chatCb.onResult(Resource.success(repo.reply(mode))));}
    @Test public void pendingSurvivesRotationAndDoesNotSendTwice(){
        launch();send();onView(withId(R.id.btnSend)).check(matches(not(isEnabled())));assertEquals(1,repo.sends);
        screen.recreate();assertEquals(1,repo.sends);onView(withId(R.id.tvTyping)).check(matches(isDisplayed()));
        respond("normal");onView(withId(R.id.etMessage)).check(matches(withText("")));
        onView(withText("Câu trả lời mẫu từ backend.")).check(matches(isDisplayed()));
    }
    @Test public void crisisOnlyOpensDialer(){
        launch();send();respond("crisis");onView(withId(R.id.tvCrisisTitle)).check(matches(isDisplayed()));
        IntentFilter filter=new IntentFilter(Intent.ACTION_DIAL);filter.addDataScheme("tel");
        Instrumentation.ActivityMonitor monitor=inst.addMonitor(filter,new Instrumentation.ActivityResult(0,null),true);
        try{onView(allOf(withText(containsString("115")),isAssignableFrom(com.google.android.material.button.MaterialButton.class))).perform(scrollTo(),click());
            assertEquals(1,monitor.getHits());}finally{inst.removeMonitor(monitor);}
    }
    @Test public void networkRetryKeepsSameIdAndDraft(){
        launch();send();String id=repo.sent.client_message_id;
        inst.runOnMainSync(()->repo.chatCb.onResult(Resource.error(new ApiError(ApiError.Kind.NETWORK,0,null,"Mất mạng thử nghiệm"))));
        onView(withId(R.id.etMessage)).check(matches(withText("Ăn sáng gì?")));
        onView(withId(R.id.btnSend)).perform(click());assertEquals(id,repo.sent.client_message_id);respond("normal");
    }
    @Test public void quotaMessagesAreDifferent(){
        launch();send();inst.runOnMainSync(()->repo.chatCb.onResult(Resource.error(new ApiError(ApiError.Kind.HTTP,429,"CHAT_LIMIT_REACHED","x"))));
        onView(withId(R.id.tvChatStatus)).check(matches(withText(containsString("Bạn đã dùng hết lượt hôm nay"))));
        onView(withId(R.id.btnSend)).perform(click());inst.runOnMainSync(()->repo.chatCb.onResult(Resource.error(new ApiError(ApiError.Kind.HTTP,503,"AI_BUDGET_EXHAUSTED","x"))));
        onView(withId(R.id.tvChatStatus)).check(matches(withText(containsString("Hệ thống AI tạm hết hạn mức"))));
    }
    @Test public void consentMustBeAcceptedOnServer(){
        repo.consent.accepted=false;launch();onView(withId(R.id.btnSend)).check(matches(not(isEnabled())));
        onView(withId(R.id.btnAiConsent)).perform(click());onView(withText(R.string.ai_accept)).perform(click());
        send();assertEquals(1,repo.sends);
    }
    @Test public void menuSwapDoesNotGenerateAgainAndAddNeedsConfirmation(){
        launch();onView(withText(R.string.ai_tab_menu)).perform(click());onView(withId(R.id.btnMenuCreate)).perform(scrollTo(),click());
        assertEquals(1,repo.generations);assertEquals(0,repo.adds);
        onView(withText(R.string.ai_swap)).perform(scrollTo(),click());assertEquals(1,repo.swaps);assertEquals(1,repo.generations);
        onView(withText(R.string.ai_add_diary)).perform(scrollTo(),click());assertEquals(0,repo.adds);
        onView(withId(android.R.id.button1)).perform(click());assertEquals(1,repo.adds);
    }
    @Test public void insightsUseClassificationAndRefreshFlag(){
        launch();onView(withText(R.string.ai_tab_insights)).perform(click());
        onView(withId(R.id.tvInsightClass)).check(matches(withText("◉ thấp hơn mục tiêu")));
        onView(withId(R.id.btnInsightRefresh)).check(matches(not(isEnabled())));
    }
    @Test public void revokeAndClearHistory(){
        launch();send();respond("normal");onView(withText(R.string.ai_tab_settings)).perform(click());
        onView(withId(R.id.btnSettingsClear)).perform(scrollTo(),click());onView(withId(android.R.id.button1)).perform(click());assertEquals(1,repo.clears);
        onView(withId(R.id.btnConsentRevoke)).perform(scrollTo(),click());onView(withId(android.R.id.button1)).perform(click());assertFalse(repo.consent.accepted);
    }
    @Test public void consentWithdrawnElsewhereReloadsGate(){
        launch();send();repo.consent.accepted=false;
        inst.runOnMainSync(()->repo.chatCb.onResult(Resource.error(new ApiError(ApiError.Kind.HTTP,403,"AI_CONSENT_REQUIRED","x"))));
        onView(withId(R.id.btnAiConsent)).check(matches(isDisplayed()));onView(withId(R.id.btnSend)).check(matches(not(isEnabled())));
    }
    static class Fake extends AssistantRepository {
        Consent consent=new Consent();List<Message> rows=new ArrayList<>();MenuPlan plan;ChatIn sent;
        ApiCall.Listener<ChatReply> chatCb;int sends,generations,swaps,adds,clears;
        Fake(){super(null);consent.accepted=true;consent.version="test";consent.required_version="test";consent.accepted_at="2026-10-13";consent.policy_text="Chính sách thử nghiệm; không gửi dữ liệu ra ngoài.";}
        @Override public void consent(ApiCall.Listener<Consent> cb){cb.onResult(Resource.success(consent));}
        @Override public void accept(String v,ApiCall.Listener<Consent> cb){consent.accepted=true;cb.onResult(Resource.success(consent));}
        @Override public void revoke(ApiCall.Listener<Consent> cb){consent.accepted=false;cb.onResult(Resource.success(consent));}
        @Override public void history(Long before,ApiCall.Listener<History> cb){History h=new History();h.enabled=true;h.max_chars=1000;h.remaining=30;h.limit=30;h.messages=new ArrayList<>(rows);cb.onResult(Resource.success(h));}
        @Override public void send(ChatIn body,ApiCall.Listener<ChatReply> cb){sends++;sent=body;chatCb=cb;}
        ChatReply reply(String mode){ChatReply r=new ChatReply();r.limit=30;r.remaining=29;r.safety_mode=mode;
            r.user_message=new Message();r.user_message.id=1;r.user_message.role="user";r.user_message.content=sent.message;r.user_message.safety_mode=mode;
            r.reply=new Message();r.reply.id=2;r.reply.role="assistant";r.reply.content="Câu trả lời mẫu từ backend.";r.reply.safety_mode=mode;
            if(mode.equals("crisis")){r.support=new Support();r.support.group="adult";SupportLine l=new SupportLine();l.name="Cấp cứu";l.number="115";r.support.lines.add(l);r.reply.support=r.support;}
            rows=Arrays.asList(r.user_message,r.reply);return r;}
        @Override public void clear(ApiCall.Listener<Void> cb){clears++;rows=new ArrayList<>();cb.onResult(Resource.success(null));}
        @Override public void menus(ApiCall.Listener<List<MenuSummary>> cb){cb.onResult(Resource.success(new ArrayList<>()));}
        @Override public void suggest(MenuIn body,ApiCall.Listener<MenuPlan> cb){generations++;plan=new MenuPlan();plan.id=7;plan.days_count=1;plan.target=new Totals();plan.target.kcal=1600;
            MenuDay day=new MenuDay();day.day_index=1;day.date=DateUtils.toApi(DateUtils.today());day.totals=new Totals();day.totals.kcal=400;day.kcal_diff_pct=-75;
            MenuMeal meal=new MenuMeal();meal.meal_type="breakfast";meal.label="Bữa sáng";meal.totals=day.totals;
            com.example.nutrisnap.data.model.AssistantModels.MenuItem food=new com.example.nutrisnap.data.model.AssistantModels.MenuItem();food.food_id=1;food.name="Phở bò";food.grams=500;food.kcal=400;
            meal.items.add(food);day.meals.add(meal);plan.days.add(day);cb.onResult(Resource.success(plan));}
        @Override public void swap(long id,SwapIn body,ApiCall.Listener<MenuPlan> cb){swaps++;cb.onResult(Resource.success(plan));}
        @Override public void menu(long id,ApiCall.Listener<MenuPlan> cb){cb.onResult(Resource.success(plan));}
        @Override public void add(long id,DiaryIn body,ApiCall.Listener<MealOut> cb){adds++;com.google.gson.JsonObject a=new com.google.gson.JsonObject();a.addProperty("day_index",body.day_index);a.addProperty("meal_type",body.meal_type);plan.added.add(a);cb.onResult(Resource.success(new MealOut()));}
        @Override public void insight(boolean week,boolean refresh,ApiCall.Listener<Insight> cb){Insight i=new Insight();i.period_start="2026-10-13";i.period_end=i.period_start;i.status="ok";i.data=new com.google.gson.JsonObject();i.data.addProperty("danh_gia_calo","thấp hơn mục tiêu");i.good.add("Bạn ghi nhật ký đều.");i.suggestion="Giữ đủ các bữa chính.";cb.onResult(Resource.success(i));}
        @Override public void checkInsight(boolean week,ApiCall.Listener<Insight> cb){insight(week,false,cb);}
    }
}
