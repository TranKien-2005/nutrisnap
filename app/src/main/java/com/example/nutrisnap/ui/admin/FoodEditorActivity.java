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
    /** Nhãn hiển thị của AdminFoodForm.TAGS, cùng thứ tự (R.array.admin_food_tags). */
    static String[] tagLabels(android.content.Context c) { return c.getResources().getStringArray(R.array.admin_food_tags); }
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
        bar=findViewById(R.id.adminToolbar); bar.setTitle(vm.id==0 ? R.string.admin_food_new : R.string.admin_food_detail);
        bar.setNavigationOnClickListener(v -> finish());
        save=findViewById(R.id.adminSave); save.setOnClickListener(v -> save());
        vm.food.observe(this,r -> { if(!handleError(r) && access!=null) render(); });
        vm.result.observe(this,this::showResult);
    }
    private void showResult(com.example.nutrisnap.utils.Event<Resource<JsonObject>> event) {
        if(event==null || access==null) return;
        Resource<JsonObject> r=event.getIfNotHandled(); if(r==null || handleError(r)) return;
        updateSave();
        if(r.error!=null) { trackDialog(new MaterialAlertDialogBuilder(this).setTitle(R.string.admin_food_save_failed)
                .setMessage(r.error.message+(r.error.details==null ? "" : "\n"+r.error.details)).setPositiveButton(R.string.admin_close,null).show()); return; }
        if(r.data==null) return;
        JsonArray warnings=rows(r.data,"warnings"), duplicates=rows(r.data,"duplicates");
        if(warnings.size()==0 && duplicates.size()==0) {
            snack(getString(R.string.admin_done_logged)); return;
        }
        StringBuilder m=new StringBuilder(getString(R.string.admin_food_saved_notes));
        for(JsonElement e:warnings) m.append("\n").append(getString(R.string.admin_csv_row_warning,plain(e)));
        for(JsonElement e:duplicates) m.append("\n").append(getString(R.string.admin_csv_row_duplicate,plain(e)));
        trackDialog(new MaterialAlertDialogBuilder(this).setTitle(R.string.admin_food_saved).setMessage(m.toString()).setPositiveButton(R.string.admin_close,null).show());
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
        if(r.error!=null) { saveBar.setVisibility(View.GONE); state(body,State.ERROR,r.error.message,getString(R.string.admin_retry),vm::load); return; }
        boolean editable=access.allows("foods.write");
        boolean enabled=editable && !vm.writing;
        saveBar.setVisibility(editable ? View.VISIBLE : View.GONE);
        bar.setTitle(vm.id==0 ? R.string.admin_food_new : editable ? R.string.admin_food_edit : R.string.admin_food_detail);
        if(vm.id!=0) summary(r.data);

        section(body,getString(R.string.admin_food_group_basic),null);
        LinearLayout basic=card(body,null);
        field(basic,"name_vi",getString(R.string.admin_food_name_vi),null,enabled);
        field(basic,"name_en",getString(R.string.admin_food_name_en),null,enabled);
        TextInputLayout code=field(basic,"code",getString(R.string.admin_food_code),null,enabled);
        code.setHelperText(getString(R.string.admin_food_code_helper));
        input(code).setTypeface(android.graphics.Typeface.MONOSPACE);
        field(basic,"category",getString(R.string.admin_food_category_required),null,enabled).setHelperText(getString(R.string.admin_food_category_helper));
        group(basic,"food_kind",getString(R.string.admin_food_kind),new String[]{"dish","ingredient","drink","snack"},
                new String[]{getString(R.string.admin_kind_dish),getString(R.string.admin_kind_ingredient),getString(R.string.admin_kind_drink),getString(R.string.admin_kind_snack)},enabled);

        section(body,getString(R.string.admin_food_group_nutrition),null);
        LinearLayout nutrition=card(body,null);
        LinearLayout row1=hrow(nutrition), row2=hrow(nutrition), row3=hrow(nutrition);
        number(row1,"kcal_100g",getString(R.string.admin_food_kcal_required),"kcal",enabled,0);
        number(row1,"protein_100g",getString(R.string.admin_food_protein_required),"g",enabled,8);
        number(row2,"carb_100g",getString(R.string.admin_food_carb_required),"g",enabled,0);
        number(row2,"fat_100g",getString(R.string.admin_food_fat_required),"g",enabled,8);
        number(row3,"fiber_100g",getString(R.string.admin_food_fiber),"g",enabled,0);
        number(row3,"sodium_mg_100g",getString(R.string.admin_food_sodium),"mg",enabled,8);
        groupError(nutrition,AdminFoodForm.MACROS);
        caption(nutrition,getString(R.string.admin_food_macro_hint));

        section(body,getString(R.string.admin_food_group_serving),null);
        LinearLayout serving=card(body,null);
        number(serving,"default_serving_g",getString(R.string.admin_food_serving_required),"g",enabled,-1);
        field(serving,"serving_label",getString(R.string.admin_food_serving_label),null,enabled).setHelperText(getString(R.string.admin_food_serving_helper));

        section(body,getString(R.string.admin_food_group_source),null);
        LinearLayout source=card(body,null);
        group(source,"source",getString(R.string.admin_food_source),new String[]{"VN_FCT","USDA","custom","recipe"},
                new String[]{getString(R.string.admin_food_source_vn),"USDA",getString(R.string.admin_food_source_custom),getString(R.string.admin_food_source_recipe)},enabled);
        field(source,"source_ref",getString(R.string.admin_food_source_ref_required),null,enabled).setHelperText(getString(R.string.admin_food_source_ref_helper));
        MaterialSwitch verify=new MaterialSwitch(this);
        verify.setText(R.string.admin_food_needs_verify_switch); verify.setSaveEnabled(false);
        verify.setChecked("true".equals(vm.draft.get("needs_verification"))); verify.setEnabled(enabled);
        verify.setOnCheckedChangeListener((b,checked) -> vm.draft.put("needs_verification",String.valueOf(checked)));
        source.addView(verify);
        groupError(source,"needs_verification");
        tags(source,enabled);
        caption(body,getString(R.string.admin_food_plain_note)).setPadding(dp(this,4),0,dp(this,4),dp(this,12));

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
            case "approved": badge(badges,getString(R.string.admin_status_approved),Tone.SUCCESS); break;
            case "pending": badge(badges,getString(R.string.admin_status_pending),Tone.WARNING); break;
            case "rejected": badge(badges,getString(R.string.admin_status_rejected),Tone.ERROR); break;
            default: badge(badges,text(food,"status"),Tone.NEUTRAL);
        }
        if(Boolean.TRUE.equals(AdminActivity.bool(food,"needs_verification"))) badge(badges,getString(R.string.admin_food_needs_verify),Tone.WARNING);
        if(Boolean.TRUE.equals(AdminActivity.bool(food,"is_deleted"))) badge(badges,getString(R.string.admin_food_deleted),Tone.NEUTRAL);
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
        text(parent,getString(R.string.admin_food_allergens_long),com.google.android.material.R.attr.textAppearanceLabelLarge).setPadding(0,dp(this,12),0,0);
        caption(parent,getString(R.string.admin_food_allergens_hint));
        String[] labels=tagLabels(this);
        String raw=vm.draft.get("ingredient_tags");
        Set<String> current=new LinkedHashSet<>();
        if(raw!=null && !raw.trim().isEmpty()) for(String t:raw.split("\\|")) if(!t.trim().isEmpty()) current.add(t.trim());
        ChipGroup g=new ChipGroup(this); g.setSaveEnabled(false); parent.addView(g);
        for(int i=0;i<AdminFoodForm.TAGS.length;i++) {
            String tag=AdminFoodForm.TAGS[i];
            Chip chip=(Chip) LayoutInflater.from(this).inflate(R.layout.admin_chip,g,false);
            chip.setId(View.generateViewId()); chip.setText(labels[i]); chip.setChecked(current.contains(tag)); chip.setEnabled(enabled);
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
        JsonArray list=rows(food,"aliases");
        section(body,getString(R.string.admin_food_group_alias),String.valueOf(list.size()));
        LinearLayout c=card(body,null);
        if(list.size()==0) caption(c,getString(R.string.admin_food_no_alias));
        for(JsonElement e:list) {
            JsonObject a=e.getAsJsonObject(); String alias=text(a,"alias");
            LinearLayout row=hrow(c);
            TextView name=text(row,alias); weight(name,1,0);
            if(editable) {
                MaterialButton remove=button(row,"",Style.TEXT,R.drawable.ic_delete,() -> confirm(getString(R.string.admin_food_alias_delete),
                        getString(R.string.admin_food_alias_delete_msg,alias),getString(R.string.admin_delete),
                        () -> vm.write(vm.api().deleteAlias(vm.id,a.get("id").getAsLong()),false)));
                remove.setContentDescription(getString(R.string.admin_food_alias_delete_desc,alias)); remove.setIconPadding(0); remove.setEnabled(!vm.writing);
            }
        }
        if(!editable) return;
        space(c,8);
        LinearLayout add=hrow(c);
        TextInputLayout box=box(add,getString(R.string.admin_food_alias_new),"",v -> {});
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1); lp.gravity=Gravity.TOP; box.setLayoutParams(lp);
        TextInputEditText alias=input(box);
        MaterialButton plus=button(add,getString(R.string.admin_add),Style.TONAL,R.drawable.ic_add,() -> {
            String value=alias.getText()==null ? "" : alias.getText().toString().trim();
            if(value.isEmpty() || value.length()>120) { box.setError(getString(R.string.admin_food_alias_error)); return; }
            JsonObject b=new JsonObject(); b.addProperty("alias",value); vm.write(vm.api().alias(vm.id,b),false);
        });
        LinearLayout.LayoutParams blp=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.setMarginStart(dp(this,8)); blp.topMargin=dp(this,4); blp.gravity=Gravity.TOP; plus.setLayoutParams(blp);
        plus.setEnabled(!vm.writing);
    }
    private void status(JsonObject food,boolean editable) {
        boolean deleted=Boolean.TRUE.equals(AdminActivity.bool(food,"is_deleted"));
        String status=text(food,"status");
        section(body,getString(R.string.admin_food_group_status),null);
        LinearLayout c=card(body,null);
        info(c,"ID",String.valueOf(vm.id));
        info(c,getString(R.string.admin_food_review_status),status.equals("approved") ? getString(R.string.admin_status_approved)
                : status.equals("pending") ? getString(R.string.admin_status_pending) : status.equals("rejected") ? getString(R.string.admin_status_rejected) : status);
        info(c,getString(R.string.admin_food_visibility),getString(deleted ? R.string.admin_food_deleted : R.string.admin_food_in_use));
        if(!editable) return;
        // Thao tác ẩn/khôi phục tách khỏi nút Lưu ở cuối form để không bấm nhầm.
        section(body,getString(deleted ? R.string.admin_food_group_restore : R.string.admin_food_group_danger),null);
        LinearLayout d=card(body,null);
        caption(d,getString(deleted ? R.string.admin_food_restore_hint : R.string.admin_food_delete_hint)).setPadding(0,0,0,dp(this,8));
        MaterialButton b=deleted
                ? button(d,getString(R.string.admin_food_restore),Style.TONAL,R.drawable.ic_admin_history,() -> confirm(getString(R.string.admin_food_restore),null,
                        getString(R.string.admin_restore),() -> vm.write(vm.api().restore(vm.id),false)))
                : danger(d,getString(R.string.admin_food_delete),R.drawable.ic_delete,() -> confirm(getString(R.string.admin_food_delete),null,
                        getString(R.string.admin_food_delete_short),() -> vm.write(vm.api().delete(vm.id),false)));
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
            snack(getResources().getQuantityString(R.plurals.admin_food_fields_to_fix,errors.size(),errors.size()));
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
        save.setText(vm.writing ? getString(R.string.admin_saving) : getString(R.string.admin_food_save));
    }
    private void confirm(String action,String message,String positive,Runnable run) {
        trackDialog(new MaterialAlertDialogBuilder(this).setTitle(action)
                .setMessage((message==null ? "" : message+"\n\n")+getString(R.string.admin_food_confirm_body,vm.draft.get("name_vi"),vm.id))
                .setPositiveButton(positive,(d,w) -> run.run()).setNegativeButton(R.string.admin_cancel,null).show());
    }
}
