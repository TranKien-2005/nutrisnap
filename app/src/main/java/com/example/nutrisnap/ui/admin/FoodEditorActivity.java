package com.example.nutrisnap.ui.admin;

import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import androidx.core.widget.NestedScrollView;
import androidx.lifecycle.ViewModelProvider;
import com.example.nutrisnap.R;
import com.example.nutrisnap.data.remote.admin.*;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.admin.AdminFoodViewModel;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.*;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.*;
import com.google.gson.*;
import java.util.*;
import static com.example.nutrisnap.ui.admin.AdminViews.*;
import static com.example.nutrisnap.data.remote.admin.AdminModels.*;

public class FoodEditorActivity extends BaseAdminActivity {
    private static final String[] TAG_LABELS = {"Thịt","Gia cầm","Cá","Hải sản có vỏ","Trứng","Sữa","Đậu phộng","Hạt cây","Đậu nành","Gluten","Mè (vừng)"};
    private AdminFoodViewModel vm;
    private LinearLayout body;
    private NestedScrollView scroll;
    private MaterialToolbar bar;
    private MaterialButton save;
    /** Ô nhập theo khóa trường, để đặt lỗi ngay cạnh ô. */
    private final Map<String,TextInputLayout> boxes = new HashMap<>();
    /** Lỗi của nhóm chip/công tắc và tổng macro, hiện ngay dưới nhóm. */
    private final Map<String,TextView> groupErrors = new HashMap<>();
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state); setContentView(R.layout.activity_admin_food);
        vm=new ViewModelProvider(this).get(AdminFoodViewModel.class);
        if(!vm.loaded) vm.id=getIntent().getLongExtra("food_id",0);
        body=findViewById(R.id.adminBody); scroll=findViewById(R.id.adminScroll);
        bar=findViewById(R.id.adminToolbar); bar.setTitle(vm.id==0 ? "Thêm món mới" : "Chi tiết món");
        bar.setNavigationOnClickListener(v -> finish());
        save=findViewById(R.id.adminSave); save.setOnClickListener(v -> save());
        vm.food.observe(this,r -> { if(!handleError(r) && access!=null) render(); });
        vm.result.observe(this,this::showResult);
    }
    private void showResult(com.example.nutrisnap.utils.Event<Resource<JsonObject>> event) {
        if(event==null || access==null) return;
        Resource<JsonObject> r=event.getIfNotHandled(); if(r==null || handleError(r)) return;
        updateSave();
        if(r.error!=null) { trackDialog(new MaterialAlertDialogBuilder(this).setTitle("Chưa lưu được")
                .setMessage(r.error.message+(r.error.details==null ? "" : "\n"+r.error.details)).setPositiveButton("Đóng",null).show()); return; }
        if(r.data==null) return;
        JsonArray warnings=rows(r.data,"warnings"), duplicates=rows(r.data,"duplicates");
        if(warnings.size()==0 && duplicates.size()==0) {
            snack("Đã lưu; thao tác được ghi trong nhật ký"); return;
        }
        StringBuilder m=new StringBuilder("Đã lưu. Server lưu ý:");
        for(JsonElement e:warnings) m.append("\n⚠ ").append(plain(e));
        for(JsonElement e:duplicates) m.append("\n≈ Gần trùng: ").append(plain(e));
        trackDialog(new MaterialAlertDialogBuilder(this).setTitle("Đã lưu").setMessage(m.toString()).setPositiveButton("Đóng",null).show());
    }
    /** Snackbar neo phía trên thanh Lưu để không che nút Lưu. */
    private void snack(String message) {
        Snackbar bar=Snackbar.make(findViewById(R.id.adminContent),message,Snackbar.LENGTH_LONG);
        View saveBar=findViewById(R.id.adminSaveBar);
        if(saveBar.getVisibility()==View.VISIBLE) bar.setAnchorView(saveBar);
        bar.show();
    }
    private static String plain(JsonElement e) { return e.isJsonPrimitive() ? e.getAsString() : e.toString(); }
    @Override protected boolean hasScreenPermission(Access a) { return a.allows("foods.read"); }
    @Override protected void onAuthorized() {
        findViewById(R.id.adminGuardStatus).setVisibility(View.GONE);
        if(!vm.loaded) vm.load(); else render();
        showResult(vm.result.getValue());
    }
    private void render() {
        body.removeAllViews(); boxes.clear(); groupErrors.clear();
        View saveBar=findViewById(R.id.adminSaveBar);
        Resource<JsonObject> r=vm.food.getValue();
        if(r==null || r.status==Resource.Status.LOADING) { saveBar.setVisibility(View.GONE); state(body,State.LOADING,getString(R.string.admin_loading),null,null); return; }
        if(r.error!=null) { saveBar.setVisibility(View.GONE); state(body,State.ERROR,r.error.message,"Thử lại",vm::load); return; }
        boolean editable=access.allows("foods.write");
        boolean enabled=editable && !vm.writing;
        saveBar.setVisibility(editable ? View.VISIBLE : View.GONE);
        bar.setTitle(vm.id==0 ? "Thêm món mới" : editable ? "Chỉnh sửa món" : "Chi tiết món");
        if(vm.id!=0) summary(r.data);

        LinearLayout basic=card(body,"Thông tin cơ bản");
        field(basic,"name_vi","Tên món tiếng Việt *",null,enabled);
        field(basic,"name_en","Tên tiếng Anh (tùy chọn)",null,enabled);
        TextInputLayout code=field(basic,"code","Mã món *",null,enabled);
        code.setHelperText("Chữ thường không dấu, số và dấu -, ví dụ pho-bo");
        input(code).setTypeface(android.graphics.Typeface.MONOSPACE);
        field(basic,"category","Nhóm món *",null,enabled).setHelperText("Ví dụ: mon-nuoc, com, do-uong");
        group(basic,"food_kind","Loại",new String[]{"dish","ingredient","drink","snack"},new String[]{"Món ăn","Nguyên liệu","Đồ uống","Ăn vặt"},enabled);

        LinearLayout nutrition=card(body,"Dinh dưỡng trên 100 g");
        LinearLayout row1=hrow(nutrition), row2=hrow(nutrition), row3=hrow(nutrition);
        number(row1,"kcal_100g","Năng lượng *","kcal",enabled,0);
        number(row1,"protein_100g","Protein *","g",enabled,8);
        number(row2,"carb_100g","Carb *","g",enabled,0);
        number(row2,"fat_100g","Chất béo *","g",enabled,8);
        number(row3,"fiber_100g","Chất xơ","g",enabled,0);
        number(row3,"sodium_mg_100g","Natri","mg",enabled,8);
        groupError(nutrition,AdminFoodForm.MACROS);
        caption(nutrition,"* bắt buộc. Tổng protein + carb + fat tối đa 100,5 g.");

        LinearLayout serving=card(body,"Khẩu phần");
        number(serving,"default_serving_g","Khẩu phần mặc định *","g",enabled,-1);
        field(serving,"serving_label","Tên khẩu phần (tùy chọn)",null,enabled).setHelperText("Ví dụ: 1 tô, 1 đĩa");

        LinearLayout source=card(body,"Nguồn và kiểm duyệt");
        group(source,"source","Nguồn dữ liệu",new String[]{"VN_FCT","USDA","custom","recipe"},new String[]{"Bảng TP Việt Nam","USDA","Tự nhập","Công thức"},enabled);
        field(source,"source_ref","Nguồn tham chiếu *",null,enabled).setHelperText("Tên bảng, đường dẫn hoặc ghi chú nguồn số liệu");
        MaterialSwitch verify=new MaterialSwitch(this);
        verify.setText("Cần xác minh lại số liệu"); verify.setSaveEnabled(false);
        verify.setChecked("true".equals(vm.draft.get("needs_verification"))); verify.setEnabled(enabled);
        verify.setOnCheckedChangeListener((b,checked) -> vm.draft.put("needs_verification",String.valueOf(checked)));
        source.addView(verify);
        groupError(source,"needs_verification");
        tags(source,enabled);
        caption(body,"Nội dung được hiển thị như văn bản thuần. Server kiểm tra lại toàn bộ khi lưu.").setPadding(0,0,0,dp(this,12));

        if(vm.id==0) { updateSave(); return; }
        aliases(r.data,editable);
        status(r.data,editable);
        updateSave();
    }
    private void summary(JsonObject food) {
        LinearLayout c=card(body,null);
        text(c,vm.draft.get("name_vi"),com.google.android.material.R.attr.textAppearanceTitleLarge);
        TextView code=caption(c,text(food,"code")+" · ID "+vm.id); code.setTypeface(android.graphics.Typeface.MONOSPACE);
        ChipGroup badges=new ChipGroup(this); badges.setChipSpacingHorizontal(dp(this,6)); badges.setPadding(0,dp(this,8),0,0);
        c.addView(badges);
        switch(text(food,"status")) {
            case "approved": badge(badges,"Đã duyệt",Tone.SUCCESS); break;
            case "pending": badge(badges,"Chờ duyệt",Tone.WARNING); break;
            case "rejected": badge(badges,"Từ chối",Tone.ERROR); break;
            default: badge(badges,text(food,"status"),Tone.NEUTRAL);
        }
        if(Boolean.TRUE.equals(AdminActivity.bool(food,"is_deleted"))) badge(badges,"Đã xóa mềm",Tone.NEUTRAL);
    }
    private TextInputLayout field(ViewGroup parent,String key,String label,String suffix,boolean enabled) {
        String value=vm.draft.get(key);
        TextInputLayout box=box(parent,label,value==null ? "" : value,v -> vm.draft.put(key,v));
        if(suffix!=null) box.setSuffixText(suffix);
        box.setEnabled(enabled); boxes.put(key,box); return box;
    }
    /** Ô số trong lưới 2 cột; marginDp -1: chiếm cả hàng. */
    private void number(LinearLayout parent,String key,String label,String suffix,boolean enabled,int marginDp) {
        TextInputLayout box=field(parent,key,label,suffix,enabled);
        input(box).setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        if(marginDp<0) return;
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1);
        lp.setMarginStart(dp(this,marginDp)); lp.bottomMargin=dp(this,8);
        lp.gravity=Gravity.TOP; box.setLayoutParams(lp);
    }
    private void group(LinearLayout parent,String key,String label,String[] values,String[] labels,boolean enabled) {
        ChipGroup g=choices(parent,label,values,labels,vm.draft.get(key),v -> { vm.draft.put(key,v); clearGroupError(key); });
        for(int i=0;i<g.getChildCount();i++) g.getChildAt(i).setEnabled(enabled);
        groupError(parent,key);
    }
    private void tags(LinearLayout parent,boolean enabled) {
        text(parent,"Thành phần dễ gây dị ứng / hạn chế ăn",com.google.android.material.R.attr.textAppearanceLabelLarge).setPadding(0,dp(this,12),0,0);
        caption(parent,"Chọn các nguyên liệu có trong món.");
        String raw=vm.draft.get("ingredient_tags");
        Set<String> current=new LinkedHashSet<>();
        if(raw!=null && !raw.trim().isEmpty()) for(String t:raw.split("\\|")) if(!t.trim().isEmpty()) current.add(t.trim());
        ChipGroup g=new ChipGroup(this); g.setSaveEnabled(false); parent.addView(g);
        for(int i=0;i<AdminFoodForm.TAGS.length;i++) {
            String tag=AdminFoodForm.TAGS[i];
            Chip chip=(Chip) LayoutInflater.from(this).inflate(R.layout.admin_chip,g,false);
            chip.setId(View.generateViewId()); chip.setText(TAG_LABELS[i]); chip.setChecked(current.contains(tag)); chip.setEnabled(enabled);
            chip.setOnCheckedChangeListener((c,checked) -> {
                // Giữ nguyên tag lạ từ server để server/AdminFoodForm báo lỗi thay vì âm thầm bỏ đi.
                String now=vm.draft.get("ingredient_tags");
                Set<String> set=new LinkedHashSet<>();
                if(now!=null && !now.trim().isEmpty()) for(String t:now.split("\\|")) if(!t.trim().isEmpty()) set.add(t.trim());
                if(checked) set.add(tag); else set.remove(tag);
                vm.draft.put("ingredient_tags",String.join("|",set)); clearGroupError("ingredient_tags");
            });
            g.addView(chip);
        }
        groupError(parent,"ingredient_tags");
    }
    private void groupError(LinearLayout parent,String key) {
        TextView v=text(parent,"",com.google.android.material.R.attr.textAppearanceBodySmall);
        v.setTextColor(color(this,androidx.appcompat.R.attr.colorError)); v.setVisibility(View.GONE);
        v.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        groupErrors.put(key,v);
    }
    private void clearGroupError(String key) { TextView v=groupErrors.get(key); if(v!=null) v.setVisibility(View.GONE); }
    private void aliases(JsonObject food,boolean editable) {
        LinearLayout c=card(body,"Tên gọi khác (alias)");
        JsonArray list=rows(food,"aliases");
        if(list.size()==0) caption(c,"Chưa có tên gọi khác.");
        for(JsonElement e:list) {
            JsonObject a=e.getAsJsonObject(); String alias=text(a,"alias");
            LinearLayout row=hrow(c);
            TextView name=text(row,alias); weight(name,1,0);
            if(editable) {
                MaterialButton remove=button(row,"",Style.TEXT,R.drawable.ic_delete,() -> confirm("Xóa alias","Xóa tên gọi khác \""+alias+"\" khỏi món?",
                        "Xóa",() -> vm.write(vm.api().deleteAlias(vm.id,a.get("id").getAsLong()),false)));
                remove.setContentDescription("Xóa alias: "+alias); remove.setIconPadding(0); remove.setEnabled(!vm.writing);
            }
        }
        if(!editable) return;
        space(c,8);
        LinearLayout add=hrow(c);
        TextInputLayout box=box(add,"Alias mới (1–120 ký tự)","",v -> {});
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1); lp.gravity=Gravity.TOP; box.setLayoutParams(lp);
        TextInputEditText alias=input(box);
        MaterialButton plus=button(add,"Thêm",Style.TONAL,R.drawable.ic_add,() -> {
            String value=alias.getText()==null ? "" : alias.getText().toString().trim();
            if(value.isEmpty() || value.length()>120) { box.setError("Nhập 1–120 ký tự"); return; }
            JsonObject b=new JsonObject(); b.addProperty("alias",value); vm.write(vm.api().alias(vm.id,b),false);
        });
        LinearLayout.LayoutParams blp=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.setMarginStart(dp(this,8)); blp.topMargin=dp(this,4); blp.gravity=Gravity.TOP; plus.setLayoutParams(blp);
        plus.setEnabled(!vm.writing);
    }
    private void status(JsonObject food,boolean editable) {
        LinearLayout c=card(body,"Trạng thái món");
        boolean deleted=Boolean.TRUE.equals(AdminActivity.bool(food,"is_deleted"));
        info(c,"ID",String.valueOf(vm.id));
        String status=text(food,"status");
        info(c,"Trạng thái duyệt",status.equals("approved") ? "Đã duyệt" : status.equals("pending") ? "Chờ duyệt" : status.equals("rejected") ? "Từ chối" : status);
        info(c,"Hiển thị",deleted ? "Đã xóa mềm" : "Đang dùng");
        if(!editable) return;
        caption(c,deleted ? "Khôi phục để món xuất hiện lại trong tìm kiếm của người dùng."
                : "Xóa mềm ẩn món khỏi tìm kiếm; có thể khôi phục sau. Nhật ký bữa ăn cũ không bị ảnh hưởng.").setPadding(0,dp(this,8),0,dp(this,8));
        MaterialButton b=deleted
                ? button(c,"Khôi phục món",Style.TONAL,R.drawable.ic_admin_history,() -> confirm("Khôi phục món",null,"Khôi phục",
                        () -> vm.write(vm.api().restore(vm.id),false)))
                : danger(c,"Xóa mềm món",R.drawable.ic_delete,() -> confirm("Xóa mềm món",null,"Xóa mềm",
                        () -> vm.write(vm.api().delete(vm.id),false)));
        b.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT));
        b.setEnabled(!vm.writing);
    }
    private void save() {
        if(vm.writing || access==null) return;
        for(TextInputLayout box:boxes.values()) { box.setError(null); box.setErrorEnabled(false); }
        for(TextView v:groupErrors.values()) v.setVisibility(View.GONE);
        Map<String,String> errors=AdminFoodForm.errors(vm.draft);
        if(!errors.isEmpty()) {
            View first=null;
            for(Map.Entry<String,String> e:errors.entrySet()) {
                String message=friendly(e.getKey(),e.getValue());
                TextInputLayout box=boxes.get(e.getKey());
                if(box!=null) { box.setError(message); if(first==null) first=box; continue; }
                TextView v=groupErrors.get(e.getKey());
                if(v!=null) { v.setText(message); v.setVisibility(View.VISIBLE); if(first==null) first=v; }
            }
            View target=first;
            if(target!=null) scroll.post(() -> scroll.smoothScrollTo(0,Math.max(0,offset(target)-dp(this,16))));
            snack(errors.size()==1 ? "Có 1 trường cần sửa" : "Có "+errors.size()+" trường cần sửa");
            return;
        }
        vm.save(AdminFoodForm.body(vm.draft));
        updateSave();
    }
    /** Bỏ tiền tố tên trường kỹ thuật vì lỗi đã nằm ngay dưới ô tương ứng. */
    private static String friendly(String key,String message) {
        String m=message.startsWith(key+": ") ? message.substring(key.length()+2) : message;
        return m.isEmpty() ? m : Character.toUpperCase(m.charAt(0))+m.substring(1);
    }
    private int offset(View v) {
        int y=0; View cur=v;
        while(cur!=null && cur!=scroll) { y+=cur.getTop(); cur=(View) cur.getParent(); }
        return y;
    }
    private void updateSave() {
        if(save==null) return;
        save.setEnabled(!vm.writing);
        save.setText(vm.writing ? "Đang lưu…" : getString(R.string.admin_food_save));
    }
    private void confirm(String action,String message,String positive,Runnable run) {
        trackDialog(new MaterialAlertDialogBuilder(this).setTitle(action)
                .setMessage((message==null ? "" : message+"\n\n")+"Món: "+vm.draft.get("name_vi")+"\nID: "+vm.id+"\n\nThao tác được ghi vào nhật ký. Bạn xác nhận?")
                .setPositiveButton(positive,(d,w) -> run.run()).setNegativeButton("Hủy",null).show());
    }
}
