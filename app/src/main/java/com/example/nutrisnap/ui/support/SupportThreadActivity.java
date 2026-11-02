package com.example.nutrisnap.ui.support;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.widget.NestedScrollView;
import androidx.lifecycle.ViewModelProvider;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.example.nutrisnap.R;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.SupportViewModel;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Trao đổi giữa người dùng và admin trong một yêu cầu hỗ trợ (U20). */
public class SupportThreadActivity extends BaseActivity {
    public static final String EXTRA_ID = "ticket_id";

    private SupportViewModel vm;
    private long id;
    private LinearLayout list;
    private TextInputEditText message;
    private NestedScrollView scroll;
    private SwipeRefreshLayout refresh;
    private MaterialToolbar toolbar;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_support_thread);
        id = getIntent().getLongExtra(EXTRA_ID, -1);
        toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        toolbar.setTitle(getString(R.string.support_ticket_title, id));
        list = findViewById(R.id.threadList);
        message = findViewById(R.id.threadMessage);
        scroll = findViewById(R.id.threadScroll);
        refresh = findViewById(R.id.threadRefresh);
        vm = new ViewModelProvider(this).get(SupportViewModel.class);
        refresh.setOnRefreshListener(() -> vm.loadThread(id));
        findViewById(R.id.threadSend).setOnClickListener(v -> send());
        vm.thread().observe(this, this::render);
        vm.sent().observe(this, e -> {
            Resource<JsonObject> r = e.getIfNotHandled();
            if (r == null) return;
            // Lỗi thì giữ nguyên chữ đã gõ để người dùng gửi lại
            if (r.status == Resource.Status.SUCCESS) message.setText(null);
            else if (r.error != null) Snackbar.make(list, r.error.message, Snackbar.LENGTH_LONG).show();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        vm.loadThread(id);      // admin có thể vừa trả lời
    }

    private void send() {
        String text = message.getText() == null ? "" : message.getText().toString().trim();
        if (!text.isEmpty()) vm.send(id, text);
    }

    private void render(Resource<JsonObject> r) {
        refresh.setRefreshing(r.status == Resource.Status.LOADING);
        if (r.error != null) Snackbar.make(list, r.error.message, Snackbar.LENGTH_LONG).show();
        if (r.data == null) return;
        toolbar.setSubtitle(SupportActivity.statusLabel(r.data.get("status").getAsString()));
        list.removeAllViews();
        addBubble(true, r.data.get("content").getAsString(), r.data.get("created_at").getAsString());
        for (JsonElement e : r.data.getAsJsonArray("messages")) {
            JsonObject m = e.getAsJsonObject();
            addBubble("user".equals(m.get("sender").getAsString()), m.get("content").getAsString(), m.get("created_at").getAsString());
        }
        boolean closed = "done".equals(r.data.get("status").getAsString());
        findViewById(R.id.threadInput).setVisibility(closed ? View.GONE : View.VISIBLE);
        findViewById(R.id.threadClosed).setVisibility(closed ? View.VISIBLE : View.GONE);
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private void addBubble(boolean mine, String content, String time) {
        int pad = (int) (12 * getResources().getDisplayMetrics().density);
        TextView bubble = new TextView(this);
        bubble.setText(content);
        bubble.setTextIsSelectable(true);
        bubble.setTextSize(16);
        bubble.setPadding(pad, pad * 3 / 4, pad, pad * 3 / 4);
        bubble.setBackgroundResource(mine ? R.drawable.bg_chat_user : R.drawable.bg_chat_bot);
        bubble.setTextColor(ContextCompat.getColor(this, mine ? R.color.brand_on_primary : R.color.ns_on_surface));
        bubble.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * .78f));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.gravity = mine ? Gravity.END : Gravity.START;
        list.addView(bubble, params);

        TextView meta = new TextView(this);
        meta.setText(mine ? SupportFormat.time(time) : getString(R.string.support_from_admin, SupportFormat.time(time)));
        meta.setTextSize(12);
        meta.setTextColor(ContextCompat.getColor(this, R.color.ns_on_surface_variant));
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        metaParams.gravity = params.gravity;
        metaParams.topMargin = pad / 3;
        metaParams.bottomMargin = pad;
        list.addView(meta, metaParams);
    }
}
