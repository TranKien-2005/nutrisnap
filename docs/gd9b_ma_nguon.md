# GĐ9B — Mã đầy đủ từng file Đợt 1

Sinh bằng `backend/scripts/export_gd9b_sources.py`. Hướng dẫn và giới hạn nghiệm thu: [GĐ9B](17_giai_doan_9b.md).

## app/src/main/java/com/example/nutrisnap/data/remote/admin/AdminApi.java

```java
package com.example.nutrisnap.data.remote.admin;

import com.google.gson.JsonObject;
import java.util.Map;
import okhttp3.MultipartBody;
import retrofit2.Call;
import retrofit2.http.*;

/** Hợp đồng Đợt 1, đối chiếu backend/app/api/routes/admin.py. */
public interface AdminApi {
    @GET("admin/me") Call<AdminModels.Access> me();
    @GET("admin/{section}") Call<JsonObject> list(@Path("section") String section, @QueryMap Map<String, String> filters);
    @GET("admin/stats/overview") Call<JsonObject> overview(@Query("from") String from, @Query("to") String to);
    @GET("admin/foods/{id}") Call<JsonObject> food(@Path("id") long id);
    @POST("admin/foods") Call<JsonObject> create(@Body JsonObject food);
    @PUT("admin/foods/{id}") Call<JsonObject> update(@Path("id") long id, @Body JsonObject food);
    @DELETE("admin/foods/{id}") Call<JsonObject> delete(@Path("id") long id);
    @POST("admin/foods/{id}/restore") Call<JsonObject> restore(@Path("id") long id);
    @POST("admin/foods/{id}/aliases") Call<JsonObject> alias(@Path("id") long id, @Body JsonObject body);
    @DELETE("admin/foods/{id}/aliases/{alias}") Call<JsonObject> deleteAlias(@Path("id") long id, @Path("alias") long alias);
    @GET("admin/users/{id}") Call<JsonObject> user(@Path("id") String id);
    @PUT("admin/users/{id}/{operation}") Call<JsonObject> changeUser(@Path("id") String id,
            @Path("operation") String operation, @Body JsonObject body);
    @Multipart @POST("admin/foods/import/preview") Call<JsonObject> preview(@Part MultipartBody.Part file);
    @POST("admin/foods/import/commit") Call<JsonObject> commit(@Body JsonObject body);
}
```

## app/src/main/java/com/example/nutrisnap/data/remote/admin/AdminFoodForm.java

```java
package com.example.nutrisnap.data.remote.admin;

import com.google.gson.*;
import java.util.*;

/** Ràng buộc phản hồi nhanh; backend vẫn kiểm tra lại FoodWrite. */
public final class AdminFoodForm {
    private AdminFoodForm() { }
    public static final String[] FIELDS = {"code","name_vi","name_en","category","food_kind","kcal_100g",
            "protein_100g","carb_100g","fat_100g","fiber_100g","sodium_mg_100g","default_serving_g",
            "serving_label","source","source_ref","needs_verification","ingredient_tags"};
    public static Map<String,String> defaults() {
        Map<String,String> m=new LinkedHashMap<>(); for(String k:FIELDS) m.put(k,"");
        m.put("food_kind","dish"); m.put("source","custom"); m.put("default_serving_g","100"); m.put("needs_verification","false"); return m;
    }
    public static JsonObject body(Map<String,String> m) {
        JsonObject b=new JsonObject();
        for(String k:new String[]{"code","name_vi","category","source_ref"}) {
            String v=m.get(k).trim(); int max=k.equals("source_ref") ? 1000 : 120;
            if(v.isEmpty() || v.length()>max) throw new IllegalArgumentException(k+": bắt buộc, tối đa "+max+" ký tự");
            b.addProperty(k,v);
        }
        if(!m.get("code").trim().matches("[a-z0-9]+(-[a-z0-9]+)*")) throw new IllegalArgumentException("Code chỉ dùng chữ thường không dấu, số và dấu -");
        choice(b,m,"source","VN_FCT","USDA","custom","recipe"); choice(b,m,"food_kind","dish","ingredient","drink","snack");
        for(String k:new String[]{"name_en","serving_label"}) {
            String v=m.get(k).trim(); if(v.length()>120) throw new IllegalArgumentException(k+": tối đa 120 ký tự");
            if(!v.isEmpty()) b.addProperty(k,v);
        }
        numeric(b,m,"kcal_100g",920,false); numeric(b,m,"protein_100g",100,false);
        numeric(b,m,"carb_100g",100,false); numeric(b,m,"fat_100g",100,false);
        numeric(b,m,"fiber_100g",100,true); numeric(b,m,"sodium_mg_100g",100000,true);
        numeric(b,m,"default_serving_g",5000,false);
        if(b.get("default_serving_g").getAsDouble()<=0) throw new IllegalArgumentException("Khẩu phần phải lớn hơn 0");
        if(b.get("protein_100g").getAsDouble()+b.get("carb_100g").getAsDouble()+b.get("fat_100g").getAsDouble()>100.5)
            throw new IllegalArgumentException("Tổng protein + carb + fat tối đa 100,5 g/100 g");
        choice(b,m,"needs_verification","true","false"); b.addProperty("needs_verification",Boolean.parseBoolean(m.get("needs_verification")));
        Set<String> allowed=new HashSet<>(Arrays.asList("meat","poultry","fish","shellfish","egg","milk","peanut","tree_nut","soy","gluten","sesame"));
        JsonArray tags=new JsonArray(); Set<String> unique=new LinkedHashSet<>();
        if(!m.get("ingredient_tags").trim().isEmpty()) for(String t:m.get("ingredient_tags").split("\\|")) {
            if(!allowed.contains(t.trim())) throw new IllegalArgumentException("Tag nguyên liệu không hợp lệ: "+t.trim()); unique.add(t.trim());
        }
        for(String tag:unique) tags.add(tag); b.add("ingredient_tags",tags); return b;
    }
    private static void choice(JsonObject b,Map<String,String> m,String k,String... allowed) {
        String v=m.get(k).trim(); if(!Arrays.asList(allowed).contains(v)) throw new IllegalArgumentException(k+": giá trị không hợp lệ"); b.addProperty(k,v);
    }
    private static void numeric(JsonObject b,Map<String,String> m,String k,double max,boolean optional) {
        String s=m.get(k).trim(); if(optional && s.isEmpty()) return;
        try { double v=Double.parseDouble(s); if(!Double.isFinite(v) || v<0 || v>max) throw new NumberFormatException(); b.addProperty(k,v); }
        catch(NumberFormatException e) { throw new IllegalArgumentException(k+": nhập số từ 0 đến "+max); }
    }
}
```

## app/src/main/java/com/example/nutrisnap/data/remote/admin/AdminMemory.java

```java
package com.example.nutrisnap.data.remote.admin;

import java.util.concurrent.CopyOnWriteArrayList;

/** Chỉ giữ trong RAM, không ghi vai trò/PII/preview vào Bundle hay SharedPreferences. */
public final class AdminMemory {
    private AdminMemory() { }
    private static final CopyOnWriteArrayList<Runnable> cleaners = new CopyOnWriteArrayList<>();
    private static volatile long epoch;
    public static long lastInteraction;
    public static boolean loginVerified;
    public static long epoch() { return epoch; }
    public static void register(Runnable r) { cleaners.add(r); }
    public static void remove(Runnable r) { cleaners.remove(r); }
    public static synchronized void clear() {
        epoch++;
        lastInteraction = 0;
        loginVerified = false;
        for (Runnable cleaner : cleaners) cleaner.run();
    }
}
```

## app/src/main/java/com/example/nutrisnap/data/remote/admin/AdminModels.java

```java
package com.example.nutrisnap.data.remote.admin;

import com.google.gson.*;
import java.util.*;

public final class AdminModels {
    private AdminModels() { }
    public static class Access {
        public String role;
        public List<String> permissions = new ArrayList<>();
        public boolean allows(String permission) { return permissions != null && permissions.contains(permission); }
        public boolean isAdmin() {
            return Arrays.asList("super_admin", "content_admin", "support").contains(role) && allows("admin.me");
        }
        public List<String> menu() {
            List<String> items = new ArrayList<>();
            if (!isAdmin()) return items;
            if (allows("stats.read")) items.add("dashboard");
            if (allows("foods.read")) items.add("foods");
            if (allows("users.read")) items.add("users");
            if (allows("audit.read")) items.add("audit-logs");
            return items;
        }
    }
    public static String text(JsonObject o, String key) {
        JsonElement v = o.get(key);
        return v == null || v.isJsonNull() ? "—" : v.isJsonPrimitive() ? v.getAsString() : v.toString();
    }
    public static JsonArray rows(JsonObject o, String key) {
        return o != null && o.has(key) && o.get(key).isJsonArray() ? o.getAsJsonArray(key) : new JsonArray();
    }
    public static boolean canCommit(JsonObject preview) {
        if (preview == null || !preview.has("can_commit") || !preview.get("can_commit").getAsBoolean()
                || !preview.has("preview_token") || preview.get("preview_token").isJsonNull()
                || preview.get("preview_token").getAsString().isEmpty() || rows(preview,"rows").size() == 0) return false;
        for (JsonElement e : rows(preview, "rows")) if (rows(e.getAsJsonObject(), "errors").size() > 0) return false;
        return true;
    }
}
```

## app/src/main/java/com/example/nutrisnap/data/remote/admin/AdminRepository.java

```java
package com.example.nutrisnap.data.remote.admin;

import com.example.nutrisnap.data.remote.*;
import com.example.nutrisnap.utils.Resource;
import java.util.*;
import retrofit2.Call;

public class AdminRepository {
    public final AdminApi api;
    private final Set<Call<?>> calls = Collections.synchronizedSet(new HashSet<>());
    public AdminRepository(AdminApi api) { this.api = api; }
    public void me(ApiCall.Listener<AdminModels.Access> listener) { execute(api.me(), listener); }
    public <T> void execute(Call<T> call, ApiCall.Listener<T> listener) {
        long generation = AdminMemory.epoch();
        calls.add(call);
        ApiCall.enqueue(call, result -> {
            calls.remove(call);
            if (generation == AdminMemory.epoch()) listener.onResult(result);
        });
    }
    public void cancel() {
        synchronized (calls) { for (Call<?> c : calls) c.cancel(); calls.clear(); }
    }
}
```

## app/src/main/java/com/example/nutrisnap/data/remote/admin/MfaApi.java

```java
package com.example.nutrisnap.data.remote.admin;

import com.example.nutrisnap.data.model.TokenResponse;
import com.google.gson.JsonObject;
import retrofit2.Call;
import retrofit2.http.*;

/** Supabase Auth MFA (TOTP) cho admin. Chỉ dùng publishable key + token của chính người dùng. */
public interface MfaApi {
    @GET("auth/v1/user") Call<JsonObject> user();
    @POST("auth/v1/factors/{id}/challenge") Call<JsonObject> challenge(@Path("id") String factorId, @Body JsonObject empty);
    @POST("auth/v1/factors/{id}/verify") Call<TokenResponse> verify(@Path("id") String factorId, @Body JsonObject body);
}
```

## app/src/main/java/com/example/nutrisnap/data/remote/admin/MfaRepository.java

```java
package com.example.nutrisnap.data.remote.admin;

import androidx.annotation.NonNull;
import com.example.nutrisnap.data.model.TokenResponse;
import com.example.nutrisnap.data.remote.*;
import com.example.nutrisnap.utils.Resource;
import com.google.gson.*;
import retrofit2.*;

/**
 * Bọc API MFA của Supabase và đổi lỗi Supabase ({error_code, msg}) sang mã ổn định của app.
 * Không ghi log mã TOTP hay token.
 */
public class MfaRepository {
    public static final String NOT_CONFIGURED = "MFA_NOT_CONFIGURED";
    public static final String NOT_ENROLLED = "MFA_NOT_ENROLLED";
    public static final String CODE_INVALID = "MFA_CODE_INVALID";
    public static final String CHALLENGE_EXPIRED = "MFA_CHALLENGE_EXPIRED";

    /** Challenge đang chờ: id và thời điểm hết hạn (giây Unix, theo server). */
    public static final class Challenge {
        public final String id; public final long expiresAt;
        public Challenge(String id, long expiresAt) { this.id = id; this.expiresAt = expiresAt; }
    }

    private final MfaApi api;
    private final boolean configured;
    public MfaRepository(MfaApi api, boolean configured) { this.api = api; this.configured = configured; }
    public boolean configured() { return configured; }

    /** Lấy factor TOTP đã xác minh; đăng ký lần đầu làm bằng script ngoài app. */
    public void verifiedFactor(ApiCall.Listener<String> listener) {
        if (!configured) { listener.onResult(Resource.error(err(NOT_CONFIGURED,
                "Bản cài đặt chưa cấu hình xác thực TOTP. Liên hệ nhóm phát triển."))); return; }
        enqueue(api.user(), r -> {
            if (r.error != null) { listener.onResult(Resource.error(r.error)); return; }
            JsonArray factors = r.data != null && r.data.has("factors") && r.data.get("factors").isJsonArray()
                    ? r.data.getAsJsonArray("factors") : new JsonArray();
            for (JsonElement e : factors) {
                JsonObject f = e.getAsJsonObject();
                if ("totp".equals(str(f, "factor_type")) && "verified".equals(str(f, "status"))) {
                    listener.onResult(Resource.success(str(f, "id"))); return;
                }
            }
            listener.onResult(Resource.error(err(NOT_ENROLLED,
                    "Tài khoản chưa đăng ký TOTP. Hãy đăng ký bằng script quản trị trước.")));
        });
    }

    public void challenge(String factorId, ApiCall.Listener<Challenge> listener) {
        enqueue(api.challenge(factorId, new JsonObject()), r -> {
            if (r.error != null || r.data == null) { listener.onResult(Resource.error(r.error != null ? r.error
                    : err("MFA_ERROR", "Không tạo được phiên xác thực."))); return; }
            long exp = r.data.has("expires_at") ? r.data.get("expires_at").getAsLong() : 0;
            listener.onResult(Resource.success(new Challenge(str(r.data, "id"), exp)));
        });
    }

    public void verify(String factorId, String challengeId, String code, ApiCall.Listener<TokenResponse> listener) {
        JsonObject body = new JsonObject();
        body.addProperty("challenge_id", challengeId);
        body.addProperty("code", code);
        enqueue(api.verify(factorId, body), listener);
    }

    private <T> void enqueue(Call<T> call, ApiCall.Listener<T> listener) {
        call.enqueue(new Callback<T>() {
            @Override public void onResponse(@NonNull Call<T> c, @NonNull Response<T> response) {
                if (response.isSuccessful()) { listener.onResult(Resource.success(response.body())); return; }
                String code = null;
                try {
                    okhttp3.ResponseBody b = response.errorBody();
                    if (b != null) {
                        JsonObject o = JsonParser.parseString(b.string()).getAsJsonObject();
                        code = o.has("error_code") ? o.get("error_code").getAsString() : null;
                    }
                } catch (Exception ignored) { }
                listener.onResult(Resource.error(map(response.code(), code)));
            }
            @Override public void onFailure(@NonNull Call<T> c, @NonNull Throwable t) {
                if (!c.isCanceled()) listener.onResult(Resource.error(ApiError.fromThrowable(t)));
            }
        });
    }

    /** Ánh xạ lỗi Supabase Auth sang thông báo tiếng Việt. */
    static ApiError map(int status, String supabaseCode) {
        if ("mfa_verification_failed".equals(supabaseCode) || "mfa_verification_rejected".equals(supabaseCode))
            return new ApiError(ApiError.Kind.HTTP, status, CODE_INVALID,
                    "Mã không đúng. Kiểm tra giờ điện thoại tự động và nhập mã mới.");
        if ("mfa_challenge_expired".equals(supabaseCode))
            return new ApiError(ApiError.Kind.HTTP, status, CHALLENGE_EXPIRED, "Phiên xác thực đã hết hạn.");
        if ("mfa_factor_not_found".equals(supabaseCode))
            return new ApiError(ApiError.Kind.HTTP, status, NOT_ENROLLED, "Không tìm thấy TOTP đã đăng ký.");
        if (status == 429)
            return new ApiError(ApiError.Kind.HTTP, status, "RATE_LIMITED", "Thử quá nhiều lần, vui lòng đợi vài phút.");
        if (status == 401 || status == 403)
            return new ApiError(ApiError.Kind.HTTP, 401, "SESSION_EXPIRED", "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại.");
        return new ApiError(ApiError.Kind.HTTP, status, "MFA_ERROR", "Không xác thực được, vui lòng thử lại.");
    }

    private static ApiError err(String code, String msg) { return new ApiError(ApiError.Kind.HTTP, 0, code, msg); }
    private static String str(JsonObject o, String k) { return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : null; }
}
```

## app/src/main/java/com/example/nutrisnap/ui/admin/AdminActivity.java

