package com.example.nutrisnap.ui.assistant;

import android.text.*;
import android.view.*;
import android.widget.*;
import androidx.recyclerview.widget.*;
import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.AssistantModels.History;
import com.example.nutrisnap.ui.common.SlowServerNotice;
import com.example.nutrisnap.utils.AssistantDisplay;
import com.example.nutrisnap.viewmodel.ChatViewModel;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;

final class ChatPanel {
    private final AssistantActivity host;
    private final ChatViewModel vm;
    private final View root;
    private final EditText input;
    private final SlowServerNotice slow;
    private final RecyclerView list;
    private final LinearLayoutManager layout;
    private final ChatAdapter adapter;
    private int todayFor=-1;
    private boolean first=true;
    private final android.content.res.ColorStateList inputColors;
    ChatPanel(AssistantActivity host,View root,ChatViewModel vm) {
        this.host=host; this.root=root; this.vm=vm;
        input=root.findViewById(R.id.etMessage);
        inputColors=input.getTextColors();
        list=root.findViewById(R.id.rvMessages);
        layout=new LinearLayoutManager(host); layout.setStackFromEnd(true); list.setLayoutManager(layout);
        adapter=new ChatAdapter(m->new MaterialAlertDialogBuilder(host)
                .setTitle(R.string.ai_report_title).setMessage(R.string.ai_report_confirm)
                .setPositiveButton(android.R.string.ok,(d,w)->vm.report(m)).setNegativeButton(android.R.string.cancel,null).show());
        list.setAdapter(adapter);
        ((SimpleItemAnimator)list.getItemAnimator()).setSupportsChangeAnimations(false);
        root.findViewById(R.id.btnChatCamera).setOnClickListener(v->host.startActivity(new android.content.Intent(host,com.example.nutrisnap.ui.meal.CaptureActivity.class)));
        slow=new SlowServerNotice(root.findViewById(R.id.tvChatSlow),15000,R.string.ai_slow);
        root.findViewById(R.id.btnSend).setOnClickListener(v->vm.send(host.consent.accepted()));
        root.findViewById(R.id.btnChatOlder).setOnClickListener(v->vm.load(true));
        input.setText(vm.draft());
        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) { }
            public void onTextChanged(CharSequence s,int start,int before,int count) { vm.setDraft(s.toString()); refresh(); }
            public void afterTextChanged(Editable e) { }
        });
        ViewGroup chips=root.findViewById(R.id.chipSuggestions);
        for(int i=3;i<chips.getChildCount();i++) {   // sau icon, tiêu đề, lời mời là các câu gợi ý
            TextView chip=(TextView)chips.getChildAt(i);
            chip.setOnClickListener(v->{if(!vm.pending()) input.setText(chip.getText());});
        }
        vm.draftLive().observe(host,s->{if(!input.getText().toString().equals(s)) input.setText(s); refresh();});
        vm.messages().observe(host,rows->{
            int pos=layout.findFirstVisibleItemPosition(); View anchor=layout.findViewByPosition(pos);
            int offset=anchor==null?0:anchor.getTop()-list.getPaddingTop();
            long anchorId=pos<0 || pos>=adapter.getItemCount()?-1:adapter.getItemId(pos);
            long oldLast=adapter.getItemCount()==0?-1:adapter.getItemId(adapter.getItemCount()-1);
            boolean nearEnd=layout.findLastVisibleItemPosition()>=adapter.getItemCount()-2;
            adapter.submitList(rows,()->{
                if(first && !rows.isEmpty()) {
                    first=false;
                    if(vm.scroll()!=null) layout.onRestoreInstanceState(vm.scroll()); else list.scrollToPosition(rows.size()-1);
                } else if(!rows.isEmpty() && rows.get(rows.size()-1).id!=oldLast && nearEnd) list.smoothScrollToPosition(rows.size()-1);
                else if(anchorId!=-1) for(int i=0;i<rows.size();i++) if(rows.get(i).id==anchorId) {layout.scrollToPositionWithOffset(i,offset);break;}
            });
            if(rows.size()!=todayFor) { todayFor=rows.size(); refreshToday(); }
            refresh();
        });
        vm.history().observe(host,h->{
            if(h!=null) {
                TextInputLayout field=root.findViewById(R.id.tilChatMessage);
                field.setLengthCounter(e->e==null?0:Character.codePointCount(e,0,e.length()));
                input.setFilters(new InputFilter[]{(source,start,end,dest,dstart,dend)->{
                    String text=source.subSequence(start,end).toString();
                    String fit=com.example.nutrisnap.utils.CodePointLimit.fit(text,dest.toString(),dstart,dend,h.max_chars);
                    return fit.equals(text)?null:fit;
                }});
            }
            refresh();
        });
        vm.busy().observe(host,b->{slow.setLoading(b);refresh();});
        vm.loading().observe(host,b->refresh()); vm.error().observe(host,e->refresh());
        vm.notice().observe(host,e->{String s=e.getIfNotHandled();if(s!=null)Toast.makeText(host,s,Toast.LENGTH_LONG).show();});
    }
    void refresh() {
        History h=vm.history().getValue(); boolean busy=Boolean.TRUE.equals(vm.busy().getValue());
        boolean loading=Boolean.TRUE.equals(vm.loading().getValue());
        input.setEnabled(!busy && !vm.pending());
        String draft=input.getText().toString().trim();
        boolean valid=h!=null && (vm.pending() || draft.codePointCount(0,draft.length())<=h.max_chars);
        root.findViewById(R.id.btnSend).setEnabled(host.consent.accepted() && !busy && !draft.isEmpty() && valid && (h.enabled||vm.pending()));
        root.findViewById(R.id.btnChatOlder).setVisibility(!loading && h!=null && h.has_more?View.VISIBLE:View.GONE);
        host.updateChatMenu(!loading,!busy && !vm.pending(),busy);
        root.findViewById(R.id.layoutTyping).setVisibility(busy?View.VISIBLE:View.GONE);
        // Đang chờ AI: tin đã gửi hiện thành bong bóng, ô soạn trông như đã trống (bản nháp vẫn giữ để gửi lại khi lỗi)
        TextView sent=root.findViewById(R.id.tvPendingUser);
        sent.setText(input.getText());
        sent.setVisibility(busy?View.VISIBLE:View.GONE);
        if(busy) input.setTextColor(android.graphics.Color.TRANSPARENT); else input.setTextColor(inputColors);
        input.setMaxLines(busy?1:5);
        java.util.List<?> rows=vm.messages().getValue();
        boolean noMessages=rows==null || rows.isEmpty();
        root.findViewById(R.id.layoutChatWelcome).setVisibility(noMessages && !busy && !vm.pending()?View.VISIBLE:View.GONE);
        TextInputLayout field=root.findViewById(R.id.tilChatMessage);
        field.setCounterEnabled(h!=null && input.getText().length()>h.max_chars*0.8);
        if(h!=null) field.setCounterMaxLength(h.max_chars);
        String status=h==null?host.getString(loading?R.string.ai_loading:R.string.ai_chat_empty):host.getString(R.string.ai_chat_limit,h.remaining,h.limit,h.max_chars);
        if(vm.error().getValue()!=null) status+="\n"+AssistantUi.error(root,vm.error().getValue());
        if(vm.pending() && !busy) status+="\n"+host.getString(R.string.ai_waiting_retry);
        TextView statusView=root.findViewById(R.id.tvChatStatus);
        statusView.setText(status);
        // Bình thường không cần số lượt; chỉ báo khi có lỗi, đang chờ gửi lại hoặc sắp hết lượt
        boolean notable=vm.error().getValue()!=null || (vm.pending() && !busy) || (h==null && loading) || (h!=null && h.remaining<=5);
        statusView.setVisibility(notable?View.VISIBLE:View.GONE);
    }
    /** Tiến độ hôm nay trong câu trả lời cuối: lấy nguyên từ backend, lỗi thì không hiện. */
    void refreshToday() {
        java.util.List<?> rows=vm.messages().getValue();
        if(rows==null || rows.isEmpty() || !com.example.nutrisnap.ServiceLocator.session().isLoggedIn()) return;
        com.example.nutrisnap.ServiceLocator.meals().dailyStats(com.example.nutrisnap.utils.DateUtils.toApi(com.example.nutrisnap.utils.DateUtils.today()),
                r->{ if(r.data!=null) adapter.setToday(r.data); });
    }
    void saveScroll() { vm.saveScroll(layout.onSaveInstanceState()); }
    void dispose() { saveScroll();slow.setLoading(false); }
}
