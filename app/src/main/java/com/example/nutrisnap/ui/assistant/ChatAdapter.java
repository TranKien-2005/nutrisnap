package com.example.nutrisnap.ui.assistant;

import android.content.ActivityNotFoundException;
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
import com.google.android.material.button.MaterialButton;

/** Văn bản thuần. Chỉ số từ support có cấu trúc mới được mở ACTION_DIAL. */
public class ChatAdapter extends ListAdapter<Message,ChatAdapter.Holder> {
    public interface Report { void ask(Message message); }
    private final Report report;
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
        h.content.setText(m.content); // Không Html.fromHtml, Linkify hay WebView.
        h.itemView.setOnLongClickListener(AssistantDisplay.reportable(m)?v->{report.ask(m);return true;}:null);
        h.content.setOnLongClickListener(AssistantDisplay.reportable(m)?v->{report.ask(m);return true;}:null);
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
    private static void dial(View view,String number){
        try {view.getContext().startActivity(new Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",number,null)));}
        catch(ActivityNotFoundException|SecurityException e){Toast.makeText(view.getContext(),R.string.ai_no_dial,Toast.LENGTH_LONG).show();}
    }
    static class Holder extends RecyclerView.ViewHolder {
        final TextView content;
        Holder(View v) { super(v); content=v.findViewById(R.id.tvContent); }
    }
}
