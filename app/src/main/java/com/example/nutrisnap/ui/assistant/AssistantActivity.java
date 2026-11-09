package com.example.nutrisnap.ui.assistant;

import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.lifecycle.*;
import com.example.nutrisnap.R;
import com.example.nutrisnap.data.MealChanges;
import com.example.nutrisnap.data.model.AssistantModels.Consent;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.ui.common.UiMotion;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.*;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.tabs.TabLayout;

/** Bốn màn trong cùng Activity: ẩn/hiện để giữ vị trí và không gọi mạng khi chuyển tab. */
public class AssistantActivity extends BaseActivity {
    public static final String EXTRA_SETTINGS="ai_settings";
    AiConsentViewModel consent;
    SavedStateHandle state;
    private ChatViewModel chat;
    private MenuViewModel menu;
    private InsightsViewModel insights;
    private ProfileViewModel profile;
    private ChatPanel chatPanel;
    private MenuPanel menuPanel;
    private InsightsPanel insightsPanel;
    private View[] panels;
    private TabLayout tabs;
    private android.view.Menu chatMenu;
    private androidx.appcompat.app.AlertDialog policyDialog;
    final ActivityResultLauncher<android.content.Intent> profileEditor=registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),r->{profile.load();});
    public static class ScreenState extends ViewModel {
        public final SavedStateHandle saved;
        public ScreenState(SavedStateHandle saved){this.saved=saved;}
    }
    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);setContentView(R.layout.activity_assistant);
        ViewModelProvider provider=new ViewModelProvider(this);
        state=provider.get(ScreenState.class).saved;
        consent=provider.get(AiConsentViewModel.class);chat=provider.get(ChatViewModel.class);
        menu=provider.get(MenuViewModel.class);insights=provider.get(InsightsViewModel.class);profile=provider.get(ProfileViewModel.class);
        panels=new View[]{findViewById(R.id.panelChat),findViewById(R.id.panelMenu),findViewById(R.id.panelInsights),findViewById(R.id.panelSettings)};
        MaterialToolbar toolbar=findViewById(R.id.toolbar);toolbar.setNavigationIcon(R.drawable.ic_chevron_left);
        toolbar.setNavigationOnClickListener(v->getOnBackPressedDispatcher().onBackPressed());
        toolbar.inflateMenu(R.menu.menu_assistant);
        chatMenu=toolbar.getMenu();
        toolbar.setOnMenuItemClickListener(item->{
            if(item.getItemId()==R.id.menu_chat_reload)chat.load(false);
            else if(item.getItemId()==R.id.menu_chat_clear)askClear();
            else return false;
            return true;
        });
        chatPanel=new ChatPanel(this,panels[0],chat);menuPanel=new MenuPanel(this,panels[1],menu,profile);
        insightsPanel=new InsightsPanel(this,panels[2],insights);
        tabs=findViewById(R.id.aiTabs);
        for(int title:new int[]{R.string.ai_tab_chat,R.string.ai_tab_menu,R.string.ai_tab_insights,R.string.ai_tab_settings})tabs.addTab(tabs.newTab().setText(title));
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener(){
            public void onTabSelected(TabLayout.Tab tab){select(tab.getPosition());}
            public void onTabUnselected(TabLayout.Tab tab){}
            public void onTabReselected(TabLayout.Tab tab){}
        });
        findViewById(R.id.btnAiConsent).setOnClickListener(v->showPolicy(true));
        findViewById(R.id.btnPolicy).setOnClickListener(v->showPolicy(false));
        findViewById(R.id.btnConsentAccept).setOnClickListener(v->showPolicy(true));
        findViewById(R.id.btnConsentReload).setOnClickListener(v->consent.load());
        findViewById(R.id.btnConsentRevoke).setOnClickListener(v->new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.ai_revoke).setMessage(R.string.ai_revoke_confirm)
                .setPositiveButton(android.R.string.ok,(d,w)->consent.revoke()).setNegativeButton(android.R.string.cancel,null).show());
        findViewById(R.id.btnSettingsClear).setOnClickListener(v->askClear());
        consent.state().observe(this,r->{refreshConsent(r);openCurrent();});
        // Đồng ý có thể đã bị rút hoặc đổi phiên bản từ thiết bị khác.
        chat.error().observe(this,e->{if(e!=null&&e.is("AI_CONSENT_REQUIRED"))consent.load();});
        menu.plan().observe(this,r->{if(r!=null&&r.error!=null&&r.error.is("AI_CONSENT_REQUIRED"))consent.load();});
        for(boolean weekly:new boolean[]{false,true})insights.state(weekly).observe(this,r->{
            if(r!=null&&r.error!=null&&r.error.is("AI_CONSENT_REQUIRED"))consent.load();
        });
        chat.busy().observe(this,b->findViewById(R.id.btnSettingsClear).setEnabled(!b&&!chat.pending()));
        MealChanges.version().observe(this,v->{
            Long seen=state.get("ai_meal_version");
            if(seen!=null&&!seen.equals(v))insights.invalidate();
            state.set("ai_meal_version",v);
        });
        int initial=state.contains("ai_tab")?(Integer)state.get("ai_tab"):(getIntent().getBooleanExtra(EXTRA_SETTINGS,false)?3:0);
        tabs.selectTab(tabs.getTabAt(initial));select(initial);
        consent.loadIfNeeded();
    }
    /** Mục menu thuộc khung chat: chỉ hiện ở tab trò chuyện. */
    void updateChatMenu(boolean canReload,boolean canClear,boolean busy){
        if(chatMenu==null)return;
        int status=!consent.accepted()?R.string.ai_status_gate:busy?R.string.ai_status_reading:R.string.ai_status_ready;
        android.text.SpannableString subtitle=new android.text.SpannableString("●  "+getString(status));
        subtitle.setSpan(new android.text.style.ForegroundColorSpan(androidx.core.content.ContextCompat.getColor(this,
                consent.accepted()?R.color.good:R.color.ns_outline)),0,1,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ((MaterialToolbar)findViewById(R.id.toolbar)).setSubtitle(subtitle);
        Integer tab=state.get("ai_tab");
        boolean onChat=tab==null||tab==0;
        chatMenu.findItem(R.id.menu_chat_reload).setVisible(onChat).setEnabled(canReload);
        chatMenu.findItem(R.id.menu_chat_clear).setVisible(onChat).setEnabled(canClear);
    }
    private void select(int index) {
        boolean changed = panels[index].getVisibility() != View.VISIBLE;
        state.set("ai_tab", index);
        for (int i = 0; i < panels.length; i++) {
            if (i != index) UiMotion.reset(panels[i]);
            panels[i].setVisibility(i == index ? View.VISIBLE : View.GONE);
        }
        if (changed) UiMotion.enter(panels[index]);
        openCurrent();
        chatPanel.refresh();
    }
    private void openCurrent(){
        if(panels==null)return;
        Integer tab=state.get("ai_tab");if(tab==null)return;
        if(tab==0)chat.loadIfNeeded();
        if(tab==1){menu.loadIfNeeded();if(profile.me().getValue()==null)profile.load();}
        if(tab==2)insightsPanel.open();
    }
    private void refreshConsent(Resource<Consent> r){
        boolean accepted=consent.accepted(),busy=r!=null&&r.isLoading();
        findViewById(R.id.cardAiGate).setVisibility(accepted?View.GONE:View.VISIBLE);
        findViewById(R.id.btnAiConsent).setEnabled(!busy&&r!=null&&r.data!=null);
        findViewById(R.id.btnConsentAccept).setEnabled(!busy&&r!=null&&r.data!=null&&!accepted);
        findViewById(R.id.btnConsentAccept).setVisibility(accepted?View.GONE:View.VISIBLE);
        findViewById(R.id.btnConsentRevoke).setEnabled(accepted&&!busy);
        String text=getString(busy?R.string.ai_loading:R.string.ai_consent_no);
        if(r!=null&&r.data!=null){Consent c=r.data;text=(accepted?"":getString(R.string.ai_consent_no)+"\n")
                +getString(R.string.ai_consent_status,c.version==null?c.required_version:c.version,
                readableTime(c.accepted_at),readableTime(c.revoked_at));}
        if(r!=null&&r.error!=null)text+="\n"+AssistantUi.error(panels[3],r.error);
        ((TextView)findViewById(R.id.tvConsentStatus)).setText(text);
        chatPanel.refresh();menuPanel.refresh();insightsPanel.refresh();
    }
    private static String readableTime(String iso){
        if(iso==null)return "—";
        try{return com.example.nutrisnap.utils.DateUtils.parse(iso).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm, dd/MM/yyyy"));}
        catch(RuntimeException e){return iso;}
    }
    void showPolicy(boolean askAccept){
        Resource<Consent> r=consent.state().getValue();
        if(r==null||r.data==null){Toast.makeText(this,R.string.ai_policy_loading,Toast.LENGTH_LONG).show();consent.load();return;}
        if(policyDialog!=null&&policyDialog.isShowing())return;
        TextView body=new TextView(this);body.setPadding(32,16,32,16);body.setText(r.data.policy_text);
        final String displayedVersion=r.data.required_version;
        body.setAutoLinkMask(0);body.setLinksClickable(false);
        ScrollView scroll=new ScrollView(this);scroll.addView(body);
        MaterialAlertDialogBuilder builder=new MaterialAlertDialogBuilder(this).setTitle(R.string.ai_privacy).setView(scroll)
                .setNegativeButton(android.R.string.cancel,null);
        if(askAccept&&!consent.accepted())builder.setPositiveButton(R.string.ai_accept,(d,w)->consent.accept(displayedVersion));
        policyDialog=builder.show();
    }
    void askClear(){
        if(chat.pending()||Boolean.TRUE.equals(chat.busy().getValue())){Toast.makeText(this,R.string.ai_clear_pending,Toast.LENGTH_LONG).show();return;}
        new MaterialAlertDialogBuilder(this).setTitle(R.string.ai_clear_history).setMessage(R.string.ai_clear_confirm)
                .setPositiveButton(android.R.string.ok,(d,w)->chat.clear()).setNegativeButton(android.R.string.cancel,null).show();
    }
    @Override protected void onResume(){super.onResume();if(chatPanel!=null)chatPanel.refreshToday();}
    @Override protected void onSaveInstanceState(@NonNull Bundle out){chatPanel.saveScroll();super.onSaveInstanceState(out);}
    @Override protected void onDestroy(){
        if(policyDialog!=null)policyDialog.dismiss();
        chatPanel.dispose();menuPanel.dispose();insightsPanel.dispose();super.onDestroy();
    }
}
