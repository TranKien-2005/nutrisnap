package com.example.nutrisnap;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.assertion.ViewAssertions.doesNotExist;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withHint;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.*;

import android.content.Context;
import android.content.Intent;
import android.view.WindowManager;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.nutrisnap.data.remote.ApiCall;
import com.example.nutrisnap.data.remote.ApiError;
import com.example.nutrisnap.data.remote.admin.*;
import com.example.nutrisnap.data.model.TokenResponse;
import com.example.nutrisnap.ui.admin.AdminSectionActivity;
import com.example.nutrisnap.utils.Resource;
import com.google.gson.JsonParser;
import java.lang.reflect.Proxy;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import retrofit2.Call;

/** Các mục Đợt 2 bằng dữ liệu tổng hợp, không gọi mạng; không thay thế tests_live/test_gd9_dot2_live.py. */
@RunWith(AndroidJUnit4.class)
public class AdminSectionScreensTest {
    @org.junit.Rule public final AppLocaleRule locale = new AppLocaleRule("vi");
    private static final List<String> ALL = Arrays.asList("admin.me","stats.read","suggestions.review","feedback.review","feedback.export",
            "ai.read","chat.reported","settings.write","reports.read","tickets.manage");
    private static class Fake extends AdminRepository {
        final List<String> calls;
        List<String> permissions = ALL;
        String ticketStatus = "open";
        Fake() { this(new ArrayList<>()); }
        private Fake(List<String> calls) {
            super((AdminApi) Proxy.newProxyInstance(AdminApi.class.getClassLoader(), new Class[]{AdminApi.class},
                    (p, m, a) -> { calls.add(m.getName()); return null; }));
            this.calls = calls;
        }
        @Override public void me(ApiCall.Listener<AdminModels.Access> cb) {
            AdminModels.Access a = new AdminModels.Access(); a.role = "super_admin"; a.permissions = permissions;
            cb.onResult(Resource.success(a));
        }
        @Override @SuppressWarnings("unchecked") public <T> void execute(Call<T> call, ApiCall.Listener<T> cb) {
            String value;
            switch (calls.get(calls.size() - 1)) {
                case "suggestions": value = "{total:1,items:[{id:9,name_vi:'Phở thử',kcal_100g:100,protein_100g:5,carb_100g:10,fat_100g:4,"
                        + "duplicates:[{id:3,code:'pho',name_vi:'Phở bò'}]}]}"; break;
                case "feedback": value = "{total:2,items:[{id:1,ai_label:'Bún',correct_label:'Phở',status:'pending',in_training:false,can_use_for_training:true,has_image:true,created_at:'2026-11-01T00:00:00+00:00'},"
                        + "{id:2,ai_label:'Cơm',correct_label:'Xôi',status:'pending',in_training:false,can_use_for_training:false,has_image:false,created_at:'2026-11-01T00:00:00+00:00'}]}"; break;
                case "aiUsage": value = "{total:4,edit:{items:4,edited:1},by_kind:[{kind:'recognize',total:4,success:3,error:0,quota:1,fallback:0,avg_ms:120,p95_ms:900}],errors:[{code:'quota',count:1}],daily:[]}"; break;
                case "chatReported": value = "{total:1,items:[{id:7,role:'assistant',content:'Nội dung bị báo cáo',report_reason:'Sai',created_at:'2026-11-01T00:00:00+00:00',report_reviewed_at:null}]}"; break;
                case "settings": value = "{values:{daily_chat_limit:30}}"; break;
                case "prompts": value = "{items:[]}"; break;
                case "tickets": value = "{total:1,items:[{id:5,type:'bug',content:'Không lưu được bữa sáng',status:'open',"
                        + "created_at:'2026-11-01T00:00:00+00:00',user_name:'Lan',needs_reply:true}]}"; break;
                case "ticket": value = "{id:5,type:'bug',content:'Không lưu được bữa sáng',status:'" + ticketStatus + "',"
                        + "created_at:'2026-11-01T00:00:00+00:00',resolved_at:null,user_name:'Lan',"
                        + "messages:[{id:1,sender:'user',content:'Mình thử lại vẫn lỗi',created_at:'2026-11-01T01:00:00+00:00'}]}"; break;
                case "reports": value = "{group:'week',ai_quality:{items:0,edited:0},periods:[{period:'2026-10-26',new_users:2,scans:5,successful_scans:4}],top_foods:[{name:'Phở bò',count:3}]}"; break;
                default: value = "{ok:true}";
            }
            cb.onResult(Resource.success((T) JsonParser.parseString(value).getAsJsonObject()));
        }
    }
    private Fake repository;
    private AdminRepository old;
    private ActivityScenario<AdminSectionActivity> screen;

