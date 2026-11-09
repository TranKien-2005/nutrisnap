package com.example.nutrisnap;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.View;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.nutrisnap.data.model.MealModels.*;
import com.example.nutrisnap.data.model.ProfileModels.*;
import com.example.nutrisnap.data.model.StatsModels.*;
import com.example.nutrisnap.data.remote.*;
import com.example.nutrisnap.data.remote.admin.*;
import com.example.nutrisnap.data.repository.*;
import com.example.nutrisnap.ui.main.MainShellActivity;
import com.example.nutrisnap.ui.stats.StatsActivity;
import com.example.nutrisnap.ui.meal.RecognizeResultActivity;
import com.example.nutrisnap.ui.assistant.AssistantActivity;
import com.example.nutrisnap.ui.community.ComposePostActivity;
import com.example.nutrisnap.utils.DateUtils;
import com.example.nutrisnap.utils.Resource;
import com.google.gson.JsonObject;
import org.junit.*;
import java.io.*;
import java.time.LocalDate;
import java.util.*;
import retrofit2.Call;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.hamcrest.Matchers.not;

/** Uses real activities and offline repositories; no production accounts, API or AI calls. */
public class AppRefreshTest {
    private Context context;
    private MealRepository oldMeals;
    private FoodRepository oldFoods;
    private StatsRepository oldStats;
    private ProfileRepository oldProfile;
    private AssistantRepository oldAssistant;
    private AccountRepository oldAccount;
    private AdminRepository oldAdmin;
    private CommunityRepository oldCommunity;
    private int previousNight;

