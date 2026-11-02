package com.example.nutrisnap;

import android.app.Instrumentation;
import android.content.Intent;
import android.view.WindowManager;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.nutrisnap.data.model.TokenResponse;
import com.example.nutrisnap.data.remote.*;
import com.example.nutrisnap.data.remote.admin.*;
import com.example.nutrisnap.ui.admin.*;
import com.example.nutrisnap.ui.main.MainShellActivity;
import com.example.nutrisnap.utils.Resource;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.gson.*;
import org.junit.*;
import org.junit.runner.RunWith;
import java.lang.reflect.Proxy;
import java.util.*;
import retrofit2.Call;
import static androidx.test.espresso.Espresso.*;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.assertion.ViewAssertions.*;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.junit.Assert.*;

/** UI tổng hợp, tách khỏi kiểm thử 5 tài khoản Supabase thật trong check_gd9b_http.py. */
@RunWith(AndroidJUnit4.class)
public class AdminScreensTest {
    @org.junit.Rule public final AppLocaleRule locale = new AppLocaleRule("vi");
    private Instrumentation inst;
    private AdminRepository old;
    private Fake repository;
    private ActivityScenario<AdminActivity> screen;
    private final List<Instrumentation.ActivityMonitor> monitors=new ArrayList<>();
    private static class Capture {
        String method;
        String section;
        int writes, resets;
        final AdminApi api=(AdminApi)Proxy.newProxyInstance(AdminApi.class.getClassLoader(),new Class[]{AdminApi.class},(p,m,args) -> {
            method=m.getName(); if(method.equals("list")) section=String.valueOf(args[0]);
            if(method.equals("changeUser")) writes++; if(method.equals("resetPassword")) resets++; return null;
        });
    }
    private static class Fake extends AdminRepository {
        final Capture capture;
        String role="super_admin";
        boolean deny;
        Fake() { this(new Capture()); }
        Fake(Capture c) { super(c.api); capture=c; }
        @Override public void me(ApiCall.Listener<AdminModels.Access> cb) {
            if(role.equals("user")) { cb.onResult(Resource.error(new ApiError(ApiError.Kind.HTTP,403,"PERMISSION_DENIED","Không có quyền"))); return; }
            AdminModels.Access a=new AdminModels.Access(); a.role=role;
            if(role.equals("support")) a.permissions=Arrays.asList("admin.me","stats.read","users.read","users.lock","users.reset_password");
            else if(role.equals("content_admin")) a.permissions=Arrays.asList("admin.me","stats.read","foods.read","foods.write","foods.import");
            else a.permissions=Arrays.asList("admin.me","stats.read","foods.read","foods.write","foods.import","users.read","users.lock","users.reset_password","users.role","audit.read");
            cb.onResult(Resource.success(a));
        }
        @Override @SuppressWarnings("unchecked") public <T> void execute(Call<T> call,ApiCall.Listener<T> cb) {
            if(deny) { cb.onResult(Resource.error(new ApiError(ApiError.Kind.HTTP,403,"PERMISSION_DENIED","Không đủ quyền"))); return; }
            String value=capture.method.equals("overview") ? "{total_users:5,new_users:2,scans:3,successful_scans:2,success_rate:0.6667,ai_today:{used:3,budget:450},daily:[{day:'2026-10-26',scans:3}],top_foods:[]}"
                    : "{items:[{id:1,name_vi:'<b>Món thử</b>',code:'mon-thu',status:'approved'}],total:1}";
            String user="{id:'00000000-0000-4000-8000-000000000001',display_name:'Fixture User',email:'fixture@nutrisnap.test',role:'user',is_locked:false,created_at:'2026-10-26'}";
            if(capture.method.equals("list") && "users".equals(capture.section)) value="{items:["+user+"],total:1}";
            if(capture.method.equals("user")) value=user;
            if(capture.method.equals("changeUser") || capture.method.equals("resetPassword")) value="{ok:true}";
            cb.onResult(Resource.success((T)JsonParser.parseString(value).getAsJsonObject()));
        }
    }
    @Before public void before() {
        inst=InstrumentationRegistry.getInstrumentation(); old=ServiceLocator.admin(); repository=new Fake();
        inst.runOnMainSync(() -> {
            ServiceLocator.setAdminForTest(repository);
            TokenResponse token=new TokenResponse(); token.accessToken="synthetic-ui-fixture"; token.refreshToken="synthetic-ui-fixture"; token.expiresIn=600;
            ServiceLocator.session().saveSession(token); AdminMemory.loginVerified=true; AdminMemory.lastInteraction=0;
        });
    }
    @After public void after() {
        if(screen!=null) screen.close(); for(Instrumentation.ActivityMonitor m:monitors) inst.removeMonitor(m);
        inst.runOnMainSync(() -> { ServiceLocator.session().clear(); ServiceLocator.setAdminForTest(old); });
    }
    private void launch() { screen=ActivityScenario.launch(AdminActivity.class); }
    private Instrumentation.ActivityMonitor block(Class<?> target) {
        Instrumentation.ActivityMonitor m=inst.addMonitor(target.getName(),new Instrumentation.ActivityResult(0,null),true); monitors.add(m); return m;
    }
    /** Nhãn các tab đang có trên Bottom Navigation, theo thứ tự hiển thị. */
    private List<String> tabs() {
        List<String> labels=new ArrayList<>();
        screen.onActivity(a -> {
            android.view.Menu menu=((BottomNavigationView)a.findViewById(R.id.adminNav)).getMenu();
            for(int i=0;i<menu.size();i++) labels.add(menu.getItem(i).getTitle().toString());
        });
        return labels;
    }
    private int selectedTab() {
        int[] id=new int[1]; screen.onActivity(a -> id[0]=((BottomNavigationView)a.findViewById(R.id.adminNav)).getSelectedItemId()); return id[0];
    }
    @Test public void superAdminMenuSecureFlagAndRotation() {
        launch(); onView(withId(R.id.adminNav)).check(matches(isDisplayed()));
        assertEquals(Arrays.asList("Tổng quan","Món ăn","Người dùng","Nhật ký"),tabs());
        screen.onActivity(a -> assertTrue((a.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE)!=0));
        onView(withId(R.id.admin_nav_users)).perform(TapActions.tap());
        onView(withText("Fixture User")).check(matches(isDisplayed()));
        screen.recreate();
        // Xoay/tạo lại: vẫn đúng tab đang chọn và vẫn qua bước kiểm tra quyền mới hiện nội dung.
        assertEquals(Arrays.asList("Tổng quan","Món ăn","Người dùng","Nhật ký"),tabs());
        assertEquals(R.id.admin_nav_users,selectedTab());
        onView(withText("Fixture User")).check(matches(isDisplayed()));
        screen.onActivity(a -> assertTrue((a.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE)!=0));
    }
    @Test public void contentMenuAndHtmlIsLiteral() {
        repository.role="content_admin"; launch();
        assertEquals(Arrays.asList("Tổng quan","Món ăn"),tabs());
        onView(withId(R.id.admin_nav_users)).check(doesNotExist()); onView(withId(R.id.admin_nav_audit)).check(doesNotExist());
        onView(withId(R.id.admin_nav_foods)).perform(TapActions.tap());
        onView(withText("<b>Món thử</b>")).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText("mon-thu")).check(matches(isDisplayed())); onView(org.hamcrest.Matchers.allOf(withText("Đã duyệt"), isDescendantOfA(withId(R.id.adminBody)))).check(matches(isDisplayed()));
        onView(withText("Thêm món")).check(matches(isDisplayed())); onView(withText("Nhập CSV")).check(matches(isDisplayed()));
    }
    @Test public void supportMenuHasNoFoodOrAudit() {
        repository.role="support"; launch(); onView(withId(R.id.adminNav)).check(matches(isDisplayed()));
        assertEquals(Arrays.asList("Tổng quan","Người dùng"),tabs());
        onView(withId(R.id.admin_nav_foods)).check(doesNotExist()); onView(withId(R.id.admin_nav_audit)).check(doesNotExist());
        onView(withId(R.id.admin_nav_users)).perform(TapActions.tap());
        onView(withText("Fixture User")).perform(click());
        // support khóa được tài khoản user thường nhưng không có quyền đổi vai trò.
        onView(withText("Khóa tài khoản")).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText("Đổi vai trò")).check(doesNotExist());
    }
    @Test public void firstOrdinaryUserCannotEnter() {
        repository.role="user"; Instrumentation.ActivityMonitor monitor=block(MainShellActivity.class); launch(); inst.waitForIdleSync(); assertEquals(1,monitor.getHits());
    }
    @Test public void secondOrdinaryUserCannotEnter() {
        repository.role="user"; Instrumentation.ActivityMonitor monitor=block(MainShellActivity.class); launch(); inst.waitForIdleSync(); assertEquals(1,monitor.getHits());
    }
    @Test public void api403ReturnsToUserAndClearsAdminMemory() {
        Instrumentation.ActivityMonitor monitor=block(MainShellActivity.class); repository.deny=true;
        launch(); inst.waitForIdleSync(); assertEquals(1,monitor.getHits()); assertFalse(AdminMemory.loginVerified);
    }
    @Test public void lockDialogRequiresReasonBeforeWriting() {
        launch(); onView(withId(R.id.admin_nav_users)).perform(TapActions.tap());
        onView(withText("Fixture User")).perform(scrollTo(),click());
        onView(withText("Khóa tài khoản")).perform(scrollTo(),click());
        onView(withText("Xác nhận")).perform(click()); assertEquals(0,repository.capture.writes);
        onView(withText("Nhập lý do 5–500 ký tự")).check(matches(isDisplayed()));
        onView(withHint("Lý do bắt buộc (5–500 ký tự)")).perform(replaceText("Khóa tài khoản fixture để kiểm thử"),androidx.test.espresso.action.ViewActions.closeSoftKeyboard());
        onView(withText("Xác nhận")).perform(click()); assertEquals(1,repository.capture.writes);
    }
    @Test public void resetEmailNeedsReasonAndUsesResetEndpoint() {
        repository.role="support"; launch(); onView(withId(R.id.admin_nav_users)).perform(TapActions.tap());
        onView(withText("Fixture User")).perform(scrollTo(),click());
        onView(withText("Gửi email đặt lại mật khẩu")).perform(scrollTo(),click());
        onView(withText("Xác nhận")).perform(click()); assertEquals(0,repository.capture.resets);
        onView(withHint("Lý do bắt buộc (5–500 ký tự)")).perform(replaceText("Người dùng yêu cầu hỗ trợ đổi mật khẩu"),androidx.test.espresso.action.ViewActions.closeSoftKeyboard());
        onView(withText("Xác nhận")).perform(click());
        assertEquals(1,repository.capture.resets); assertEquals(0,repository.capture.writes);
    }
}