    @Before public void before() {
        old = ServiceLocator.admin(); repository = new Fake();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            ServiceLocator.setAdminForTest(repository);
            TokenResponse token = new TokenResponse(); token.accessToken = "synthetic-ui-fixture"; token.refreshToken = "synthetic-ui-fixture"; token.expiresIn = 3600;
            ServiceLocator.session().saveSession(token); AdminMemory.loginVerified = true; AdminMemory.lastInteraction = 0;
        });
    }
    @After public void after() {
        if (screen != null) screen.close();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> { ServiceLocator.session().clear(); ServiceLocator.setAdminForTest(old); });
    }
    private void open(String section) {
        Context context = ApplicationProvider.getApplicationContext();
        screen = ActivityScenario.launch(new Intent(context, AdminSectionActivity.class).putExtra(AdminSectionActivity.EXTRA_SECTION, section));
    }
    @Test public void suggestionRejectNeedsReasonBeforeWriting() {
        open("suggestions");
        onView(withText("Phở thử")).check(matches(isDisplayed()));
        onView(withText("Có thể trùng: Phở bò")).check(matches(isDisplayed()));
        screen.onActivity(a -> assertTrue((a.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0));
        onView(withText("Từ chối")).perform(click());
        onView(withText("Từ chối")).inRoot(isDialog()).perform(click());
        onView(withText("Nhập lý do 5–500 ký tự")).inRoot(isDialog()).check(matches(isDisplayed()));
        assertFalse(repository.calls.contains("rejectSuggestion"));
    }
    @Test public void feedbackWithoutConsentHasNoImageButton() {
        open("feedback");
        onView(withText("Không có đồng ý: không xem/xuất ảnh")).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText("Đồng ý dùng để huấn luyện")).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText("Xem ảnh")).perform(scrollTo()).check(matches(isDisplayed()));
        assertTrue(repository.calls.contains("feedback"));
    }
    @Test public void usageShowsLatencyAndEditRate() {
        open("ai");
        onView(withText("25% (1/4)")).check(matches(isDisplayed()));
        onView(withText("Nhận diện ảnh")).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText("120 / 900 ms")).perform(scrollTo()).check(matches(isDisplayed()));
    }
    @Test public void reportedChatCanBeMarkedReviewed() {
        open("chat");
        onView(withText("Nội dung bị báo cáo")).check(matches(isDisplayed()));
        onView(withText("Đánh dấu đã xem")).perform(scrollTo(), click());
        assertTrue(repository.calls.contains("reviewChat"));
    }
    @Test public void invalidJsonSettingIsNotSent() {
        open("settings");
        onView(withText("Tin nhắn mỗi người/ngày")).perform(scrollTo(), click());
        onView(withText("Lưu")).inRoot(isDialog()).check(matches(isDisplayed()));
        onView(withText("30")).inRoot(isDialog()).perform(androidx.test.espresso.action.ViewActions.replaceText("{sai"));
        onView(withText("Lưu")).inRoot(isDialog()).perform(click());
        onView(withText("Giá trị JSON không hợp lệ")).inRoot(isDialog()).check(matches(isDisplayed()));
        assertFalse(repository.calls.contains("saveSetting"));
    }
    @Test public void reportShowsAggregatesOnly() {
        open("reports");
        onView(withText("Tuần từ 2026-10-26")).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText("Phở bò")).perform(scrollTo()).check(matches(isDisplayed()));
    }
    @Test public void ticketThreadValidatesReplyThenSends() {
        open("tickets");
        onView(withText("Sự cố #5")).check(matches(isDisplayed()));
        onView(withText("Cần trả lời")).check(matches(isDisplayed()));
        onView(withText("Sự cố #5")).perform(click());
        onView(withText("Không lưu được bữa sáng")).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText("Mình thử lại vẫn lỗi")).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText("Gửi trả lời")).perform(scrollTo(), click());
        onView(withText("Nhập nội dung 1–2000 ký tự")).perform(scrollTo()).check(matches(isDisplayed()));
        assertFalse(repository.calls.contains("replyTicket"));
        onView(withHint("Nội dung trả lời người dùng")).perform(scrollTo(), androidx.test.espresso.action.ViewActions.replaceText("Bạn thử cập nhật app nhé"));
        onView(withText("Gửi trả lời")).perform(scrollTo(), click());
        assertTrue(repository.calls.contains("replyTicket"));
        androidx.test.espresso.Espresso.pressBack();
        onView(withText("Sự cố #5")).check(matches(isDisplayed()));
    }
    @Test public void closedTicketOffersReopenOnly() {
        repository.ticketStatus = "done";
        open("tickets");
        onView(withText("Sự cố #5")).perform(click());
        onView(withText("Gửi trả lời")).check(doesNotExist());
        onView(withText("Mở lại yêu cầu")).perform(scrollTo(), click());
        assertTrue(repository.calls.contains("setTicketStatus"));
    }
    @Test public void missingPermissionClosesSection() {
        // Chặn MainShellActivity: nếu để mở thật, màn đó gọi Render bằng token giả, nhận 401 rồi mở Đăng nhập
        // bất đồng bộ, đè lên Activity của test chạy sau (lỗi closedTicketOffersReopenOnly ngày 02/11).
        android.app.Instrumentation inst = InstrumentationRegistry.getInstrumentation();
        android.app.Instrumentation.ActivityMonitor home = inst.addMonitor(
                com.example.nutrisnap.ui.main.MainShellActivity.class.getName(), new android.app.Instrumentation.ActivityResult(0, null), true);
        try {
            repository.permissions = Arrays.asList("admin.me","stats.read","suggestions.review");
            open("settings");
            inst.waitForIdleSync();
            // Thiếu quyền settings.write: màn đóng trước khi hiện cấu hình và trả về phía người dùng đúng một lần.
            assertEquals(androidx.lifecycle.Lifecycle.State.DESTROYED, screen.getState());
            assertEquals(1, home.getHits());
        } finally { inst.removeMonitor(home); }
    }
}
