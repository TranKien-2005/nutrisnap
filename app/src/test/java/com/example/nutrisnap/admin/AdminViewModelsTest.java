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
        a.role="content_admin"; a.permissions=Arrays.asList("admin.me","stats.read","foods.read","suggestions.review","feedback.review");
        assertEquals(Arrays.asList("dashboard","foods","more"),a.menu()); assertEquals(Arrays.asList("suggestions","feedback"),a.moreSections());
        a.role="super_admin"; a.permissions=Arrays.asList("admin.me","ai.read","chat.reported","settings.write","reports.read");
        assertEquals(Arrays.asList("ai","chat","settings","reports"),a.moreSections());
        a.role="user"; assertTrue(a.moreSections().isEmpty()); assertTrue(a.menu().isEmpty());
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
    @Test public void foodFormReportsEveryFieldErrorForInlineDisplay() {
        Map<String,String> m=AdminFoodForm.defaults();
        Map<String,String> errors=AdminFoodForm.errors(m);
        for(String k:new String[]{"code","name_vi","category","source_ref","kcal_100g","protein_100g","carb_100g","fat_100g"})
            assertTrue(k,errors.containsKey(k));
        assertFalse(errors.containsKey("fiber_100g"));
        // body() vẫn báo lỗi đầu tiên theo thứ tự cũ.
        IllegalArgumentException first=assertThrows(IllegalArgumentException.class,() -> AdminFoodForm.body(m));
        assertEquals(errors.get("code"),first.getMessage());
        m.put("code","Pho Bo"); m.put("name_vi","Phở"); m.put("category","test"); m.put("source_ref","x");
        m.put("kcal_100g","100"); m.put("protein_100g","60"); m.put("carb_100g","30"); m.put("fat_100g","20");
        m.put("ingredient_tags","meat|unknown");
        errors=AdminFoodForm.errors(m);
        assertEquals(new java.util.HashSet<>(Arrays.asList("code",AdminFoodForm.MACROS,"ingredient_tags")),errors.keySet());
        m.put("code","pho-bo"); m.put("fat_100g","5"); m.put("ingredient_tags","meat");
        assertTrue(AdminFoodForm.errors(m).isEmpty());
    }
    @Test public void registrationSerializationHasNoRole() {
        JsonObject payload=ApiClient.GSON.toJsonTree(new com.example.nutrisnap.data.model.AuthModels.RegisterRequest("fixture@nutrisnap.test","fake-password",true,null)).getAsJsonObject();
        assertFalse(payload.has("role")); assertFalse(payload.has("permissions"));
    }
}
