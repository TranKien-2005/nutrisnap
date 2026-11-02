package com.example.nutrisnap.ui.assistant;

import android.view.*;
import android.widget.*;
import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.AssistantModels.Insight;
import com.example.nutrisnap.ui.common.SlowServerNotice;
import com.example.nutrisnap.utils.*;
import com.example.nutrisnap.viewmodel.InsightsViewModel;

final class InsightsPanel {
    private final AssistantActivity host;
    private final View root;
    private final InsightsViewModel vm;
    private final SlowServerNotice slow;
    InsightsPanel(AssistantActivity host,View root,InsightsViewModel vm) {
        this.host=host;this.root=root;this.vm=vm;
        slow=new SlowServerNotice(root.findViewById(R.id.tvInsightSlow),15000,R.string.ai_slow);
        root.findViewById(R.id.btnInsightDay).setOnClickListener(v->{host.state.set("ai_week",false);open();});
        root.findViewById(R.id.btnInsightWeek).setOnClickListener(v->{host.state.set("ai_week",true);open();});
        root.findViewById(R.id.btnInsightCheck).setOnClickListener(v->vm.load(weekly(),false,host.consent.accepted()));
        root.findViewById(R.id.btnInsightRefresh).setOnClickListener(v->vm.load(weekly(),true,host.consent.accepted()));
        vm.state(false).observe(host,r->refresh());vm.state(true).observe(host,r->refresh());
    }
    private boolean weekly(){return Boolean.TRUE.equals(host.state.get("ai_week"));}
    void open(){vm.loadIfNeeded(weekly(),host.consent.accepted());refresh();}
    void refresh(){
        Resource<Insight> r=vm.state(weekly()).getValue();
        boolean busy=r!=null&&r.isLoading();Insight i=r==null?null:r.data;
        slow.setLoading(busy);
        root.findViewById(R.id.btnInsightCheck).setEnabled(!busy&&host.consent.accepted());
        root.findViewById(R.id.btnInsightRefresh).setEnabled(!busy&&host.consent.accepted()&&i!=null&&i.can_refresh);
        String status=host.getString(busy?R.string.ai_loading:R.string.ai_insight_empty);
        if(i!=null){status=host.getString(R.string.ai_insight_meta,i.period_start,i.period_end,i.refresh_remaining);
            if(i.partial)status+="\n"+host.getString(R.string.ai_insight_partial);
            if(i.message!=null)status+="\n"+i.message;
            if(i.stale)status+="\n"+host.getString(R.string.ai_insight_stale,i.next_refresh_at==null?"":i.next_refresh_at);
        }
        if(r!=null&&r.error!=null)status+="\n"+AssistantUi.error(root,r.error);
        ((com.google.android.material.button.MaterialButtonToggleGroup)root.findViewById(R.id.toggleInsightPeriod)).check(weekly()?R.id.btnInsightWeek:R.id.btnInsightDay);
        root.findViewById(R.id.cardInsight).setVisibility(i==null?View.GONE:View.VISIBLE);
        ((TextView)root.findViewById(R.id.tvInsightStatus)).setText(status);
        ((TextView)root.findViewById(R.id.tvInsightClass)).setText(i==null?"":"◉ "+AssistantDisplay.calorieLabel(i));
        StringBuilder content=new StringBuilder();
        if(i!=null){for(String good:i.good)content.append(host.getString(R.string.ai_insight_good,good)).append('\n');
            for(String attention:i.attention)content.append(host.getString(R.string.ai_insight_attention,attention)).append('\n');
            if(i.suggestion!=null)content.append(host.getString(R.string.ai_insight_suggestion,i.suggestion));}
        ((TextView)root.findViewById(R.id.tvInsightContent)).setText(content);
    }
    void dispose(){slow.setLoading(false);}
}
