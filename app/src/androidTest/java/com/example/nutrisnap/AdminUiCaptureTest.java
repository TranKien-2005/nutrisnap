package com.example.nutrisnap;

import android.content.Intent;
import android.graphics.*;
import android.view.View;
import androidx.lifecycle.ViewModelProvider;
import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.nutrisnap.data.model.TokenResponse;
import com.example.nutrisnap.data.remote.*;
import com.example.nutrisnap.data.remote.admin.*;
import com.example.nutrisnap.ui.admin.*;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.admin.AdminListViewModel;
import com.google.gson.*;
import org.hamcrest.Matcher;
import org.junit.*;
import org.junit.runner.RunWith;
import java.io.*;
import java.lang.reflect.Proxy;
import java.util.*;
import retrofit2.Call;
import static androidx.test.espresso.Espresso.*;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.*;

/** TẠM: vẽ cây view của chính app (dữ liệu giả) ra PNG để soát giao diện. Không tắt FLAG_SECURE. */
@RunWith(AndroidJUnit4.class)
public class AdminUiCaptureTest {
    static String method, section;
    static final AdminApi API = (AdminApi) Proxy.newProxyInstance(AdminApi.class.getClassLoader(), new Class[]{AdminApi.class}, (p, m, a) -> {
        method = m.getName(); if (method.equals("list")) section = String.valueOf(a[0]); return null;
    });
    static class Fake extends AdminRepository {
        String role;
        Fake(String role) { super(API); this.role = role; }
        @Override public void me(ApiCall.Listener<AdminModels.Access> cb) {
            AdminModels.Access a = new AdminModels.Access(); a.role = role;
            if (role.equals("support")) a.permissions = Arrays.asList("admin.me","stats.read","users.read","users.lock");
            else if (role.equals("content_admin")) a.permissions = Arrays.asList("admin.me","stats.read","foods.read","foods.write","foods.import");
            else a.permissions = Arrays.asList("admin.me","stats.read","foods.read","foods.write","foods.import","users.read","users.lock","users.role","audit.read");
            cb.onResult(Resource.success(a));
        }
        @Override @SuppressWarnings("unchecked") public <T> void execute(Call<T> call, ApiCall.Listener<T> cb) {
            String v;
            switch (method) {
                case "overview": v = "{total_users:1284,new_users:57,scans:913,successful_scans:842,success_rate:0.9222,ai_today:{used:381,budget:450},"
                        + "daily:[{day:'2026-10-22',scans:118},{day:'2026-10-23',scans:131},{day:'2026-10-24',scans:96},{day:'2026-10-25',scans:142},"
                        + "{day:'2026-10-26',scans:155},{day:'2026-10-27',scans:139},{day:'2026-10-28',scans:132}],"
                        + "top_foods:[{name:'Phở bò',n:64},{name:'Cơm tấm sườn',n:51},{name:'Bánh mì thịt',n:47}]}"; break;
                case "preview": v = "{can_commit:true,preview_token:'fixture',expires_in:900,rows:["
                        + "{line:2,code:'bun-cha',action:'add',errors:[],warnings:[],duplicates:[]},"
                        + "{line:3,code:'pho-bo',action:'update',errors:[],warnings:['Kcal lệch 18% so với macro'],duplicates:['pho-bo-tai']},"
                        + "{line:4,code:'goi-cuon',action:'add',errors:[],warnings:[],duplicates:[]}]}"; break;
                case "user": v = "{id:'7f3c2a10-4b1e-4c55-9d1a-0e8f6b2c9a11',display_name:'Nguyễn Thị Lan',email:'lan.nguyen@example.test',role:'user',is_locked:false,created_at:'2026-09-14T09:12:00+07:00'}"; break;
                case "food": v = "{id:12,code:'pho-bo',name_vi:'Phở bò',name_en:'Beef pho',category:'mon-nuoc',food_kind:'dish',kcal_100g:110,protein_100g:7.5,carb_100g:14,"
                        + "fat_100g:2.6,fiber_100g:0.6,sodium_mg_100g:380,default_serving_g:500,serving_label:'1 tô',source:'VN_FCT',source_ref:'Bảng thành phần thực phẩm VN 2017',"
                        + "needs_verification:false,ingredient_tags:['meat','gluten'],status:'approved',is_deleted:false,aliases:[{id:1,alias:'pho bo'},{id:2,alias:'phở tái'}]}"; break;
                default:
                    if ("audit-logs".equals(section)) v = "{total:3,items:[{id:3,created_at:'2026-10-28T08:40:00+07:00',action:'food.update',actor_id:'2b9e1c44-0a7d-4f1e-8c3b-5d6e7f8a9b0c',entity:'food',entity_id:'12',before:{status:'pending',kcal_100g:105},after:{status:'approved',kcal_100g:110}},"
                            + "{id:2,created_at:'2026-10-27T21:05:00+07:00',action:'user.lock',actor_id:'2b9e1c44-0a7d-4f1e-8c3b-5d6e7f8a9b0c',entity:'user',entity_id:'7f3c2a10',before:{is_locked:false},after:{is_locked:true}},"
                            + "{id:1,created_at:'2026-10-27T10:00:00+07:00',action:'foods.import',actor_id:'2b9e1c44-0a7d-4f1e-8c3b-5d6e7f8a9b0c',entity:'food',entity_id:null,before:null,after:null}]}";
                    else if ("users".equals(section)) v = "{total:42,items:[{id:'u1',display_name:'Nguyễn Thị Lan',email:'lan.nguyen@example.test',role:'user',is_locked:false},"
                            + "{id:'u2',display_name:'Trần Minh Khoa',email:'khoa.tran@example.test',role:'content_admin',is_locked:false},"
                            + "{id:'u3',display_name:'Lê Hoàng',email:'hoang.le@example.test',role:'user',is_locked:true}]}";
                    else v = "{total:64,items:[{id:12,name_vi:'Phở bò',code:'pho-bo',status:'approved'},{id:13,name_vi:'Bún chả Hà Nội',code:'bun-cha-ha-noi',status:'pending'},"
                            + "{id:14,name_vi:'Gỏi cuốn tôm thịt',code:'goi-cuon',status:'rejected'},{id:15,name_vi:'Cơm tấm sườn bì chả',code:'com-tam-suon',status:'approved'}]}";
            }
            cb.onResult(Resource.success((T) JsonParser.parseString(v).getAsJsonObject()));
        }
    }
    static File dir() {
        File d = new File(InstrumentationRegistry.getInstrumentation().getTargetContext().getExternalFilesDir(null), "admin-ui");
        d.mkdirs(); return d;
    }
    static ViewAction capture(String name) {
        return new ViewAction() {
            public Matcher<View> getConstraints() { return isRoot(); }
            public String getDescription() { return "capture " + name; }
            public void perform(UiController ui, View view) {
                ui.loopMainThreadUntilIdle();
                Bitmap b = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(b); c.drawColor(Color.DKGRAY); view.draw(c);
                try (FileOutputStream out = new FileOutputStream(new File(dir(), name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
                catch (IOException e) { throw new RuntimeException(e); }
            }
        };
    }
    static void shot(String name) { onView(isRoot()).perform(capture(name)); }
    static void dialogShot(String name) { onView(isRoot()).inRoot(isDialog()).perform(capture(name)); }
    @Before public void before() {
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("adminCapture")));
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            TokenResponse t = new TokenResponse(); t.accessToken = "synthetic"; t.refreshToken = "synthetic"; t.expiresIn = 600;
            ServiceLocator.session().saveSession(t); AdminMemory.loginVerified = true; AdminMemory.lastInteraction = 0;
        });
    }
    @After public void after() { InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> ServiceLocator.session().clear()); }
    private ActivityScenario<AdminActivity> launch(String role) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> ServiceLocator.setAdminForTest(new Fake(role)));
        return ActivityScenario.launch(AdminActivity.class);
    }
    private static String suffix() { return InstrumentationRegistry.getArguments().getString("suffix", ""); }
    @Test public void superAdmin() {
        String s = suffix();
        try (ActivityScenario<AdminActivity> sc = launch("super_admin")) {
            shot("super_01_dashboard" + s);
            onView(withId(R.id.admin_nav_foods)).perform(click()); shot("super_02_foods" + s);
            onView(withId(R.id.adminFilterToggle)).perform(click()); shot("super_03_foods_filters" + s);
            onView(withId(R.id.adminFilterToggle)).perform(click());
            AdminListViewModel[] vm = new AdminListViewModel[1];
            sc.onActivity(a -> vm[0] = new ViewModelProvider(a).get(AdminListViewModel.class));
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> vm[0].csv("code\nx\n".getBytes()));
            shot("super_04_csv" + s);
            onView(withText("Nhập 3 dòng")).perform(scrollTo(), click()); dialogShot("super_05_csv_confirm" + s); Espresso.pressBack();
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> vm[0].clearPreview());
            onView(withId(R.id.admin_nav_users)).perform(click()); shot("super_06_users" + s);
            onView(withText("Nguyễn Thị Lan")).perform(click()); shot("super_07_user_detail" + s);
            onView(withText("Khóa tài khoản")).perform(scrollTo(), click()); dialogShot("super_08_lock_dialog" + s);
            onView(withText("Xác nhận")).perform(click()); dialogShot("super_09_lock_dialog_error" + s); Espresso.pressBack();
            onView(withId(R.id.admin_nav_audit)).perform(click()); shot("super_10_audit" + s);
            onView(withText("Xem thay đổi (2 trường)")).perform(click()); shot("super_11_audit_diff" + s);
        }
    }
    @Test public void contentAdmin() {
        String s = suffix();
        try (ActivityScenario<AdminActivity> sc = launch("content_admin")) {
            shot("content_01_dashboard" + s);
            onView(withId(R.id.admin_nav_foods)).perform(click()); shot("content_02_foods" + s);
        }
        Intent edit = new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(), FoodEditorActivity.class).putExtra("food_id", 12L);
        try (ActivityScenario<FoodEditorActivity> sc = ActivityScenario.launch(edit)) {
            shot("content_03_food_edit" + s);
            onView(withId(R.id.adminScroll)).perform(swipeUp(), swipeUp()); shot("content_04_food_edit_bottom" + s);
        }
        Intent create = new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(), FoodEditorActivity.class);
        try (ActivityScenario<FoodEditorActivity> sc = ActivityScenario.launch(create)) {
            onView(withId(R.id.adminSave)).perform(click()); shot("content_05_food_new_errors" + s);
        }
    }
    @Test public void support() {
        String s = suffix();
        try (ActivityScenario<AdminActivity> sc = launch("support")) {
            shot("support_01_dashboard" + s);
            onView(withId(R.id.admin_nav_users)).perform(click()); shot("support_02_users" + s);
            onView(withText("Trần Minh Khoa")).perform(click()); shot("support_03_admin_detail_readonly" + s);
        }
    }
    @Test public void mfa() throws Exception {
        String s = suffix();
        MfaRepository fake = new MfaRepository(null, true) {
            @Override public void verifiedFactor(ApiCall.Listener<String> l) { l.onResult(Resource.success("factor")); }
            @Override public void challenge(String f, ApiCall.Listener<Challenge> l) { l.onResult(Resource.success(new Challenge("c", System.currentTimeMillis()/1000 + 300))); }
            @Override public void verify(String f, String c, String code, ApiCall.Listener<TokenResponse> l) {
                l.onResult(Resource.error(new ApiError(ApiError.Kind.HTTP, 422, "INVALID_CODE", "Mã không đúng hoặc đã hết hạn. Nhập mã mới đang hiển thị.")));
            }
        };
        java.lang.reflect.Field field = ServiceLocator.class.getDeclaredField("mfaRepository"); field.setAccessible(true);
        Object old = field.get(null); field.set(null, fake);
        try (ActivityScenario<AdminMfaActivity> sc = ActivityScenario.launch(AdminMfaActivity.class)) {
            shot("mfa_01_ready" + s);
            onView(withId(R.id.mfaCode)).perform(replaceText("123456"), androidx.test.espresso.action.ViewActions.closeSoftKeyboard());
            onView(withId(R.id.mfaVerify)).perform(click()); shot("mfa_02_error" + s);
        } finally { field.set(null, old); }
    }
}
