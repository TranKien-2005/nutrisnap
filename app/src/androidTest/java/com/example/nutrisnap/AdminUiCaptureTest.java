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
    /** Ngôn ngữ chụp: -e lang en để soát bản tiếng Anh (mặc định vi). */
    @Rule public final AppLocaleRule locale = new AppLocaleRule(InstrumentationRegistry.getArguments().getString("lang", "vi"));
    static String method, section;
    /** data: có dữ liệu; empty: danh sách rỗng; error: lỗi máy chủ; loading: không bao giờ trả kết quả. */
    static String mode = "data";
    static String ticketStatus = "open";
    static final AdminApi API = (AdminApi) Proxy.newProxyInstance(AdminApi.class.getClassLoader(), new Class[]{AdminApi.class}, (p, m, a) -> {
        method = m.getName(); if (method.equals("list")) section = String.valueOf(a[0]); return null;
    });
    static class Fake extends AdminRepository {
        String role;
        Fake(String role) { super(API); this.role = role; }
        @Override public void me(ApiCall.Listener<AdminModels.Access> cb) {
            AdminModels.Access a = new AdminModels.Access(); a.role = role;
            // Khớp đúng ROLE_PERMISSIONS trong backend/app/services/admin_service.py: không mở rộng quyền để chụp.
            if (role.equals("support")) a.permissions = Arrays.asList("admin.me","stats.read","users.read","users.lock","users.reset_password","tickets.manage");
            else if (role.equals("content_admin")) a.permissions = Arrays.asList("admin.me","stats.read","foods.read","foods.write","foods.import","foods.export",
                    "suggestions.review","feedback.review","feedback.export");
            else a.permissions = Arrays.asList("admin.me","stats.read","users.read","users.lock","users.reset_password","users.role","foods.read","foods.write",
                    "foods.import","foods.export","audit.read","suggestions.review","feedback.review","feedback.export","ai.read","chat.reported",
                    "settings.write","reports.read","tickets.manage");
            cb.onResult(Resource.success(a));
        }
        @Override @SuppressWarnings("unchecked") public <T> void execute(Call<T> call, ApiCall.Listener<T> cb) {
            if (mode.equals("loading") && !method.equals("overview")) return;
            if (mode.equals("error") && !method.equals("overview")) {
                cb.onResult(Resource.error(new ApiError(ApiError.Kind.HTTP, 503, "UPSTREAM", "Máy chủ đang khởi động, thử lại sau ít phút."))); return;
            }
            String v;
            switch (mode.equals("empty") && !method.equals("overview") ? "empty" : method) {
                case "empty": v = "{total:0,items:[],values:{},periods:[],ai_quality:{items:0,edited:0},by_kind:[],errors:[],edit:{items:0,edited:0}}"; break;
                case "tickets": v = "{total:3,items:[{id:41,type:'bug',content:'Chụp ảnh xong bấm Lưu thì app báo lỗi mạng, dù wifi vẫn bình thường. Mình đã thử 3 lần.',status:'open',created_at:'2026-11-02T08:15:00+07:00',user_name:'Nguyễn Thị Lan',needs_reply:true},"
                        + "{id:38,type:'feedback',content:'Mong app có thêm món chay.',status:'open',created_at:'2026-11-01T19:40:00+07:00',user_name:'Lê Hoàng',needs_reply:false},"
                        + "{id:35,type:'bug',content:'Biểu đồ cân nặng không hiện ngày hôm qua.',status:'open',created_at:'2026-11-01T07:02:00+07:00',user_name:'Trần Minh Khoa',needs_reply:true}]}"; break;
                case "ticket": v = "{id:41,type:'bug',content:'Chụp ảnh xong bấm Lưu thì app báo lỗi mạng, dù wifi vẫn bình thường. Mình đã thử 3 lần.',status:'" + ticketStatus + "',"
                        + "created_at:'2026-11-02T08:15:00+07:00',resolved_at:" + (ticketStatus.equals("done") ? "'2026-11-02T10:00:00+07:00'" : "null") + ",user_name:'Nguyễn Thị Lan',"
                        + "messages:[{id:1,sender:'admin',content:'Chào bạn, bạn cho mình biết đang dùng phiên bản app nào nhé?',created_at:'2026-11-02T09:00:00+07:00'},"
                        + "{id:2,sender:'user',content:'Mình dùng bản 1.0, Android 14.',created_at:'2026-11-02T09:20:00+07:00'}]}"; break;
                case "suggestions": v = "{total:2,items:[{id:9,name_vi:'Bánh xèo miền Tây',kcal_100g:245,protein_100g:7.8,carb_100g:24,fat_100g:13,duplicates:[{id:3,code:'banh-xeo',name_vi:'Bánh xèo'}]},"
                        + "{id:10,name_vi:'Chè bưởi',kcal_100g:120,protein_100g:1.2,carb_100g:27,fat_100g:0.8,duplicates:[]}]}"; break;
                case "feedback": v = "{total:2,items:[{id:1,ai_label:'Bún bò Huế',correct_label:'Bún riêu',status:'pending',in_training:false,can_use_for_training:true,has_image:true,created_at:'2026-11-01T12:00:00+07:00'},"
                        + "{id:2,ai_label:'Cơm chiên',correct_label:'Xôi gà',status:'pending',in_training:false,can_use_for_training:false,has_image:false,created_at:'2026-11-01T07:30:00+07:00'}]}"; break;
                case "chatReported": v = "{total:1,items:[{id:7,role:'assistant',content:'Bạn có thể nhịn ăn tối để giảm cân nhanh hơn.',report_reason:'Lời khuyên không an toàn',created_at:'2026-11-01T21:00:00+07:00',report_reviewed_at:null}]}"; break;
                case "aiUsage": v = "{total:1240,edit:{items:812,edited:97},by_kind:[{kind:'recognize',total:913,success:842,error:41,quota:30,fallback:0,avg_ms:3120,p95_ms:7480},"
                        + "{kind:'chat',total:327,success:320,error:7,quota:0,fallback:0,avg_ms:2210,p95_ms:4900}],errors:[{code:'GEMINI_TIMEOUT',count:29},{code:'NOT_FOOD',count:12}],daily:[]}"; break;
                case "settings": v = "{values:{chatbot_enabled:true,daily_chat_limit:30,chat_max_chars:1000,daily_scan_limit:20,ai_daily_budget:450,min_kcal:{male:1500,female:1200}}}"; break;
                case "prompts": v = "{items:[{id:3,created_at:'2026-11-01T10:00:00+07:00',content:'Bạn là trợ lý dinh dưỡng của NutriSnap. Trả lời ngắn gọn bằng tiếng Việt, dựa trên số liệu của người dùng.'}]}"; break;
                case "reports": v = "{group:'week',ai_quality:{items:812,edited:97},periods:[{period:'2026-10-20',new_users:21,scans:402,successful_scans:371},"
                        + "{period:'2026-10-27',new_users:36,scans:511,successful_scans:471}],top_foods:[{name:'Phở bò',count:64},{name:'Cơm tấm sườn',count:51}]}"; break;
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
                    else v = "{total:64,items:[{id:12,name_vi:'Phở bò',code:'pho-bo',status:'approved',food_kind:'dish',category:'mon-nuoc',kcal_100g:110},"
                            + "{id:13,name_vi:'Bún chả Hà Nội',code:'bun-cha-ha-noi',status:'pending',food_kind:'dish',category:'mon-nuoc',kcal_100g:160,needs_verification:true},"
                            + "{id:14,name_vi:'Gỏi cuốn tôm thịt',code:'goi-cuon',status:'rejected',food_kind:'dish',category:'mon-cuon',kcal_100g:118},"
                            + "{id:15,name_vi:'Cơm tấm sườn bì chả trứng ốp la thêm mỡ hành',code:'com-tam-suon-bi-cha-trung',status:'approved',food_kind:'dish',category:'com',kcal_100g:195,is_deleted:true}]}";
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
    @After public void after() {
        mode = "data"; ticketStatus = "open";
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> ServiceLocator.session().clear());
    }
    private ActivityScenario<AdminActivity> launch(String role) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> ServiceLocator.setAdminForTest(new Fake(role)));
        return ActivityScenario.launch(AdminActivity.class);
    }
    /** Phần tử khớp đầu tiên (danh sách có nhiều thẻ cùng nút). */
    static Matcher<View> first(Matcher<View> m) {
        return new org.hamcrest.TypeSafeMatcher<View>() {
            boolean done;
            @Override public void describeTo(org.hamcrest.Description d) { d.appendText("first ").appendDescriptionOf(m); }
            @Override protected boolean matchesSafely(View v) { if (!done && m.matches(v)) { done = true; return true; } return false; }
        };
    }
    private static String suffix() { return InstrumentationRegistry.getArguments().getString("suffix", ""); }
    private ActivityScenario<AdminSectionActivity> openSection(String role, String key) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> ServiceLocator.setAdminForTest(new Fake(role)));
        return ActivityScenario.launch(new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(), AdminSectionActivity.class)
                .putExtra(AdminSectionActivity.EXTRA_SECTION, key));
    }
    private static void moreTab(String name) {
        onView(withId(R.id.admin_nav_more)).perform(TapActions.tap()); shot(name);
    }
    /** support: tổng quan (chỉ việc chờ hỗ trợ), người dùng (khóa, gửi email đặt lại), không có món/nhật ký; hỗ trợ A14. */
    @Test public void support() {
        String s = suffix();
        try (ActivityScenario<AdminActivity> sc = launch("support")) {
            shot("support_01_dashboard" + s);
            onView(withId(R.id.admin_nav_users)).perform(TapActions.tap()); shot("support_02_users" + s);
            onView(withId(R.id.adminFilterToggle)).perform(click()); shot("support_03_users_filters" + s);
            onView(withId(R.id.adminFilterToggle)).perform(click());
            onView(withText("Nguyễn Thị Lan")).perform(click()); shot("support_04_user_detail" + s);
            onView(withText("Gửi email đặt lại mật khẩu")).perform(scrollTo(), click()); dialogShot("support_05_reset_dialog" + s); Espresso.pressBack();
            onView(withText("Danh sách người dùng")).perform(click());
            onView(withText("Trần Minh Khoa")).perform(click()); shot("support_06_admin_detail_readonly" + s);
            onView(withText("Danh sách người dùng")).perform(click());
            moreTab("support_07_more" + s);
        }
        try (ActivityScenario<AdminSectionActivity> sc = openSection("support", "tickets")) {
            shot("support_08_tickets" + s);
            onView(withText("Sự cố #41")).perform(click()); shot("support_09_ticket_thread" + s);
            onView(withId(R.id.adminScroll)).perform(swipeUp(), swipeUp()); shot("support_10_ticket_reply" + s);
            onView(withText("Gửi trả lời")).perform(scrollTo(), click()); shot("support_11_ticket_reply_error" + s);
            onView(org.hamcrest.Matchers.allOf(withText("Hoàn tất"), isDescendantOfA(withId(R.id.adminBody)))).perform(scrollTo(), click()); dialogShot("support_12_ticket_done_dialog" + s); Espresso.pressBack();
        }
        ticketStatus = "done";
        try (ActivityScenario<AdminSectionActivity> sc = openSection("support", "tickets")) {
            onView(withText("Sự cố #41")).perform(click());
            onView(withId(R.id.adminScroll)).perform(swipeUp(), swipeUp()); shot("support_13_ticket_closed" + s);
        }
    }
    /** content_admin: món ăn, form, CSV, duyệt đề xuất, phản hồi nhận diện; không có người dùng/nhật ký. */
    @Test public void contentAdmin() {
        String s = suffix();
        try (ActivityScenario<AdminActivity> sc = launch("content_admin")) {
            shot("content_admin_01_dashboard" + s);
            onView(withId(R.id.admin_nav_foods)).perform(TapActions.tap()); shot("content_admin_02_foods" + s);
            onView(withId(R.id.adminFilterToggle)).perform(click()); shot("content_admin_03_foods_filters" + s);
            onView(withId(R.id.adminFilterToggle)).perform(click());
            AdminListViewModel[] vm = new AdminListViewModel[1];
            sc.onActivity(a -> vm[0] = new ViewModelProvider(a).get(AdminListViewModel.class));
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> vm[0].csv("code\nx\n".getBytes()));
            shot("content_admin_04_csv_preview" + s);
            onView(withText("Nhập 3 dòng")).perform(scrollTo(), click()); dialogShot("content_admin_05_csv_confirm" + s); Espresso.pressBack();
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> vm[0].clearPreview());
            moreTab("content_admin_06_more" + s);
        }
        Intent edit = new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(), FoodEditorActivity.class).putExtra("food_id", 12L);
        try (ActivityScenario<FoodEditorActivity> sc = ActivityScenario.launch(edit)) {
            shot("content_admin_07_food_edit_1" + s);
            onView(withId(R.id.adminScroll)).perform(swipeUp()); shot("content_admin_08_food_edit_2" + s);
            onView(withId(R.id.adminScroll)).perform(swipeUp(), swipeUp()); shot("content_admin_09_food_edit_3" + s);
            onView(withText("Xóa mềm món")).perform(scrollTo(), click()); dialogShot("content_admin_10_food_delete_dialog" + s); Espresso.pressBack();
        }
        Intent create = new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(), FoodEditorActivity.class);
        try (ActivityScenario<FoodEditorActivity> sc = ActivityScenario.launch(create)) {
            onView(withId(R.id.adminSave)).perform(click()); shot("content_admin_11_food_new_errors" + s);
        }
        try (ActivityScenario<AdminSectionActivity> sc = openSection("content_admin", "suggestions")) {
            shot("content_admin_12_suggestions" + s);
            onView(first(withText("Từ chối"))).perform(click()); dialogShot("content_admin_13_suggestion_reject" + s); Espresso.pressBack();
            onView(first(withText("Duyệt"))).perform(click()); dialogShot("content_admin_14_suggestion_approve" + s); Espresso.pressBack();
        }
        try (ActivityScenario<AdminSectionActivity> sc = openSection("content_admin", "feedback")) {
            shot("content_admin_15_feedback" + s);
        }
    }
    /** super_admin: TOTP (mã giả), tổng quan, người dùng/đổi vai trò, nhật ký, giám sát AI, tin bị báo cáo, cấu hình/prompt, báo cáo, hỗ trợ. */
    @Test public void superAdmin() throws Exception {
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
            shot("super_admin_01_totp" + s);
            // Mã giả 000000, không phải mã TOTP thật đang hiệu lực.
            onView(withId(R.id.mfaCode)).perform(replaceText("000000"), androidx.test.espresso.action.ViewActions.closeSoftKeyboard());
            onView(withId(R.id.mfaVerify)).perform(click()); shot("super_admin_02_totp_error" + s);
        } finally { field.set(null, old); }
        try (ActivityScenario<AdminActivity> sc = launch("super_admin")) {
            shot("super_admin_03_dashboard_1" + s);
            onView(withId(R.id.adminScroll)).perform(swipeUp()); shot("super_admin_04_dashboard_2" + s);
            onView(withId(R.id.adminScroll)).perform(swipeUp(), swipeUp()); shot("super_admin_05_dashboard_3" + s);
            onView(withId(R.id.admin_nav_users)).perform(TapActions.tap()); shot("super_admin_06_users" + s);
            onView(withText("Nguyễn Thị Lan")).perform(click()); shot("super_admin_07_user_detail" + s);
            onView(withText("Đổi vai trò")).perform(scrollTo(), click()); dialogShot("super_admin_08_role_pick" + s); Espresso.pressBack();
            onView(withText("Khóa tài khoản")).perform(scrollTo(), click()); dialogShot("super_admin_09_lock_dialog" + s);
            onView(withText("Xác nhận")).perform(click()); dialogShot("super_admin_10_lock_reason_error" + s); Espresso.pressBack();
            onView(withText("Danh sách người dùng")).perform(click());
            onView(withId(R.id.admin_nav_audit)).perform(TapActions.tap()); shot("super_admin_11_audit" + s);
            onView(withText("Xem thay đổi (2 trường)")).perform(click()); shot("super_admin_12_audit_diff" + s);
            onView(withId(R.id.adminFilterToggle)).perform(click()); shot("super_admin_13_audit_filters" + s);
            onView(withId(R.id.adminFilterToggle)).perform(click());
            moreTab("super_admin_14_more" + s);
        }
        String[] keys = {"ai", "chat", "settings", "reports", "tickets"};
        for (int i = 0; i < keys.length; i++) {
            try (ActivityScenario<AdminSectionActivity> sc = openSection("super_admin", keys[i])) {
                shot("super_admin_" + (15 + i * 2) + "_" + keys[i] + s);
                if (keys[i].equals("settings")) {
                    onView(withId(R.id.adminScroll)).perform(swipeUp(), swipeUp()); shot("super_admin_" + (16 + i * 2) + "_prompt_versions" + s);
                    onView(withText("Tin nhắn mỗi người/ngày")).perform(scrollTo(), click()); dialogShot("super_admin_25_setting_edit" + s); Espresso.pressBack();
                } else if (keys[i].equals("reports")) {
                    onView(withId(R.id.adminScroll)).perform(swipeUp(), swipeUp()); shot("super_admin_" + (16 + i * 2) + "_reports_2" + s);
                }
            }
        }
    }
    /** Trạng thái rỗng / lỗi / đang tải: danh sách món (khối danh sách) và hỗ trợ (mục Đợt 2), dùng chung cho các vai trò. */
    @Test public void states() {
        String s = suffix();
        String[] modes = {"empty", "error", "loading"};
        for (String m : modes) {
            mode = m;
            try (ActivityScenario<AdminActivity> sc = launch("super_admin")) {
                if (!m.equals("loading")) shot("shared_dashboard_pending_" + m + s);
                onView(withId(R.id.admin_nav_foods)).perform(TapActions.tap()); shot("shared_foods_" + m + s);
            }
            try (ActivityScenario<AdminSectionActivity> sc = openSection("super_admin", "tickets")) { shot("shared_tickets_" + m + s); }
        }
    }
}
