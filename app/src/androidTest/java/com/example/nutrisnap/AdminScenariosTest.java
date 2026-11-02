package com.example.nutrisnap;

import android.app.Instrumentation;
import android.os.SystemClock;
import android.view.View;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.nutrisnap.data.model.TokenResponse;
import com.example.nutrisnap.data.remote.*;
import com.example.nutrisnap.data.remote.admin.*;
import com.example.nutrisnap.ui.admin.AdminActivity;
import com.example.nutrisnap.ui.auth.LoginActivity;
import com.example.nutrisnap.ui.main.MainShellActivity;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.admin.AdminListViewModel;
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
import static org.hamcrest.Matchers.allOf;
import static org.junit.Assert.*;

/**
 * Tình huống GĐ9B Đợt 1 bằng dữ liệu tổng hợp, không gọi mạng: chuyển mục, lỗi mạng/thử lại,
 * CSV preview/commit, nền/Recents, hết thời gian, process death, 401/403.
 * Không thay cho thử trên backend thật và trình chọn file hệ thống.
 */
@RunWith(AndroidJUnit4.class)
public class AdminScenariosTest {
    @org.junit.Rule public final AppLocaleRule locale = new AppLocaleRule("vi");
    private Instrumentation inst;
    private AdminRepository old;
    private Fake repository;
    private ActivityScenario<AdminActivity> screen;
    private final List<Instrumentation.ActivityMonitor> monitors = new ArrayList<>();

    private static class Capture {
        String method, section;
        final List<String> commitKeys = new ArrayList<>();
        final AdminApi api = (AdminApi) Proxy.newProxyInstance(AdminApi.class.getClassLoader(), new Class[]{AdminApi.class}, (p, m, args) -> {
            method = m.getName();
            if (method.equals("list")) section = String.valueOf(args[0]);
            if (method.equals("commit")) commitKeys.add(((JsonObject) args[0]).get("idempotency_key").getAsString());
            return null;
        });
    }

    private static class Fake extends AdminRepository {
        final Capture capture;
        String role = "super_admin";
        int meCalls;
        boolean holdMe;
        ApiCall.Listener<AdminModels.Access> heldMe;
        /** Kết quả lần lượt theo tên phương thức; hết hàng đợi thì dùng dữ liệu mặc định. */
        final Map<String, Deque<Resource<JsonObject>>> queued = new HashMap<>();
        Fake() { this(new Capture()); }
        Fake(Capture c) { super(c.api); capture = c; }
        void queue(String method, Resource<JsonObject> r) { queued.computeIfAbsent(method, k -> new ArrayDeque<>()).add(r); }
        AdminModels.Access access() {
            AdminModels.Access a = new AdminModels.Access(); a.role = role;
            a.permissions = Arrays.asList("admin.me", "stats.read", "foods.read", "foods.write", "foods.import",
                    "users.read", "users.lock", "users.role", "audit.read");
            return a;
        }
        @Override public void me(ApiCall.Listener<AdminModels.Access> cb) {
            meCalls++;
            if (holdMe) { heldMe = cb; return; }
            if (role.equals("user")) { cb.onResult(Resource.error(new ApiError(ApiError.Kind.HTTP, 403, "PERMISSION_DENIED", "Không có quyền"))); return; }
            cb.onResult(Resource.success(access()));
        }
        @Override @SuppressWarnings("unchecked") public <T> void execute(Call<T> call, ApiCall.Listener<T> cb) {
            Deque<Resource<JsonObject>> q = queued.get(capture.method);
            if (q != null && !q.isEmpty()) { cb.onResult((Resource<T>) q.poll()); return; }
            String value;
            switch (capture.method) {
                case "overview": value = "{total_users:5,new_users:2,scans:0,successful_scans:0,success_rate:null,ai_today:{used:0,budget:450},daily:[],top_foods:[]}"; break;
                case "preview": value = "{can_commit:true,preview_token:'fixture',expires_in:900,rows:["
                        + "{line:2,code:'mon-a',action:'add',errors:[],warnings:[],duplicates:[]},"
                        + "{line:3,code:'mon-b',action:'update',errors:[],warnings:['Kcal lệch'],duplicates:[]}]}"; break;
                case "commit": value = "{processed:2}"; break;
                // Chi tiết người dùng: đúng 6 trường tối thiểu như GET /admin/users/{id}.
                case "user": value = "{id:'u1',display_name:'Fixture User',email:'fixture@nutrisnap.test',role:'user',is_locked:false,created_at:'2026-10-26'}"; break;
                default:
                    if ("audit-logs".equals(capture.section)) value = "{items:[{id:1,created_at:'2026-10-27T08:00:00+07:00',action:'food.update',"
                            + "actor_id:'actor-fixture',entity:'food',entity_id:'1',before:{status:'pending'},after:{status:'approved'}}],total:1}";
                    else if ("users".equals(capture.section)) value = "{items:[{id:'u1',display_name:'Fixture User',email:'fixture@nutrisnap.test',role:'user',is_locked:false,created_at:'2026-10-26'}],total:1}";
                    else value = "{items:[{id:1,name_vi:'Phở bò',code:'pho-bo',status:'approved'}],total:1}";
            }
            cb.onResult(Resource.success((T) JsonParser.parseString(value).getAsJsonObject()));
        }
    }

