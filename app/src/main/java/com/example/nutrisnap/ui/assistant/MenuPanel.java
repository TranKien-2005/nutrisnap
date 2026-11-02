package com.example.nutrisnap.ui.assistant;

import android.content.Intent;
import android.view.View;
import android.widget.*;
import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.AssistantModels.*;
import com.example.nutrisnap.ui.common.SlowServerNotice;
import com.example.nutrisnap.ui.profile.ProfileActivity;
import com.example.nutrisnap.utils.DateUtils;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.MenuViewModel;
import com.example.nutrisnap.viewmodel.ProfileViewModel;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.*;

final class MenuPanel {
    private final AssistantActivity host;
    private final View root;
    private final MenuViewModel vm;
    private final SlowServerNotice slow;
    private boolean showingList;
    MenuPanel(AssistantActivity host,View root,MenuViewModel vm,ProfileViewModel profile) {
        this.host=host;this.root=root;this.vm=vm;
        slow=new SlowServerNotice(root.findViewById(R.id.tvMenuSlow),15000,R.string.ai_slow);
        root.findViewById(R.id.btnMenuDay).setOnClickListener(v->{vm.setDays(1);refresh();});
        root.findViewById(R.id.btnMenuWeek).setOnClickListener(v->{vm.setDays(7);refresh();});
        root.findViewById(R.id.btnMenuCreate).setOnClickListener(v->vm.create(host.consent.accepted()));
        root.findViewById(R.id.btnMenuList).setOnClickListener(v->{showingList=true;vm.loadList();});
        root.findViewById(R.id.btnMenuProfile).setOnClickListener(v->host.profileEditor.launch(new Intent(host,ProfileActivity.class)));
        vm.plan().observe(host,r->{if(r!=null){slow.setLoading(r.isLoading());refresh();}});
        vm.list().observe(host,r->{if(!showingList||r==null||r.isLoading())return;showingList=false;
            if(r.error!=null){Toast.makeText(host,AssistantUi.error(root,r.error),Toast.LENGTH_LONG).show();return;}
            if(r.data==null||r.data.isEmpty()){Toast.makeText(host,R.string.ai_menu_none,Toast.LENGTH_LONG).show();return;}
            String[] titles=new String[r.data.size()];
            for(int i=0;i<titles.length;i++){MenuSummary m=r.data.get(i);titles[i]=host.getString(R.string.ai_menu_history,m.start_date,m.days_count);}
            new MaterialAlertDialogBuilder(host).setTitle(R.string.ai_menu_saved).setItems(titles,(d,w)->vm.open(r.data.get(w).id)).show();
        });
        vm.notice().observe(host,e->{String s=e.getIfNotHandled();if(s!=null)Toast.makeText(host,s,Toast.LENGTH_LONG).show();});
        profile.me().observe(host,r->{
            TextView filters=root.findViewById(R.id.tvMenuFilters);
            if(r==null||r.isLoading())return;
            if(r.data==null||r.data.profile==null){filters.setText(R.string.ai_filters_error);return;}
            com.example.nutrisnap.data.model.ProfileModels.Profile p=r.data.profile;
            filters.setText(host.getString(R.string.ai_filters,p.dietType==null?host.getString(R.string.ai_not_available):p.dietType,
                    p.allergies==null||p.allergies.isEmpty()?host.getString(R.string.ai_no_allergies):android.text.TextUtils.join(", ",p.allergies)));
        });
    }
    private String nutrition(Totals t) {
        return t==null?"":host.getString(R.string.ai_menu_nutrition,t.kcal,t.protein,t.carb,t.fat);
    }
    void refresh() {
        boolean busy=vm.busy(),pending=vm.pending();
        root.findViewById(R.id.btnMenuCreate).setEnabled(!busy&&host.consent.accepted());
        root.findViewById(R.id.btnMenuDay).setEnabled(!busy&&!pending);
        root.findViewById(R.id.btnMenuWeek).setEnabled(!busy&&!pending);
        root.findViewById(R.id.btnMenuList).setEnabled(!busy&&!pending);
        ((com.google.android.material.button.MaterialButtonToggleGroup)root.findViewById(R.id.toggleMenuDays)).check(vm.days()==7?R.id.btnMenuWeek:R.id.btnMenuDay);
        Resource<MenuPlan> r=vm.plan().getValue();
        String status="";   // số ngày đã thể hiện ở ô chọn phía trên
        if(r==null)status+="\n"+host.getString(R.string.ai_menu_empty);
        else if(r.isLoading())status+="\n"+host.getString(R.string.ai_loading);
        if(r!=null&&r.error!=null)status+="\n"+AssistantUi.error(root,r.error);
        if(pending&&!busy)status+="\n"+host.getString(R.string.ai_waiting_retry);
        ((TextView)root.findViewById(R.id.tvMenuStatus)).setText(status.trim());
        LinearLayout cards=root.findViewById(R.id.menuCards); cards.removeAllViews();
        if(r==null||r.data==null)return;
        MenuPlan p=r.data;
        LinearLayout header=AssistantUi.card(cards);
        AssistantUi.text(header,host.getString(R.string.ai_menu_target,nutrition(p.target)));
        if(p.stale)AssistantUi.text(header,host.getString(R.string.ai_stale,p.stale_reason));
        for(String w:p.warnings)AssistantUi.text(header,"⚠ "+w);
        for(String n:p.notes)AssistantUi.text(header,n);
        for(MenuDay day:p.days) {
            LinearLayout daily=AssistantUi.card(cards);
            AssistantUi.text(daily,host.getString(R.string.ai_menu_date,day.date,day.kcal_diff_pct,
                    host.getString(day.within_tolerance?R.string.ai_menu_within:R.string.ai_menu_outside)));
            AssistantUi.text(daily,nutrition(day.totals));
            for(MenuMeal meal:day.meals) {
                LinearLayout row=AssistantUi.card(cards);
                AssistantUi.text(row,day.date+" · "+meal.label+"\n"+nutrition(meal.totals));
                for(MenuItem item:meal.items) {
                    AssistantUi.text(row,host.getString(R.string.ai_menu_item,item.name,item.grams,item.kcal));
                    if(item.may_contain!=null&&!item.may_contain.isEmpty())AssistantUi.text(row,"⚠ "+android.text.TextUtils.join(", ",item.may_contain));
                    AssistantUi.button(row,R.string.ai_swap,!busy&&!pending&&!p.stale,v->vm.swap(day.day_index,meal.meal_type,item.food_id));
                }
                boolean added=p.added!=null&&p.added.stream().anyMatch(a->a.has("day_index")&&a.has("meal_type")
                        &&a.get("day_index").getAsInt()==day.day_index&&meal.meal_type.equals(a.get("meal_type").getAsString()));
                boolean future=day.date.compareTo(DateUtils.toApi(DateUtils.today()))>0;
                int label=added?R.string.ai_added:future?R.string.ai_future:R.string.ai_add_diary;
                AssistantUi.button(row,label,!busy&&!pending&&!p.stale&&!added&&!future,v->new MaterialAlertDialogBuilder(host)
                        .setTitle(R.string.ai_add_diary).setMessage(host.getString(R.string.ai_add_confirm,meal.label,day.date))
                        .setPositiveButton(android.R.string.ok,(d,w)->vm.add(day.day_index,meal.meal_type))
                        .setNegativeButton(android.R.string.cancel,null).show());
            }
        }
    }
    void dispose(){slow.setLoading(false);}
}