```java
package com.example.nutrisnap.ui.admin;

import android.content.Intent;
import android.net.Uri;
import android.os.*;
import android.view.View;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.lifecycle.ViewModelProvider;
import com.example.nutrisnap.R;
import com.example.nutrisnap.data.remote.ApiError;
import com.example.nutrisnap.data.remote.admin.*;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.admin.AdminListViewModel;
import com.github.mikephil.charting.charts.BarChart;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.data.*;
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.gson.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.Executors;
import static com.example.nutrisnap.ui.admin.AdminViews.*;
import static com.example.nutrisnap.data.remote.admin.AdminModels.*;

/** A01/A02/A03/A04/A12. Chỉ trình bày; mọi dữ liệu và thao tác đi qua ViewModel. */
public class AdminActivity extends BaseAdminActivity {
    private AdminListViewModel vm;
    private LinearLayout body, menu;
    private final ActivityResultLauncher<String[]> csvPicker = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), this::readCsv);
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state); setContentView(R.layout.activity_admin);
        vm = new ViewModelProvider(this).get(AdminListViewModel.class);
        body = findViewById(R.id.adminBody); menu = findViewById(R.id.adminMenu);
        MaterialToolbar bar = findViewById(R.id.adminToolbar); bar.setTitle(R.string.admin_title);
        bar.setNavigationIcon(R.drawable.ic_chevron_left); bar.setNavigationOnClickListener(v -> finish());
        vm.page.observe(this, r -> { if (!handleError(r) && access != null) render(); });
        vm.preview.observe(this, r -> { if (!handleError(r) && access != null) render(); });
        vm.detail.observe(this, r -> { if (!handleError(r) && access != null) render(); });
        vm.mutation.observe(this, event -> {
            if (event == null) return;
            Resource<JsonObject> r = event.getIfNotHandled();
            if (r == null || handleError(r)) return;
            Toast.makeText(this, r.error == null ? "Đã thực hiện; thao tác được ghi trong nhật ký" : r.error.message, Toast.LENGTH_LONG).show();
            if (access != null) render();
        });
    }
    @Override protected boolean hasScreenPermission(Access a) { return !a.menu().isEmpty(); }
    @Override protected void onAuthorized() {
        findViewById(R.id.adminGuardStatus).setVisibility(View.GONE);
        menu.removeAllViews();
        for (String section : access.menu()) button(menu,label(section), () -> vm.select(section));
        if (!access.menu().contains(vm.section)) vm.section = access.menu().get(0);
        vm.load();
    }
    private static String label(String key) {
        switch (key) {
            case "foods": return "Món ăn";
            case "users": return "Người dùng";
            case "audit-logs": return "Nhật ký hệ thống";
            default: return "Tổng quan";
        }
    }
    private void render() {
        if (access == null) return;
        body.removeAllViews(); text(body,label(vm.section));
        if (vm.section.equals("dashboard")) { dashboard(); return; }
        filters();
        if (vm.section.equals("users") && vm.detail.getValue() != null) { userDetail(); return; }
        if (vm.section.equals("foods") && access.allows("foods.write")) {
            button(body,"Thêm món", () -> startActivity(new Intent(this,FoodEditorActivity.class)));
            if (access.allows("foods.import")) {
                text(body,"Nhập CSV: tối đa 2 MiB / 1.000 dòng; server kiểm tra dòng CSV có dấu ngoặc kép.");
                button(body,"Chọn CSV để xem trước", () -> {
                    if (!vm.writing && !vm.readingCsv) csvPicker.launch(new String[]{"text/*","application/csv","application/vnd.ms-excel"});
                });
                preview();
            }
        }
        Resource<JsonObject> r = vm.page.getValue();
        if (status(r)) return;
        JsonArray items = rows(r.data,"items");
        text(body,"Tổng: " + text(r.data,"total") + " • Trang " + (vm.offset/20+1));
        if (items.size()==0) text(body,getString(R.string.admin_empty));
        for (JsonElement e : items) {
            JsonObject item = e.getAsJsonObject();
            if (vm.section.equals("foods")) button(body,text(item,"name_vi")+"\n"+text(item,"code")+" • "+text(item,"status"),
                    () -> startActivity(new Intent(this,FoodEditorActivity.class).putExtra("food_id",item.get("id").getAsLong())));
            else if (vm.section.equals("users")) button(body,text(item,"display_name")+"\n"+text(item,"email")+" • "+text(item,"role"),
                    () -> vm.user(item.get("id").getAsString()));
            else audit(item);
        }
        if (vm.offset>0) button(body,"Trang trước", () -> { vm.offset-=20; vm.load(); });
        JsonElement total = r.data.get("total");
        if (total != null && !total.isJsonNull() && vm.offset+items.size()<total.getAsInt()) button(body,"Trang sau", () -> { vm.offset+=20; vm.load(); });
    }
    private boolean status(Resource<JsonObject> r) {
        if (r == null || r.status == Resource.Status.LOADING) { text(body,getString(R.string.admin_loading)); return true; }
        if (r.error != null) { text(body,r.error.message); button(body,"Thử lại",vm::load); return true; }
        return r.data == null;
    }
    private void filters() {
        field(body,vm.section.equals("audit-logs") ? "Hành động (action)" : "Tìm kiếm (hỗ trợ không dấu)",vm.query,v -> vm.query=v);
        if (vm.section.equals("foods")) {
            field(body,"Nhóm món",vm.category,v -> vm.category=v);
            choices(body,"Trạng thái (trống: tất cả)",new String[]{"","approved","pending","rejected"},vm.filter,v -> vm.filter=v);
            choices(body,"Đã xóa mềm",new String[]{"false","true"},vm.deleted,v -> vm.deleted=v);
        } else if (vm.section.equals("users")) {
            choices(body,"Vai trò (trống: tất cả)",new String[]{"","user","support","content_admin","super_admin"},vm.filter,v -> vm.filter=v);
            choices(body,"Đang khóa (trống: tất cả)",new String[]{"","false","true"},vm.category,v -> vm.category=v);
        } else {
            field(body,"ID người thao tác (UUID)",vm.actor,v -> vm.actor=v);
            field(body,"Đối tượng (entity)",vm.entity,v -> vm.entity=v);
            field(body,"Từ thời điểm ISO, ví dụ 2026-10-01T00:00:00+07:00",vm.from,v -> vm.from=v);
            field(body,"Đến thời điểm ISO có múi giờ",vm.to,v -> vm.to=v);
        }
        button(body,"Tìm / áp dụng bộ lọc", () -> { vm.offset=0; vm.detail.setValue(null); vm.load(); });
    }
    private void dashboard() {
        button(body,vm.days==7 ? "Đang xem 7 ngày • chuyển 30 ngày" : "Đang xem 30 ngày • chuyển 7 ngày",
                () -> { vm.days=vm.days==7 ? 30 : 7; vm.load(); });
        Resource<JsonObject> r = vm.page.getValue(); if (status(r)) return;
        JsonObject o = r.data;
        String[][] metrics = {{"total_users","Tổng người dùng"},{"new_users","Người dùng mới"},
                {"scans","Lượt quét"},{"successful_scans","Quét thành công"}};
        for (String[] metric : metrics) {
            com.google.android.material.card.MaterialCardView card = new com.google.android.material.card.MaterialCardView(this);
            LinearLayout content = new LinearLayout(this); content.setOrientation(LinearLayout.VERTICAL);
            text(content,metric[1]+": "+text(o,metric[0])); card.addView(content); body.addView(card);
        }
        text(body,"Tỷ lệ thành công: " + (o.get("success_rate").isJsonNull() ? "Chưa có lượt quét" : String.format(Locale.US,"%.1f%%",o.get("success_rate").getAsDouble()*100)));
        JsonObject ai=o.getAsJsonObject("ai_today");
        text(body,"Ngân sách AI hôm nay (số yêu cầu): "+text(ai,"used")+" / "+text(ai,"budget"));
        if (ai.get("budget").getAsDouble()>0 && ai.get("used").getAsDouble()>=ai.get("budget").getAsDouble()*.8)
            text(body,"⚠ Gần hết ngân sách AI hôm nay");
        List<BarEntry> entries = new ArrayList<>(); List<String> dates=new ArrayList<>();
        int i=0; for(JsonElement e:rows(o,"daily")) {
            JsonObject d=e.getAsJsonObject(); entries.add(new BarEntry(i++,d.get("scans").getAsFloat())); dates.add(text(d,"day"));
        }
        BarChart chart=new BarChart(this); chart.setLayoutParams(new LinearLayout.LayoutParams(-1,600));
        chart.setData(new BarData(new BarDataSet(entries,"Lượt quét/ngày (server)")));
        chart.getDescription().setEnabled(false); chart.getAxisLeft().setAxisMinimum(0); chart.getAxisRight().setEnabled(false);
        chart.getXAxis().setPosition(XAxis.XAxisPosition.BOTTOM); chart.getXAxis().setGranularity(1);
        chart.getXAxis().setValueFormatter(new IndexAxisValueFormatter(dates)); chart.getXAxis().setLabelRotationAngle(-45);
        chart.setContentDescription("Biểu đồ lượt quét theo ngày"); body.addView(chart);
        for(JsonElement e:rows(o,"daily")) { JsonObject d=e.getAsJsonObject(); text(body,text(d,"day")+": "+text(d,"scans")+" lượt"); }
        text(body,"Món phổ biến"); for(JsonElement e:rows(o,"top_foods")) {
            JsonObject f=e.getAsJsonObject(); text(body,text(f,"name")+": "+text(f,"n")+" lượt");
        }
    }
    private void audit(JsonObject item) {
        text(body,text(item,"created_at")+" • "+text(item,"action")+"\nNgười thao tác: "+text(item,"actor_id")
                +"\nĐối tượng: "+text(item,"entity")+" / "+text(item,"entity_id"));
        JsonObject before=item.has("before") && item.get("before").isJsonObject() ? item.getAsJsonObject("before") : new JsonObject();
        JsonObject after=item.has("after") && item.get("after").isJsonObject() ? item.getAsJsonObject("after") : new JsonObject();
        Set<String> keys=new TreeSet<>(before.keySet()); keys.addAll(after.keySet());
        for(String key:keys) text(body,key+"\nTrước: "+text(before,key)+"\nSau: "+text(after,key));
        if(keys.isEmpty()) text(body,"Không có thay đổi before/after");
    }
    private void userDetail() {
        Resource<JsonObject> r=vm.detail.getValue(); if(r==null) return;
        text(body,"Chi tiết người dùng");
        button(body,"Đóng chi tiết", () -> vm.detail.setValue(null));
        if(r.status==Resource.Status.LOADING) { text(body,getString(R.string.admin_loading)); return; }
        if(r.error!=null) { text(body,r.error.message); button(body,"Thử lại",() -> vm.user(vm.selectedUserId)); return; }
        if(r.data==null) return;
        JsonObject u=r.data;
        for(String k:new String[]{"id","display_name","email","role","is_locked","created_at"}) text(body,k+": "+text(u,k));
        boolean targetAdmin=!text(u,"role").equals("user");
        boolean root="super_admin".equals(access.role);
        // Thiếu trạng thái khóa thì không đoán chiều thao tác, chỉ hiện thông tin.
        Boolean lockedState=bool(u,"is_locked");
        if(access.allows("users.lock") && (!targetAdmin || root) && lockedState!=null) {
            boolean locked=lockedState;
            button(body,locked ? "Mở khóa tài khoản" : "Khóa tài khoản", () -> confirmUser(u,"lock",locked ? "Mở khóa" : "Khóa",null));
        }
        if(root && access.allows("users.role")) for(String role:new String[]{"user","support","content_admin","super_admin"})
            if(!role.equals(text(u,"role"))) button(body,"Đổi vai trò → "+role, () -> confirmUser(u,"role","Đổi vai trò → "+role,role));
    }
    /** Đọc boolean của server; thiếu, null hoặc sai kiểu trả null thay vì làm app đóng. */
    public static Boolean bool(JsonObject o,String k) {
        com.google.gson.JsonElement e=o.get(k);
        return e!=null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean() ? e.getAsBoolean() : null;
    }
    private void confirmUser(JsonObject u,String operation,String action,String role) {
        LinearLayout form=new LinearLayout(this); form.setOrientation(LinearLayout.VERTICAL); form.setPadding(24,8,24,8);
        text(form,action+"\n"+text(u,"display_name")+"\n"+text(u,"email")+"\nID: "+text(u,"id"));
        TextInputEditText reason=field(form,"Lý do bắt buộc (5–500 ký tự)","",v -> {});
        androidx.appcompat.app.AlertDialog dialog=new MaterialAlertDialogBuilder(this).setTitle("Xác nhận tác động tài khoản")
                .setView(form).setPositiveButton("Xác nhận",null).setNegativeButton("Hủy",null).create();
        dialog.setOnShowListener(v -> dialog.getButton(-1).setOnClickListener(w -> {
            String why=reason.getText().toString().trim();
            if(why.length()<5 || why.length()>500) { reason.setError("Nhập lý do 5–500 ký tự"); return; }
            JsonObject b=new JsonObject(); b.addProperty("reason",why);
            if(role!=null) b.addProperty("role",role); else b.addProperty("is_locked",!Boolean.TRUE.equals(bool(u,"is_locked")));
            vm.write(vm.api().changeUser(text(u,"id"),operation,b)); dialog.dismiss();
        })); dialog.show(); trackDialog(dialog);
    }
    private void preview() {
        Resource<JsonObject> r=vm.preview.getValue(); if(r==null) return;
        text(body,"Xem trước CSV • chưa ghi dữ liệu");
        if(r.status==Resource.Status.LOADING) { text(body,getString(R.string.admin_loading)); return; }
        if(r.error!=null) { text(body,r.error.message); return; }
        field(body,"Tìm trong các dòng preview",vm.previewQuery,v -> vm.previewQuery=v);
        choices(body,"Lọc preview",new String[]{"all","add","update","error","warning"},vm.previewFilter,v -> vm.previewFilter=v);
        button(body,"Lọc dòng preview",this::render);
        for(JsonElement e:rows(r.data,"rows")) {
            JsonObject row=e.getAsJsonObject(); String value=row.toString(); String action=text(row,"action");
            boolean warning=rows(row,"warnings").size()>0;
            if(!value.toLowerCase(Locale.ROOT).contains(vm.previewQuery.toLowerCase(Locale.ROOT))) continue;
            if(!vm.previewFilter.equals("all") && !(vm.previewFilter.equals("warning") ? warning : vm.previewFilter.equals(action))) continue;
            String actionLabel=action.equals("add") ? "Thêm mới" : action.equals("update") ? "Cập nhật" : "Lỗi";
            text(body,"Dòng "+text(row,"line")+" • "+actionLabel+" • Code: "+text(row,"code")
                    +"\nLỗi: "+rows(row,"errors")+"\nCảnh báo: "+rows(row,"warnings")+"\nGần trùng: "+rows(row,"duplicates"));
        }
        button(body,"Xác nhận nhập các dòng đã preview", () -> {
            if(!vm.canCommit()) { Toast.makeText(this,"Preview có lỗi hoặc hết hạn; chọn lại file",Toast.LENGTH_LONG).show(); return; }
            trackDialog(new MaterialAlertDialogBuilder(this).setTitle("Nhập CSV vào danh mục chung")
                    .setMessage("Tác động "+rows(r.data,"rows").size()+" dòng đã xem trước, bao gồm dòng đang ẩn bởi bộ lọc. Xác nhận ghi?")
                    .setPositiveButton("Xác nhận nhập",(d,w) -> vm.commit()).setNegativeButton("Hủy",null).show());
        }).setEnabled(vm.canCommit());
        button(body,"Hủy preview",vm::clearPreview);
    }
    private void readCsv(Uri uri) {
        if(uri==null || vm.writing) return;
        vm.clearPreview(); vm.readingCsv=true;
        AdminListViewModel target=vm; long generation=AdminMemory.epoch();
        android.content.ContentResolver resolver=getApplicationContext().getContentResolver();
        java.util.concurrent.ExecutorService worker=Executors.newSingleThreadExecutor();
        worker.execute(() -> {
            try(InputStream in=resolver.openInputStream(uri); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                if(in==null) throw new IOException();
                byte[] buffer=new byte[8192]; int n;
                while((n=in.read(buffer))!=-1) {
                    if(out.size()+n>AdminListViewModel.MAX_CSV_BYTES) throw new IOException("CSV_TOO_LARGE"); out.write(buffer,0,n);
                }
                byte[] bytes=out.toByteArray();
                new Handler(Looper.getMainLooper()).post(() -> { if(generation==AdminMemory.epoch()) target.csv(bytes); });
            } catch(Exception error) {
                new Handler(Looper.getMainLooper()).post(() -> {
                    if(generation!=AdminMemory.epoch()) return;
                    target.readingCsv=false;
                    target.preview.setValue(Resource.error(new ApiError(ApiError.Kind.HTTP,0,null,"Không đọc được CSV hoặc file vượt 2 MiB. Chọn lại file.")));
                });
            } finally { worker.shutdown(); }
        });
    }
}
```

## app/src/main/java/com/example/nutrisnap/ui/admin/AdminMfaActivity.java

```java
package com.example.nutrisnap.ui.admin;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import androidx.lifecycle.ViewModelProvider;
import com.example.nutrisnap.R;
import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.remote.admin.AdminMemory;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.ui.main.MainShellActivity;
import com.example.nutrisnap.viewmodel.admin.AdminMfaViewModel;
import com.google.android.material.textfield.TextInputEditText;

/**
 * Bước TOTP cho super_admin khi backend trả 403 MFA_REQUIRED. Màn này KHÔNG hiển thị dữ liệu quản trị;
 * xác minh xong mới mở AdminActivity, nơi /admin/me được gọi lại với phiên aal2.
 */
public class AdminMfaActivity extends BaseActivity {
    private AdminMfaViewModel vm;
    private TextInputEditText code;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setContentView(R.layout.activity_admin_mfa);
        if (!ServiceLocator.session().isLoggedIn()) { goToLogin(null); return; }
        if (!AdminMemory.loginVerified) {   // giống BaseAdminActivity: phiên quản trị cần đăng nhập mới
            ServiceLocator.session().clear();
            goToLogin("Vui lòng đăng nhập lại để mở phiên quản trị."); return;
        }
        code = findViewById(R.id.mfaCode);
        TextView message = findViewById(R.id.mfaMessage);
        View progress = findViewById(R.id.mfaProgress);
        View verify = findViewById(R.id.mfaVerify), resend = findViewById(R.id.mfaResend);
        vm = new ViewModelProvider(this).get(AdminMfaViewModel.class);
        vm.state().observe(this, s -> {
            if (s == null) return;
            boolean busy = s.step == AdminMfaViewModel.Step.LOADING || s.step == AdminMfaViewModel.Step.VERIFYING;
            progress.setVisibility(busy ? View.VISIBLE : View.GONE);
            verify.setEnabled(s.step == AdminMfaViewModel.Step.READY);
            resend.setEnabled(!busy && !s.fatal);
            message.setVisibility(s.message != null ? View.VISIBLE : View.GONE);
            message.setText(s.message);
            if (s.step == AdminMfaViewModel.Step.VERIFIED) {
                code.setText(null);
                startActivity(new Intent(this, AdminActivity.class));
                finish();
            } else if (s.relogin) {
                ServiceLocator.session().clear();
                goToLogin(s.message);
            } else if (s.message != null && s.step == AdminMfaViewModel.Step.READY) {
                code.setText(null);   // mã đã dùng/sai không giữ lại
            }
        });
        verify.setOnClickListener(b -> vm.verify(code.getText() != null ? code.getText().toString() : ""));
        resend.setOnClickListener(b -> { code.setText(null); vm.resend(); });
        findViewById(R.id.mfaCancel).setOnClickListener(b -> backToUser());
        vm.start();
    }

    private void backToUser() {
        startActivity(new Intent(this, MainShellActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }
}
```

## app/src/main/java/com/example/nutrisnap/ui/admin/AdminViews.java

```java
package com.example.nutrisnap.ui.admin;

import android.content.Context;
import android.text.*;
import android.view.View;
import android.widget.*;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.*;
import java.util.function.Consumer;

final class AdminViews {
    private AdminViews() { }
    static TextView text(LinearLayout parent, String value) {
        TextView v = new TextView(parent.getContext());
        v.setText(value); v.setTextSize(16); v.setPadding(8,12,8,12);
        v.setAutoLinkMask(0); v.setLinksClickable(false); v.setSaveEnabled(false);
        parent.addView(v); return v;
    }
    static MaterialButton button(LinearLayout parent, String label, Runnable action) {
        MaterialButton v = new MaterialButton(parent.getContext());
        v.setText(label); v.setOnClickListener(w -> action.run());
        parent.addView(v); return v;
    }
    static TextInputEditText field(LinearLayout parent, String label, String value, Consumer<String> changed) {
        TextInputLayout box = new TextInputLayout(parent.getContext()); box.setHint(label);
        TextInputEditText edit = new TextInputEditText(box.getContext());
        edit.setSaveEnabled(false);
        if (android.os.Build.VERSION.SDK_INT >= 26) edit.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        edit.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        edit.setText(value); box.addView(edit); parent.addView(box);
        edit.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) { }
            public void onTextChanged(CharSequence s,int start,int before,int count) { changed.accept(s.toString()); }
            public void afterTextChanged(Editable e) { }
        });
        return edit;
    }
    static void choices(LinearLayout parent, String label, String[] values, String selected, Consumer<String> changed) {
        text(parent,label);
        Spinner spinner = new Spinner(parent.getContext()); spinner.setSaveEnabled(false);
        spinner.setAdapter(new ArrayAdapter<>(parent.getContext(), android.R.layout.simple_spinner_dropdown_item, values));
        for (int i=0;i<values.length;i++) if (values[i].equals(selected)) spinner.setSelection(i);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p, View v,int i,long id) { changed.accept(values[i]); }
            public void onNothingSelected(AdapterView<?> p) { }
        });
        parent.addView(spinner);
    }
}
```

## app/src/main/java/com/example/nutrisnap/ui/admin/BaseAdminActivity.java

```java
package com.example.nutrisnap.ui.admin;

import android.content.Intent;
import android.os.*;
import android.view.*;
import android.widget.Toast;
import androidx.lifecycle.ViewModelProvider;
import com.example.nutrisnap.R;
import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.remote.admin.*;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.ui.main.MainShellActivity;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.admin.AdminGateViewModel;

/** Bảo vệ mọi Activity quản trị, kể cả Intent nội bộ hoặc khôi phục sau process death. */
public abstract class BaseAdminActivity extends BaseActivity {
    protected AdminModels.Access access;
    private AdminGateViewModel gate;
    private final Handler timer = new Handler(Looper.getMainLooper());
    private boolean leaving;
    private boolean checking;
    private final java.util.List<androidx.appcompat.app.AlertDialog> dialogs = new java.util.ArrayList<>();
    private final Runnable timeout = this::checkTimeout;
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        gate = new ViewModelProvider(this).get(AdminGateViewModel.class);
        gate.access().observe(this, r -> {
            if (r == null || leaving || !checking) return;
            if (r.status == Resource.Status.LOADING) { shield(); return; }
            if (r.error != null) {
                if (r.error.httpStatus == 403 && r.error.is("MFA_REQUIRED")) needMfa();
                else if (r.error.httpStatus == 403) denied();
                else if (r.error.httpStatus == 401) { ServiceLocator.session().clear(); goToLogin(r.error.message); }
                else trackDialog(new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                        .setMessage(r.error.message).setCancelable(false)
                        .setPositiveButton("Thử lại", (d,w) -> gate.refresh())
                        .setNegativeButton("Về ứng dụng", (d,w) -> backToUser()).show());
                return;
            }
            if (r.data == null || !r.data.isAdmin() || !hasScreenPermission(r.data)) { denied(); return; }
            access = r.data;
            findViewById(R.id.adminContent).setVisibility(View.VISIBLE);
            onAuthorized();
        });
    }
    protected abstract void onAuthorized();
    protected boolean hasScreenPermission(AdminModels.Access a) { return true; }
    private void shield() {
        access = null;
        View status = findViewById(R.id.adminGuardStatus);
        if (status != null) status.setVisibility(View.VISIBLE);
        View v = findViewById(R.id.adminContent);
        if (v != null) v.setVisibility(View.INVISIBLE);
    }
    @Override protected void onResume() {
        super.onResume();
        shield();
        checking = true;
        if (!ServiceLocator.session().isLoggedIn()) { goToLogin(null); return; }
        if (!AdminMemory.loginVerified) {
            leaving = true;
            ServiceLocator.session().clear();
            goToLogin("Vui lòng đăng nhập lại để mở phiên quản trị."); return;
        }
        if (AdminMemory.lastInteraction == 0) AdminMemory.lastInteraction = SystemClock.elapsedRealtime();
        checkTimeout();
        if (!leaving) gate.refresh();
    }
    @Override protected void onPause() {
        checking = false;
        shield();
        java.util.List<androidx.appcompat.app.AlertDialog> closing = new java.util.ArrayList<>(dialogs);
        dialogs.clear();
        for (androidx.appcompat.app.AlertDialog dialog : closing) dialog.dismiss();
        timer.removeCallbacks(timeout); super.onPause();
    }
    protected void trackDialog(androidx.appcompat.app.AlertDialog dialog) {
        dialogs.add(dialog);
        dialog.setOnDismissListener(d -> dialogs.remove(dialog));
        android.view.Window window = dialog.getWindow();
        if (window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            Window.Callback original = window.getCallback();
            window.setCallback((Window.Callback) java.lang.reflect.Proxy.newProxyInstance(
                    Window.Callback.class.getClassLoader(), new Class<?>[]{Window.Callback.class}, (proxy, method, args) -> {
                        if (method.getName().equals("dispatchTouchEvent") || method.getName().equals("dispatchKeyEvent")) onUserInteraction();
                        try { return method.invoke(original, args); }
                        catch (java.lang.reflect.InvocationTargetException error) { throw error.getCause(); }
                    }));
        }
    }
    @Override public void onUserInteraction() {
        super.onUserInteraction();
        // Kiểm tra trước khi gia hạn: chạm sau khi quá hạn không mở lại phiên.
        if (SystemClock.elapsedRealtime() - AdminMemory.lastInteraction >= timeoutMillis()) checkTimeout();
        else { AdminMemory.lastInteraction = SystemClock.elapsedRealtime(); timer.removeCallbacks(timeout); timer.postDelayed(timeout,timeoutMillis()); }
    }
    private long timeoutMillis() { return getResources().getInteger(R.integer.admin_idle_minutes) * 60_000L; }
    private void checkTimeout() {
        if (leaving) return;
        long remaining = timeoutMillis() - (SystemClock.elapsedRealtime() - AdminMemory.lastInteraction);
        if (remaining <= 0) {
            leaving = true; shield(); ServiceLocator.session().clear();
            goToLogin("Phiên quản trị đã khóa do không hoạt động. Vui lòng đăng nhập lại.");
        } else { timer.removeCallbacks(timeout); timer.postDelayed(timeout,remaining); }
    }
    protected boolean handleError(Resource<?> r) {
        if (r != null && r.error != null && r.error.httpStatus == 403) {
            if (r.error.is("MFA_REQUIRED")) needMfa(); else denied();
            return true;
        }
        if (r != null && r.error != null && r.error.httpStatus == 401) {
            ServiceLocator.session().clear(); goToLogin(r.error.message); return true;
        }
        return false;
    }
    /** Phiên aal1 của super_admin: chuyển sang bước TOTP, không hiển thị nội dung quản trị. */
    private void needMfa() {
        leaving = true; shield();
        startActivity(new Intent(this, AdminMfaActivity.class));
        finish();
    }
    private void denied() { Toast.makeText(this,"Không đủ quyền quản trị",Toast.LENGTH_LONG).show(); backToUser(); }
    private void backToUser() {
        leaving = true; shield(); AdminMemory.clear();
        startActivity(new Intent(this,MainShellActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }
    @Override protected void onDestroy() { timer.removeCallbacks(timeout); super.onDestroy(); }
}
```

## app/src/main/java/com/example/nutrisnap/ui/admin/FoodEditorActivity.java

```java
package com.example.nutrisnap.ui.admin;

import android.os.Bundle;
import android.view.View;
import android.widget.*;
import androidx.lifecycle.ViewModelProvider;
import com.example.nutrisnap.R;
import com.example.nutrisnap.data.remote.admin.*;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.admin.AdminFoodViewModel;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.gson.*;
import static com.example.nutrisnap.ui.admin.AdminViews.*;
import static com.example.nutrisnap.data.remote.admin.AdminModels.*;

public class FoodEditorActivity extends BaseAdminActivity {
    private AdminFoodViewModel vm;
    private LinearLayout body;
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state); setContentView(R.layout.activity_admin);
        vm=new ViewModelProvider(this).get(AdminFoodViewModel.class);
        if(!vm.loaded) vm.id=getIntent().getLongExtra("food_id",0);
        body=findViewById(R.id.adminBody);
        MaterialToolbar bar=findViewById(R.id.adminToolbar); bar.setTitle("Chi tiết / chỉnh sửa món ăn");
        bar.setNavigationIcon(R.drawable.ic_chevron_left); bar.setNavigationOnClickListener(v -> finish());
        vm.food.observe(this,r -> { if(!handleError(r) && access!=null) render(); });
        vm.result.observe(this,this::showResult);
    }
    private void showResult(com.example.nutrisnap.utils.Event<Resource<JsonObject>> event) {
            if(event==null || access==null) return;
            Resource<JsonObject> r=event.getIfNotHandled(); if(r==null || handleError(r)) return;
            if(r.error!=null) trackDialog(new MaterialAlertDialogBuilder(this).setMessage(r.error.message+(r.error.details==null ? "" : "\n"+r.error.details)).setPositiveButton("Đóng",null).show());
            else if(r.data!=null) trackDialog(new MaterialAlertDialogBuilder(this).setTitle("Đã lưu")
                    .setMessage("Cảnh báo từ server: "+rows(r.data,"warnings")+"\nMón gần trùng: "+rows(r.data,"duplicates"))
                    .setPositiveButton("Đóng",null).show());
    }
    @Override protected boolean hasScreenPermission(Access a) { return a.allows("foods.read"); }
    @Override protected void onAuthorized() {
        findViewById(R.id.adminGuardStatus).setVisibility(View.GONE);
        if(!vm.loaded) vm.load(); else render();
        showResult(vm.result.getValue());
    }
    private void render() {
        body.removeAllViews();
        Resource<JsonObject> r=vm.food.getValue();
        if(r==null || r.status==Resource.Status.LOADING) { text(body,getString(R.string.admin_loading)); return; }
        if(r.error!=null) { text(body,r.error.message); button(body,"Thử lại",vm::load); return; }
        boolean editable=access.allows("foods.write");
        text(body,"Dinh dưỡng trên 100 g. Nội dung được hiển thị như văn bản thuần.");
        for(String k:AdminFoodForm.FIELDS) {
            String label=fieldLabel(k);
            if(k.equals("ingredient_tags")) label="Tag nguyên liệu (ngăn bằng |): meat, poultry, fish, shellfish, egg, milk, peanut, tree_nut, soy, gluten, sesame";
            if(k.equals("source")) choices(body,"Nguồn",new String[]{"VN_FCT","USDA","custom","recipe"},vm.draft.get(k),v -> vm.draft.put(k,v));
            else if(k.equals("food_kind")) choices(body,"Loại",new String[]{"dish","ingredient","drink","snack"},vm.draft.get(k),v -> vm.draft.put(k,v));
            else if(k.equals("needs_verification")) choices(body,"Cần xác minh",new String[]{"false","true"},vm.draft.get(k),v -> vm.draft.put(k,v));
            else field(body,label,vm.draft.get(k),v -> vm.draft.put(k,v)).setEnabled(editable && !vm.writing);
        }
        if(editable) button(body,"Lưu món", () -> {
            try { JsonObject b=AdminFoodForm.body(vm.draft); vm.save(b); }
            catch(IllegalArgumentException error) { Toast.makeText(this,error.getMessage(),Toast.LENGTH_LONG).show(); }
        }).setEnabled(!vm.writing);
        if(vm.id==0) return;
        text(body,"ID: "+vm.id+" • Trạng thái: "+text(r.data,"status"));
        boolean deleted=Boolean.TRUE.equals(AdminActivity.bool(r.data,"is_deleted"));
        if(editable) button(body,deleted ? "Khôi phục món" : "Xóa mềm món", () -> confirm(deleted ? "Khôi phục" : "Xóa mềm",
                () -> vm.write(deleted ? vm.api().restore(vm.id) : vm.api().delete(vm.id),false)));
        text(body,"Tên gọi khác (alias)");
        for(JsonElement e:rows(r.data,"aliases")) {
            JsonObject a=e.getAsJsonObject(); text(body,text(a,"alias"));
            if(editable) button(body,"Xóa alias: "+text(a,"alias"), () -> confirm("Xóa alias "+text(a,"alias"),
                    () -> vm.write(vm.api().deleteAlias(vm.id,a.get("id").getAsLong()),false)));
        }
        if(editable) {
            TextInputEditText alias=field(body,"Alias mới (1–120 ký tự)","",v -> {});
            button(body,"Thêm alias", () -> {
                String value=alias.getText().toString().trim();
                if(value.isEmpty() || value.length()>120) { alias.setError("Nhập 1–120 ký tự"); return; }
                JsonObject b=new JsonObject(); b.addProperty("alias",value); vm.write(vm.api().alias(vm.id,b),false);
            });
        }
    }
    private static String fieldLabel(String key) {
        switch(key) {
            case "code": return "Mã món (chữ thường không dấu, số, dấu -)";
            case "name_vi": return "Tên món tiếng Việt";
            case "name_en": return "Tên tiếng Anh (tùy chọn)";
            case "category": return "Nhóm món";
            case "kcal_100g": return "Năng lượng (kcal/100 g)";
            case "protein_100g": return "Protein (g/100 g)";
            case "carb_100g": return "Carbohydrate (g/100 g)";
            case "fat_100g": return "Chất béo (g/100 g)";
            case "fiber_100g": return "Chất xơ (g/100 g, tùy chọn)";
            case "sodium_mg_100g": return "Natri (mg/100 g, tùy chọn)";
            case "default_serving_g": return "Khẩu phần mặc định (g)";
            case "serving_label": return "Tên khẩu phần (tùy chọn)";
            case "source_ref": return "Nguồn tham chiếu (bắt buộc)";
            default: return key;
        }
    }
    private void confirm(String action,Runnable run) {
        trackDialog(new MaterialAlertDialogBuilder(this).setTitle(action)
                .setMessage("Món: "+vm.draft.get("name_vi")+"\nID: "+vm.id+"\nBạn xác nhận thao tác này?")
                .setPositiveButton("Xác nhận",(d,w) -> run.run()).setNegativeButton("Hủy",null).show());
    }
}
```

