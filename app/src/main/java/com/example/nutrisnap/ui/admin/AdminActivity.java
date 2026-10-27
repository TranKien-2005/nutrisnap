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
