package com.example.nutrisnap.ui.assistant;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.*;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.*;
import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.AssistantModels.*;
import com.example.nutrisnap.utils.AssistantDisplay;
import com.example.nutrisnap.utils.ChatText;
import com.google.android.material.button.MaterialButton;

/** Văn bản thuần. Chỉ số từ support có cấu trúc mới được mở ACTION_DIAL. */
public class ChatAdapter extends ListAdapter<Message,ChatAdapter.Holder> {
    public interface Report { void ask(Message message); }
    private final Report report;
    private static final java.util.Locale VI = new java.util.Locale("vi", "VN");
    @androidx.annotation.Nullable private com.example.nutrisnap.data.model.MealModels.DailyStats today;
    public ChatAdapter(Report report) {
        super(new DiffUtil.ItemCallback<Message>() {
            @Override public boolean areItemsTheSame(@NonNull Message a,@NonNull Message b) { return a.id==b.id; }
            @Override public boolean areContentsTheSame(@NonNull Message a,@NonNull Message b) {
                return java.util.Objects.equals(a.content,b.content) && a.is_reported==b.is_reported
                        && java.util.Objects.equals(a.safety_mode,b.safety_mode) && java.util.Objects.equals(a.support,b.support);
            }
        });
        this.report=report; setHasStableIds(true);
        setStateRestorationPolicy(StateRestorationPolicy.PREVENT_WHEN_EMPTY);
    }
    @Override public long getItemId(int position) { return getItem(position).id; }
    /** Số thật từ GET /stats/daily, hiện ở tin cuối của trợ lý. */
    public void setToday(com.example.nutrisnap.data.model.MealModels.DailyStats stats) {
        today=stats;
        if(getItemCount()>0) notifyItemChanged(getItemCount()-1);
    }
    @Override public void onCurrentListChanged(@NonNull java.util.List<Message> before,@NonNull java.util.List<Message> now) {
        if(!before.isEmpty() && before.size()<=now.size()) notifyItemChanged(before.size()-1);   // tin cuối cũ bỏ thẻ hôm nay
    }
    @Override public int getItemViewType(int position) {
        Message m=getItem(position);
        return AssistantDisplay.crisis(m)?2:("user".equals(m.role)?0:1);
    }
    @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent,int type) {
        int layout=type==2?R.layout.item_chat_crisis:type==0?R.layout.item_chat_user:R.layout.item_chat_bot;
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(layout,parent,false));
    }
    @Override public void onBindViewHolder(@NonNull Holder h,int position) {
        Message m=getItem(position);
        h.content.setAutoLinkMask(0); h.content.setLinksClickable(false);
        // Không Html.fromHtml, Linkify hay WebView. Tin AI chỉ được thêm chữ đậm và dấu chấm đầu dòng.
        h.content.setText(getItemViewType(position)==1?ChatText.format(m.content):m.content);
        View copy=h.itemView.findViewById(R.id.btnMessageCopy);
        if(copy!=null) copy.setOnClickListener(v->{
            ClipboardManager clip=(ClipboardManager)v.getContext().getSystemService(Context.CLIPBOARD_SERVICE);
            clip.setPrimaryClip(ClipData.newPlainText("NutriSnap",m.content));
            Toast.makeText(v.getContext(),R.string.ai_copied,Toast.LENGTH_SHORT).show();
        });
        View flag=h.itemView.findViewById(R.id.btnMessageReport);
        if(flag!=null) {
            flag.setVisibility(AssistantDisplay.reportable(m)?View.VISIBLE:View.GONE);
            flag.setOnClickListener(v->report.ask(m));
        }
        h.itemView.setOnLongClickListener(AssistantDisplay.reportable(m)?v->{report.ask(m);return true;}:null);
        h.content.setOnLongClickListener(AssistantDisplay.reportable(m)?v->{report.ask(m);return true;}:null);
        View todayCard=h.itemView.findViewById(R.id.layoutToday);
        if(todayCard!=null) {
            boolean last=position==getItemCount()-1;
            bindToday(h.itemView,todayCard,last?today:null);
            View log=h.itemView.findViewById(R.id.btnMessageLog);
            log.setVisibility(last?View.VISIBLE:View.GONE);
            log.setOnClickListener(v->v.getContext().startActivity(com.example.nutrisnap.ui.meal.RecognizeResultActivity.manualIntent(v.getContext(),null)));
        }
        LinearLayout numbers=h.itemView.findViewById(R.id.crisisNumbers);
        if (numbers==null) return;
        numbers.removeAllViews();
        if (m.support==null || m.support.lines==null) return;
        java.util.List<SupportLine> all=new java.util.ArrayList<>(m.support.lines);
        if(m.support.context_lines!=null)all.addAll(m.support.context_lines);
        android.text.SpannableString content=new android.text.SpannableString(m.content);
        for (SupportLine line:all) {
            String number=AssistantDisplay.dialNumber(line.number);
            if (number==null) continue;
            MaterialButton b=new MaterialButton(h.itemView.getContext());
            b.setText(h.itemView.getContext().getString(R.string.ai_dial,line.name,line.number,line.note==null?"":line.note));
            b.setOnClickListener(v->dial(v,number));
            numbers.addView(b);
            // Chỉ gắn span cho đúng số trong support; URL hay số khác trong văn bản không trở thành link.
            java.util.regex.Matcher matches=java.util.regex.Pattern.compile("(?<![0-9])"+java.util.regex.Pattern.quote(line.number)+"(?![0-9])").matcher(m.content);
            while(matches.find())content.setSpan(new android.text.style.ClickableSpan(){
                @Override public void onClick(@NonNull View view){dial(view,number);}
            },matches.start(),matches.end(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        h.content.setText(content);h.content.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        h.content.setLinksClickable(true);
    }
    private static void bindToday(View item,View card,com.example.nutrisnap.data.model.MealModels.DailyStats s) {
        if(s==null || s.goal==null) { card.setVisibility(View.GONE); return; }
        card.setVisibility(View.VISIBLE);
        Double kcalGoal=s.goal.kcal, proteinGoal=s.goal.protein;
        float kcalShare=share(s.consumed.kcal,kcalGoal), proteinShare=share(s.consumed.protein,proteinGoal);
        com.example.nutrisnap.ui.main.BowlView bowl=item.findViewById(R.id.miniBowl);
        int night=item.getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        bowl.setOnLight(night!=android.content.res.Configuration.UI_MODE_NIGHT_YES);
        bowl.setFraction(kcalShare);
        line(item,R.id.tvTodayKcal,R.id.barTodayKcal,s.consumed.kcal,kcalGoal,kcalShare);
        line(item,R.id.tvTodayProtein,R.id.barTodayProtein,s.consumed.protein,proteinGoal,proteinShare);
    }
    private static float share(double value,Double goal) { return goal==null||goal<=0?0f:(float)(value/goal); }
    private static void line(View item,int text,int bar,double value,Double goal,float share) {
        int pct=Math.round(share*100);
        ((TextView)item.findViewById(text)).setText(item.getContext().getString(R.string.ai_today_value,
                String.format(VI,"%,d",Math.round(value)),String.format(VI,"%,d",goal==null?0:Math.round(goal)),pct));
        ((com.google.android.material.progressindicator.LinearProgressIndicator)item.findViewById(bar)).setProgress(Math.min(100,pct));
    }
    private static void dial(View view,String number){
        try {view.getContext().startActivity(new Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",number,null)));}
        catch(ActivityNotFoundException|SecurityException e){Toast.makeText(view.getContext(),R.string.ai_no_dial,Toast.LENGTH_LONG).show();}
    }
    static class Holder extends RecyclerView.ViewHolder {
        final TextView content;
        Holder(View v) { super(v); content=v.findViewById(R.id.tvContent); }
    }
}