## app/src/main/java/com/example/nutrisnap/viewmodel/admin/AdminFoodViewModel.java

```java
package com.example.nutrisnap.viewmodel.admin;

import androidx.lifecycle.*;
import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.remote.admin.*;
import com.example.nutrisnap.utils.*;
import com.google.gson.*;
import java.util.*;
import retrofit2.Call;

public class AdminFoodViewModel extends ViewModel {
    private final AdminRepository repository=ServiceLocator.admin();
    public long id;
    public boolean loaded, writing;
    public Map<String,String> draft=AdminFoodForm.defaults();
    public final MutableLiveData<Resource<JsonObject>> food=new MutableLiveData<>();
    public final MutableLiveData<Event<Resource<JsonObject>>> result=new MutableLiveData<>();
    private final Runnable cleaner=() -> { draft.clear(); food.postValue(null); result.postValue(null); loaded=false; };
    public AdminFoodViewModel() { AdminMemory.register(cleaner); }
    public void load() {
        if(id==0) { loaded=true; food.setValue(Resource.success(new JsonObject())); return; }
        food.setValue(Resource.loading());
        repository.execute(repository.api.food(id),r -> {
            if(r.data!=null) {
                draft=AdminFoodForm.defaults();
                for(String k:AdminFoodForm.FIELDS) if(r.data.has(k) && !r.data.get(k).isJsonNull()) {
                    if(k.equals("ingredient_tags")) {
                        List<String> tags=new ArrayList<>(); for(JsonElement t:r.data.getAsJsonArray(k)) tags.add(t.getAsString()); draft.put(k,String.join("|",tags));
                    } else draft.put(k,r.data.get(k).getAsString());
                }
                loaded=true;
            }
            food.setValue(r);
        });
    }
    public AdminApi api() { return repository.api; }
    public void save(JsonObject b) { write(id==0 ? api().create(b) : api().update(id,b),true); }
    public void write(Call<JsonObject> call,boolean saving) {
        if(writing) return; writing=true;
        repository.execute(call,r -> {
            writing=false;
            if(r.data!=null && saving && r.data.has("food")) id=r.data.getAsJsonObject("food").get("id").getAsLong();
            result.setValue(new Event<>(r));
            if(r.status==Resource.Status.SUCCESS) load();
        });
    }
    @Override protected void onCleared() { AdminMemory.remove(cleaner); draft.clear(); }
}
```

## app/src/main/java/com/example/nutrisnap/viewmodel/admin/AdminGateViewModel.java

```java
package com.example.nutrisnap.viewmodel.admin;

import androidx.lifecycle.*;
import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.remote.admin.*;
import com.example.nutrisnap.utils.Resource;

public class AdminGateViewModel extends ViewModel {
    private final AdminRepository repository;
    private final MutableLiveData<Resource<AdminModels.Access>> access = new MutableLiveData<>();
    private int request;
    private final Runnable cleaner = () -> { request++; repositoryCancel(); access.postValue(null); };
    public AdminGateViewModel() { this(ServiceLocator.admin()); }
    public AdminGateViewModel(AdminRepository repository) {
        this.repository = repository;
        AdminMemory.register(cleaner);
    }
    private void repositoryCancel() { repository.cancel(); }
    public LiveData<Resource<AdminModels.Access>> access() { return access; }
    public void refresh() {
        int id = ++request;
        access.setValue(Resource.loading());
        repository.me(r -> { if (id == request) access.setValue(r); });
    }
    @Override protected void onCleared() { request++; AdminMemory.remove(cleaner); }
}
```

## app/src/main/java/com/example/nutrisnap/viewmodel/admin/AdminListViewModel.java

```java
package com.example.nutrisnap.viewmodel.admin;

import androidx.lifecycle.*;
import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.remote.*;
import com.example.nutrisnap.data.remote.admin.*;
import com.example.nutrisnap.utils.*;
import com.google.gson.*;
import java.time.*;
import java.util.*;
import okhttp3.*;
import retrofit2.Call;

/** Bộ lọc, trang và kết quả chỉ sống trong ViewModel; xoay giữ được, logout xóa hết. */
public class AdminListViewModel extends ViewModel {
    public static final int MAX_CSV_BYTES = 2 * 1024 * 1024;
    public static final int MAX_CSV_ROWS = 1000;
    private final AdminRepository repository;
    public String section = "dashboard", query = "", filter = "", category = "", deleted = "false";
    public String actor = "", entity = "", from = "", to = "";
    public int offset, days = 7;
    public final MutableLiveData<Resource<JsonObject>> page = new MutableLiveData<>();
    public final MutableLiveData<Resource<JsonObject>> detail = new MutableLiveData<>();
    public final MutableLiveData<Resource<JsonObject>> preview = new MutableLiveData<>();
    public final MutableLiveData<Event<Resource<JsonObject>>> mutation = new MutableLiveData<>();
    public boolean writing, readingCsv;
    public String previewQuery = "", previewFilter = "all";
    public String selectedUserId = "";
    private String commitKey;
    private long previewExpires;
    private int request, detailRequest, previewRequest;
    private final Runnable cleaner = () -> {
        request++; detailRequest++; previewRequest++; repositoryCancel();
        page.postValue(null); detail.postValue(null); preview.postValue(null); mutation.postValue(null);
        query = filter = category = actor = entity = from = to = previewQuery = "";
        selectedUserId = "";
        commitKey = null; writing = readingCsv = false;
    };
    public AdminListViewModel() { this(ServiceLocator.admin()); }
    public AdminListViewModel(AdminRepository repository) { this.repository = repository; AdminMemory.register(cleaner); }
    private void repositoryCancel() { repository.cancel(); }
    public void select(String value) {
        if (!section.equals(value)) {
            section = value; offset = 0; query = filter = category = "";
            // Đưa trang về loading trước khi xóa chi tiết: observer không được vẽ dữ liệu của mục cũ.
            load(); detail.setValue(null); return;
        }
        load();
    }
    public void load() {
        int id = ++request;
        page.setValue(Resource.loading());
        ApiCall.Listener<JsonObject> listener = r -> { if (id == request) page.setValue(r); };
        if (section.equals("dashboard")) {
            LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
            repository.execute(repository.api.overview(today.minusDays(days-1).toString(), today.toString()), listener);
            return;
        }
        Map<String,String> filters = new HashMap<>();
        filters.put("offset", String.valueOf(offset)); filters.put("page_size", "20");
        if (section.equals("audit-logs")) {
            put(filters, "action", query); put(filters, "actor_id", actor); put(filters, "entity", entity);
            put(filters, "from", from); put(filters, "to", to);
        } else {
            put(filters,"q",query);
            if (section.equals("foods")) {
                put(filters,"status",filter); put(filters,"category",category); filters.put("is_deleted",deleted);
            } else {
                put(filters,"role",filter); put(filters,"is_locked",category);
            }
        }
        repository.execute(repository.api.list(section, filters), listener);
    }
    private static void put(Map<String,String> m, String k, String v) { if (!v.trim().isEmpty()) m.put(k,v.trim()); }
    public void user(String id) {
        selectedUserId = id;
        int n = ++detailRequest; detail.setValue(Resource.loading());
        repository.execute(repository.api.user(id), r -> { if (n == detailRequest) detail.setValue(r); });
    }
    public void write(Call<JsonObject> call) {
        if (writing) return;
        writing = true;
        repository.execute(call, r -> {
            writing = false;
            mutation.setValue(new Event<>(r));
            if (r.status == Resource.Status.SUCCESS) { detail.setValue(null); load(); }
        });
    }
    public AdminApi api() { return repository.api; }
    public void clearPreview() { ++previewRequest; preview.setValue(null); commitKey = null; previewExpires = 0; }
    public void csv(byte[] bytes) {
        readingCsv = false;
        clearPreview();
        int id = ++previewRequest;
        preview.setValue(Resource.loading());
        if (bytes.length > MAX_CSV_BYTES) {
            preview.setValue(Resource.error(new ApiError(ApiError.Kind.HTTP,413,"CSV_TOO_LARGE","CSV tối đa 2 MiB"))); return;
        }
        MultipartBody.Part part = MultipartBody.Part.createFormData("file", "foods.csv",
                RequestBody.create(MediaType.parse("text/csv"), bytes));
        repository.execute(repository.api.preview(part), r -> {
            if (id != previewRequest) return;
            if (r.data != null && AdminModels.rows(r.data,"rows").size() > MAX_CSV_ROWS) {
                preview.setValue(Resource.error(new ApiError(ApiError.Kind.HTTP,422,"CSV_TOO_MANY_ROWS","CSV tối đa 1.000 dòng"))); return;
            }
            if (r.data != null && AdminModels.canCommit(r.data)) {
                commitKey = UUID.randomUUID().toString();
                previewExpires = System.nanoTime() + 900_000_000_000L;
            }
            preview.setValue(r);
        });
    }
    public boolean canCommit() {
        Resource<JsonObject> r = preview.getValue();
        return !writing && commitKey != null && System.nanoTime() < previewExpires && r != null
                && r.status == Resource.Status.SUCCESS && AdminModels.canCommit(r.data);
    }
    public void commit() {
        if (!canCommit()) return;
        JsonObject body = new JsonObject();
        body.addProperty("preview_token", preview.getValue().data.get("preview_token").getAsString());
        body.addProperty("idempotency_key", commitKey);
        writing = true;
        repository.execute(repository.api.commit(body), r -> {
            writing = false;
            if (r.status == Resource.Status.SUCCESS) { clearPreview(); load(); }
            // Giữ cùng khóa khi lỗi mạng để thử lại không ghi hai lần.
            mutation.setValue(new Event<>(r));
        });
    }
    @Override protected void onCleared() { request++; detailRequest++; previewRequest++; AdminMemory.remove(cleaner); }
}
```

## app/src/main/java/com/example/nutrisnap/viewmodel/admin/AdminMfaViewModel.java

```java
package com.example.nutrisnap.viewmodel.admin;

import androidx.lifecycle.*;
import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.model.TokenResponse;
import com.example.nutrisnap.data.remote.ApiError;
import com.example.nutrisnap.data.remote.admin.*;

/**
 * Nâng phiên admin lên aal2 bằng mã TOTP.
 * - Mã sai: bỏ challenge cũ, lần nhập sau tự tạo challenge mới.
 * - Challenge hết hạn (theo đồng hồ server hoặc server báo): tạo lại rồi xác minh tiếp với cùng mã.
 * - Thành công: lưu token aal2 qua SessionManager (không lưu nếu người dùng đã đăng xuất giữa chừng).
 * Mã TOTP không được giữ trong state/Bundle.
 */
public class AdminMfaViewModel extends ViewModel {
    public enum Step { LOADING, READY, VERIFYING, VERIFIED, BLOCKED }

    public static final class State {
        public final Step step; public final String message; public final boolean fatal;
        /** true: phiên đăng nhập không còn dùng được, màn hình phải đưa về đăng nhập. */
        public final boolean relogin;
        State(Step step, String message, boolean fatal) { this(step, message, fatal, false); }
        State(Step step, String message, boolean fatal, boolean relogin) {
            this.step = step; this.message = message; this.fatal = fatal; this.relogin = relogin;
        }
    }

    /** Lưu token aal2; trả false nếu phiên đã đổi (đăng xuất/đăng nhập khác) trong lúc chờ. */
    public interface SessionSaver { boolean save(TokenResponse t, long generation); }
    public interface Clock { long nowSeconds(); }

    private final MfaRepository repo;
    private final SessionSaver saver;
    private final Clock clock;
    private final long generation;
    private final MutableLiveData<State> state = new MutableLiveData<>();
    private String factorId;
    private MfaRepository.Challenge challenge;
    private boolean retriedExpired;

    public AdminMfaViewModel() {
        this(ServiceLocator.mfa(), (t, g) -> ServiceLocator.session().saveRefreshedSession(t, g),
                () -> System.currentTimeMillis() / 1000, ServiceLocator.session().generation());
    }
    public AdminMfaViewModel(MfaRepository repo, SessionSaver saver, Clock clock, long generation) {
        this.repo = repo; this.saver = saver; this.clock = clock; this.generation = generation;
    }
    public LiveData<State> state() { return state; }

    public void start() {
        if (state.getValue() != null && state.getValue().step != Step.BLOCKED) return;   // giữ khi xoay màn hình
        state.setValue(new State(Step.LOADING, null, false));
        repo.verifiedFactor(r -> {
            if (r.error != null) { fail(r.error); return; }
            factorId = r.data;
            newChallenge(null);
        });
    }

    /** Người dùng bấm "Lấy mã mới": tạo challenge mới. */
    public void resend() {
        if (factorId == null) { start(); return; }
        state.setValue(new State(Step.LOADING, null, false));
        newChallenge("Đã tạo phiên xác thực mới. Nhập mã đang hiển thị trong ứng dụng.");
    }

    public void verify(String code) {
        String c = code == null ? "" : code.trim();
        if (!c.matches("\\d{6}")) { state.setValue(new State(Step.READY, "Mã gồm đúng 6 chữ số.", false)); return; }
        if (factorId == null) { start(); return; }
        state.setValue(new State(Step.VERIFYING, null, false));
        retriedExpired = false;
        if (challenge == null || clock.nowSeconds() >= challenge.expiresAt - 5) {
            repo.challenge(factorId, r -> {
                if (r.error != null) { fail(r.error); return; }
                challenge = r.data; send(c);
            });
        } else send(c);
    }

    private void send(String code) {
        repo.verify(factorId, challenge.id, code, r -> {
            if (r.error == null && r.data != null && r.data.accessToken != null) {
                challenge = null;
                if (saver.save(r.data, generation)) state.setValue(new State(Step.VERIFIED, null, false));
                else state.setValue(new State(Step.BLOCKED, "Phiên đăng nhập đã kết thúc. Vui lòng đăng nhập lại.", true, true));
                return;
            }
            ApiError e = r.error;
            if (e != null && e.is(MfaRepository.CHALLENGE_EXPIRED) && !retriedExpired) {
                retriedExpired = true;   // tạo lại một lần rồi gửi lại cùng mã (mã TOTP còn hiệu lực ~30 giây)
                repo.challenge(factorId, cr -> {
                    if (cr.error != null) { fail(cr.error); return; }
                    challenge = cr.data; send(code);
                });
                return;
            }
            challenge = null;   // mã sai hoặc lỗi khác: lần sau dùng challenge mới
            if (e != null) fail(e);
            else state.setValue(new State(Step.READY, "Không xác thực được, vui lòng thử lại.", false));
        });
    }

    private void newChallenge(String okMessage) {
        repo.challenge(factorId, r -> {
            if (r.error != null) { fail(r.error); return; }
            challenge = r.data;
            state.setValue(new State(Step.READY, okMessage, false));
        });
    }

    private void fail(ApiError e) {
        boolean relogin = e.httpStatus == 401;
        boolean fatal = relogin || e.is(MfaRepository.NOT_ENROLLED) || e.is(MfaRepository.NOT_CONFIGURED);
        state.setValue(new State(fatal ? Step.BLOCKED : Step.READY, e.message, fatal, relogin));
    }
}
```

## app/src/main/java/com/example/nutrisnap/ServiceLocator.java

```java
package com.example.nutrisnap;

import android.content.Context;

import com.example.nutrisnap.data.SessionManager;
import com.example.nutrisnap.data.local.TokenStore;
import com.example.nutrisnap.data.remote.ApiClient;
import com.example.nutrisnap.data.remote.ApiService;
import com.example.nutrisnap.data.repository.AuthRepository;
import com.example.nutrisnap.data.repository.FoodRepository;
import com.example.nutrisnap.data.repository.MealRepository;
import com.example.nutrisnap.data.repository.ProfileRepository;
import com.example.nutrisnap.data.repository.StatsRepository;

/**
 * Nơi tạo và giữ các đối tượng dùng chung (một bản duy nhất cho cả app).
 * Đơn giản hơn thư viện tiêm phụ thuộc (Hilt/Dagger), đủ cho quy mô đồ án.
 */
public final class ServiceLocator {

    private static com.example.nutrisnap.data.repository.AssistantRepository assistantRepository;
    private static SessionManager session;
    private static AuthRepository authRepository;
    private static ProfileRepository profileRepository;
    private static MealRepository mealRepository;
    private static FoodRepository foodRepository;
    private static StatsRepository statsRepository;
    private static com.example.nutrisnap.data.remote.admin.AdminRepository adminRepository;
    private static com.example.nutrisnap.data.remote.admin.MfaRepository mfaRepository;

    private ServiceLocator() { }

    public static synchronized void init(Context context) {
        if (session != null) return;
        session = new SessionManager(new TokenStore(context));
        ApiService api = ApiClient.create(session);
        adminRepository = new com.example.nutrisnap.data.remote.admin.AdminRepository(ApiClient.createAdmin(session));
        mfaRepository = new com.example.nutrisnap.data.remote.admin.MfaRepository(ApiClient.createMfa(session),
                !com.example.nutrisnap.BuildConfig.SUPABASE_PUBLISHABLE_KEY.isEmpty());
        authRepository = new AuthRepository(api, session);
        profileRepository = new ProfileRepository(api);
        mealRepository = new MealRepository(api);
        foodRepository = new FoodRepository(api);
        statsRepository = new StatsRepository(api);
        assistantRepository = new com.example.nutrisnap.data.repository.AssistantRepository(api);
    }

    public static com.example.nutrisnap.data.repository.AssistantRepository assistant() { return assistantRepository; }
    /** Chỉ dùng trong kiểm thử giao diện, không gọi API thật. */
    public static void setAssistantForTest(com.example.nutrisnap.data.repository.AssistantRepository repo, ProfileRepository profile) {
        assistantRepository=repo;profileRepository=profile;
    }

    public static SessionManager session() {
        return session;
    }

    public static com.example.nutrisnap.data.remote.admin.AdminRepository admin() { return adminRepository; }
    public static com.example.nutrisnap.data.remote.admin.MfaRepository mfa() { return mfaRepository; }
    /** Chỉ thay nguồn dữ liệu giao diện trong instrumentation; backend vẫn kiểm quyền độc lập. */
    public static void setAdminForTest(com.example.nutrisnap.data.remote.admin.AdminRepository repository) { adminRepository = repository; }

    public static AuthRepository auth() {
        return authRepository;
    }

    public static ProfileRepository profile() {
        return profileRepository;
    }

    public static MealRepository meals() {
        return mealRepository;
    }

    public static FoodRepository foods() {
        return foodRepository;
    }

    public static StatsRepository stats() {
        return statsRepository;
    }

    /** Chỉ dùng trong unit test. */
    public static void setStatsForTest(StatsRepository stats) {
        statsRepository = stats;
    }

    /** Chỉ dùng trong unit test: thay repository thật bằng bản giả (không gọi mạng). */
    public static void setForTest(MealRepository meals, FoodRepository foods) {
        mealRepository = meals;
        foodRepository = foods;
    }
}
```

## app/src/main/java/com/example/nutrisnap/data/SessionManager.java

```java
package com.example.nutrisnap.data;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.nutrisnap.data.local.TokenStore;
import com.example.nutrisnap.data.model.TokenResponse;
import com.example.nutrisnap.utils.Event;

/**
 * Quản lý phiên đăng nhập: lưu / xóa token và phát sự kiện "phiên hết hạn"
 * để màn hình đang mở đưa người dùng về trang đăng nhập (BaseActivity lắng nghe).
 */
public final class SessionManager {

    private final TokenStore tokenStore;
    private long generation;
    private final Object refreshLock = new Object();
    private final MutableLiveData<Event<String>> sessionExpired = new MutableLiveData<>();

    public SessionManager(TokenStore tokenStore) {
        this.tokenStore = tokenStore;
    }

    public TokenStore tokens() {
        return tokenStore;
    }

    public boolean isLoggedIn() {
        return tokenStore.hasSession();
    }

    public synchronized void saveSession(TokenResponse t) {
        generation++;
        com.example.nutrisnap.data.remote.admin.AdminMemory.clear();
        persistSession(t);
    }

    private void persistSession(TokenResponse t) {
        tokenStore.save(t.accessToken, t.refreshToken, t.expiresIn,
                t.user != null ? t.user.id : null, t.user != null ? t.user.email : null);
    }

    public synchronized long generation() { return generation; }
    public Object refreshLock() { return refreshLock; }

    /** Refresh trả về sau logout không được khôi phục phiên đã xóa. */
    public synchronized boolean saveRefreshedSession(TokenResponse t, long expectedGeneration) {
        if (generation != expectedGeneration || !isLoggedIn()) return false;
        persistSession(t);
        return true;
    }

    /** Đăng xuất chủ động: chỉ xóa token cục bộ. */
    public synchronized void clear() {
        generation++;
        com.example.nutrisnap.data.remote.admin.AdminMemory.clear();
        tokenStore.clear();
    }

    /** Gọi từ luồng mạng khi refresh token cũng hết hạn / bị thu hồi. */
    public synchronized void expire(String reason) {
        generation++;
        com.example.nutrisnap.data.remote.admin.AdminMemory.clear();
        tokenStore.clear();
        sessionExpired.postValue(new Event<>(reason));
    }

    public LiveData<Event<String>> sessionExpired() {
        return sessionExpired;
    }
}
```

## app/src/main/java/com/example/nutrisnap/data/remote/ApiClient.java

```java
package com.example.nutrisnap.data.remote;

import com.example.nutrisnap.BuildConfig;
import com.example.nutrisnap.data.SessionManager;
import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.Interceptor;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.logging.HttpLoggingInterceptor;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

/**
 * Tạo Retrofit / OkHttp dùng chung cả app.
 * Timeout dài vì Render gói free có thể mất ~1 phút để khởi động ở lần gọi đầu.
 */
public final class ApiClient {

    private ApiClient() { }

    /** Gson đổi camelCase (Java) <-> snake_case (API): accessToken <-> access_token. */
    public static final Gson GSON = new GsonBuilder()
            .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
            .create();

    public static ApiService create(SessionManager session) {
        OkHttpClient base = baseClient().build();
        // Retrofit riêng cho việc làm mới token: không có authenticator, không gắn token
        ApiService refreshApi = retrofit(base).create(ApiService.class);

        OkHttpClient client = base.newBuilder()
                .addInterceptor(new AuthInterceptor(session.tokens()))
                .authenticator(new TokenAuthenticator(session, refreshApi))
                .build();
        return retrofit(client).create(ApiService.class);
    }

    /** Không log cả URL admin vì query có thể chứa email hoặc mã người dùng. */
    public static com.example.nutrisnap.data.remote.admin.AdminApi createAdmin(SessionManager session) {
        OkHttpClient base = adminHttpClient();
        ApiService refresh = retrofit(base).create(ApiService.class);
        return retrofit(base.newBuilder().addInterceptor(new AuthInterceptor(session.tokens()))
                .authenticator(new TokenAuthenticator(session, refresh)).build())
                .create(com.example.nutrisnap.data.remote.admin.AdminApi.class);
    }

    /** OkHttp của khu quản trị: timeout cho Render ngủ, không tự gửi lại thao tác ghi; GET gặp kết nối cũ đã đóng thì gửi lại một lần. */
    public static OkHttpClient adminHttpClient() {
        return new OkHttpClient.Builder().retryOnConnectionFailure(false)
                .addInterceptor(new IdempotentRetryInterceptor())
                .connectTimeout(30, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS).callTimeout(150, TimeUnit.SECONDS).build();
    }

    /**
     * Client gọi Supabase Auth cho bước TOTP của admin: chỉ gắn publishable key (công khai) và token của
     * chính người dùng. Không log URL/body (có mã TOTP, token).
     */
    public static com.example.nutrisnap.data.remote.admin.MfaApi createMfa(SessionManager session) {
        OkHttpClient client = new OkHttpClient.Builder().retryOnConnectionFailure(false)
                .connectTimeout(20, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
                .callTimeout(60, TimeUnit.SECONDS)
                .addInterceptor(chain -> chain.proceed(chain.request().newBuilder()
                        .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY).build()))
                .addInterceptor(new AuthInterceptor(session.tokens()))
                .build();
        return new Retrofit.Builder()
                .baseUrl(BuildConfig.SUPABASE_URL.endsWith("/") ? BuildConfig.SUPABASE_URL : BuildConfig.SUPABASE_URL + "/")
                .client(client)
                .addConverterFactory(GsonConverterFactory.create(GSON))
                .build()
                .create(com.example.nutrisnap.data.remote.admin.MfaApi.class);
    }

    private static OkHttpClient.Builder baseClient() {
        OkHttpClient.Builder b = new OkHttpClient.Builder()
                .retryOnConnectionFailure(false) // POST chỉ gửi lại có chủ đích với client_message_id.
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .callTimeout(150, TimeUnit.SECONDS)      // tổng cả các lần thử lại
                .addInterceptor(ApiClient::perRequestReadTimeout)
                .addInterceptor(new RetryInterceptor());
        if (BuildConfig.DEBUG) {
            // Chỉ log dòng "POST /auth/login 200" ở bản debug; KHÔNG log body (có mật khẩu, token)
            HttpLoggingInterceptor logging = new HttpLoggingInterceptor();
            logging.setLevel(HttpLoggingInterceptor.Level.BASIC);
            logging.redactHeader("Authorization");
            b.addInterceptor(logging);
        }
        return b;
    }

    /**
     * Request có header "Read-Timeout-Seconds" (ApiService.SLOW_CALL, ví dụ nhận diện AI) được chờ đọc lâu hơn
     * mức chung 60 s. Header chỉ dùng trong app, bị gỡ trước khi gửi lên server.
     */
    private static Response perRequestReadTimeout(Interceptor.Chain chain) throws IOException {
        Request request = chain.request();
        String seconds = request.header("Read-Timeout-Seconds");
        if (seconds == null) return chain.proceed(request);
        Request stripped = request.newBuilder().removeHeader("Read-Timeout-Seconds").build();
        return chain.withReadTimeout(Integer.parseInt(seconds), TimeUnit.SECONDS).proceed(stripped);
    }

    private static Retrofit retrofit(OkHttpClient client) {
        return new Retrofit.Builder()
                .baseUrl(BuildConfig.BASE_URL)
                .client(client)
                .addConverterFactory(GsonConverterFactory.create(GSON))
                .build();
    }
}
```