    @Before public void before() {
        inst = InstrumentationRegistry.getInstrumentation(); old = ServiceLocator.admin(); repository = new Fake();
        inst.runOnMainSync(() -> {
            ServiceLocator.setAdminForTest(repository);
            TokenResponse token = new TokenResponse(); token.accessToken = "synthetic-ui-fixture"; token.refreshToken = "synthetic-ui-fixture"; token.expiresIn = 600;
            ServiceLocator.session().saveSession(token); AdminMemory.loginVerified = true; AdminMemory.lastInteraction = 0;
        });
    }
    @After public void after() {
        if (screen != null) screen.close();
        for (Instrumentation.ActivityMonitor m : monitors) inst.removeMonitor(m);
        inst.runOnMainSync(() -> { ServiceLocator.session().clear(); ServiceLocator.setAdminForTest(old); });
    }
    private void launch() { screen = ActivityScenario.launch(AdminActivity.class); }
    private Instrumentation.ActivityMonitor block(Class<?> target) {
        Instrumentation.ActivityMonitor m = inst.addMonitor(target.getName(), new Instrumentation.ActivityResult(0, null), true);
        monitors.add(m); return m;
    }
    /** Chọn tab trên Bottom Navigation theo id cố định của mục. */
    private void openSection(int tab) {
        onView(allOf(withId(tab), isDescendantOfA(withId(R.id.adminNav)))).perform(TapActions.tap());
    }
    private AdminListViewModel vm() {
        AdminListViewModel[] out = new AdminListViewModel[1];
        screen.onActivity(a -> out[0] = new ViewModelProvider(a).get(AdminListViewModel.class));
        return out[0];
    }
    private static Resource<JsonObject> error(ApiError.Kind kind, int status, String message) {
        return Resource.error(new ApiError(kind, status, null, message));
    }

