package com.example.nutrisnap.ui.assistant;

import android.view.*;
import android.widget.*;
import com.example.nutrisnap.R;
import com.example.nutrisnap.data.remote.ApiError;
import com.google.android.material.button.MaterialButton;

/** Tiện ích giao diện nhỏ cho các thẻ có số món thay đổi theo thực đơn. */
final class AssistantUi {
    private AssistantUi() { }
    static String error(View view,ApiError e) {
        if(e==null) return "";
        if(e.is("AI_BUDGET_EXHAUSTED") || e.is("AI_QUOTA_EXCEEDED")) return view.getContext().getString(R.string.ai_system_limit);
        if(e.is("CHAT_LIMIT_REACHED") || e.is("MENU_LIMIT_REACHED")) return view.getContext().getString(R.string.ai_personal_limit);
        if(e.is("AI_CONSENT_REQUIRED")) return view.getContext().getString(R.string.ai_consent_required);
        return e.message;
    }
    static LinearLayout card(LinearLayout parent) {
        View card=LayoutInflater.from(parent.getContext()).inflate(R.layout.item_ai_card,parent,false);
        parent.addView(card); return card.findViewById(R.id.cardContent);
    }
    static void text(LinearLayout parent,String text) {
        TextView v=new TextView(parent.getContext()); v.setText(text); v.setPadding(0,8,0,8);
        v.setAutoLinkMask(0); v.setLinksClickable(false); parent.addView(v);
    }
    static MaterialButton button(LinearLayout parent,int label,boolean enabled,View.OnClickListener click) {
        MaterialButton b=(MaterialButton)LayoutInflater.from(parent.getContext()).inflate(R.layout.ai_button_tonal,parent,false);
        b.setText(label); b.setEnabled(enabled);
        b.setOnClickListener(click); parent.addView(b); return b;
    }
}