## app/src/main/java/com/example/nutrisnap/data/remote/TokenAuthenticator.java

```java
package com.example.nutrisnap.data.remote;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.nutrisnap.data.SessionManager;
import com.example.nutrisnap.data.model.AuthModels.RefreshRequest;
import com.example.nutrisnap.data.model.TokenResponse;

import java.io.IOException;

import okhttp3.Authenticator;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.Route;

/**
 * Xử lý token hết hạn (luồng ở docs/diagrams/seq_u01_u02_xac_thuc.puml):
 * OkHttp gọi authenticate() khi server trả 401. Ta dùng refresh token lấy access token mới
 * rồi gửi lại request cũ. Nếu refresh cũng hết hạn -> xóa phiên, báo về màn hình đăng nhập.
 *
 * synchronized: nhiều request cùng hết hạn một lúc thì chỉ refresh MỘT lần, các request sau
 * thấy token đã đổi thì dùng luôn token mới.
 */
public class TokenAuthenticator implements Authenticator {

    private final SessionManager session;
    private final ApiService refreshApi;   // Retrofit riêng, KHÔNG có authenticator (tránh vòng lặp)

    public TokenAuthenticator(SessionManager session, ApiService refreshApi) {
        this.session = session;
        this.refreshApi = refreshApi;
    }

    @Nullable
    @Override
    public Request authenticate(@Nullable Route route, @NonNull Response response) throws IOException {
        String sentAuth = response.request().header("Authorization");
        if (sentAuth == null) return null;            // request không cần đăng nhập (đăng nhập sai mật khẩu...)
        if (responseCount(response) >= 2) {           // đã thử với token mới mà vẫn 401
            session.expire("Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại.");
            return null;
        }

        // Client thường và client admin dùng chung một khóa, tránh refresh đồng thời.
        synchronized (session.refreshLock()) {
            long generation = session.generation();
            String current = session.tokens().getAccessToken();
            if (current != null && !sentAuth.equals("Bearer " + current)) {
                return withToken(response.request(), current);   // luồng khác vừa làm mới xong
            }
            String refreshToken = session.tokens().getRefreshToken();
            if (refreshToken == null) {
                session.expire("Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại.");
                return null;
            }

            retrofit2.Response<TokenResponse> r = refreshApi.refresh(new RefreshRequest(refreshToken)).execute();
            if (session.generation() != generation) return null;
            if (r.isSuccessful() && r.body() != null) {
                if (!session.saveRefreshedSession(r.body(), generation)) return null;
                return withToken(response.request(), r.body().accessToken);
            }
            if (r.code() == 401 || r.code() == 403) {
                // Refresh token hết hạn / bị thu hồi (đã đăng xuất ở máy khác) / tài khoản bị khóa
                ApiError err = ApiError.fromResponse(r.code(), r.errorBody());
                session.expire(r.code() == 403 ? err.message : "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại.");
            }
            return null;   // lỗi khác (mạng, 5xx): giữ phiên, trả 401 cho màn hình tự xử lý
        }
    }

    private static Request withToken(Request request, String token) {
        return request.newBuilder().header("Authorization", "Bearer " + token).build();
    }

    private static int responseCount(Response response) {
        int count = 1;
        while ((response = response.priorResponse()) != null) count++;
        return count;
    }
}
```

## app/src/main/java/com/example/nutrisnap/data/remote/IdempotentRetryInterceptor.java

```java
package com.example.nutrisnap.data.remote;

import androidx.annotation.NonNull;

import java.io.IOException;
import java.io.InterruptedIOException;

import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Gửi lại MỘT lần cho GET khi kết nối giữ sẵn trong pool đã bị server đóng (hết keep-alive), ví dụ gọi lại
 * /admin/me sau khi người dùng mất một lúc nhập mã TOTP. Lần gửi lại dùng kết nối mới.
 * Không áp dụng cho POST/PUT/DELETE (không tự lặp thao tác ghi), cho timeout (Render đang khởi động,
 * tránh chờ gấp đôi) hoặc call đã hủy.
 */
public class IdempotentRetryInterceptor implements Interceptor {

    @NonNull
    @Override
    public Response intercept(@NonNull Chain chain) throws IOException {
        Request request = chain.request();
        try {
            return chain.proceed(request);
        } catch (IOException e) {
            if (!"GET".equals(request.method()) || e instanceof InterruptedIOException
                    || chain.call().isCanceled()) {
                throw e;
            }
            return chain.proceed(request);
        }
    }
}
```

## app/src/main/java/com/example/nutrisnap/data/repository/AuthRepository.java

```java
package com.example.nutrisnap.data.repository;

import com.example.nutrisnap.data.SessionManager;
import com.example.nutrisnap.data.model.AuthModels.ChangePasswordRequest;
import com.example.nutrisnap.data.model.AuthModels.ForgotPasswordRequest;
import com.example.nutrisnap.data.model.AuthModels.LoginRequest;
import com.example.nutrisnap.data.model.AuthModels.MessageResponse;
import com.example.nutrisnap.data.model.AuthModels.RegisterRequest;
import com.example.nutrisnap.data.model.AuthModels.RegisterResponse;
import com.example.nutrisnap.data.model.AuthModels.ResetPasswordRequest;
import com.example.nutrisnap.data.model.TokenResponse;
import com.example.nutrisnap.data.remote.ApiCall;
import com.example.nutrisnap.data.remote.ApiService;
import com.example.nutrisnap.utils.Resource;

import okhttp3.ResponseBody;

/**
 * Nghiệp vụ tài khoản (U01, U02, U05 đổi mật khẩu). ViewModel không gọi Retrofit trực tiếp
 * mà qua lớp này; lớp này cũng lưu token sau khi đăng nhập thành công.
 */
public class AuthRepository {

    private final ApiService api;
    private final SessionManager session;

    public AuthRepository(ApiService api, SessionManager session) {
        this.api = api;
        this.session = session;
    }

    public boolean isLoggedIn() {
        return session.isLoggedIn();
    }

    /** Gọi /health để đánh thức máy chủ Render trước khi người dùng thao tác. */
    public void wakeUp(ApiCall.Listener<ResponseBody> listener) {
        ApiCall.enqueue(api.health(), listener);
    }

    public void login(String email, String password, ApiCall.Listener<TokenResponse> listener) {
        ApiCall.enqueue(api.login(new LoginRequest(email.trim(), password)), result -> {
            if (result.status == Resource.Status.SUCCESS && result.data != null) {
                session.saveSession(result.data);
                com.example.nutrisnap.data.remote.admin.AdminMemory.loginVerified = true;
            }
            listener.onResult(result);
        });
    }

    public void register(String email, String password, boolean acceptedTerms,
                         ApiCall.Listener<RegisterResponse> listener) {
        ApiCall.enqueue(api.register(new RegisterRequest(email.trim(), password, acceptedTerms, null)), result -> {
            if (result.status == Resource.Status.SUCCESS && result.data != null && result.data.session != null) {
                session.saveSession(result.data.session);
            }
            listener.onResult(result);
        });
    }

    public void forgotPassword(String email, ApiCall.Listener<MessageResponse> listener) {
        ApiCall.enqueue(api.forgotPassword(new ForgotPasswordRequest(email.trim())), listener);
    }

    public void resetPassword(String email, String code, String newPassword, ApiCall.Listener<MessageResponse> listener) {
        ApiCall.enqueue(api.resetPassword(new ResetPasswordRequest(email.trim(), code.trim(), newPassword)), listener);
    }

    public void changePassword(String current, String newPassword, ApiCall.Listener<MessageResponse> listener) {
        ApiCall.enqueue(api.changePassword(new ChangePasswordRequest(current, newPassword)), listener);
    }

    /** Đăng xuất: báo server thu hồi refresh token (không bắt buộc thành công), rồi xóa token cục bộ. */
    public void logout(Runnable done) {
        com.example.nutrisnap.data.remote.admin.AdminMemory.clear();
        ApiCall.enqueue(api.logout(), result -> {
            session.clear();
            done.run();
        });
    }
}
```

## app/src/main/java/com/example/nutrisnap/data/model/AuthModels.java

```java
package com.example.nutrisnap.data.model;

/** Dữ liệu gửi / nhận của các API /auth/* (khớp backend/app/schemas/auth.py). */
public final class AuthModels {

    private AuthModels() { }

    public static class RegisterRequest {
        public final String email;
        public final String password;
        public final boolean acceptedTerms;
        public final String displayName;

        public RegisterRequest(String email, String password, boolean acceptedTerms, String displayName) {
            this.email = email;
            this.password = password;
            this.acceptedTerms = acceptedTerms;
            this.displayName = displayName;
        }
    }

    public static class RegisterResponse {
        public boolean requiresEmailConfirmation;
        public TokenResponse session;          // null nếu phải xác nhận email trước
    }

    public static class LoginRequest {
        public final String email;
        public final String password;

        public LoginRequest(String email, String password) {
            this.email = email;
            this.password = password;
        }
    }

    public static class RefreshRequest {
        public final String refreshToken;

        public RefreshRequest(String refreshToken) {
            this.refreshToken = refreshToken;
        }
    }

    public static class ForgotPasswordRequest {
        public final String email;

        public ForgotPasswordRequest(String email) {
            this.email = email;
        }
    }

    public static class ResetPasswordRequest {
        public final String email;
        public final String code;
        public final String newPassword;

        public ResetPasswordRequest(String email, String code, String newPassword) {
            this.email = email;
            this.code = code;
            this.newPassword = newPassword;
        }
    }

    public static class ChangePasswordRequest {
        public final String currentPassword;
        public final String newPassword;

        public ChangePasswordRequest(String currentPassword, String newPassword) {
            this.currentPassword = currentPassword;
            this.newPassword = newPassword;
        }
    }

    public static class MessageResponse {
        public String message;
    }
}
```

## app/src/main/java/com/example/nutrisnap/ui/main/MainShellActivity.java

```java
package com.example.nutrisnap.ui.main;

import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.ViewModelProvider;

import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.MealModels.MealOut;
import com.example.nutrisnap.data.remote.ApiClient;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.ui.diary.DiaryFragment;
import com.example.nutrisnap.ui.diary.MealActionHost;
import com.example.nutrisnap.ui.meal.CaptureActivity;
import com.example.nutrisnap.ui.meal.RecognizeResultActivity;
import com.example.nutrisnap.ui.profile.MeFragment;
import com.example.nutrisnap.ui.stats.StatsFragment;
import com.example.nutrisnap.utils.DateUtils;
import com.example.nutrisnap.viewmodel.MealActionsViewModel;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointBackward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.Locale;

/**
 * Khung chính: thanh điều hướng dưới (Hôm nay, Nhật ký, Thống kê, Hồ sơ) + nút "Chụp món" nổi bật.
 *
 * Giữ trạng thái từng tab: 4 fragment được THÊM một lần rồi chỉ ẩn / hiện (không replace), nên chuyển tab
 * không tạo lại màn hình, không gọi mạng lại, giữ vị trí cuộn. Tab đang chọn lưu trong savedInstanceState.
 * Xử lý chung Sửa / Sao chép / Xóa bữa ăn cho trang chủ và nhật ký (MealActionHost).
 */
public class MainShellActivity extends BaseActivity implements MealActionHost {

    private static final Locale VI = new Locale("vi", "VN");
    private static final String STATE_TAB = "tab";
    private static final String STATE_COPY_MEAL = "copy_meal";
    private static final String STATE_COPY_DATE = "copy_date";
    private static final String TAG_COPY_DATE = "copy_date_picker";
    private static final String TAG_COPY_TIME = "copy_time_picker";
    private static final int[] TAB_IDS = {R.id.nav_home, R.id.nav_diary, R.id.nav_stats, R.id.nav_profile};
    private static final String[] TAB_TAGS = {"tab_home", "tab_diary", "tab_stats", "tab_profile"};

    private MealActionsViewModel actions;
    private BottomNavigationView nav;
    private int currentTab = R.id.nav_home;
    @Nullable private String copyMealJson;      // bữa đang sao chép (giữ qua xoay màn hình)
    @Nullable private LocalDate copyDate;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main_shell);
        actions = new ViewModelProvider(this).get(MealActionsViewModel.class);

        if (savedInstanceState != null) {
            currentTab = savedInstanceState.getInt(STATE_TAB, R.id.nav_home);
            copyMealJson = savedInstanceState.getString(STATE_COPY_MEAL);
            String d = savedInstanceState.getString(STATE_COPY_DATE);
            copyDate = d != null ? DateUtils.fromApi(d) : null;
        }
        nav = findViewById(R.id.bottomNav);
        nav.setOnItemSelectedListener(item -> {
            showTab(item.getItemId());
            return true;
        });
        nav.setSelectedItemId(currentTab);
        showTab(currentTab);

        // U06: chụp / chọn ảnh món ăn
        findViewById(R.id.fabSnap).setOnClickListener(v -> startActivity(new Intent(this, CaptureActivity.class)));

        actions.message().observe(this, e -> {
            String msg = e.getIfNotHandled();
            if (msg != null) Snackbar.make(findViewById(R.id.fragmentContainer), msg, Snackbar.LENGTH_LONG)
                    .setAnchorView(R.id.fabSnap).show();
        });
        reattachCopyPickers();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        nav.setSelectedItemId(R.id.nav_home);     // vừa lưu bữa ăn xong: về tab Hôm nay
    }

    @Override protected void onResume() {
        super.onResume();
        new ViewModelProvider(this).get(com.example.nutrisnap.viewmodel.admin.AdminGateViewModel.class).refresh();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(STATE_TAB, currentTab);
        out.putString(STATE_COPY_MEAL, copyMealJson);
        out.putString(STATE_COPY_DATE, copyDate != null ? DateUtils.toApi(copyDate) : null);
    }

    private void showTab(int id) {
        currentTab = id;
        FragmentManager fm = getSupportFragmentManager();
        FragmentTransaction tx = fm.beginTransaction().setReorderingAllowed(true);
        for (int i = 0; i < TAB_IDS.length; i++) {
            Fragment f = fm.findFragmentByTag(TAB_TAGS[i]);
            if (TAB_IDS[i] == id) {
                if (f == null) tx.add(R.id.fragmentContainer, createTab(i), TAB_TAGS[i]);
                else tx.show(f);
            } else if (f != null) {
                tx.hide(f);
            }
        }
        tx.commitNow();
    }

    private static Fragment createTab(int i) {
        switch (i) {
            case 1: return new DiaryFragment();
            case 2: return new StatsFragment();
            case 3: return new MeFragment();
            default: return new HomeFragment();
        }
    }

    /** Từ trang chủ: mở nhật ký ở hôm nay. */
    public void openDiary() {
        nav.setSelectedItemId(R.id.nav_diary);
    }

    // ---------- Sửa / Sao chép / Xóa bữa (U10) ----------

    @Override
    public void onEditMeal(@NonNull MealOut meal) {
        startActivity(RecognizeResultActivity.editIntent(this, meal));
    }

    @Override
    public void onDeleteMeal(@NonNull MealOut meal) {
        // Bắt buộc hỏi xác nhận (U10)
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.delete_meal_title)
                .setMessage(getString(R.string.delete_meal_body, String.format(VI, "%,.0f", meal.totalKcal)))
                .setPositiveButton(R.string.action_delete, (d, w) -> actions.delete(meal.id))
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    /** Sao chép: chọn ngày (lịch) rồi chọn giờ; mặc định cùng giờ với bữa gốc. */
    @Override
    public void onCopyMeal(@NonNull MealOut meal) {
        copyMealJson = ApiClient.GSON.toJson(meal);
        MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText(R.string.copy_meal_pick_date)
                .setSelection(DateUtils.toPickerMillis(DateUtils.today()))
                .setCalendarConstraints(new CalendarConstraints.Builder()
                        .setValidator(DateValidatorPointBackward.now()).build())
                .build();
        attachCopyDate(picker);
        picker.show(getSupportFragmentManager(), TAG_COPY_DATE);
    }

    private void attachCopyDate(MaterialDatePicker<Long> picker) {
        picker.addOnPositiveButtonClickListener(sel -> {
            copyDate = DateUtils.fromPickerMillis(sel);
            MealOut meal = copyMeal();
            if (meal == null) return;
            ZonedDateTime orig = DateUtils.parse(meal.eatenAt);
            MaterialTimePicker tp = new MaterialTimePicker.Builder()
                    .setTimeFormat(TimeFormat.CLOCK_24H)
                    .setHour(orig.getHour()).setMinute(orig.getMinute())
                    .setTitleText(R.string.copy_meal_pick_time)
                    .build();
            attachCopyTime(tp);
            tp.show(getSupportFragmentManager(), TAG_COPY_TIME);
        });
    }

    private void attachCopyTime(MaterialTimePicker picker) {
        picker.addOnPositiveButtonClickListener(v -> {
            MealOut meal = copyMeal();
            if (meal != null && copyDate != null) {
                actions.copy(meal.id, copyDate, LocalTime.of(picker.getHour(), picker.getMinute()), null);
            }
            copyMealJson = null;
            copyDate = null;
        });
    }

    @SuppressWarnings("unchecked")
    private void reattachCopyPickers() {
        FragmentManager fm = getSupportFragmentManager();
        Fragment d = fm.findFragmentByTag(TAG_COPY_DATE);
        if (d instanceof MaterialDatePicker) attachCopyDate((MaterialDatePicker<Long>) d);
        Fragment t = fm.findFragmentByTag(TAG_COPY_TIME);
        if (t instanceof MaterialTimePicker) attachCopyTime((MaterialTimePicker) t);
    }

    @Nullable
    private MealOut copyMeal() {
        return copyMealJson != null ? ApiClient.GSON.fromJson(copyMealJson, MealOut.class) : null;
    }
}
```

## app/src/main/java/com/example/nutrisnap/ui/profile/MeFragment.java

```java
package com.example.nutrisnap.ui.profile;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.nutrisnap.R;
import com.example.nutrisnap.ui.food.MyFoodsActivity;
import com.example.nutrisnap.ui.stats.WaterActivity;
import com.example.nutrisnap.ui.stats.WeightActivity;
import com.example.nutrisnap.viewmodel.ProfileViewModel;

/** Tab Hồ sơ: tên, email; mở hồ sơ / mục tiêu (U05), "Món của tôi" (U09), cân nặng (U14), nước uống (U13). */
public class MeFragment extends Fragment {

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_me, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        com.example.nutrisnap.viewmodel.admin.AdminGateViewModel gate = new ViewModelProvider(requireActivity())
                .get(com.example.nutrisnap.viewmodel.admin.AdminGateViewModel.class);
        View admin = v.findViewById(R.id.btnMeAdmin);
        // Chỉ hiện khi server xác nhận: /admin/me 200 có quyền admin, hoặc 403 MFA_REQUIRED (server báo đây là
        // super_admin cần TOTP). Lỗi/403 khác hoặc đang tải: ẩn. Không đọc vai trò từ bộ nhớ máy.
        final boolean[] needsMfa = {false};
        gate.access().observe(getViewLifecycleOwner(), r -> {
            boolean ok = r != null && r.status == com.example.nutrisnap.utils.Resource.Status.SUCCESS
                    && r.data != null && r.data.isAdmin();
            needsMfa[0] = r != null && r.error != null && r.error.httpStatus == 403 && r.error.is("MFA_REQUIRED");
            admin.setVisibility(ok || needsMfa[0] ? View.VISIBLE : View.GONE);
        });
        admin.setOnClickListener(b -> startActivity(new Intent(requireContext(), needsMfa[0]
                ? com.example.nutrisnap.ui.admin.AdminMfaActivity.class
                : com.example.nutrisnap.ui.admin.AdminActivity.class)));
        ProfileViewModel vm = new ViewModelProvider(requireActivity()).get(ProfileViewModel.class);
        v.findViewById(R.id.btnMeProfile).setOnClickListener(b ->
                startActivity(new Intent(requireContext(), ProfileActivity.class)));
        v.findViewById(R.id.btnMeFoods).setOnClickListener(b ->
                startActivity(new Intent(requireContext(), MyFoodsActivity.class)));
        v.findViewById(R.id.btnMeWeight).setOnClickListener(b ->
                startActivity(new Intent(requireContext(), WeightActivity.class)));
        v.findViewById(R.id.btnMeWater).setOnClickListener(b ->
                startActivity(new Intent(requireContext(), WaterActivity.class)));
        v.findViewById(R.id.btnMeAi).setOnClickListener(b -> startActivity(new Intent(requireContext(), com.example.nutrisnap.ui.assistant.AssistantActivity.class)));
        v.findViewById(R.id.btnMeAiSettings).setOnClickListener(b -> startActivity(new Intent(requireContext(), com.example.nutrisnap.ui.assistant.AssistantActivity.class)
                .putExtra(com.example.nutrisnap.ui.assistant.AssistantActivity.EXTRA_SETTINGS,true)));
        vm.me().observe(getViewLifecycleOwner(), r -> {
            if (r == null || r.data == null) return;
            String name = r.data.profile != null ? r.data.profile.displayName : null;
            ((TextView) v.findViewById(R.id.tvMeName)).setText(name != null && !name.isEmpty() ? name : getString(R.string.no_name));
            ((TextView) v.findViewById(R.id.tvMeEmail)).setText(r.data.email);
        });
        if (vm.me().getValue() == null) vm.load();
    }
}
```