    @Test public void switchesEverySectionWithoutStaleData() {
        launch();
        onView(withText("Chưa có lượt quét")).perform(scrollTo()).check(matches(isDisplayed()));
        openSection(R.id.admin_nav_foods); onView(withText("Phở bò")).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText("pho-bo")).check(matches(isDisplayed())); onView(org.hamcrest.Matchers.allOf(withText("Đã duyệt"), isDescendantOfA(withId(R.id.adminBody)))).check(matches(isDisplayed()));
        onView(withText("Chưa có lượt quét")).check(doesNotExist());
        openSection(R.id.admin_nav_users); onView(withText("Fixture User")).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText("Phở bò")).check(doesNotExist());
        openSection(R.id.admin_nav_audit); onView(withText("food.update")).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText("Fixture User")).check(doesNotExist());
        onView(withText("Xem thay đổi (1 trường)")).perform(scrollTo(), click());
        onView(withText("status")).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText("pending")).check(matches(isDisplayed())); onView(withText("approved")).check(matches(isDisplayed()));
        onView(withText("Sửa")).check(doesNotExist()); onView(withText("Xóa")).check(doesNotExist());
        openSection(R.id.admin_nav_dashboard);
        onView(withContentDescription("Tổng người dùng: 5, Toàn hệ thống")).perform(scrollTo()).check(matches(isDisplayed()));
        openSection(R.id.admin_nav_users); onView(withText("Fixture User")).perform(scrollTo(), click());
        onView(withText("Mã người dùng")).perform(scrollTo()).check(matches(isDisplayed())); onView(withText("u1")).check(matches(isDisplayed()));
        openSection(R.id.admin_nav_foods); onView(withText("Mã người dùng")).check(doesNotExist());
        onView(withText("Danh sách người dùng")).check(doesNotExist());
    }

    @Test public void networkErrorShowsRetryWithoutHanging() {
        repository.queue("list", error(ApiError.Kind.NETWORK, 0, "Không có kết nối mạng. Kiểm tra lại."));
        repository.queue("list", error(ApiError.Kind.SERVER_WAKING, 503, "Máy chủ đang khởi động, thử lại sau ít phút."));
        launch(); openSection(R.id.admin_nav_foods);
        onView(withText("Không có kết nối mạng. Kiểm tra lại.")).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText("Thử lại")).perform(scrollTo(), click());
        onView(withText("Máy chủ đang khởi động, thử lại sau ít phút.")).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText("Thử lại")).perform(scrollTo(), click());
        onView(withText("Phở bò")).perform(scrollTo()).check(matches(isDisplayed()));
    }

    @Test public void csvCommitNeedsConfirmationAndNetworkRetryReusesKey() {
        launch(); openSection(R.id.admin_nav_foods);
        AdminListViewModel vm = vm();
        inst.runOnMainSync(() -> vm.csv("code,name_vi\nmon-a,A\nmon-b,B\n".getBytes()));
        onView(withText("Xem trước CSV")).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText("Chưa ghi dữ liệu")).check(matches(isDisplayed()));
        onView(withText("Dòng 3 · mon-b")).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText("Cảnh báo: Kcal lệch")).perform(scrollTo()).check(matches(isDisplayed()));
        assertTrue(repository.capture.commitKeys.isEmpty());

        repository.queue("commit", error(ApiError.Kind.NETWORK, 0, "Mất mạng khi nhập CSV"));
        onView(withText("Nhập 2 dòng")).perform(scrollTo(), click());
        onView(withText("Hủy")).perform(click());
        assertTrue("Hủy không được ghi", repository.capture.commitKeys.isEmpty());

        onView(withText("Nhập 2 dòng")).perform(scrollTo(), click());
        onView(withText("Xác nhận nhập")).perform(click());
        assertEquals(1, repository.capture.commitKeys.size());
        onView(withText("Nhập 2 dòng")).perform(scrollTo(), click());
        onView(withText("Xác nhận nhập")).perform(click());
        assertEquals(2, repository.capture.commitKeys.size());
        assertEquals("Thử lại sau lỗi mạng phải dùng cùng idempotency key",
                repository.capture.commitKeys.get(0), repository.capture.commitKeys.get(1));
        onView(withText("Xem trước CSV")).check(doesNotExist());
    }

    @Test public void csvWithErrorsOrOversizeCannotCommit() {
        launch(); openSection(R.id.admin_nav_foods);
        AdminListViewModel vm = vm();
        repository.queue("preview", Resource.success(JsonParser.parseString(
                "{can_commit:false,preview_token:null,rows:[{line:2,code:'',action:'error',errors:['Thiếu cột code'],warnings:[],duplicates:[]}]}").getAsJsonObject()));
        inst.runOnMainSync(() -> vm.csv("name_vi\nA\n".getBytes()));
        onView(withText("Lỗi: Thiếu cột code")).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText("Có dòng lỗi nên chưa thể nhập. Sửa file CSV rồi chọn lại.")).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText("Nhập 1 dòng")).perform(scrollTo()).check(matches(isNotEnabled()));
        inst.runOnMainSync(() -> vm.csv(new byte[AdminListViewModel.MAX_CSV_BYTES + 1]));
        onView(withText("CSV tối đa 2 MiB")).perform(scrollTo()).check(matches(isDisplayed()));
        assertTrue(repository.capture.commitKeys.isEmpty());
    }

    @Test public void backgroundHidesContentRechecksServerAndClosesDialogs() {
        launch(); openSection(R.id.admin_nav_foods);
        AdminListViewModel vm = vm();
        inst.runOnMainSync(() -> vm.csv("code\nmon-a\n".getBytes()));
        onView(withText("Nhập 2 dòng")).perform(scrollTo(), click());
        onView(withText("Xác nhận nhập")).check(matches(isDisplayed()));
        int before = repository.meCalls;
        repository.holdMe = true;
        screen.moveToState(Lifecycle.State.CREATED);
        screen.onActivity(a -> assertNotEquals(View.VISIBLE, a.findViewById(R.id.adminContent).getVisibility()));
        screen.moveToState(Lifecycle.State.RESUMED);
        assertEquals(before + 1, repository.meCalls);
        screen.onActivity(a -> {
            assertNotEquals("Nội dung phải ẩn trong lúc gọi lại /admin/me", View.VISIBLE, a.findViewById(R.id.adminContent).getVisibility());
            assertTrue((a.getWindow().getAttributes().flags & android.view.WindowManager.LayoutParams.FLAG_SECURE) != 0);
        });
        onView(withText("Xác nhận nhập")).check(doesNotExist());
        assertTrue("Đóng hộp thoại không được tự commit", repository.capture.commitKeys.isEmpty());
        inst.runOnMainSync(() -> repository.heldMe.onResult(Resource.success(repository.access())));
        screen.onActivity(a -> assertEquals(View.VISIBLE, a.findViewById(R.id.adminContent).getVisibility()));
    }

    @Test public void roleRevokedWhileInBackgroundReturnsToUser() {
        Instrumentation.ActivityMonitor shell = block(MainShellActivity.class);
        launch();
        repository.role = "user";
        screen.moveToState(Lifecycle.State.CREATED);
        screen.moveToState(Lifecycle.State.RESUMED);
        inst.waitForIdleSync();
        assertEquals(1, shell.getHits());
        assertFalse(AdminMemory.loginVerified);
    }

    @Test public void idleTimeoutRequiresRealLogin() {
        long idle = 11 * 60_000L;
        Assume.assumeTrue(SystemClock.elapsedRealtime() > idle + 1000);
        Instrumentation.ActivityMonitor login = block(LoginActivity.class);
        inst.runOnMainSync(() -> AdminMemory.lastInteraction = SystemClock.elapsedRealtime() - idle);
        launch(); inst.waitForIdleSync();
        assertEquals(1, login.getHits());
        assertFalse(ServiceLocator.session().isLoggedIn());
    }

    @Test public void processDeathWithStoredTokenRequiresLogin() {
        Instrumentation.ActivityMonitor login = block(LoginActivity.class);
        inst.runOnMainSync(() -> AdminMemory.loginVerified = false);   // tiến trình mới: RAM admin trống, token vẫn lưu
        launch(); inst.waitForIdleSync();
        assertEquals(1, login.getHits());
        assertEquals(0, repository.meCalls);
        assertFalse(ServiceLocator.session().isLoggedIn());
    }

    @Test public void expiredSessionDuringListGoesToLogin() {
        Instrumentation.ActivityMonitor login = block(LoginActivity.class);
        repository.queue("list", error(ApiError.Kind.HTTP, 401, "Phiên đăng nhập đã hết hạn"));
        launch(); openSection(R.id.admin_nav_users); inst.waitForIdleSync();
        assertEquals(1, login.getHits());
        assertFalse(ServiceLocator.session().isLoggedIn());
    }
}