    private static <T> void later(ApiCall.Listener<T> cb, T data) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> cb.onResult(Resource.success(data)));
    }
    private static Nutrients nutrients(double kcal, double protein, double carb, double fat) {
        Nutrients n = new Nutrients(); n.kcal=kcal; n.protein=protein; n.carb=carb; n.fat=fat; return n;
    }
    private static GoalTargets goal() {
        GoalTargets g = new GoalTargets(); g.kcal=1900; g.protein=110.0; g.carb=220.0; g.fat=60.0; g.waterMl=2200; return g;
    }
    private static MealOut meal() {
        MealOut m=new MealOut(); m.id=701; m.mealType="lunch"; m.source="manual";
        m.eatenAt=DateUtils.today().atTime(12,15).atZone(DateUtils.VN).toOffsetDateTime().toString();
        m.totalKcal=520; m.totalProtein=32; m.totalCarb=58; m.totalFat=17;
        MealItemOut i=new MealItemOut(); i.id=1; i.nameSnapshot="Cơm gạo lứt, ức gà và rau xanh";
        i.grams=350; i.kcal=520; i.protein=32; i.carb=58; i.fat=17;
        i.kcal100g=148.6; i.protein100g=9.1; i.carb100g=16.6; i.fat100g=4.9;
        m.items=Collections.singletonList(i); return m;
    }

    @Before public void prepare() {
        context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        oldMeals=ServiceLocator.meals(); oldFoods=ServiceLocator.foods(); oldStats=ServiceLocator.stats();
        oldProfile=ServiceLocator.profile(); oldAssistant=ServiceLocator.assistant(); oldAccount=ServiceLocator.account();
        oldAdmin=ServiceLocator.admin(); oldCommunity=ServiceLocator.community(); previousNight=AppCompatDelegate.getDefaultNightMode();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            ServiceLocator.setForTest(new MealRepository(null) {
                @Override public Call<DailyStats> dailyStats(String date, ApiCall.Listener<DailyStats> cb) {
                    DailyStats d=new DailyStats(); d.date=date; d.goal=goal(); d.consumed=nutrients(860,52,98,26);
                    d.remaining=nutrients(1040,58,122,34); d.over=nutrients(0,0,0,0); d.kcalPercent=45.3;
                    d.mealCount=2; d.waterMl=1200; d.byMealType=new HashMap<>(); later(cb,d); return null;
                }
                @Override public Call<MealListResponse> mealsOfDay(String date, ApiCall.Listener<MealListResponse> cb) {
                    MealOut breakfast=meal(); breakfast.id=702; breakfast.mealType="breakfast";
                    breakfast.eatenAt=DateUtils.today().atTime(8,0).atZone(DateUtils.VN).toOffsetDateTime().toString();
                    breakfast.totalKcal=340; breakfast.totalProtein=20; breakfast.totalCarb=40; breakfast.totalFat=9;
                    breakfast.items.get(0).nameSnapshot="Yến mạch, sữa chua và chuối";
                    breakfast.items.get(0).grams=220; breakfast.items.get(0).kcal=340;
                    MealListResponse r=new MealListResponse(); r.date=date; r.total=2; r.meals=Arrays.asList(breakfast,meal());
                    r.totals=nutrients(860,52,98,26); later(cb,r); return null;
                }
            }, oldFoods);
            ServiceLocator.setStatsForTest(new StatsRepository(null) {
                @Override public Call<RangeResponse> range(String from, String to, ApiCall.Listener<RangeResponse> cb) {
                    RangeResponse r=new RangeResponse(); r.days=new ArrayList<>(); r.fromDate=from; r.toDate=to;
                    for(LocalDate d=LocalDate.parse(from); !d.isAfter(LocalDate.parse(to)); d=d.plusDays(1)) {
                        DayStat day=new DayStat(); day.date=d.toString(); day.goal=goal(); day.logged=d.getDayOfMonth()%4!=0;
                        day.kcal=day.logged?(d.getDayOfMonth()%4==1?1600:d.getDayOfMonth()%4==2?1850:1960):0;
                        day.protein=94; day.carb=185; day.fat=52;
                        day.mealCount=day.logged?3:0; day.waterMl=1800;
                        day.status=day.logged?(d.getDayOfMonth()%4==1?"under":"on_target"):"not_logged"; r.days.add(day);
                    }
                    later(cb,r); return null;
                }
                @Override public Call<SummaryResponse> summary(String from,String to,ApiCall.Listener<SummaryResponse> cb) {
                    SummaryResponse s=new SummaryResponse(); s.daysTotal=7; s.daysLogged=5; s.daysNotLogged=2; s.daysWithGoal=5;
                    s.daysOnTarget=3; s.daysUnder=2; s.averageGoalKcal=1900.0; s.tolerancePct=10;
                    s.averagePerLoggedDay=nutrients(1780,94,185,52); s.totals=nutrients(8900,470,925,260);
                    s.macroEnergyPct=new MacroPct(); s.macroEnergyPct.protein=25; s.macroEnergyPct.carb=45; s.macroEnergyPct.fat=30;
                    s.topFoods=Collections.emptyList(); later(cb,s); return null;
                }
                @Override public Call<WeightRange> weightRange(String f,String t,ApiCall.Listener<WeightRange> cb) {
                    WeightRange r=new WeightRange(); r.days=Collections.emptyList(); r.entries=Collections.emptyList(); later(cb,r); return null;
                }
            });
            ServiceLocator.setAssistantForTest(new AssistantScreensTest.Fake(),new ProfileRepository(null) {
                @Override public void getMe(ApiCall.Listener<MeResponse> cb) {
                    MeResponse m=new MeResponse(); m.email="minhanh@example.test"; m.profileCompleted=true; m.profile=new Profile();
                    m.profile.displayName="Minh Anh"; m.profile.heightCm=165.0; m.profile.weightKg=58.0;
                    m.profile.dietType="Bình thường"; m.profile.allergies=Collections.emptyList(); m.profile.healthFlags=Collections.emptyList();
                    m.goal=new Goal(); m.goal.goalType="maintain"; m.goal.dailyKcal=1900; m.goal.waterMl=2200;
                    m.goal.proteinG=110.0; m.goal.carbG=220.0; m.goal.fatG=60.0; later(cb,m);
                }
            });
            ServiceLocator.setAccountForTest(new AccountRepository(null) {
                @Override public void streak(ApiCall.Listener<JsonObject> cb) { }
                @Override public void notifications(ApiCall.Listener<JsonObject> cb) { }
            });
            ServiceLocator.setAdminForTest(new AdminRepository(null) {
                @Override public void me(ApiCall.Listener<AdminModels.Access> cb) {
                    cb.onResult(Resource.error(new ApiError(ApiError.Kind.HTTP,403,"FORBIDDEN","User fixture")));
                }
            });
            ServiceLocator.setCommunityForTest(new CommunityUserFlowsTest.Fixture());
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
        });
    }
    @After public void restore() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            ServiceLocator.setForTest(oldMeals,oldFoods); ServiceLocator.setStatsForTest(oldStats);
            ServiceLocator.setAssistantForTest(oldAssistant,oldProfile); ServiceLocator.setAccountForTest(oldAccount);
            ServiceLocator.setAdminForTest(oldAdmin); ServiceLocator.setCommunityForTest(oldCommunity);
            AppCompatDelegate.setDefaultNightMode(previousNight);
        });
    }
    private void capture(String name) throws Exception {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        File folder=new File(context.getExternalFilesDir(null),"app-refresh"); folder.mkdirs();
        Bitmap b=InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        try(FileOutputStream f=new FileOutputStream(new File(folder,name+".png"))) { b.compress(Bitmap.CompressFormat.PNG,100,f); }
    }
    @Test public void mainScreensAndStatisticsDetails() throws Exception {
        try(ActivityScenario<MainShellActivity> s=ActivityScenario.launch(MainShellActivity.class)) {
            onView(withId(R.id.tvKcalRemaining)).check(matches(withText("1.040"))); capture("01-home");
            onView(withId(R.id.nav_diary)).perform(click()); onView(withId(R.id.tvDayTotal)).check(matches(isDisplayed())); capture("02-diary");
            onView(withId(R.id.nav_profile)).perform(click()); onView(withId(R.id.tvMeName)).check(matches(withText("Minh Anh"))); capture("03-profile");
            onView(withId(R.id.btnMeStats)).perform(click());
            onView(withId(R.id.btnChartDetails)).perform(scrollTo(),click());
            onView(withId(R.id.tvKcalNote)).perform(scrollTo()).check(matches(isDisplayed()));
            onView(withId(R.id.btnChartDetails)).perform(scrollTo(),click());
            onView(withId(R.id.tvKcalNote)).check(matches(not(isDisplayed())));
            androidx.test.espresso.Espresso.pressBack();
        }
        try(ActivityScenario<StatsActivity> s=ActivityScenario.launch(StatsActivity.class)) {
            onView(withId(R.id.chartKcal)).check(matches(isDisplayed())); capture("04-stats");
        }
        try(ActivityScenario<RecognizeResultActivity> s=ActivityScenario.launch(RecognizeResultActivity.editIntent(context,meal()))) {
            onView(withId(R.id.btnSaveMeal)).check(matches(isDisplayed())); capture("05-meal");
        }
        try(ActivityScenario<ComposePostActivity> s=ActivityScenario.launch(ComposePostActivity.create(context,null))) {
            onView(withId(R.id.cpSubmit)).check(matches(isDisplayed())); capture("06-compose");
        }
        try(ActivityScenario<AssistantActivity> s=ActivityScenario.launch(AssistantActivity.class)) {
            onView(withText(R.string.ai_tab_menu)).perform(click()); capture("07-ai-menu");
            onView(withText(R.string.ai_tab_insights)).perform(click()); capture("08-ai-insights");
        }
    }
    @Test public void darkHomeAndMeal() throws Exception {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES));
        try(ActivityScenario<MainShellActivity> s=ActivityScenario.launch(MainShellActivity.class)) {
            onView(withId(R.id.tvKcalRemaining)).check(matches(isDisplayed())); capture("09-home-dark");
        }
        try(ActivityScenario<RecognizeResultActivity> s=ActivityScenario.launch(RecognizeResultActivity.editIntent(context,meal()))) {
            onView(withId(R.id.btnSaveMeal)).check(matches(isDisplayed())); capture("10-meal-dark");
        }
    }
    @Test public void compactHomeAndCompose() throws Exception {
        try(ActivityScenario<MainShellActivity> s=ActivityScenario.launch(MainShellActivity.class)) {
            onView(withId(R.id.tvKcalRemaining)).check(matches(isDisplayed()));
            onView(withId(R.id.nav_diary)).check(matches(isDisplayed()));
            capture("11-home-compact");
        }
        try(ActivityScenario<ComposePostActivity> s=ActivityScenario.launch(ComposePostActivity.create(context,null))) {
            onView(withId(R.id.cpSubmit)).check(matches(isDisplayed()));
            onView(withId(R.id.cpContent)).perform(scrollTo()).check(matches(isDisplayed()));
            capture("12-compose-compact");
        }
    }
}