## app/src/main/AndroidManifest.xml

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools">

    <!-- Gọi backend qua HTTPS -->
    <uses-permission android:name="android.permission.INTERNET" />

    <!-- KHÔNG khai báo quyền CAMERA: app mở camera hệ thống bằng Intent nên không cần quyền.
         (Nếu khai báo CAMERA mà người dùng chưa cấp, ACTION_IMAGE_CAPTURE sẽ bị SecurityException.)
         Chọn ảnh bằng Photo Picker cũng không cần quyền đọc bộ nhớ. -->
    <uses-feature android:name="android.hardware.camera.any" android:required="false" />

    <!-- Android 11+: được phép "thấy" app camera để kiểm tra máy có camera hay không -->
    <queries>
        <intent>
            <action android:name="android.media.action.IMAGE_CAPTURE" />
        </intent>
    </queries>

    <application
        android:name=".NutriSnapApp"
        android:allowBackup="false"
        android:dataExtractionRules="@xml/data_extraction_rules"
        android:fullBackupContent="@xml/backup_rules"
        android:icon="@mipmap/ic_launcher"
        android:label="@string/app_name"
        android:roundIcon="@mipmap/ic_launcher_round"
        android:supportsRtl="true"
        android:usesCleartextTraffic="false"
        android:theme="@style/Theme.NutriSnap">

        <!-- Màn khởi động: quyết định vào Đăng nhập / Thiết lập hồ sơ / Trang chủ -->
        <activity
            android:name=".ui.SplashActivity"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>

        <activity android:name=".ui.auth.LoginActivity" android:windowSoftInputMode="adjustResize" />
        <activity android:name=".ui.auth.RegisterActivity" android:windowSoftInputMode="adjustResize" />
        <activity android:name=".ui.auth.ForgotPasswordActivity" android:windowSoftInputMode="adjustResize" />
        <activity android:name=".ui.profile.ProfileSetupActivity" android:windowSoftInputMode="adjustResize" />
        <activity android:name=".ui.profile.ProfileActivity" />
        <activity android:name=".ui.main.MainShellActivity" android:launchMode="singleTop" />
        <activity android:name=".ui.meal.CaptureActivity" />
        <activity android:name=".ui.meal.RecognizeResultActivity" android:windowSoftInputMode="adjustResize" />
        <activity android:name=".ui.food.MyFoodsActivity" />
        <activity android:name=".ui.food.CustomFoodActivity" android:windowSoftInputMode="adjustResize" />
        <activity android:name=".ui.assistant.AssistantActivity" android:windowSoftInputMode="adjustResize" />
        <activity android:name=".ui.stats.WaterActivity" />
        <activity android:name=".ui.stats.WeightActivity" android:windowSoftInputMode="adjustResize" />
        <activity android:name=".ui.admin.AdminActivity" android:exported="false" android:windowSoftInputMode="adjustResize" />
        <activity android:name=".ui.admin.FoodEditorActivity" android:exported="false" android:windowSoftInputMode="adjustResize" />
        <activity android:name=".ui.admin.AdminMfaActivity" android:exported="false" android:windowSoftInputMode="adjustResize" />

        <!-- Cấp cho app camera quyền GHI tạm thời vào đúng 1 file ảnh trong thư mục cache của NutriSnap -->
        <provider
            android:name="androidx.core.content.FileProvider"
            android:authorities="${applicationId}.fileprovider"
            android:exported="false"
            android:grantUriPermissions="true">
            <meta-data
                android:name="android.support.FILE_PROVIDER_PATHS"
                android:resource="@xml/file_paths" />
        </provider>

        <!-- Android 4.4–10: Google Play services tự cài Photo Picker bản backport -->
        <service
            android:name="com.google.android.gms.metadata.ModuleDependencies"
            android:enabled="false"
            android:exported="false"
            tools:ignore="MissingClass">
            <intent-filter>
                <action android:name="com.google.android.gms.metadata.MODULE_DEPENDENCIES" />
            </intent-filter>
            <meta-data android:name="photopicker_activity:0:required" android:value="" />
        </service>
    </application>

</manifest>
```

## app/src/main/res/layout/activity_admin.xml

```xml
<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android" android:layout_width="match_parent" android:layout_height="match_parent" android:orientation="vertical">
    <com.google.android.material.appbar.MaterialToolbar android:id="@+id/adminToolbar" android:layout_width="match_parent" android:layout_height="wrap_content" />
    <TextView android:layout_width="match_parent" android:layout_height="wrap_content" android:padding="8dp" android:text="@string/admin_loading" android:id="@+id/adminGuardStatus" />
    <LinearLayout android:id="@+id/adminContent" android:layout_width="match_parent" android:layout_height="0dp" android:layout_weight="1" android:orientation="vertical" android:visibility="invisible" android:saveEnabled="false">
        <HorizontalScrollView android:layout_width="match_parent" android:layout_height="wrap_content">
            <LinearLayout android:id="@+id/adminMenu" android:layout_width="wrap_content" android:layout_height="wrap_content" android:orientation="horizontal" />
        </HorizontalScrollView>
        <ScrollView android:id="@+id/adminScroll" android:layout_width="match_parent" android:layout_height="0dp" android:layout_weight="1" android:fillViewport="true" android:saveEnabled="false">
            <LinearLayout android:id="@+id/adminBody" android:layout_width="match_parent" android:layout_height="wrap_content" android:orientation="vertical" android:padding="16dp" android:saveEnabled="false" />
        </ScrollView>
    </LinearLayout>
</LinearLayout>
```

## app/src/main/res/layout/activity_admin_mfa.xml

```xml
<?xml version="1.0" encoding="utf-8"?>
<ScrollView xmlns:android="http://schemas.android.com/apk/res/android" android:layout_width="match_parent" android:layout_height="match_parent" android:fillViewport="true">
    <LinearLayout android:layout_width="match_parent" android:layout_height="wrap_content" android:orientation="vertical" android:padding="24dp">
        <TextView android:layout_width="match_parent" android:layout_height="wrap_content" android:text="@string/admin_mfa_title" android:textAppearance="?attr/textAppearanceHeadlineSmall" />
        <TextView android:layout_width="match_parent" android:layout_height="wrap_content" android:layout_marginTop="8dp" android:text="@string/admin_mfa_hint" />
        <com.google.android.material.textfield.TextInputLayout android:id="@+id/mfaCodeLayout" android:layout_width="match_parent" android:layout_height="wrap_content" android:layout_marginTop="16dp" android:hint="@string/admin_mfa_code">
            <com.google.android.material.textfield.TextInputEditText android:id="@+id/mfaCode" android:layout_width="match_parent" android:layout_height="wrap_content" android:inputType="number" android:maxLength="6" android:importantForAutofill="yes" android:autofillHints="smsOTPCode" android:saveEnabled="false" />
        </com.google.android.material.textfield.TextInputLayout>
        <TextView android:id="@+id/mfaMessage" android:layout_width="match_parent" android:layout_height="wrap_content" android:layout_marginTop="8dp" android:visibility="gone" />
        <com.google.android.material.progressindicator.LinearProgressIndicator android:id="@+id/mfaProgress" android:layout_width="match_parent" android:layout_height="wrap_content" android:layout_marginTop="8dp" android:indeterminate="true" android:visibility="gone" />
        <com.google.android.material.button.MaterialButton android:id="@+id/mfaVerify" android:layout_width="match_parent" android:layout_height="wrap_content" android:layout_marginTop="16dp" android:text="@string/admin_mfa_verify" />
        <com.google.android.material.button.MaterialButton android:id="@+id/mfaResend" style="?attr/materialButtonOutlinedStyle" android:layout_width="match_parent" android:layout_height="wrap_content" android:text="@string/admin_mfa_resend" />
        <com.google.android.material.button.MaterialButton android:id="@+id/mfaCancel" style="?attr/borderlessButtonStyle" android:layout_width="match_parent" android:layout_height="wrap_content" android:text="@string/admin_mfa_cancel" />
    </LinearLayout>
</ScrollView>
```

## app/src/main/res/layout/fragment_me.xml

```xml
<?xml version="1.0" encoding="utf-8"?>
<!-- Tab Hồ sơ: lối vào hồ sơ / mục tiêu (U05) và "Món của tôi" (U09) -->
<androidx.core.widget.NestedScrollView xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:app="http://schemas.android.com/apk/res-auto"
    xmlns:tools="http://schemas.android.com/tools"
    android:layout_width="match_parent"
    android:layout_height="match_parent">

    <LinearLayout
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:orientation="vertical"
        android:padding="@dimen/screen_padding">

        <TextView
            android:layout_width="wrap_content"
            android:layout_height="wrap_content"
            android:text="@string/title_profile"
            android:textAppearance="?attr/textAppearanceHeadlineSmall" />

        <TextView
            android:id="@+id/tvMeName"
            android:layout_width="wrap_content"
            android:layout_height="wrap_content"
            android:layout_marginTop="@dimen/space_m"
            android:textAppearance="?attr/textAppearanceTitleLarge"
            tools:text="Test GD6" />

        <TextView
            android:id="@+id/tvMeEmail"
            android:layout_width="wrap_content"
            android:layout_height="wrap_content"
            android:textAppearance="?attr/textAppearanceBodyMedium"
            tools:text="ban@gmail.com" />

        <com.google.android.material.button.MaterialButton
            android:id="@+id/btnMeProfile"
            style="@style/Widget.Material3.Button.TonalButton"
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:layout_marginTop="@dimen/space_l"
            android:text="@string/action_edit_profile"
            app:icon="@drawable/ic_person" />

        <com.google.android.material.button.MaterialButton
            android:id="@+id/btnMeAdmin" android:layout_width="match_parent" android:layout_height="wrap_content"
            android:text="@string/admin_title" android:visibility="gone" />

        <com.google.android.material.button.MaterialButton
            android:id="@+id/btnMeFoods"
            style="@style/Widget.Material3.Button.TonalButton"
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:layout_marginTop="@dimen/space_s"
            android:text="@string/my_foods_title"
            app:icon="@drawable/ic_diary" />

        <com.google.android.material.button.MaterialButton
            android:id="@+id/btnMeWeight"
            style="@style/Widget.Material3.Button.TonalButton"
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:layout_marginTop="@dimen/space_s"
            android:text="@string/weight_title"
            app:icon="@drawable/ic_stats" />

        <com.google.android.material.button.MaterialButton
            android:id="@+id/btnMeWater"
            style="@style/Widget.Material3.Button.TonalButton"
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:layout_marginTop="@dimen/space_s"
            android:text="@string/water_title"
            app:icon="@drawable/ic_water" />

        <com.google.android.material.button.MaterialButton
            android:id="@+id/btnMeAi" android:layout_width="match_parent" android:layout_height="wrap_content"
            android:text="@string/ai_hub_title" app:icon="@drawable/ic_chat" />
        <com.google.android.material.button.MaterialButton
            android:id="@+id/btnMeAiSettings" android:layout_width="match_parent" android:layout_height="wrap_content"
            android:text="@string/ai_tab_settings" />

        <TextView
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:layout_marginTop="@dimen/space_l"
            android:text="@string/disclaimer_app"
            android:textAppearance="?attr/textAppearanceBodySmall" />
    </LinearLayout>
</androidx.core.widget.NestedScrollView>
```

## app/src/main/res/values/admin.xml

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <string name="admin_title">Quản trị</string>
    <string name="admin_loading">Đang tải. Máy chủ đang khởi động có thể cần khoảng 1 phút…</string>
    <string name="admin_empty">Không có dữ liệu phù hợp</string>
    <integer name="admin_idle_minutes">10</integer>
    <string name="admin_mfa_title">Xác thực quản trị</string>
    <string name="admin_mfa_hint">Nhập mã 6 số đang hiển thị trong ứng dụng xác thực (Google/Microsoft Authenticator) để mở khu quản trị.</string>
    <string name="admin_mfa_code">Mã 6 số</string>
    <string name="admin_mfa_verify">Xác minh</string>
    <string name="admin_mfa_resend">Lấy mã mới</string>
    <string name="admin_mfa_cancel">Về ứng dụng</string>
</resources>
```

## app/build.gradle.kts

```kotlin
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// local.properties không đưa lên Git; chỉ chứa cấu hình máy và khóa CÔNG KHAI (publishable).
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.example.nutrisnap"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.nutrisnap"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Địa chỉ backend (không phải khóa bí mật). App không chứa secret Supabase / Gemini nào; chỉ có publishable key bên dưới.
        buildConfigField("String", "BASE_URL", "\"https://nutrisnap-api-7oc3.onrender.com/\"")

        // GĐ9B: xác thực TOTP của admin gọi thẳng Supabase Auth bằng publishable key (khóa CÔNG KHAI).
        // Đặt trong local.properties (Git bỏ qua): nutrisnap.supabaseUrl, nutrisnap.supabasePublishableKey.
        // Không bao giờ đặt secret/service_role key ở đây.
        val supabaseUrl = localProps.getProperty("nutrisnap.supabaseUrl", "https://rlxveokuxybxexhglyto.supabase.co")
        val publishableKey = localProps.getProperty("nutrisnap.supabasePublishableKey", "")
        require(!publishableKey.startsWith("sb_secret_")) { "Không được đưa secret key vào app" }
        buildConfigField("String", "SUPABASE_URL", "\"$supabaseUrl\"")
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"$publishableKey\"")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        debug {
            // Chỉ dùng khi thử backend trên máy qua adb reverse; bản release luôn dùng Render.
            val testBackend = providers.gradleProperty("nutrisnapDebugBaseUrl").orNull
            if (testBackend != null) {
                require(testBackend == "http://127.0.0.1:8000/") {
                    "Backend thử chỉ được dùng địa chỉ loopback đã quy định"
                }
                buildConfigField("String", "BASE_URL", "\"$testBackend\"")
                // Backend thử nối Supabase test nên TOTP cũng phải gọi đúng project đó, không trộn với production.
                val testSupabase = providers.gradleProperty("nutrisnapDebugSupabaseUrl").orNull
                val testKey = providers.gradleProperty("nutrisnapDebugSupabasePublishableKey").orNull
                require(testSupabase != null && testKey != null) {
                    "Backend thử cần nutrisnapDebugSupabaseUrl và nutrisnapDebugSupabasePublishableKey của project test"
                }
                require(Regex("https://[a-z0-9]+\\.supabase\\.co").matches(testSupabase)
                        && testSupabase != "https://rlxveokuxybxexhglyto.supabase.co") {
                    "Supabase thử phải là project test, không phải production"
                }
                require(testKey.startsWith("sb_publishable_")) { "Chỉ nhận publishable key" }
                buildConfigField("String", "SUPABASE_URL", "\"$testSupabase\"")
                buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"$testKey\"")
            }
        }
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        // java.time (LocalDate, ZonedDateTime...) chỉ có sẵn từ Android 8 (API 26); minSdk 24 cần desugaring
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.activity.ktx)
    implementation(libs.appcompat)
    implementation(libs.constraintlayout)
    implementation(libs.material)
    implementation(libs.recyclerview)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.livedata)
    implementation(libs.lifecycle.viewmodel.savedstate)
    implementation(libs.retrofit)
    implementation(libs.retrofit.gson)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.gson)
    implementation(libs.glide)            // hiển thị ảnh bữa ăn (signed URL)
    implementation(libs.exifinterface)    // đọc hướng xoay EXIF của ảnh
    implementation(libs.swiperefreshlayout)   // kéo để làm mới (trang chủ, nhật ký)
    implementation(libs.mpandroidchart)       // biểu đồ (GĐ7): cột calo / nước, tròn macro, đường cân nặng
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    testImplementation(libs.junit)
    testImplementation(libs.core.testing)     // InstantTaskExecutorRule: test LiveData của ViewModel
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}
```

## gradle/libs.versions.toml

```toml
[versions]
agp = "9.3.3"
junit = "4.13.2"
junitVersion = "1.3.0"
espressoCore = "3.7.0"
appcompat = "1.8.0"
material = "1.14.0"
activityKtx = "1.13.0"
constraintlayout = "2.2.2"
recyclerview = "1.4.0"
retrofit = "2.11.0"
okhttp = "4.12.0"
gson = "2.11.0"
lifecycle = "2.8.7"
glide = "4.16.0"
exifinterface = "1.3.7"
desugarJdkLibs = "2.1.5"
swiperefreshlayout = "1.1.0"
coreTesting = "2.2.0"
mpandroidchart = "v3.1.0"

[libraries]
junit = { group = "junit", name = "junit", version.ref = "junit" }
ext-junit = { group = "androidx.test.ext", name = "junit", version.ref = "junitVersion" }
espresso-core = { group = "androidx.test.espresso", name = "espresso-core", version.ref = "espressoCore" }
appcompat = { group = "androidx.appcompat", name = "appcompat", version.ref = "appcompat" }
material = { group = "com.google.android.material", name = "material", version.ref = "material" }
activity-ktx = { group = "androidx.activity", name = "activity-ktx", version.ref = "activityKtx" }
constraintlayout = { group = "androidx.constraintlayout", name = "constraintlayout", version.ref = "constraintlayout" }
recyclerview = { group = "androidx.recyclerview", name = "recyclerview", version.ref = "recyclerview" }
retrofit = { group = "com.squareup.retrofit2", name = "retrofit", version.ref = "retrofit" }
retrofit-gson = { group = "com.squareup.retrofit2", name = "converter-gson", version.ref = "retrofit" }
okhttp = { group = "com.squareup.okhttp3", name = "okhttp", version.ref = "okhttp" }
okhttp-logging = { group = "com.squareup.okhttp3", name = "logging-interceptor", version.ref = "okhttp" }
gson = { group = "com.google.code.gson", name = "gson", version.ref = "gson" }
lifecycle-viewmodel = { group = "androidx.lifecycle", name = "lifecycle-viewmodel", version.ref = "lifecycle" }
lifecycle-livedata = { group = "androidx.lifecycle", name = "lifecycle-livedata", version.ref = "lifecycle" }
lifecycle-viewmodel-savedstate = { group = "androidx.lifecycle", name = "lifecycle-viewmodel-savedstate", version.ref = "lifecycle" }
glide = { group = "com.github.bumptech.glide", name = "glide", version.ref = "glide" }
exifinterface = { group = "androidx.exifinterface", name = "exifinterface", version.ref = "exifinterface" }
desugar-jdk-libs = { group = "com.android.tools", name = "desugar_jdk_libs", version.ref = "desugarJdkLibs" }
swiperefreshlayout = { group = "androidx.swiperefreshlayout", name = "swiperefreshlayout", version.ref = "swiperefreshlayout" }
mpandroidchart = { group = "com.github.PhilJay", name = "MPAndroidChart", version.ref = "mpandroidchart" }
core-testing = { group = "androidx.arch.core", name = "core-testing", version.ref = "coreTesting" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
```

## settings.gradle.kts

```kotlin
pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // MPAndroidChart chỉ phát hành trên JitPack; giới hạn đúng nhóm này để thư viện khác không bị tải từ JitPack
        maven("https://jitpack.io") {
            content { includeGroup("com.github.PhilJay") }
        }
    }
}

rootProject.name = "NutriSnap"
include(":app")
```

## app/src/test/java/com/example/nutrisnap/admin/AdminViewModelsTest.java

```java
package com.example.nutrisnap.admin;

import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import androidx.lifecycle.ViewModelStore;
import com.example.nutrisnap.data.remote.*;
import com.example.nutrisnap.data.remote.admin.*;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.admin.*;
import com.google.gson.*;
import org.junit.*;
import java.lang.reflect.Proxy;
import java.util.*;
import retrofit2.Call;
import static org.junit.Assert.*;

public class AdminViewModelsTest {
    @Rule public InstantTaskExecutorRule rule=new InstantTaskExecutorRule();
    private final ViewModelStore store=new ViewModelStore();
    private FakeRepository repo;
    private static class Capture {
        String lastMethod;
        JsonObject lastBody;
        int writes;
        final AdminApi api=(AdminApi) Proxy.newProxyInstance(AdminApi.class.getClassLoader(),new Class[]{AdminApi.class},(p,m,args) -> {
            lastMethod=m.getName();
            if(args!=null) for(Object arg:args) if(arg instanceof JsonObject) lastBody=(JsonObject)arg;
            if(m.getName().equals("commit")) writes++;
            return null;
        });
    }
    private static class FakeRepository extends AdminRepository {
        ApiCall.Listener<AdminModels.Access> gate;
        ApiCall.Listener<JsonObject> pending;
        final Capture capture;
        FakeRepository() { this(new Capture()); }
        FakeRepository(Capture capture) { super(capture.api); this.capture=capture; }
        @Override public void me(ApiCall.Listener<AdminModels.Access> callback) { gate=callback; }
        @Override @SuppressWarnings("unchecked") public <T> void execute(Call<T> call,ApiCall.Listener<T> callback) {
            pending=(ApiCall.Listener<JsonObject>)(Object)callback;
        }
    }
    private AdminListViewModel list;
    @Before public void setup() {
        repo=new FakeRepository(); list=new AdminListViewModel(repo); store.put("list",list);
    }
    private static JsonObject json(String value) { return JsonParser.parseString(value).getAsJsonObject(); }
    private static ApiError forbidden() { return new ApiError(ApiError.Kind.HTTP,403,"PERMISSION_DENIED","Không có quyền"); }
    private AdminGateViewModel gate() { AdminGateViewModel v=new AdminGateViewModel(repo); store.put("gate",v); return v; }
    @After public void cleanup() { AdminMemory.clear(); store.clear(); }
    @Test public void gateAllowedDeniedAnd403() {
        AdminGateViewModel v=gate(); v.refresh(); assertEquals(Resource.Status.LOADING,v.access().getValue().status);
        AdminModels.Access a=new AdminModels.Access(); a.role="support"; a.permissions=Arrays.asList("admin.me","users.read");
        repo.gate.onResult(Resource.success(a)); assertTrue(v.access().getValue().data.isAdmin());
        v.refresh(); a=new AdminModels.Access(); a.role="user"; repo.gate.onResult(Resource.success(a)); assertFalse(v.access().getValue().data.isAdmin());
        v.refresh(); repo.gate.onResult(Resource.error(forbidden())); assertEquals(403,v.access().getValue().error.httpStatus); assertNull(v.access().getValue().data);
    }
    @Test public void gateDiscardsOldResponseAndClearsOnLogout() {
        AdminGateViewModel v=gate(); v.refresh(); ApiCall.Listener<AdminModels.Access> old=repo.gate;
        v.refresh(); old.onResult(Resource.success(new AdminModels.Access())); assertEquals(Resource.Status.LOADING,v.access().getValue().status);
        AdminMemory.clear(); repo.gate.onResult(Resource.success(new AdminModels.Access())); assertNull(v.access().getValue());
    }
    @Test public void menusRequireServerPermissions() {
        AdminModels.Access a=new AdminModels.Access();
        for(String role:new String[]{"support","content_admin","super_admin"}) {
            a.role=role; a.permissions=Collections.singletonList("admin.me"); assertTrue(a.menu().isEmpty());
        }
        a.role="support"; a.permissions=Arrays.asList("admin.me","stats.read","users.read"); assertEquals(Arrays.asList("dashboard","users"),a.menu());
        a.role="content_admin"; a.permissions=Arrays.asList("admin.me","stats.read","foods.read"); assertEquals(Arrays.asList("dashboard","foods"),a.menu());
        a.role="super_admin"; a.permissions=Arrays.asList("admin.me","stats.read","foods.read","users.read","audit.read"); assertEquals(4,a.menu().size());
        a.role="user"; assertTrue(a.menu().isEmpty());
    }
    @Test public void foodsAndUsersLoadingEmptyErrorSuccess() {
        for(String section:new String[]{"foods","users"}) {
            list.select(section); assertEquals(Resource.Status.LOADING,list.page.getValue().status);
            repo.pending.onResult(Resource.success(json("{items:[],total:0}"))); assertEquals(0,list.page.getValue().data.getAsJsonArray("items").size());
            list.load(); repo.pending.onResult(Resource.error(forbidden())); assertEquals(Resource.Status.ERROR,list.page.getValue().status);
            list.load(); repo.pending.onResult(Resource.success(json("{items:[{id:1}],total:1}"))); assertEquals(Resource.Status.SUCCESS,list.page.getValue().status);
        }
    }
    @Test public void listDoesNotPublishStalePage() {
        list.select("foods"); ApiCall.Listener<JsonObject> old=repo.pending; list.select("users");
        old.onResult(Resource.success(json("{items:[{name_vi:'food'}],total:1}")));
        assertEquals(Resource.Status.LOADING,list.page.getValue().status);
    }
    @Test public void switchingSectionNeverExposesPreviousPageToObservers() {
        list.load(); repo.pending.onResult(Resource.success(json("{total_users:3,daily:[]}")));
        List<Resource<JsonObject>> seen=new ArrayList<>();
        androidx.lifecycle.Observer<Resource<JsonObject>> observer=d -> seen.add(list.page.getValue());
        list.detail.observeForever(observer);
        seen.clear(); list.select("users"); list.detail.removeObserver(observer);
        assertFalse(seen.isEmpty());
        for(Resource<JsonObject> p:seen) assertEquals(Resource.Status.LOADING,p.status);
    }
    @Test public void csvPreviewNeverCommitsUntilConfirmedAndRetryUsesSameKey() {
        list.csv(new byte[]{1}); assertFalse(list.canCommit());
        repo.pending.onResult(Resource.success(json("{can_commit:true,preview_token:'fixture',rows:[{line:2,action:'add',errors:[],warnings:['Kcal lệch; cần kiểm tra nguồn']}]}")));
        assertTrue(list.canCommit()); assertEquals(0,repo.capture.writes); list.commit(); String key=repo.capture.lastBody.get("idempotency_key").getAsString();
        ApiCall.Listener<JsonObject> first=repo.pending; first.onResult(Resource.error(new ApiError(ApiError.Kind.NETWORK,0,null,"Mất mạng")));
        assertTrue(list.canCommit()); list.commit(); assertEquals(key,repo.capture.lastBody.get("idempotency_key").getAsString()); repo.pending.onResult(Resource.success(json("{processed:1}"))); assertFalse(list.canCommit());
    }
    @Test public void csvRejectsErrorsOversizeAndStalePreview() {
        list.csv(new byte[]{1}); ApiCall.Listener<JsonObject> old=repo.pending;
        list.clearPreview(); old.onResult(Resource.success(json("{can_commit:true,preview_token:'old',rows:[{errors:[]}]}"))); assertFalse(list.canCommit());
        list.csv(new byte[AdminListViewModel.MAX_CSV_BYTES+1]); assertEquals(413,list.preview.getValue().error.httpStatus);
        assertFalse(AdminModels.canCommit(json("{can_commit:true,preview_token:'x',rows:[{errors:['invalid']}]}")));
        assertFalse(AdminModels.canCommit(json("{can_commit:false,preview_token:null,rows:[]}")));
    }
    @Test public void foodFormRejectsNonFiniteAndMacroOverflow() {
        Map<String,String> m=AdminFoodForm.defaults();
        m.put("code","mon-thu"); m.put("name_vi","<b>Phở</b>"); m.put("category","test"); m.put("source_ref","Nguồn thử");
        m.put("kcal_100g","100"); m.put("protein_100g","5"); m.put("carb_100g","10"); m.put("fat_100g","4");
        assertEquals("<b>Phở</b>",AdminFoodForm.body(m).get("name_vi").getAsString());
        m.put("kcal_100g","NaN"); assertThrows(IllegalArgumentException.class,() -> AdminFoodForm.body(m));
        m.put("kcal_100g","100"); m.put("fat_100g","100"); assertThrows(IllegalArgumentException.class,() -> AdminFoodForm.body(m));
    }
    @Test public void registrationSerializationHasNoRole() {
        JsonObject payload=ApiClient.GSON.toJsonTree(new com.example.nutrisnap.data.model.AuthModels.RegisterRequest("fixture@nutrisnap.test","fake-password",true,null)).getAsJsonObject();
        assertFalse(payload.has("role")); assertFalse(payload.has("permissions"));
    }
}
```

