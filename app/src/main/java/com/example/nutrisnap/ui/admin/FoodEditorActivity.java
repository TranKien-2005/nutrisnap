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