## app/src/test/java/com/example/nutrisnap/admin/AdminMfaViewModelTest.java

```java
package com.example.nutrisnap.admin;

import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import com.example.nutrisnap.data.model.TokenResponse;
import com.example.nutrisnap.data.remote.ApiCall;
import com.example.nutrisnap.data.remote.ApiError;
import com.example.nutrisnap.data.remote.admin.MfaRepository;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.admin.AdminMfaViewModel;
import com.example.nutrisnap.viewmodel.admin.AdminMfaViewModel.Step;
import org.junit.*;
import java.util.*;
import static org.junit.Assert.*;

public class AdminMfaViewModelTest {
    @Rule public InstantTaskExecutorRule rule = new InstantTaskExecutorRule();

    /** Repository giả: trả kết quả theo hàng đợi đã chuẩn bị, ghi lại các lần gọi. */
    private static class FakeMfa extends MfaRepository {
        Resource<String> factor = Resource.success("f1");
        final Deque<Resource<Challenge>> challenges = new ArrayDeque<>();
        final Deque<Resource<TokenResponse>> verifies = new ArrayDeque<>();
        final List<String> calls = new ArrayList<>();
        int challengeCount;
        FakeMfa() { super(null, true); }
        @Override public void verifiedFactor(ApiCall.Listener<String> l) { calls.add("factor"); l.onResult(factor); }
        @Override public void challenge(String id, ApiCall.Listener<Challenge> l) {
            challengeCount++; calls.add("challenge");
            l.onResult(challenges.isEmpty() ? Resource.success(new Challenge("c" + challengeCount, 1000)) : challenges.poll());
        }
        @Override public void verify(String f, String c, String code, ApiCall.Listener<TokenResponse> l) {
            calls.add("verify:" + c + ":" + code); l.onResult(verifies.poll());
        }
    }

    private FakeMfa repo;
    private long now;
    private TokenResponse saved;
    private boolean saveAllowed;
    private AdminMfaViewModel vm;

    @Before public void setup() {
        repo = new FakeMfa(); now = 100; saved = null; saveAllowed = true;
        vm = new AdminMfaViewModel(repo, (t, g) -> { if (saveAllowed) saved = t; return saveAllowed; }, () -> now, 7);
    }
    private static TokenResponse token() { TokenResponse t = new TokenResponse(); t.accessToken = "aal2"; t.refreshToken = "r"; return t; }
    private static ApiError err(String code, int status) { return new ApiError(ApiError.Kind.HTTP, status, code, "msg-" + code); }

    @Test public void successSavesAal2SessionThroughSessionManager() {
        vm.start();
        assertEquals(Step.READY, vm.state().getValue().step);
        repo.verifies.add(Resource.success(token()));
        vm.verify("123456");
        assertEquals(Step.VERIFIED, vm.state().getValue().step);
        assertSame("aal2", saved.accessToken);
        assertEquals(Arrays.asList("factor", "challenge", "verify:c1:123456"), repo.calls);
    }

    @Test public void wrongCodeShowsMessageAndNextAttemptUsesNewChallenge() {
        vm.start();
        repo.verifies.add(Resource.error(err(MfaRepository.CODE_INVALID, 422)));
        vm.verify("111111");
        AdminMfaViewModel.State s = vm.state().getValue();
        assertEquals(Step.READY, s.step);
        assertFalse(s.fatal);
        assertEquals("msg-" + MfaRepository.CODE_INVALID, s.message);
        assertNull(saved);
        repo.verifies.add(Resource.success(token()));
        vm.verify("222222");
        assertEquals("verify:c2:222222", repo.calls.get(repo.calls.size() - 1));
        assertEquals(Step.VERIFIED, vm.state().getValue().step);
    }

    @Test public void serverExpiredChallengeIsRecreatedOnceAndRetriedWithSameCode() {
        vm.start();
        repo.verifies.add(Resource.error(err(MfaRepository.CHALLENGE_EXPIRED, 422)));
        repo.verifies.add(Resource.success(token()));
        vm.verify("333333");
        assertEquals(Arrays.asList("factor", "challenge", "verify:c1:333333", "challenge", "verify:c2:333333"), repo.calls);
        assertEquals(Step.VERIFIED, vm.state().getValue().step);
    }

    @Test public void expiredTwiceStopsWithoutLooping() {
        vm.start();
        repo.verifies.add(Resource.error(err(MfaRepository.CHALLENGE_EXPIRED, 422)));
        repo.verifies.add(Resource.error(err(MfaRepository.CHALLENGE_EXPIRED, 422)));
        vm.verify("333333");
        assertEquals(2, repo.calls.stream().filter(c -> c.startsWith("verify")).count());
        assertEquals(Step.READY, vm.state().getValue().step);
    }

    @Test public void locallyExpiredChallengeIsReplacedBeforeVerify() {
        vm.start();
        now = 999;   // còn < 5 giây trước expires_at=1000
        repo.verifies.add(Resource.success(token()));
        vm.verify("444444");
        assertEquals("verify:c2:444444", repo.calls.get(repo.calls.size() - 1));
    }

    @Test public void resendCreatesNewChallenge() {
        vm.start();
        vm.resend();
        assertEquals(2, repo.challengeCount);
        assertEquals(Step.READY, vm.state().getValue().step);
        assertNotNull(vm.state().getValue().message);
    }

    @Test public void invalidFormatDoesNotCallServer() {
        vm.start();
        int before = repo.calls.size();
        vm.verify("12ab");
        vm.verify("1234567");
        assertEquals(before, repo.calls.size());
        assertEquals(Step.READY, vm.state().getValue().step);
    }

    @Test public void notEnrolledIsFatalAndPointsToScript() {
        repo.factor = Resource.error(err(MfaRepository.NOT_ENROLLED, 0));
        vm.start();
        assertEquals(Step.BLOCKED, vm.state().getValue().step);
        assertTrue(vm.state().getValue().fatal);
        assertFalse(vm.state().getValue().relogin);
    }

    @Test public void sessionEndedDuringVerifyIsNotRevived() {
        vm.start();
        saveAllowed = false;   // SessionManager từ chối: người dùng đã đăng xuất
        repo.verifies.add(Resource.success(token()));
        vm.verify("555555");
        assertEquals(Step.BLOCKED, vm.state().getValue().step);
        assertTrue(vm.state().getValue().relogin);
        assertNull(saved);
    }

    @Test public void expiredAuthTokenAsksForLogin() {
        vm.start();
        repo.verifies.add(Resource.error(err("SESSION_EXPIRED", 401)));
        vm.verify("666666");
        assertTrue(vm.state().getValue().relogin);
    }

    @Test public void supabaseErrorsMapToStableCodes() throws Exception {
        java.lang.reflect.Method map = MfaRepository.class.getDeclaredMethod("map", int.class, String.class);
        map.setAccessible(true);
        assertEquals(MfaRepository.CODE_INVALID, ((ApiError) map.invoke(null, 422, "mfa_verification_failed")).code);
        assertEquals(MfaRepository.CHALLENGE_EXPIRED, ((ApiError) map.invoke(null, 422, "mfa_challenge_expired")).code);
        assertEquals(MfaRepository.NOT_ENROLLED, ((ApiError) map.invoke(null, 404, "mfa_factor_not_found")).code);
        assertEquals("RATE_LIMITED", ((ApiError) map.invoke(null, 429, null)).code);
        assertEquals(401, ((ApiError) map.invoke(null, 403, "bad_jwt")).httpStatus);
    }

    @Test public void notConfiguredBuildBlocksWithoutNetwork() {
        MfaRepository unconfigured = new MfaRepository(null, false);
        List<Resource<String>> out = new ArrayList<>();
        unconfigured.verifiedFactor(out::add);
        assertEquals(MfaRepository.NOT_CONFIGURED, out.get(0).error.code);
    }
}
```

## app/src/test/java/com/example/nutrisnap/admin/AdminHttpRetryTest.java

```java
package com.example.nutrisnap.admin;

import com.example.nutrisnap.data.remote.ApiClient;
import org.junit.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import okhttp3.*;
import static org.junit.Assert.*;

/**
 * Tái hiện lỗi sau TOTP: kết nối keep-alive của lần gọi /admin/me trước bị server đóng khi người dùng nhập mã,
 * lần gọi lại dùng kết nối chết trong pool. GET được gửi lại một lần; POST không bao giờ tự gửi lại.
 */
public class AdminHttpRetryTest {
    private ServerSocket server;
    private final List<String> requests = Collections.synchronizedList(new ArrayList<>());
    private final ExecutorService pool = Executors.newCachedThreadPool();

    /** Mỗi kết nối chỉ trả lời một request (giữ keep-alive) rồi đóng, giống server hết thời gian nhàn rỗi. */
    @Before public void start() throws IOException {
        server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        pool.execute(() -> {
            while (!server.isClosed()) {
                try {
                    Socket socket = server.accept();
                    pool.execute(() -> serveOnce(socket));
                } catch (IOException ignored) { return; }
            }
        });
    }

    private void serveOnce(Socket socket) {
        try (Socket s = socket) {
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            String line = in.readLine();
            if (line == null) return;
            requests.add(line.split(" ")[0]);
            int length = 0;
            for (String h; (h = in.readLine()) != null && !h.isEmpty(); )
                if (h.toLowerCase(Locale.ROOT).startsWith("content-length:")) length = Integer.parseInt(h.substring(15).trim());
            for (int i = 0; i < length; i++) in.read();
            OutputStream out = s.getOutputStream();
            out.write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: keep-alive\r\n\r\n{}"
                    .getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (IOException ignored) { }
    }

    @After public void stop() throws IOException { server.close(); pool.shutdownNow(); }

    private String url() { return "http://127.0.0.1:" + server.getLocalPort() + "/admin/me"; }

    private Response call(OkHttpClient client, Request request) throws IOException {
        return client.newCall(request).execute();
    }

    @Test public void getAfterServerClosedPooledConnectionSucceeds() throws Exception {
        OkHttpClient client = ApiClient.adminHttpClient();
        try (Response first = call(client, new Request.Builder().url(url()).build())) { assertEquals(200, first.code()); }
        Thread.sleep(300);   // server đã đóng kết nối nhưng pool phía client vẫn giữ
        try (Response second = call(client, new Request.Builder().url(url()).build())) {
            assertEquals(200, second.code());
        }
        assertEquals(Arrays.asList("GET", "GET"), requests);
    }

    @Test public void postOnDeadPooledConnectionIsNeverResent() throws Exception {
        OkHttpClient client = ApiClient.adminHttpClient();
        try (Response first = call(client, new Request.Builder().url(url()).build())) { assertEquals(200, first.code()); }
        Thread.sleep(300);
        Request post = new Request.Builder().url(url())
                .post(RequestBody.create("{}", MediaType.get("application/json"))).build();
        try (Response r = call(client, post)) {
            // OkHttp tự kiểm tra sức khỏe kết nối trước request không phải GET; nếu POST đi được thì đúng một lần.
            assertEquals(200, r.code());
        } catch (IOException expected) {
            // Hoặc báo lỗi cho người dùng bấm thử lại; không tự gửi lại.
        }
        long posts = requests.stream().filter("POST"::equals).count();
        assertTrue("POST không được gửi quá một lần", posts <= 1);
    }
}
```

## app/src/test/java/com/example/nutrisnap/admin/AdminJsonTest.java

```java
package com.example.nutrisnap.admin;

import com.example.nutrisnap.ui.admin.AdminActivity;
import com.google.gson.JsonParser;
import com.google.gson.JsonObject;
import org.junit.Test;
import static org.junit.Assert.*;

/** Trường boolean thiếu/null/sai kiểu từ server không được làm khu quản trị đóng đột ngột. */
public class AdminJsonTest {
    private static JsonObject json(String s) { return JsonParser.parseString(s).getAsJsonObject(); }

    @Test public void readsBooleanOrNullWithoutThrowing() {
        assertEquals(Boolean.TRUE, AdminActivity.bool(json("{is_locked:true}"), "is_locked"));
        assertEquals(Boolean.FALSE, AdminActivity.bool(json("{is_locked:false}"), "is_locked"));
        assertNull(AdminActivity.bool(json("{}"), "is_locked"));
        assertNull(AdminActivity.bool(json("{is_locked:null}"), "is_locked"));
        assertNull(AdminActivity.bool(json("{is_locked:'yes'}"), "is_locked"));
    }
}
```

## app/src/androidTest/java/com/example/nutrisnap/AdminScenariosTest.java

```java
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
    private void openSection(String label) {
        onView(allOf(withText(label), isDescendantOfA(withId(R.id.adminMenu)))).perform(scrollTo(), click());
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
        onView(withText("Tỷ lệ thành công: Chưa có lượt quét")).perform(scrollTo()).check(matches(isDisplayed()));
        openSection("Món ăn"); onView(withText("Phở bò\npho-bo • approved")).perform(scrollTo()).check(matches(isDisplayed()));
        openSection("Người dùng"); onView(withText("Fixture User\nfixture@nutrisnap.test • user")).perform(scrollTo()).check(matches(isDisplayed()));
        openSection("Nhật ký hệ thống"); onView(withText("status\nTrước: pending\nSau: approved")).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText("Sửa")).check(doesNotExist()); onView(withText("Xóa")).check(doesNotExist());
        openSection("Tổng quan"); onView(withText("Tổng người dùng: 5")).perform(scrollTo()).check(matches(isDisplayed()));
        openSection("Người dùng"); onView(withText("Fixture User\nfixture@nutrisnap.test • user")).perform(scrollTo(), click());
        onView(withText("email: fixture@nutrisnap.test")).perform(scrollTo()).check(matches(isDisplayed()));
        openSection("Món ăn"); onView(withText("Chi tiết người dùng")).check(doesNotExist());
    }

    @Test public void networkErrorShowsRetryWithoutHanging() {
        repository.queue("list", error(ApiError.Kind.NETWORK, 0, "Không có kết nối mạng. Kiểm tra lại."));
        repository.queue("list", error(ApiError.Kind.SERVER_WAKING, 503, "Máy chủ đang khởi động, thử lại sau ít phút."));
        launch(); openSection("Món ăn");
        onView(withText("Không có kết nối mạng. Kiểm tra lại.")).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText("Thử lại")).perform(scrollTo(), click());
        onView(withText("Máy chủ đang khởi động, thử lại sau ít phút.")).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText("Thử lại")).perform(scrollTo(), click());
        onView(withText("Phở bò\npho-bo • approved")).perform(scrollTo()).check(matches(isDisplayed()));
    }

    @Test public void csvCommitNeedsConfirmationAndNetworkRetryReusesKey() {
        launch(); openSection("Món ăn");
        AdminListViewModel vm = vm();
        inst.runOnMainSync(() -> vm.csv("code,name_vi\nmon-a,A\nmon-b,B\n".getBytes()));
        onView(withText("Xem trước CSV • chưa ghi dữ liệu")).perform(scrollTo()).check(matches(isDisplayed()));
        onView(withText("Dòng 3 • Cập nhật • Code: mon-b\nLỗi: []\nCảnh báo: [\"Kcal lệch\"]\nGần trùng: []")).perform(scrollTo()).check(matches(isDisplayed()));
        assertTrue(repository.capture.commitKeys.isEmpty());

        repository.queue("commit", error(ApiError.Kind.NETWORK, 0, "Mất mạng khi nhập CSV"));
        onView(withText("Xác nhận nhập các dòng đã preview")).perform(scrollTo(), click());
        onView(withText("Hủy")).perform(click());
        assertTrue("Hủy không được ghi", repository.capture.commitKeys.isEmpty());

        onView(withText("Xác nhận nhập các dòng đã preview")).perform(scrollTo(), click());
        onView(withText("Xác nhận nhập")).perform(click());
        assertEquals(1, repository.capture.commitKeys.size());
        onView(withText("Xác nhận nhập các dòng đã preview")).perform(scrollTo(), click());
        onView(withText("Xác nhận nhập")).perform(click());
        assertEquals(2, repository.capture.commitKeys.size());
        assertEquals("Thử lại sau lỗi mạng phải dùng cùng idempotency key",
                repository.capture.commitKeys.get(0), repository.capture.commitKeys.get(1));
        onView(withText("Xem trước CSV • chưa ghi dữ liệu")).check(doesNotExist());
    }

    @Test public void csvWithErrorsOrOversizeCannotCommit() {
        launch(); openSection("Món ăn");
        AdminListViewModel vm = vm();
        repository.queue("preview", Resource.success(JsonParser.parseString(
                "{can_commit:false,preview_token:null,rows:[{line:2,code:'',action:'error',errors:['Thiếu cột code'],warnings:[],duplicates:[]}]}").getAsJsonObject()));
        inst.runOnMainSync(() -> vm.csv("name_vi\nA\n".getBytes()));
        onView(withText("Xác nhận nhập các dòng đã preview")).perform(scrollTo()).check(matches(isNotEnabled()));
        inst.runOnMainSync(() -> vm.csv(new byte[AdminListViewModel.MAX_CSV_BYTES + 1]));
        onView(withText("CSV tối đa 2 MiB")).perform(scrollTo()).check(matches(isDisplayed()));
        assertTrue(repository.capture.commitKeys.isEmpty());
    }

    @Test public void backgroundHidesContentRechecksServerAndClosesDialogs() {
        launch(); openSection("Món ăn");
        AdminListViewModel vm = vm();
        inst.runOnMainSync(() -> vm.csv("code\nmon-a\n".getBytes()));
        onView(withText("Xác nhận nhập các dòng đã preview")).perform(scrollTo(), click());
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
        launch(); openSection("Người dùng"); inst.waitForIdleSync();
        assertEquals(1, login.getHits());
        assertFalse(ServiceLocator.session().isLoggedIn());
    }
}
```

## app/src/androidTest/java/com/example/nutrisnap/AdminScreensTest.java

```java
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
    private Instrumentation inst;
    private AdminRepository old;
    private Fake repository;
    private ActivityScenario<AdminActivity> screen;
    private final List<Instrumentation.ActivityMonitor> monitors=new ArrayList<>();
    private static class Capture {
        String method;
        String section;
        int writes;
        final AdminApi api=(AdminApi)Proxy.newProxyInstance(AdminApi.class.getClassLoader(),new Class[]{AdminApi.class},(p,m,args) -> {
            method=m.getName(); if(method.equals("list")) section=String.valueOf(args[0]);
            if(method.equals("changeUser")) writes++; return null;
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
            if(role.equals("support")) a.permissions=Arrays.asList("admin.me","stats.read","users.read","users.lock");
            else if(role.equals("content_admin")) a.permissions=Arrays.asList("admin.me","stats.read","foods.read","foods.write","foods.import");
            else a.permissions=Arrays.asList("admin.me","stats.read","foods.read","foods.write","foods.import","users.read","users.lock","users.role","audit.read");
            cb.onResult(Resource.success(a));
        }
        @Override @SuppressWarnings("unchecked") public <T> void execute(Call<T> call,ApiCall.Listener<T> cb) {
            if(deny) { cb.onResult(Resource.error(new ApiError(ApiError.Kind.HTTP,403,"PERMISSION_DENIED","Không đủ quyền"))); return; }
            String value=capture.method.equals("overview") ? "{total_users:5,new_users:2,scans:3,successful_scans:2,success_rate:0.6667,ai_today:{used:3,budget:450},daily:[{day:'2026-10-26',scans:3}],top_foods:[]}"
                    : "{items:[{id:1,name_vi:'<b>Món thử</b>',code:'mon-thu',status:'approved'}],total:1}";
            String user="{id:'00000000-0000-4000-8000-000000000001',display_name:'Fixture User',email:'fixture@nutrisnap.test',role:'user',is_locked:false,created_at:'2026-10-26'}";
            if(capture.method.equals("list") && "users".equals(capture.section)) value="{items:["+user+"],total:1}";
            if(capture.method.equals("user")) value=user;
            if(capture.method.equals("changeUser")) value="{ok:true}";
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
    @Test public void superAdminMenuSecureFlagAndRotation() {
        launch(); onView(withText("Người dùng")).check(matches(isDisplayed())); onView(withText("Nhật ký hệ thống")).perform(scrollTo()).check(matches(isDisplayed()));
        screen.onActivity(a -> assertTrue((a.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE)!=0));
        screen.recreate(); onView(withText("Người dùng")).perform(scrollTo()).check(matches(isDisplayed()));
    }
    @Test public void contentMenuAndHtmlIsLiteral() {
        repository.role="content_admin"; launch(); onView(withText("Người dùng")).check(doesNotExist()); onView(withText("Nhật ký hệ thống")).check(doesNotExist());
        onView(withText("Món ăn")).perform(click());
        onView(withText("<b>Món thử</b>\nmon-thu • approved")).perform(scrollTo()).check(matches(isDisplayed()));
    }
    @Test public void supportMenuHasNoFoodOrAudit() {
        repository.role="support"; launch(); onView(withText("Người dùng")).check(matches(isDisplayed()));
        onView(withText("Món ăn")).check(doesNotExist()); onView(withText("Nhật ký hệ thống")).check(doesNotExist());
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
        launch(); onView(withText("Người dùng")).perform(scrollTo(),click());
        onView(withText("Fixture User\nfixture@nutrisnap.test • user")).perform(scrollTo(),click());
        onView(withText("Khóa tài khoản")).perform(scrollTo(),click());
        onView(withText("Xác nhận")).perform(click()); assertEquals(0,repository.capture.writes);
        onView(withHint("Lý do bắt buộc (5–500 ký tự)")).perform(replaceText("Khóa tài khoản fixture để kiểm thử"),androidx.test.espresso.action.ViewActions.closeSoftKeyboard());
        onView(withText("Xác nhận")).perform(click()); assertEquals(1,repository.capture.writes);
    }
}
```

## app/src/androidTest/java/com/example/nutrisnap/AdminLiveAccountsTest.java

```java
package com.example.nutrisnap;

import android.app.Instrumentation;
import android.os.ParcelFileDescriptor;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.nutrisnap.data.model.TokenResponse;
import com.example.nutrisnap.data.remote.ApiClient;
import com.example.nutrisnap.data.remote.admin.AdminMemory;
import com.example.nutrisnap.ui.admin.AdminActivity;
import com.example.nutrisnap.ui.main.MainShellActivity;
import com.google.gson.*;
import org.junit.*;
import org.junit.runner.RunWith;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

/** Chỉ script nghiệm thu cung cấp 5 JWT tạm qua file shell, tuyệt đối không qua Git/CLI args. */
@RunWith(AndroidJUnit4.class)
public class AdminLiveAccountsTest {
    @Test public void fiveRealAccountsUseServerPermissionsInApp() throws Exception {
        Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("gd9bLive")));
        assertEquals("http://127.0.0.1:8000/",BuildConfig.BASE_URL);
        JsonArray sessions;
        try(ParcelFileDescriptor output=inst.getUiAutomation().executeShellCommand("cat /data/local/tmp/nutrisnap-gd9b-test-sessions.json");
            InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(output);
            ByteArrayOutputStream bytes=new ByteArrayOutputStream()) {
            byte[] buffer=new byte[8192]; int count;
            while((count=in.read(buffer))!=-1) bytes.write(buffer,0,count);
            sessions=JsonParser.parseString(bytes.toString(StandardCharsets.UTF_8.name())).getAsJsonArray();
        }
        assertEquals(5,sessions.size());
        for(JsonElement element:sessions) {
            JsonObject fixture=element.getAsJsonObject(); String role=fixture.get("role").getAsString();
            TokenResponse token=ApiClient.GSON.fromJson(fixture.get("session"),TokenResponse.class);
            inst.runOnMainSync(() -> { ServiceLocator.session().clear(); ServiceLocator.session().saveSession(token); AdminMemory.loginVerified=true; });
            Instrumentation.ActivityMonitor monitor=null;
            if(role.equals("user")) monitor=inst.addMonitor(MainShellActivity.class.getName(),new Instrumentation.ActivityResult(0,null),true);
            try(ActivityScenario<AdminActivity> screen=ActivityScenario.launch(AdminActivity.class)) {
                if(role.equals("user")) {
                    long deadline=System.currentTimeMillis()+45000;
                    while(monitor.getHits()==0 && System.currentTimeMillis()<deadline) Thread.sleep(100);
                    assertEquals("Người dùng thường phải bị đưa về phần người dùng",1,monitor.getHits());
                } else {
                    AtomicBoolean visible=new AtomicBoolean(); long deadline=System.currentTimeMillis()+45000;
                    while(!visible.get() && System.currentTimeMillis()<deadline) {
                        screen.onActivity(a -> visible.set(a.findViewById(R.id.adminContent).getVisibility()==View.VISIBLE)); Thread.sleep(100);
                    }
                    assertTrue("Phải mở được quản trị khi server cấp quyền",visible.get());
                    screen.onActivity(a -> {
                        List<String> labels=new ArrayList<>(); LinearLayout menu=a.findViewById(R.id.adminMenu);
                        for(int i=0;i<menu.getChildCount();i++) labels.add(((TextView)menu.getChildAt(i)).getText().toString());
                        List<String> expected=role.equals("support") ? Arrays.asList("Tổng quan","Người dùng")
                                : role.equals("content_admin") ? Arrays.asList("Tổng quan","Món ăn")
                                : Arrays.asList("Tổng quan","Món ăn","Người dùng","Nhật ký hệ thống");
                        assertEquals(expected,labels);
                    });
                }
            } finally { if(monitor!=null) inst.removeMonitor(monitor); }
        }
        inst.runOnMainSync(() -> ServiceLocator.session().clear());
    }
}
```

## backend/tests_live/test_gd9a_admin_live.py

```python
"""Supabase thật sau migration 12. Chỉ chạy RUN_LIVE_TESTS=1, trên project test riêng."""
import os
import uuid
import base64
import hashlib
import hmac
import io
import struct
import time
from datetime import datetime, timedelta
from pathlib import Path
from urllib.parse import urlparse
from zoneinfo import ZoneInfo

import pytest
from postgrest.exceptions import APIError
from PIL import Image

from app.core.supabase_client import get_admin_client, get_user_client, new_auth_client
from app.core.config import get_settings
from app.services.admin_import import export_csv
from tests_live.conftest import LiveUser


@pytest.fixture(scope="module")
def admin_accounts(client):
    if get_settings().admin_require_mfa:
        pytest.skip("Test RBAC tạo super_admin tạm aal1: dùng ADMIN_REQUIRE_MFA=false trên project test; thử MFA riêng")
    token = os.environ.get("GD9_SUPER_ADMIN_ACCESS_TOKEN")
    if not token:
        pytest.skip("Cần GD9_SUPER_ADMIN_ACCESS_TOKEN của super_admin trên project test")
    root = {"Authorization": "Bearer " + token}
    response = client.get("/admin/me", headers=root)
    assert response.status_code == 200 and response.json()["role"] == "super_admin", response.text
    accounts = {}
    try:
        for role in ("user", "user_b", "support", "content_admin", "super_admin"):
            person = LiveUser(client, "gd9-" + role)
            accounts[role] = person
            if role not in ("user", "user_b"):
                response = client.put(f"/admin/users/{person.id}/role", headers=root,
                                      json={"role": role, "reason": "Tạo fixture kiểm thử GĐ9"})
                assert response.status_code == 200, response.text
        yield accounts, root
    finally:
        for person in accounts.values():
            person.cleanup()


def test_real_role_matrix(client, admin_accounts):
    accounts, _ = admin_accounts
    for role, person in accounts.items():
        for path, allowed in [("/admin/users", {"support", "super_admin"}),
                              ("/admin/foods", {"content_admin", "super_admin"}),
                              ("/admin/audit-logs", {"super_admin"})]:
            response = client.get(path, headers=person.headers)
            assert response.status_code == (200 if role in allowed else 403), (role, path, response.text)


def test_real_all_admin_routes_deny_user_and_missing_token_is_audited(client, admin_accounts):
    accounts, root = admin_accounts
    response = client.get("/admin/me")
    assert response.status_code == 401
    denied = client.get("/admin/audit-logs", headers=root,
                        params={"action": "permission.denied", "entity": "MISSING_TOKEN"})
    assert denied.status_code == 200 and denied.json()["total"] > 0
    for route in client.app.routes:
        path = getattr(route, "path", "")
        if not path.startswith("/admin/") or path == "/admin/login":
            continue
        path = (path.replace("{food_id}", "1").replace("{alias_id}", "1")
                .replace("{user_id}", accounts["user"].id))
        for method in getattr(route, "methods", set()) - {"HEAD", "OPTIONS"}:
            response = client.request(method, path, headers=accounts["user"].headers)
            assert response.status_code == 403, (method, path, response.status_code)
            second = client.request(method, path, headers=accounts["user_b"].headers)
            assert second.status_code == 403, (method, path, second.status_code)
    response = client.post("/admin/login", json={"email": accounts["user"].email,
                                                "password": accounts["user"].password})
    assert response.status_code == 403


def test_real_role_change_rechecks_existing_jwt(client, admin_accounts):
    accounts, root = admin_accounts
    actor = accounts["support"]
    try:
        response = client.put(f"/admin/users/{actor.id}/role", headers=root,
                              json={"role": "content_admin", "reason": "Thử hiệu lực role trên JWT cũ"})
        assert response.status_code == 200
        assert client.get("/admin/users", headers=actor.headers).status_code == 403
        response = client.get("/admin/foods", headers=actor.headers)
        assert response.status_code == 200, response.text
    finally:
        response = client.put(f"/admin/users/{actor.id}/role", headers=root,
                              json={"role": "support", "reason": "Khôi phục vai trò fixture sau test"})
        assert response.status_code == 200, response.text


@pytest.mark.parametrize("user_key", ["user", "user_b"])
def test_real_postgrest_cannot_elevate_or_call_admin_rpc(client, admin_accounts, user_key):
    accounts, _ = admin_accounts
    person = accounts[user_key]
    db = get_user_client(person.headers["Authorization"].split(" ", 1)[1])
    for payload in ({"role": "super_admin"}, {"is_locked": True, "locked_reason": "forged reason"},
                    {"sessions_revoked_before": None}):
        with pytest.raises(APIError):
            db.table("profiles").update(payload).eq("id", person.id).execute()
    with pytest.raises(APIError):
        db.rpc("admin_execute", {"p_actor": accounts["super_admin"].id, "p_operation": "users.list",
                                 "p_payload": {}, "p_request_id": "forged"}).execute()
    assert client.put("/me", headers=person.headers, json={"role": "super_admin"}).status_code in (200, 422)
    role = get_admin_client().table("profiles").select("role").eq("id", person.id).execute().data[0]["role"]
    assert role == "user"


def test_real_minimal_user_view_and_audit(client, admin_accounts):
    accounts, root = admin_accounts
    person = accounts["user"]
    response = client.get(f"/admin/users/{person.id}", headers=accounts["support"].headers)
    assert response.status_code == 200, response.text
    assert set(response.json()) == {"id", "display_name", "email", "role", "is_locked", "created_at"}
    assert client.get("/admin/users", headers=accounts["content_admin"].headers).status_code == 403
    logs = client.get("/admin/audit-logs", headers=root,
                      params={"actor_id": accounts["support"].id, "action": "users.detail"}).json()
    assert any(log["entity_id"] == person.id for log in logs["items"])
    denied = client.get("/admin/audit-logs", headers=root,
                        params={"actor_id": accounts["content_admin"].id, "action": "permission.denied"}).json()
    assert denied["total"] > 0


def test_real_locked_and_old_refreshed_session_stays_revoked(client, admin_accounts):
    accounts, root = admin_accounts
    target = LiveUser(client, "gd9-lock")
    try:
        session = new_auth_client().auth.sign_in_with_password({"email": target.email, "password": target.password}).session
        token = target.headers["Authorization"].split(" ", 1)[1]
        old_db = get_user_client(token)
        response = client.put(f"/admin/users/{target.id}/lock", headers=root,
                              json={"is_locked": True, "reason": "Khóa để kiểm thử thu hồi phiên"})
        assert response.status_code == 200, response.text
        assert client.get("/me", headers=target.headers).status_code == 403
        assert old_db.table("profiles").select("id").execute().data == []
        # GoTrue có thể cấp JWT mới, nhưng cùng session gốc đã bị NutriSnap thu hồi.
        refreshed = new_auth_client().auth.refresh_session(session.refresh_token).session
        refreshed_headers = {"Authorization": "Bearer " + refreshed.access_token}
        assert client.get("/me", headers=refreshed_headers).status_code == 403
        assert client.put(f"/admin/users/{target.id}/lock", headers=root,
                          json={"is_locked": False, "reason": "Mở khóa sau kiểm thử"}).status_code == 200
        response = client.get("/me", headers=target.headers)
        assert response.status_code == 401 and response.json()["error"]["code"] == "SESSION_REVOKED"
        assert old_db.table("profiles").select("id").execute().data == []
        assert client.get("/me", headers=refreshed_headers).status_code == 401
        response = client.post("/auth/refresh", json={"refresh_token": refreshed.refresh_token})
        assert response.status_code == 401 and response.json()["error"]["code"] == "SESSION_REVOKED"
        # Đăng nhập mới tạo session có created_at mới, được dùng bình thường.
        response = client.post("/auth/login", json={"email": target.email, "password": target.password})
        assert response.status_code == 200, response.text
        new_headers = {"Authorization": "Bearer " + response.json()["access_token"]}
        assert client.get("/me", headers=new_headers).status_code == 200
    finally:
        target.cleanup()


def test_real_no_self_lock_or_support_role_change(client, admin_accounts):
    accounts, _ = admin_accounts
    admin = accounts["super_admin"]
    assert client.put(f"/admin/users/{admin.id}/lock", headers=admin.headers,
                      json={"is_locked": True, "reason": "Thử tự khóa chính mình"}).status_code == 403
    assert client.put(f"/admin/users/{accounts['user'].id}/role", headers=accounts["support"].headers,
                      json={"role": "super_admin", "reason": "Thử thay vai trò trái phép"}).status_code == 403
    assert client.put(f"/admin/users/{admin.id}/lock", headers=accounts["support"].headers,
                      json={"is_locked": True, "reason": "Thử khóa admin trái phép"}).status_code == 403
    assert client.post(f"/admin/users/{admin.id}/reset-password", headers=accounts["support"].headers,
                       json={"reason": "Thử reset admin trái phép"}).status_code == 403


def fixture_food():
    suffix = uuid.uuid4().hex[:12]
    return {"code": "gd9-live-" + suffix, "name_vi": "GD9 món " + suffix, "category": "gd9-test",
            "kcal_100g": 100, "protein_100g": 5, "carb_100g": 10, "fat_100g": 4,
            "source": "custom", "source_ref": "Nguồn kiểm thử GĐ9", "default_serving_g": 100}


def test_real_food_filters_aliases_soft_delete_restore_and_audit(client, admin_accounts):
    accounts, root = admin_accounts
    actor = accounts["content_admin"]
    row = fixture_food()
    row["name_vi"] = "Phở nghiệm thu " + row["code"]
    fid = None
    try:
        response = client.post("/admin/foods", headers=actor.headers, json=row)
        assert response.status_code == 201, response.text
        fid = response.json()["food"]["id"]
        alias = "Bún kiểm thử " + uuid.uuid4().hex[:12]
        response = client.post(f"/admin/foods/{fid}/aliases", headers=actor.headers, json={"alias": alias})
        assert response.status_code == 200, response.text
        detail = client.get(f"/admin/foods/{fid}", headers=actor.headers).json()
        alias_id = next(a["id"] for a in detail["aliases"] if a["alias"] == alias)
        # Tìm không dấu, lọc và phân trang phải qua SQL thật.
        from app.core.text import normalize_text
        filters = {"q": normalize_text(alias), "category": row["category"], "status": "approved", "page_size": 1}
        result = client.get("/admin/foods", headers=actor.headers, params=filters).json()
        assert result["total"] == 1 and result["items"][0]["id"] == fid
        assert client.get("/admin/foods", headers=actor.headers, params=filters | {"offset": 1}).json()["items"] == []
        assert client.delete(f"/admin/foods/{fid}", headers=actor.headers).status_code == 200
        assert client.get("/admin/foods", headers=actor.headers, params=filters).json()["total"] == 0
        assert client.get("/admin/foods", headers=actor.headers,
                          params=filters | {"is_deleted": True}).json()["total"] == 1
        assert client.post(f"/admin/foods/{fid}/restore", headers=actor.headers).status_code == 200
        assert client.delete(f"/admin/foods/{fid}/aliases/{alias_id}", headers=actor.headers).status_code == 200
        assert client.get("/admin/foods", headers=actor.headers, params=filters).json()["total"] == 0
        logs = client.get("/admin/audit-logs", headers=root,
                          params={"actor_id": actor.id, "page_size": 100}).json()["items"]
        actions = {log["action"] for log in logs}
        assert {"foods.save", "foods.delete", "foods.restore", "aliases.add", "aliases.delete"} <= actions
    finally:
        if fid:
            get_admin_client().table("foods").delete().eq("id", fid).execute()


def test_real_stale_preview_rejected_without_overwriting_new_data(client, admin_accounts):
    accounts, _ = admin_accounts
    auth = accounts["content_admin"].headers
    row = fixture_food()
    fid = None
    try:
        created = client.post("/admin/foods", headers=auth, json=row)
        assert created.status_code == 201, created.text
        fid = created.json()["food"]["id"]
        preview = client.post("/admin/foods/import/preview", headers=auth,
                              files={"file": ("foods.csv", export_csv([row]).encode("utf-8"), "text/csv")})
        assert preview.status_code == 200 and preview.json()["can_commit"], preview.text
        changed = row | {"kcal_100g": 200}
        assert client.put(f"/admin/foods/{fid}", headers=auth, json=changed).status_code == 200
        committed = client.post("/admin/foods/import/commit", headers=auth, json={
            "preview_token": preview.json()["preview_token"], "idempotency_key": str(uuid.uuid4())})
        assert committed.status_code == 409, committed.text
        saved = client.get(f"/admin/foods/{fid}", headers=auth)
        assert saved.status_code == 200 and saved.json()["kcal_100g"] == 200
    finally:
        if fid:
            get_admin_client().table("foods").delete().eq("id", fid).execute()


def test_real_dashboard_server_aggregates_and_minimal_user_pagination(client, admin_accounts):
    accounts, _ = admin_accounts
    today = datetime.now(ZoneInfo("Asia/Ho_Chi_Minh")).date()
    for role in ("support", "content_admin", "super_admin"):
        response = client.get("/admin/stats/overview", headers=accounts[role].headers,
                              params={"from": (today - timedelta(days=6)).isoformat(), "to": today.isoformat()})
        assert response.status_code == 200, response.text
        data = response.json()
        assert data["total_users"] >= 5 and len(data["daily"]) == 7
        assert data["new_users"] == sum(day["new_users"] for day in data["daily"])
        assert data["scans"] == sum(day["scans"] for day in data["daily"])
        assert data["successful_scans"] == sum(day["successful_scans"] for day in data["daily"])
        if data["scans"] == 0:
            assert data["success_rate"] is None
        assert "top_foods" in data and "ai_today" in data
        assert not {"email", "display_name", "chat", "weight_kg"}.intersection(data)
    person = accounts["user"]
    response = client.get("/admin/users", headers=accounts["support"].headers,
                          params={"q": person.email, "role": "user", "is_locked": False, "page_size": 1})
    assert response.status_code == 200, response.text
    data = response.json()
    assert data["total"] == 1 and data["items"][0]["id"] == person.id
    assert set(data["items"][0]) == {"id", "display_name", "email", "role", "is_locked", "created_at"}


def test_real_preview_idempotent_commit_and_immutable_audit(client, admin_accounts):
    accounts, root = admin_accounts
    auth = accounts["content_admin"].headers
    row = fixture_food()
    db = get_admin_client()
    try:
        text = export_csv([row]).encode("utf-8")
        preview = client.post("/admin/foods/import/preview", headers=auth,
                              files={"file": ("foods.csv", text, "text/csv")})
        assert preview.status_code == 200, preview.text
        assert preview.json()["can_commit"], preview.text
        assert db.table("foods").select("id").eq("code", row["code"]).execute().data == []
        payload = {"preview_token": preview.json()["preview_token"], "idempotency_key": str(uuid.uuid4())}
        first = client.post("/admin/foods/import/commit", headers=auth, json=payload)
        second = client.post("/admin/foods/import/commit", headers=auth, json=payload)
        assert first.status_code == second.status_code == 200, (first.text, second.text)
        assert first.json() == second.json() == {"processed": 1}
        changed_preview = client.post("/admin/foods/import/preview", headers=auth,
            files={"file": ("foods.csv", export_csv([row | {"kcal_100g": 101}]).encode("utf-8"), "text/csv")})
        assert changed_preview.status_code == 200 and changed_preview.json()["can_commit"]
        conflict = client.post("/admin/foods/import/commit", headers=auth,
            json=payload | {"preview_token": changed_preview.json()["preview_token"]})
        assert conflict.status_code == 409, conflict.text
        assert db.table("foods").select("kcal_100g").eq("code", row["code"]).execute().data[0]["kcal_100g"] == 100
        foods = db.table("foods").select("id").eq("code", row["code"]).execute().data
        assert len(foods) == 1
        logs = client.get("/admin/audit-logs", headers=root, params={"actor_id": accounts["content_admin"].id,
                          "entity": "foods", "action": "foods.commit"}).json()["items"]
        log = next(x for x in logs if x["entity_id"] == str(foods[0]["id"]))
        assert log["request_id"] and log["before"] is None and log["after"]["code"] == row["code"]
        assert not {"owner_id", "created_by", "reviewed_by"}.intersection(log["after"])
        with pytest.raises(APIError):
            db.table("audit_logs").update({"actor_id": None}).eq("id", log["id"]).execute()
        with pytest.raises(APIError):
            db.table("audit_logs").delete().eq("id", log["id"]).execute()
    finally:
        # Chỉ xóa fixture có code UUID riêng; audit tương ứng được giữ nguyên.
        db.table("foods").delete().eq("code", row["code"]).execute()


def test_real_food_update_preserves_meal_snapshot(client, admin_accounts):
    accounts, _ = admin_accounts
    auth = accounts["content_admin"].headers
    row = fixture_food()
    fid = mid = None
    try:
        response = client.post("/admin/foods", headers=auth, json=row)
        assert response.status_code == 201, response.text
        fid = response.json()["food"]["id"]
        meal = client.post("/meals", headers=accounts["user"].headers,
                           json={"meal_type": "lunch", "items": [{"food_id": fid, "grams": 100}]})
        assert meal.status_code == 201, meal.text
        mid = meal.json()["id"]
        old = meal.json()["items"][0]
        assert client.put(f"/admin/foods/{fid}", headers=auth,
                          json=row | {"name_vi": row["name_vi"] + " mới", "kcal_100g": 200}).status_code == 200
        saved = get_admin_client().table("meal_items").select("name_snapshot,kcal,protein,carb,fat") \
            .eq("meal_id", mid).execute().data[0]
        assert saved == {k: old[k] for k in saved}
    finally:
        if mid:
            client.delete(f"/meals/{mid}", headers=accounts["user"].headers)
        if fid:
            get_admin_client().table("foods").delete().eq("id", fid).execute()


def test_real_food_image_upload_strips_exif_and_invalid_image_leaves_no_object(client, admin_accounts):
    accounts, root = admin_accounts
    actor = accounts["content_admin"]
    db = get_admin_client()
    bucket = db.storage.from_("food-images")
    fid = None
    try:
        response = client.post("/admin/foods", headers=actor.headers, json=fixture_food())
        assert response.status_code == 201
        fid = response.json()["food"]["id"]
        prefix = f"admin/{fid}"
        response = client.post(f"/admin/foods/{fid}/image", headers=actor.headers,
                               files={"file": ("fake.jpg", b"not-an-image", "image/jpeg")})
        assert response.status_code == 415
        assert bucket.list(prefix) == []
        image = Image.new("RGB", (48, 32), "green")
        exif = Image.Exif()
        exif[270] = "GD9 EXIF fixture must be removed"
        raw = io.BytesIO()
        image.save(raw, "JPEG", exif=exif)
        response = client.post(f"/admin/foods/{fid}/image", headers=actor.headers,
                               files={"file": ("fixture.jpg", raw.getvalue(), "image/jpeg")})
        assert response.status_code == 200, response.text
        url = response.json()["image_url"]
        key = urlparse(url).path.split("/food-images/", 1)[1]
        assert key.startswith(prefix + "/")
        with Image.open(io.BytesIO(bucket.download(key))) as saved:
            assert saved.format == "JPEG" and saved.getexif() == {}
        food = db.table("foods").select("image_url").eq("id", fid).execute().data[0]
        assert food["image_url"] == url
        for action in ("food.image.upload.requested", "foods.image"):
            logs = client.get("/admin/audit-logs", headers=root,
                              params={"actor_id": actor.id, "action": action, "entity": "foods"})
            assert logs.status_code == 200, logs.text
            assert any(log["entity_id"] == str(fid) for log in logs.json()["items"])
    finally:
        if fid:
            # Chỉ dọn prefix của món fixture vừa tạo; không đụng dữ liệu món khác.
            files = bucket.list(f"admin/{fid}") or []
            if files:
                bucket.remove([f"admin/{fid}/{item['name']}" for item in files])
            db.table("foods").delete().eq("id", fid).execute()


def test_real_super_admin_totp_aal1_denied_aal2_allowed(client, admin_accounts, monkeypatch):
    _, root = admin_accounts
    person = LiveUser(client, "gd9-mfa")
    try:
        response = client.put(f"/admin/users/{person.id}/role", headers=root,
                              json={"role": "super_admin", "reason": "Tạo fixture thử TOTP thật"})
        assert response.status_code == 200
        auth = new_auth_client()
        session = auth.auth.sign_in_with_password({"email": person.email, "password": person.password}).session
        with monkeypatch.context() as patch:
            # Chỉ bật trong tiến trình test, không sửa setting Supabase/Render.
            patch.setattr(get_settings(), "admin_require_mfa", True)
            response = client.get("/admin/me", headers={"Authorization": "Bearer " + session.access_token})
            assert response.status_code == 403 and response.json()["error"]["code"] == "MFA_REQUIRED"
            factor = auth.auth.mfa.enroll({"factor_type": "totp", "friendly_name": "GD9 acceptance fixture"})
            secret = factor.totp.secret
            key = base64.b32decode(secret + "=" * (-len(secret) % 8), casefold=True)
            digest = hmac.new(key, struct.pack(">Q", int(time.time()) // 30), hashlib.sha1).digest()
            offset = digest[-1] & 15
            code = f"{(struct.unpack('>I', digest[offset:offset + 4])[0] & 0x7fffffff) % 1000000:06d}"
            verified = auth.auth.mfa.challenge_and_verify({"factor_id": factor.id, "code": code})
            response = client.get("/admin/me", headers={"Authorization": "Bearer " + verified.access_token})
            assert response.status_code == 200 and response.json()["role"] == "super_admin"
    finally:
        person.cleanup()


def test_real_no_read_path_for_unreported_chat(client, admin_accounts):
    accounts, _ = admin_accounts
    other = accounts["user"].id
    for path in (f"/admin/users/{other}/chat", f"/admin/users/{other}/meals", "/admin/chat"):
        assert client.get(path, headers=accounts["super_admin"].headers).status_code == 404
    assert get_user_client(accounts["support"].headers["Authorization"].split(" ", 1)[1]) \
        .table("chat_messages").select("id").eq("user_id", other).execute().data == []


def test_sql_last_admin_and_atomic_audit():
    # Test này tạm hạ các super_admin khác TRONG transaction rồi ROLLBACK; chỉ project test riêng.
    if os.environ.get("GD9_SQL_TESTS") != "1" or not os.environ.get("GD9_SQL_TEST_DATABASE_URL"):
        pytest.skip("Cần GD9_SQL_TESTS=1 và DSN của project test riêng để test trigger cuối cùng")
    psycopg = pytest.importorskip("psycopg")
    sql = (Path(__file__).resolve().parents[2] / "supabase/tests/gd9a_admin_test.sql").read_text(encoding="utf-8")
    with psycopg.connect(os.environ["GD9_SQL_TEST_DATABASE_URL"], autocommit=True) as connection:
        connection.execute(sql, prepare=False)
```

## backend/scripts/check_gd9b_http.py

```python
"""Nghiệm thu HTTP/curl với 5 tài khoản tổng hợp trên project test riêng.

Không nhận mật khẩu/token qua CLI, không ghi chúng vào báo cáo. Tự khởi động
FastAPI trên loopback; không gọi hoặc thay đổi Render/production.
"""
import argparse
from datetime import datetime, timedelta, timezone
import json
import os
from pathlib import Path
import secrets
import shutil
import socket
import subprocess
import sys
import time
import uuid
from zoneinfo import ZoneInfo

BACKEND = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(BACKEND))
from scripts.accept_gd9a import load_test_env


def curl_status(curl, url, token, method="GET"):
    # Header qua stdin, không xuất hiện trong process arguments hoặc output.
    config = (f'url = "{url}"\nrequest = "{method}"\n'
              f'header = "Authorization: Bearer {token}"\n'
              'silent\noutput = "NUL"\nwrite-out = "%{http_code}"\nmax-time = 90\n')
    result = subprocess.run([curl, "--config", "-"], input=config, text=True,
                            capture_output=True, check=False)
    if result.returncode:
        raise RuntimeError("curl_failed")
    return int(result.stdout)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--env-file", type=Path, required=True)
    parser.add_argument("--android-tests", action="store_true", help="Thử 5 phiên thật trên emulator đang kết nối")
    args = parser.parse_args()
    load_test_env(args.env_file.resolve())
    from app.core.config import get_settings
    from app.core.supabase_client import get_admin_client
    import httpx

    settings = get_settings()
    test_ref = os.environ.get("GD9_TEST_PROJECT_REF")
    if (test_ref != "xlyfwvknsbxtdkyujfdc"
            or settings.supabase_url != f"https://{test_ref}.supabase.co"):
        raise ValueError("Only the authorized test project is allowed")
    curl = shutil.which("curl.exe") or shutil.which("curl")
    if not curl:
        raise RuntimeError("curl_not_installed")
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    base = f"http://127.0.0.1:{port}"
    process = subprocess.Popen([sys.executable, "-m", "uvicorn", "app.main:app", "--host", "127.0.0.1",
                                "--port", str(port), "--no-access-log"], cwd=BACKEND,
                               stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                               creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
    report = {"stage": "GD9B-dot-1", "checked_at": datetime.now(timezone.utc).isoformat(),
              "transport": "curl over HTTP to local FastAPI + real Supabase test", "accounts": [], "passed": False}
    made = []
    android_sessions = []
    adb = None
    fixture_path = BACKEND / ".tools/gd9b_sessions.json"
    device_fixture = "/data/local/tmp/nutrisnap-gd9b-test-sessions.json"
    db = get_admin_client()
    try:
        with httpx.Client(timeout=90) as client:
            for _ in range(60):
                try:
                    if client.get(base + "/health").status_code == 200:
                        break
                except httpx.HTTPError:
                    pass
                time.sleep(.5)
            else:
                raise RuntimeError("local_api_not_ready")
            root = {"Authorization": "Bearer " + os.environ["GD9_SUPER_ADMIN_ACCESS_TOKEN"]}
            assert client.get(base + "/admin/me", headers=root).status_code == 200
            paths = client.get(base + "/openapi.json").json()["paths"]
            today = datetime.now(ZoneInfo("Asia/Ho_Chi_Minh")).date()
            for label, role in (("admin_1", "super_admin"), ("admin_2", "content_admin"),
                                ("admin_3", "support"), ("user_1", "user"), ("user_2", "user")):
                email = f"gd9b-{uuid.uuid4().hex[:12]}@nutrisnap.test"
                password = "Gd9b!" + secrets.token_urlsafe(24)
                person = db.auth.admin.create_user({"email": email, "password": password,
                    "email_confirm": True, "user_metadata": {"accepted_terms": "true"}}).user
                made.append(person.id)
                if role != "user":
                    changed = client.put(base + f"/admin/users/{person.id}/role", headers=root,
                        json={"role": role, "reason": "Tạo fixture kiểm thử HTTP GĐ9B"})
                    assert changed.status_code == 200
                login = client.post(base + "/auth/login", json={"email": email, "password": password})
                assert login.status_code == 200
                token = login.json()["access_token"]
                android_sessions.append({"label": label, "role": role, "session": login.json()})
                checks = []
                for path, allowed in (("/admin/me", {"super_admin", "content_admin", "support"}),
                                      ("/admin/users", {"super_admin", "support"}),
                                      ("/admin/foods", {"super_admin", "content_admin"}),
                                      ("/admin/audit-logs", {"super_admin"}),
                                      ("/admin/stats/overview?from=" + str(today-timedelta(days=6)) + "&to=" + str(today),
                                       {"super_admin", "content_admin", "support"})):
                    status = curl_status(curl, base+path, token)
                    expected = 200 if role in allowed else 403
                    checks.append({"path": path.split("?")[0], "status": status, "expected": expected})
                    assert status == expected
                if role == "user":
                    for path, operations in paths.items():
                        if not path.startswith("/admin/") or path == "/admin/login":
                            continue
                        concrete = path.replace("{food_id}", "1").replace("{alias_id}", "1").replace("{user_id}", person.id)
                        for method in operations:
                            if method not in {"get", "post", "put", "delete", "patch"}:
                                continue
                            status = curl_status(curl, base+concrete, token, method.upper())
                            checks.append({"path": path, "method": method.upper(), "status": status, "expected": 403})
                            assert status == 403
                report["accounts"].append({"account": label, "role": role, "checks": checks, "passed": True})
            if args.android_tests:
                adb = shutil.which("adb") or str(Path("D:/AndroidSDK/platform-tools/adb.exe"))
                fixture_path.parent.mkdir(exist_ok=True)
                fixture_path.write_text(json.dumps(android_sessions), encoding="utf-8")
                for command in ([adb, "reverse", "tcp:8000", f"tcp:{port}"],
                                [adb, "push", str(fixture_path), device_fixture]):
                    subprocess.run(command, capture_output=True, check=True)
                outcome = subprocess.run(["cmd.exe", "/c", "gradlew.bat", "connectedDebugAndroidTest",
                    "-PnutrisnapDebugBaseUrl=http://127.0.0.1:8000/",
                    "-Pandroid.testInstrumentationRunnerArguments.class=com.example.nutrisnap.AdminLiveAccountsTest",
                    "-Pandroid.testInstrumentationRunnerArguments.gd9bLive=true", "--console=plain", "--max-workers=2", "--no-parallel"],
                    cwd=BACKEND.parent, capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=900,
                    env={**os.environ, "ORG_GRADLE_PROJECT_nutrisnapDebugSupabaseUrl": settings.supabase_url,
                         "ORG_GRADLE_PROJECT_nutrisnapDebugSupabasePublishableKey": os.environ["SUPABASE_PUBLISHABLE_KEY"]})
                (BACKEND / ".tools/gd9b_android_live.log").write_text(outcome.stdout + outcome.stderr, encoding="utf-8")
                report["android_live_accounts"] = {"passed": outcome.returncode == 0, "accounts": 5,
                    "class": "com.example.nutrisnap.AdminLiveAccountsTest"}
                assert outcome.returncode == 0
            report["passed"] = True
    except Exception as error:
        report["error_type"] = type(error).__name__
    finally:
        if fixture_path.exists():
            fixture_path.unlink()
        if adb:
            subprocess.run([adb, "shell", "rm", "-f", device_fixture], capture_output=True, check=False)
            subprocess.run([adb, "reverse", "--remove", "tcp:8000"], capture_output=True, check=False)
        for user_id in reversed(made):
            try:
                db.auth.admin.delete_user(user_id)
            except Exception:
                report["cleanup_failed"] = True
                report["passed"] = False
        process.terminate()
        process.wait(timeout=15)
    name = "gd9b_http_android_live.json" if args.android_tests else "gd9b_http.json"
    target = BACKEND.parent / "docs/eval" / name
    target.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"passed": report["passed"], "accounts_checked": len(report["accounts"]),
                      "report": "docs/eval/" + name}))
    return 0 if report["passed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
```

## backend/scripts/check_gd9b_mfa_android.py

```python
"""Nghiệm thu TOTP super_admin trong app Android trên project test riêng.

Tạo một super_admin tạm có TOTP, build APK debug nối FastAPI loopback (ADMIN_REQUIRE_MFA=true chỉ trong
tiến trình con) và Supabase test, rồi điều khiển giao diện thật qua adb/uiautomator:
đăng nhập -> Hồ sơ -> Quản trị -> mã sai -> Lấy mã mới -> mã đúng -> AdminActivity (/admin/me 200).
Không in hay ghi mật khẩu/token/khóa TOTP. Không gọi Render/production. Xóa tài khoản và dữ liệu app khi xong.
"""
import argparse
import base64
from datetime import datetime, timezone
import hashlib
import hmac
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import socket
import struct
import subprocess
import sys
import time
import uuid
import xml.etree.ElementTree as ET

BACKEND = Path(__file__).resolve().parents[1]
ROOT = BACKEND.parent
sys.path.insert(0, str(BACKEND))
from scripts.accept_gd9a import load_test_env

PKG = "com.example.nutrisnap"


def totp(secret: str, step: int) -> str:
    key = base64.b32decode(secret + "=" * (-len(secret) % 8), casefold=True)
    digest = hmac.new(key, struct.pack(">Q", step), hashlib.sha1).digest()
    offset = digest[-1] & 15
    return f"{(struct.unpack('>I', digest[offset:offset + 4])[0] & 0x7fffffff) % 1000000:06d}"


class Device:
    def __init__(self, adb: str):
        self.adb = adb

    def sh(self, *args, check=True):
        return subprocess.run([self.adb, "shell", *args], capture_output=True, text=True,
                              encoding="utf-8", errors="replace", check=check).stdout

    def nodes(self):
        self.sh("uiautomator", "dump", "/sdcard/gd9b_ui.xml", check=False)
        raw = self.sh("cat", "/sdcard/gd9b_ui.xml", check=False)
        try:
            return list(ET.fromstring(raw[raw.index("<?xml"):]).iter("node"))
        except (ValueError, ET.ParseError):
            return []

    def find(self, rid=None, text=None):
        for n in self.nodes():
            if rid and n.get("resource-id") == f"{PKG}:id/{rid}":
                return n
            if text and text in (n.get("text") or ""):
                return n
        return None

    def wait(self, predicate, seconds=90, label="ui"):
        deadline = time.time() + seconds
        while time.time() < deadline:
            found = predicate()
            if found is not None and found is not False:
                return found
            time.sleep(1)
        raise TimeoutError(label)

    def tap(self, node):
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
        self.sh("input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))

    def type_into(self, rid, value):
        # Giá trị chỉ gồm chữ/số/@/./-, không cần escape shell. Gõ lại nếu bàn phím làm mất ký tự.
        assert re.fullmatch(r"[A-Za-z0-9@.\-]+", value)
        for _ in range(3):
            node = self.wait(lambda: self.find(rid), label=rid)
            self.tap(node)
            self.sh("input", "keyevent", "KEYCODE_MOVE_END")
            self.sh("input", "keyevent", *["KEYCODE_DEL"] * (len(node.get("text") or "") + 2))
            self.sh("input", "text", value)
            time.sleep(1)
            typed = self.find(rid).get("text") or ""
            if typed == value or (node.get("password") == "true" and len(typed) == len(value)):
                return
        raise AssertionError("typing_failed:" + rid)

    def top_activity(self):
        out = self.sh("dumpsys", "activity", "activities", check=False)
        match = re.search(r"topResumedActivity=.*? (\S+/\S+)", out) or re.search(r"mResumedActivity: .*? (\S+/\S+)", out)
        return match.group(1) if match else ""


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--env-file", type=Path, required=True)
    parser.add_argument("--skip-build", action="store_true")
    parser.add_argument("--access-log", action="store_true", help="Ghi method/path/status vào .tools để chẩn đoán")
    args = parser.parse_args()
    load_test_env(args.env_file.resolve())
    from app.core.config import get_settings
    from app.core.supabase_client import get_admin_client
    from app.services import admin_service
    import httpx

    settings = get_settings()
    test_ref = os.environ.get("GD9_TEST_PROJECT_REF")
    if test_ref != "xlyfwvknsbxtdkyujfdc" or settings.supabase_url != f"https://{test_ref}.supabase.co":
        raise ValueError("Only the authorized test project is allowed")
    publishable = os.environ["SUPABASE_PUBLISHABLE_KEY"]
    adb = shutil.which("adb") or str(Path("D:/AndroidSDK/platform-tools/adb.exe"))
    device = Device(adb)
    db = get_admin_client()
    report = {"stage": "GD9B-dot-1", "check": "TOTP super_admin trong app Android",
              "checked_at": datetime.now(timezone.utc).isoformat(),
              "environment": "Emulator + FastAPI loopback (ADMIN_REQUIRE_MFA=true) + Supabase test",
              "steps": [], "passed": False}
    uid = None
    process = None

    def step(name, **extra):
        report["steps"].append({"step": name, "passed": True, **extra})

    try:
        email = f"gd9b-mfa-{uuid.uuid4().hex[:10]}@nutrisnap.test"
        password = "Gd9b" + secrets.token_hex(12) + "Aa1"
        uid = db.auth.admin.create_user({"email": email, "password": password, "email_confirm": True,
                                         "user_metadata": {"accepted_terms": "true"}}).user.id
        # Hồ sơ tổng hợp đủ trường để app vào thẳng MainShell, không qua màn thiết lập hồ sơ.
        db.table("profiles").update({"display_name": "GD9B MFA", "gender": "male", "birth_date": "1990-01-01",
                                     "height_cm": 170, "weight_kg": 65, "activity_level": "light"}).eq("id", uid).execute()
        db.table("goals").insert({"user_id": uid, "goal_type": "maintain", "daily_kcal": 2000}).execute()
        # Trigger chỉ cho đổi vai trò qua RPC có actor; dùng một super_admin sẵn có của project test.
        actor = (db.table("profiles").select("id").eq("role", "super_admin").eq("is_locked", False)
                 .neq("id", uid).limit(1).execute().data[0]["id"])
        admin_service.rpc(actor, "users.role", {"id": uid, "role": "super_admin",
                                                "reason": "Fixture nghiệm thu TOTP Android GĐ9B"})
        sb = settings.supabase_url
        with httpx.Client(timeout=90) as client:
            h = {"apikey": publishable}
            session = client.post(f"{sb}/auth/v1/token?grant_type=password", headers=h,
                                  json={"email": email, "password": password}).json()
            ah = {**h, "Authorization": "Bearer " + session["access_token"]}
            factor = client.post(f"{sb}/auth/v1/factors", headers=ah,
                                 json={"factor_type": "totp", "friendly_name": "GD9B Android"}).json()
            secret = factor["totp"]["secret"]
            challenge = client.post(f"{sb}/auth/v1/factors/{factor['id']}/challenge", headers=ah).json()
            enrolled_step = int(time.time()) // 30
            assert client.post(f"{sb}/auth/v1/factors/{factor['id']}/verify", headers=ah,
                               json={"challenge_id": challenge["id"],
                                     "code": totp(secret, enrolled_step)}).status_code == 200
            # Đăng xuất phiên dùng để đăng ký; app phải tự đăng nhập bằng mật khẩu.
            client.post(f"{sb}/auth/v1/logout", headers=ah)
            step("fixture_super_admin_totp_enrolled")

            with socket.socket() as sock:
                sock.bind(("127.0.0.1", 0))
                port = sock.getsockname()[1]
            base = f"http://127.0.0.1:{port}"
            (BACKEND / ".tools").mkdir(exist_ok=True)
            api_log = open(BACKEND / ".tools/gd9b_mfa_api.log", "w", encoding="utf-8")
            process = subprocess.Popen([sys.executable, "-m", "uvicorn", "app.main:app", "--host", "127.0.0.1",
                                        "--port", str(port), *([] if args.access_log else ["--no-access-log"])], cwd=BACKEND,
                                       env={**os.environ, "ADMIN_REQUIRE_MFA": "true", "PYTHONUNBUFFERED": "1"},
                                       stdout=api_log, stderr=api_log,
                                       creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
            device.wait(lambda: _health(client, base), 60, "local_api")

        if not args.skip_build:
            build = subprocess.run(["cmd.exe", "/c", str(ROOT / "gradlew.bat"), "assembleDebug",
                                    "-PnutrisnapDebugBaseUrl=http://127.0.0.1:8000/", "--console=plain"],
                                   cwd=ROOT, capture_output=True, text=True, encoding="utf-8", errors="replace",
                                   timeout=900, env={**os.environ,
                                       "ORG_GRADLE_PROJECT_nutrisnapDebugSupabaseUrl": sb,
                                       "ORG_GRADLE_PROJECT_nutrisnapDebugSupabasePublishableKey": publishable})
            if build.returncode:
                (BACKEND / ".tools").mkdir(exist_ok=True)
                (BACKEND / ".tools/gd9b_mfa_build.log").write_text(build.stdout + build.stderr, encoding="utf-8")
            assert build.returncode == 0, "build_failed"
        subprocess.run([adb, "install", "-r", str(ROOT / "app/build/outputs/apk/debug/app-debug.apk")],
                       capture_output=True, check=True)
        subprocess.run([adb, "reverse", "tcp:8000", f"tcp:{port}"], capture_output=True, check=True)
        device.sh("pm", "clear", PKG)
        subprocess.run([adb, "logcat", "-c"], capture_output=True, check=False)
        device.sh("monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
        step("apk_test_build_installed")

        device.type_into("etEmail", email)
        device.type_into("etPassword", password)
        device.sh("input", "keyevent", "111")   # đóng bàn phím
        device.tap(device.wait(lambda: device.find("btnLogin"), label="btnLogin"))
        device.tap(device.wait(lambda: device.find("nav_profile"), 120, "logged_in"))
        step("password_login_aal1")

        admin_item = device.wait(lambda: device.find("btnMeAdmin"), 120, "admin_item_for_mfa_required")
        device.tap(admin_item)
        device.wait(lambda: (n := device.find("mfaVerify")) is not None and n.get("enabled") == "true",
                    90, "mfa_ready")
        assert "AdminMfaActivity" in device.top_activity()
        assert device.find(text="Nhật ký hệ thống") is None
        step("profile_admin_opens_totp_screen_without_admin_data")

        current = int(time.time()) // 30
        wrong = next(c for c in ("000000", "111111", "222222")
                     if c not in {totp(secret, current + d) for d in (-1, 0, 1)})
        device.type_into("mfaCode", wrong)
        device.tap(device.find("mfaVerify"))
        msg = device.wait(lambda: device.find(text="Mã không đúng"), 60, "wrong_code_message")
        assert msg is not None and "AdminMfaActivity" in device.top_activity()
        assert not (device.find("mfaCode").get("text") or "").isdigit()
        step("wrong_code_rejected_and_cleared")

        device.tap(device.wait(lambda: (n := device.find("mfaResend")) is not None and n.get("enabled") == "true"
                               and n, 60, "resend_enabled"))
        device.wait(lambda: device.find(text="Đã tạo phiên xác thực mới"), 60, "new_challenge")
        step("new_challenge_created")

        # Không dùng lại mã của khung thời gian lúc đăng ký.
        while int(time.time()) // 30 == enrolled_step or 30 - time.time() % 30 < 8:
            time.sleep(1)
        device.type_into("mfaCode", totp(secret, int(time.time()) // 30))
        device.tap(device.find("mfaVerify"))
        # adminContent (LinearLayout) bị uiautomator lược; menu chỉ dựng sau khi /admin/me trả 200.
        device.wait(lambda: device.find(text="Nhật ký hệ thống"), 120, "admin_menu_after_aal2")
        assert "AdminActivity" in device.top_activity()
        labels = [n.get("text") for n in device.nodes()
                  if n.get("text") in ("Tổng quan", "Món ăn", "Người dùng", "Nhật ký hệ thống")]
        step("correct_code_aal2_admin_me_200", admin_menu=sorted(set(labels)))
        report["passed"] = True
    except Exception as error:
        report["error_type"] = type(error).__name__
        report["error_at"] = str(error)[:80] if isinstance(error, (TimeoutError, AssertionError)) else None
        report["top_activity"] = device.top_activity().split("/")[-1]
        # Chỉ thông báo trên màn (không chứa bí mật) để chẩn đoán.
        report["screen_messages"] = [n.get("text") for n in device.nodes()
                                     if n.get("resource-id", "").endswith(("/tvError", "/mfaMessage", "/tvNotice", "/adminGuardStatus"))
                                     and n.get("text")]
        # Chữ đang hiển thị (gồm hộp thoại) trừ email fixture; logcat lỗi đã che chuỗi dạng JWT.
        report["screen_texts"] = sorted({n.get("text") for n in device.nodes()
                                         if n.get("text") and "@" not in n.get("text")
                                         and "EditText" not in (n.get("class") or "")})[:40]   # không lấy ô nhập
        log = subprocess.run([adb, "logcat", "-d", "-v", "brief", "*:W"], capture_output=True, text=True,
                             encoding="utf-8", errors="replace").stdout
        report["app_log_warnings"] = [re.sub(r"eyJ[\w.-]+", "<jwt>", line)[:200] for line in log.splitlines()
                                      if any(k in line for k in ("nutrisnap", "AndroidRuntime", "okhttp"))][-15:]
    finally:
        device.sh("pm", "clear", PKG, check=False)   # không để phiên test trên emulator
        device.sh("rm", "-f", "/sdcard/gd9b_ui.xml", check=False)
        subprocess.run([adb, "reverse", "--remove", "tcp:8000"], capture_output=True, check=False)
        if process:
            process.terminate()
            process.wait(timeout=15)
        if uid:
            try:
                db.auth.admin.delete_user(uid)
                report["fixture_deleted"] = True
            except Exception:
                report["fixture_deleted"] = False
                report["passed"] = False
    target = ROOT / "docs/eval/gd9b_mfa_android_test.json"
    target.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"passed": report["passed"], "report": "docs/eval/" + target.name}))
    return 0 if report["passed"] else 1


def _health(client, base):
    try:
        return client.get(base + "/health").status_code == 200 or None
    except Exception:
        return None


if __name__ == "__main__":
    raise SystemExit(main())
```

## backend/scripts/refresh_gd9_test_token.py

```python
"""Làm mới GD9_SUPER_ADMIN_ACCESS_TOKEN cho project TEST bằng đăng nhập mật khẩu (nhập ẩn).

Chạy trong terminal của chính người dùng:
    .\\.venv\\Scripts\\python.exe scripts/refresh_gd9_test_token.py --env-file .env.gd9a-test
Chỉ lưu token khi: issuer là project test, tài khoản là super_admin chưa khóa trong profiles của project test.
Không in token/mật khẩu; token chỉ ghi vào file env bị Git bỏ qua.
"""
import argparse
import base64
from datetime import datetime
import getpass
import json
import os
from pathlib import Path
import re
import subprocess
import sys

BACKEND = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(BACKEND))
from scripts.accept_gd9a import load_test_env

TEST_REF = "xlyfwvknsbxtdkyujfdc"


def claims(jwt: str) -> dict:
    part = jwt.split(".")[1]
    return json.loads(base64.urlsafe_b64decode(part + "=" * (-len(part) % 4)))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--env-file", type=Path, required=True)
    args = parser.parse_args()
    env_file = args.env_file.resolve()
    ignored = subprocess.run(["git", "check-ignore", "-q", str(env_file)], cwd=BACKEND).returncode == 0
    if not ignored:
        raise SystemExit("File env phải bị Git bỏ qua")
    load_test_env(env_file)
    from app.core.config import get_settings
    from app.core.supabase_client import get_admin_client
    import httpx

    sb = get_settings().supabase_url
    if os.environ.get("GD9_TEST_PROJECT_REF") != TEST_REF or sb != f"https://{TEST_REF}.supabase.co":
        raise SystemExit("Chỉ dùng cho project test " + TEST_REF)

    email = input("Email super_admin của project TEST: ").strip()
    password = getpass.getpass("Mật khẩu (ẩn): ")
    response = httpx.post(f"{sb}/auth/v1/token?grant_type=password", timeout=60,
                          headers={"apikey": os.environ["SUPABASE_PUBLISHABLE_KEY"]},
                          json={"email": email, "password": password})
    password = None
    if response.status_code != 200:
        raise SystemExit(f"Đăng nhập thất bại (HTTP {response.status_code})")
    token = response.json()["access_token"]
    c = claims(token)
    if c.get("iss") != f"{sb}/auth/v1":
        raise SystemExit("Token không thuộc project test; không lưu")
    profile = (get_admin_client().table("profiles").select("role,is_locked")
               .eq("id", c["sub"]).limit(1).execute().data)
    if not profile or profile[0]["role"] != "super_admin" or profile[0]["is_locked"]:
        raise SystemExit("Tài khoản không phải super_admin đang hoạt động trên project test; không lưu")

    text = env_file.read_text(encoding="utf-8")
    line = "GD9_SUPER_ADMIN_ACCESS_TOKEN=" + token
    if re.search(r"^GD9_SUPER_ADMIN_ACCESS_TOKEN=.*$", text, flags=re.M):
        text = re.sub(r"^GD9_SUPER_ADMIN_ACCESS_TOKEN=.*$", lambda _: line, text, flags=re.M)
    else:
        text = text.rstrip("\n") + "\n" + line + "\n"
    env_file.write_text(text, encoding="utf-8")
    print(f"Đã lưu token project test (super_admin, aal={c.get('aal')}), "
          f"hết hạn lúc {datetime.fromtimestamp(c['exp']).strftime('%H:%M')}.")


if __name__ == "__main__":
    main()
```
