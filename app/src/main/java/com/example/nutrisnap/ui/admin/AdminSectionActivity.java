package com.example.nutrisnap.ui.admin;

import static com.example.nutrisnap.data.remote.admin.AdminModels.*;
import static com.example.nutrisnap.ui.admin.AdminViews.*;

import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.lifecycle.ViewModelProvider;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.example.nutrisnap.R;
import com.example.nutrisnap.data.remote.admin.AdminFoodForm;
import com.example.nutrisnap.data.remote.admin.AdminMemory;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.admin.AdminSectionViewModel;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputLayout;
import com.google.gson.*;
import java.io.OutputStream;
import java.util.*;
import java.util.concurrent.*;

/** Các mục Đợt 2 (A05, A06, A07, A08, A11, A13) và Hỗ trợ (A14). Quyền kiểm tại server; màn này chỉ ẩn lối vào. */
public class AdminSectionActivity extends BaseAdminActivity {
    public static final String EXTRA_SECTION = "section";
    /** Khóa cấu hình → chuỗi tên hiển thị; thứ tự là thứ tự trên màn hình. */
    private static final LinkedHashMap<String,Integer> SETTINGS = new LinkedHashMap<>();
    static {
        SETTINGS.put("chatbot_enabled", R.string.admin_setting_chatbot_enabled);
        SETTINGS.put("daily_chat_limit", R.string.admin_setting_daily_chat_limit);
        SETTINGS.put("chat_max_chars", R.string.admin_setting_chat_max_chars);
        SETTINGS.put("chat_history_turns", R.string.admin_setting_chat_history_turns);
        SETTINGS.put("chat_refuse_topics", R.string.admin_setting_chat_refuse_topics);
        SETTINGS.put("chat_system_prompt", R.string.admin_setting_chat_system_prompt);
        SETTINGS.put("daily_scan_limit", R.string.admin_setting_daily_scan_limit);
        SETTINGS.put("menu_daily_limit", R.string.admin_setting_menu_daily_limit);
        SETTINGS.put("ai_daily_budget", R.string.admin_setting_ai_daily_budget);
        SETTINGS.put("min_kcal", R.string.admin_setting_min_kcal);
        SETTINGS.put("crisis_support", R.string.admin_setting_crisis_support);
        SETTINGS.put("food_kcal_warning_ratio", R.string.admin_setting_kcal_ratio);
        SETTINGS.put("food_kcal_warning_abs", R.string.admin_setting_kcal_abs);
    }
    private AdminSectionViewModel vm;
    private LinearLayout header, body;
    private MaterialToolbar bar;
    /** Nút Back đóng màn trao đổi hỗ trợ trước khi rời mục. */
    private final OnBackPressedCallback closeTicket = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() { vm.closeTicket(); }
    };
    private final ActivityResultLauncher<String> saveZip = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/zip"), this::export);
    private final ActivityResultLauncher<String> saveCsv = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("text/csv"), this::export);

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state); setContentView(R.layout.activity_admin);
        vm = new ViewModelProvider(this).get(AdminSectionViewModel.class);
        vm.section = String.valueOf(getIntent().getStringExtra(EXTRA_SECTION));
        if (vm.section.equals("tickets") && state == null) vm.status = "open";
        header = findViewById(R.id.adminHeader); body = findViewById(R.id.adminBody);
        findViewById(R.id.adminNav).setVisibility(View.GONE);
        bar = findViewById(R.id.adminToolbar);
        bar.setTitle(sectionTitle(this, vm.section));
        bar.setNavigationOnClickListener(v -> finish());
        getOnBackPressedDispatcher().addCallback(this, closeTicket);
        vm.page.observe(this, r -> { if (!handleError(r) && access != null) render(); });
        vm.prompts.observe(this, r -> { if (!handleError(r) && access != null) render(); });
        vm.ticket.observe(this, r -> { if (!handleError(r) && access != null) render(); });
        vm.mutation.observe(this, event -> {
            if (event == null) return;
            Resource<JsonObject> r = event.getIfNotHandled();
            if (r == null || handleError(r)) return;
            Toast.makeText(this, r.error == null ? getString(R.string.admin_done_logged) : r.error.message, Toast.LENGTH_LONG).show();
        });
    }
    @Override protected boolean hasScreenPermission(Access a) { return a.moreSections().contains(vm.section); }
    @Override protected void onAuthorized() {
        findViewById(R.id.adminGuardStatus).setVisibility(View.GONE);
        buildHeader(); vm.load();
        if (vm.ticketId != 0) vm.openTicket(vm.ticketId);
    }

    // ---------- Phần đầu ----------
    private void buildHeader() {
        header.removeAllViews();
        switch (vm.section) {
            case "tickets":
                choices(header, getString(R.string.admin_status_label), new String[]{"open","in_progress","done"},
                        new String[]{ticketStatus("open"), ticketStatus("in_progress"), ticketStatus("done")},
                        vm.status, v -> { vm.status = v; vm.offset = 0; vm.load(); });
                break;
            case "feedback":
                choices(header, getString(R.string.admin_status_label), new String[]{"pending","accepted","rejected"},
                        new String[]{getString(R.string.admin_fb_pending), getString(R.string.admin_fb_accepted), getString(R.string.admin_fb_rejected)},
                        vm.status, v -> { vm.status = v; vm.offset = 0; vm.load(); });
                if (access.allows("feedback.export")) button(header, getString(R.string.admin_fb_export), Style.OUTLINED, R.drawable.ic_upload,
                        () -> saveZip.launch("training.zip"));
                break;
            case "chat":
                caption(header, getString(R.string.admin_chat_hint));
                choices(header, null, new String[]{"false","true"}, new String[]{getString(R.string.admin_chat_unreviewed), getString(R.string.admin_all)},
                        String.valueOf(vm.includeReviewed), v -> { vm.includeReviewed = v.equals("true"); vm.offset = 0; vm.load(); });
                break;
            case "ai": days(); break;
            case "reports":
                days();
                choices(header, null, new String[]{"week","month"}, new String[]{getString(R.string.admin_report_week), getString(R.string.admin_report_month)},
                        vm.group, v -> { vm.group = v; vm.load(); });
                button(header, getString(R.string.admin_report_export), Style.OUTLINED, R.drawable.ic_upload, () -> saveCsv.launch("report.csv"));
                break;
            default:
        }
        space(header, 8);
    }
    private void days() {
        choices(header, null, new String[]{"7","30","90"},
                new String[]{getString(R.string.admin_days, 7), getString(R.string.admin_days, 30), getString(R.string.admin_days, 90)},
                String.valueOf(vm.days), v -> { vm.days = Integer.parseInt(v); vm.load(); });
    }

    // ---------- Nội dung ----------
    private void render() {
        body.removeAllViews();
        boolean thread = vm.section.equals("tickets") && vm.ticketId != 0;
        header.setVisibility(thread ? View.GONE : View.VISIBLE);
        closeTicket.setEnabled(thread);
        bar.setTitle(thread ? getString(R.string.admin_ticket_title, vm.ticketId) : sectionTitle(this, vm.section));
        if (thread) { thread(); return; }
        Resource<JsonObject> r = vm.page.getValue();
        if (r == null || r.status == Resource.Status.LOADING) { state(body, State.LOADING, getString(R.string.admin_loading), null, null); return; }
        if (r.error != null) { state(body, State.ERROR, r.error.message, getString(R.string.admin_retry), vm::load); return; }
        if (r.data == null) return;
        switch (vm.section) {
            case "tickets": list(r.data, true, this::ticket); break;
            case "suggestions": list(r.data, false, this::suggestion); break;
            case "feedback": list(r.data, false, this::feedback); break;
            case "chat": list(r.data, false, this::reported); break;
            case "ai": usage(r.data); break;
            case "settings": settings(r.data); break;
            default: report(r.data);
        }
    }
    /** grouped: các mục là dòng trong một khối; ngược lại mỗi mục là một thẻ vì có nội dung và nút quyết định riêng. */
    private void list(JsonObject data, boolean grouped, java.util.function.BiConsumer<LinearLayout,JsonObject> draw) {
        JsonArray items = rows(data,"items");
        if (items.size() == 0) { state(body, State.EMPTY, getString(R.string.admin_empty_section), null, null); return; }
        int total = data.has("total") ? data.get("total").getAsInt() : items.size();
        section(body, sectionTitle(this, vm.section), getResources().getQuantityString(R.plurals.admin_results, total, total));
        LinearLayout parent = grouped ? group(body) : body;
        for (JsonElement e : items) draw.accept(parent, e.getAsJsonObject());
        pager(body, vm.offset, items.size(), total, 20, () -> { vm.offset -= 20; vm.load(); }, () -> { vm.offset += 20; vm.load(); });
    }

    // ---------- A14 ----------
    private String ticketStatus(String status) {
        switch (status) {
            case "open": return getString(R.string.admin_ticket_open);
            case "in_progress": return getString(R.string.admin_ticket_in_progress);
            case "done": return getString(R.string.admin_ticket_done);
            default: return status;
        }
    }
    private Tone ticketTone(String status) {
        return "done".equals(status) ? Tone.NEUTRAL : "in_progress".equals(status) ? Tone.INFO : Tone.WARNING;
    }
    private String ticketType(String type) {
        return getString("feedback".equals(type) ? R.string.admin_ticket_type_feedback : R.string.admin_ticket_type_bug);
    }
    private void ticket(LinearLayout list, JsonObject item) {
        long id = item.get("id").getAsLong();
        View row = row(list, ticketType(text(item,"type")) + " #" + text(item,"id"),
                text(item,"user_name") + " · " + time(text(item,"created_at")), () -> vm.openTicket(id));
        TextView meta = row.findViewById(R.id.adminRowMeta);
        rowMeta(row, text(item,"content")); meta.setMaxLines(2); meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
        String status = text(item,"status");
        rowBadge(row, ticketStatus(status), ticketTone(status));
        if (Boolean.TRUE.equals(AdminActivity.bool(item,"needs_reply"))) rowBadge(row, getString(R.string.admin_ticket_needs_reply), Tone.WARNING);
    }
    /** Màn trao đổi: nội dung yêu cầu, các tin theo thời gian (có nhãn người gửi), ô trả lời và đóng/mở lại. */
    private void thread() {
        MaterialButton back = button(body, getString(R.string.admin_ticket_back), Style.TEXT, R.drawable.ic_chevron_left, vm::closeTicket);
        back.setContentDescription(getString(R.string.admin_ticket_back));
        Resource<JsonObject> r = vm.ticket.getValue();
        if (r == null || r.status == Resource.Status.LOADING) { state(body, State.LOADING, getString(R.string.admin_loading), null, null); return; }
        if (r.error != null || r.data == null) {
            state(body, State.ERROR, r.error != null ? r.error.message : getString(R.string.admin_ticket_load_error),
                    getString(R.string.admin_retry), () -> vm.openTicket(vm.ticketId));
            return;
        }
        JsonObject data = r.data;
        long id = vm.ticketId;
        String status = text(data,"status");
        boolean closed = "done".equals(status);

        LinearLayout head = card(body, null);
        text(head, ticketType(text(data,"type")) + " #" + id, com.google.android.material.R.attr.textAppearanceTitleMedium);
        caption(head, text(data,"user_name") + " · " + time(text(data,"created_at")));
        ChipGroup badges = new ChipGroup(this); badges.setChipSpacingHorizontal(dp(this, 6)); badges.setPadding(0, dp(this, 8), 0, 0);
        head.addView(badges);
        badge(badges, ticketStatus(status), ticketTone(status));
        if (closed && !text(data,"resolved_at").equals("—")) caption(head, getString(R.string.admin_ticket_resolved_at, time(text(data,"resolved_at"))));
        quote(head, text(data,"content"));

        JsonArray messages = rows(data,"messages");
        section(body, getString(R.string.admin_ticket_messages), String.valueOf(messages.size()));
        LinearLayout talk = card(body, null);
        if (messages.size() == 0) caption(talk, getString(R.string.admin_ticket_no_messages));
        for (JsonElement e : messages) bubble(talk, e.getAsJsonObject());

        if (closed) {
            notice(body, getString(R.string.admin_ticket_closed_note), Tone.NEUTRAL);
            MaterialButton reopen = button(body, getString(R.string.admin_ticket_reopen), Style.TONAL, R.drawable.ic_lock_open,
                    () -> setTicketStatus(id, "in_progress"));
            reopen.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            reopen.setEnabled(!vm.writing);
            return;
        }
        section(body, getString(R.string.admin_ticket_reply_title), null);
        LinearLayout compose = card(body, null);
        TextInputLayout reply = box(compose, getString(R.string.admin_ticket_reply_hint), vm.replyDraft, v -> vm.replyDraft = v);
        reply.setCounterEnabled(true); reply.setCounterMaxLength(2000);
        reply.setHelperText(getString(R.string.admin_ticket_reply_helper));
        input(reply).setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input(reply).setMinLines(3);
        LinearLayout actions = hrow(compose);
        MaterialButton done = button(actions, getString(R.string.admin_ticket_done_short), Style.OUTLINED, R.drawable.ic_check,
                () -> trackDialog(new MaterialAlertDialogBuilder(this).setTitle(R.string.admin_ticket_mark_done)
                        .setMessage(R.string.admin_ticket_done_confirm)
                        .setPositiveButton(R.string.admin_ticket_mark_done, (d, w) -> setTicketStatus(id, "done"))
                        .setNegativeButton(R.string.admin_cancel, null).show()));
        weight(done, 1, 0); done.setEnabled(!vm.writing);
        MaterialButton send = button(actions, getString(R.string.admin_ticket_send), Style.FILLED, R.drawable.ic_send, () -> {
            String answer = vm.replyDraft.trim();
            if (answer.isEmpty() || answer.length() > 2000) { reply.setError(getString(R.string.admin_ticket_reply_error)); return; }
            JsonObject b = new JsonObject(); b.addProperty("content", answer);
            vm.write(vm.api().replyTicket(id, b), true);
            render();
        });
        weight(send, 1, 8); send.setEnabled(!vm.writing);
        if (vm.writing) caption(compose, getString(R.string.admin_sending)).setPadding(0, dp(this, 6), 0, 0);
    }
    private void setTicketStatus(long id, String status) {
        JsonObject b = new JsonObject(); b.addProperty("status", status);
        vm.write(vm.api().setTicketStatus(id, b));
        render();
    }
    /** Một tin: nhãn người gửi bằng chữ (không chỉ dựa vào màu/vị trí), tin admin lệch phải. */
    private void bubble(LinearLayout parent, JsonObject m) {
        boolean admin = "admin".equals(text(m,"sender"));
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.bg_admin_bubble);
        ViewCompat.setBackgroundTintList(box, ColorStateList.valueOf(ContextCompat.getColor(this, admin ? R.color.admin_bubble_admin : R.color.admin_bubble_user)));
        box.setPadding(dp(this, 12), dp(this, 8), dp(this, 12), dp(this, 10));
        String who = getString(admin ? R.string.admin_ticket_from_admin : R.string.admin_ticket_from_user);
        TextView label = text(box, who + " · " + time(text(m,"created_at")), com.google.android.material.R.attr.textAppearanceLabelMedium);
        label.setTextColor(color(this, com.google.android.material.R.attr.colorOnSurfaceVariant));
        TextView content = text(box, text(m,"content"));
        content.setTextIsSelectable(true); content.setPadding(0, dp(this, 2), 0, 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(this, 6); lp.bottomMargin = dp(this, 2);
        if (admin) lp.setMarginStart(dp(this, 32)); else lp.setMarginEnd(dp(this, 32));
        parent.addView(box, lp);
    }

    // ---------- A05 ----------
    private void suggestion(LinearLayout parent, JsonObject item) {
        LinearLayout c = card(parent, text(item,"name_vi"));
        caption(c, getString(R.string.admin_sugg_nutrition, text(item,"kcal_100g"), text(item,"protein_100g"), text(item,"carb_100g"), text(item,"fat_100g")));
        JsonArray duplicates = rows(item,"duplicates");
        if (duplicates.size() > 0) {
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < duplicates.size(); i++) names.append(i == 0 ? "" : ", ").append(text(duplicates.get(i).getAsJsonObject(),"name_vi"));
            space(c, 6);
            badge(c, getString(R.string.admin_sugg_duplicates, names.toString()), Tone.WARNING);
        }
        space(c, 10);
        LinearLayout actions = hrow(c);
        weight(button(actions, getString(R.string.admin_approve), Style.FILLED, R.drawable.ic_check, () -> approve(item)), 1, 0);
        weight(button(actions, getString(R.string.admin_reject), Style.OUTLINED, R.drawable.ic_close, () -> reason(item)), 1, 8);
        if (duplicates.size() > 0) button(c, getString(R.string.admin_sugg_merge), Style.TEXT, 0, () -> merge(item, duplicates));
    }
    private void approve(JsonObject item) {
        LinearLayout form = form();
        TextInputLayout name = box(form, getString(R.string.admin_food_name), plainOrEmpty(item,"name_vi"), v -> { });
        TextInputLayout code = box(form, getString(R.string.admin_food_code_hint), "", v -> { });
        code.setHelperText(getString(R.string.admin_food_code_example));
        input(code).setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        TextInputLayout category = box(form, getString(R.string.admin_food_category), plainOrEmpty(item,"category"), v -> { });
        TextInputLayout kcal = numberBox(form, getString(R.string.admin_food_kcal), "kcal/100 g", plainOrEmpty(item,"kcal_100g"));
        TextInputLayout protein = numberBox(form, getString(R.string.admin_food_protein), "g/100 g", plainOrEmpty(item,"protein_100g"));
        TextInputLayout carb = numberBox(form, getString(R.string.admin_food_carb), "g/100 g", plainOrEmpty(item,"carb_100g"));
        TextInputLayout fat = numberBox(form, getString(R.string.admin_food_fat), "g/100 g", plainOrEmpty(item,"fat_100g"));
        TextInputLayout source = box(form, getString(R.string.admin_food_source_ref), plainOrEmpty(item,"source_ref"), v -> { });
        // Nhãn dị ứng dùng cho cảnh báo và gợi ý thực đơn, nên admin phải xem lại khi đưa món vào danh mục chung.
        text(form, getString(R.string.admin_food_allergens), com.google.android.material.R.attr.textAppearanceLabelLarge);
        Set<String> tags = new LinkedHashSet<>();
        for (JsonElement e : rows(item,"ingredient_tags")) tags.add(e.getAsString());
        LinearLayout tagBoxes = new LinearLayout(this); tagBoxes.setOrientation(LinearLayout.VERTICAL); form.addView(tagBoxes);
        String[] labels = FoodEditorActivity.tagLabels(this);
        for (int i = 0; i < AdminFoodForm.TAGS.length; i++) {
            String tag = AdminFoodForm.TAGS[i];
            CheckBox check = new CheckBox(this); check.setText(labels[i]); check.setChecked(tags.contains(tag));
            check.setOnCheckedChangeListener((c, on) -> { if (on) tags.add(tag); else tags.remove(tag); });
            tagBoxes.addView(check);
        }
        ScrollView scroll = new ScrollView(this); scroll.addView(form);
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this).setTitle(R.string.admin_sugg_approve_title).setView(scroll)
                .setPositiveButton(R.string.admin_approve, null).setNegativeButton(R.string.admin_cancel, null).create();
        dialog.setOnShowListener(v -> dialog.getButton(-1).setOnClickListener(w -> {
            JsonObject b = new JsonObject();
            // Báo lỗi ở đúng ô số chưa hợp lệ, không dồn về ô cuối.
            TextInputLayout[] numbers = {kcal, protein, carb, fat};
            String[] keys = {"kcal_100g", "protein_100g", "carb_100g", "fat_100g"};
            for (TextInputLayout n : numbers) n.setError(null);
            b.addProperty("name_vi", value(name)); b.addProperty("code", value(code)); b.addProperty("category", value(category));
            for (int i = 0; i < numbers.length; i++) {
                try { b.addProperty(keys[i], Double.parseDouble(value(numbers[i]).replace(',', '.'))); }
                catch (NumberFormatException error) { numbers[i].setError(getString(R.string.admin_number_error)); return; }
            }
            b.addProperty("source", "custom"); b.addProperty("source_ref", value(source));
            JsonArray selected = new JsonArray(); for (String t : tags) selected.add(t);
            b.add("ingredient_tags", selected);
            vm.write(vm.api().approveSuggestion(item.get("id").getAsLong(), b)); dialog.dismiss();
        })); dialog.show(); trackDialog(dialog);
    }
    private TextInputLayout numberBox(LinearLayout form, String label, String unit, String value) {
        TextInputLayout box = box(form, label, value, v -> { });
        box.setSuffixText(unit);
        input(box).setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        return box;
    }
    private void reason(JsonObject item) {
        LinearLayout form = form();
        TextInputLayout box = box(form, getString(R.string.admin_reason_required), "", v -> { });
        box.setHelperText(getString(R.string.admin_sugg_reason_helper));
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.admin_sugg_reject_title, text(item,"name_vi"))).setView(form)
                .setPositiveButton(R.string.admin_reject, null).setNegativeButton(R.string.admin_cancel, null).create();
        dialog.setOnShowListener(v -> dialog.getButton(-1).setOnClickListener(w -> {
            String why = value(box);
            if (why.length() < 5 || why.length() > 500) { box.setError(getString(R.string.admin_reason_error)); return; }
            JsonObject b = new JsonObject(); b.addProperty("reason", why);
            vm.write(vm.api().rejectSuggestion(item.get("id").getAsLong(), b)); dialog.dismiss();
        })); dialog.show(); trackDialog(dialog);
    }
    private void merge(JsonObject item, JsonArray duplicates) {
        String[] names = new String[duplicates.size()];
        for (int i = 0; i < names.length; i++) names[i] = text(duplicates.get(i).getAsJsonObject(),"name_vi");
        trackDialog(new MaterialAlertDialogBuilder(this).setTitle(R.string.admin_sugg_merge_title).setItems(names, (d, which) -> {
            JsonObject b = new JsonObject(); b.add("target_id", duplicates.get(which).getAsJsonObject().get("id"));
            vm.write(vm.api().mergeSuggestion(item.get("id").getAsLong(), b));
        }).setNegativeButton(R.string.admin_cancel, null).show());
    }

    // ---------- A06 ----------
    private void feedback(LinearLayout parent, JsonObject item) {
        LinearLayout c = card(parent, null);
        info(c, getString(R.string.admin_fb_ai_label), text(item,"ai_label"));
        info(c, getString(R.string.admin_fb_user_label), text(item,"correct_label"));
        caption(c, time(text(item,"created_at")));
        space(c, 6);
        boolean consent = Boolean.TRUE.equals(AdminActivity.bool(item,"can_use_for_training"));
        badge(c, getString(consent ? R.string.admin_fb_consent : R.string.admin_fb_no_consent), consent ? Tone.SUCCESS : Tone.NEUTRAL);
        if (Boolean.TRUE.equals(AdminActivity.bool(item,"has_image"))) button(c, getString(R.string.admin_fb_view_image), Style.TEXT, R.drawable.ic_image, () -> image(item));
        if (vm.status.equals("pending")) {
            space(c, 4);
            LinearLayout actions = hrow(c);
            weight(button(actions, getString(R.string.admin_fb_accept), Style.FILLED, R.drawable.ic_check, () -> accept(item, consent)), 1, 0);
            weight(button(actions, getString(R.string.admin_reject), Style.OUTLINED, R.drawable.ic_close, () -> {
                JsonObject b = new JsonObject(); b.addProperty("status","rejected");
                vm.write(vm.api().reviewFeedback(item.get("id").getAsLong(), b));
            }), 1, 8);
        } else if (Boolean.TRUE.equals(AdminActivity.bool(item,"in_training"))) { space(c, 4); badge(c, getString(R.string.admin_fb_in_training), Tone.INFO); }
    }
    private void accept(JsonObject item, boolean consent) {
        LinearLayout form = form();
        TextInputLayout label = box(form, getString(R.string.admin_fb_correct_label), plainOrEmpty(item,"correct_label"), v -> { });
        MaterialSwitch training = new MaterialSwitch(this);
        training.setText(R.string.admin_fb_add_training); training.setEnabled(consent); form.addView(training);
        if (!consent) caption(form, getString(R.string.admin_fb_no_consent_note));
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this).setTitle(R.string.admin_fb_accept_title).setView(form)
                .setPositiveButton(R.string.admin_save, null).setNegativeButton(R.string.admin_cancel, null).create();
        dialog.setOnShowListener(v -> dialog.getButton(-1).setOnClickListener(w -> {
            if (value(label).isEmpty()) { label.setError(getString(R.string.admin_fb_label_error)); return; }
            JsonObject b = new JsonObject(); b.addProperty("status","accepted"); b.addProperty("correct_label", value(label));
            b.addProperty("in_training", training.isChecked());
            vm.write(vm.api().reviewFeedback(item.get("id").getAsLong(), b)); dialog.dismiss();
        })); dialog.show(); trackDialog(dialog);
    }
    private void image(JsonObject item) {
        vm.execute(vm.api().feedbackImage(item.get("id").getAsLong()), r -> {
            if (handleError(r) || access == null) return;
            if (r.error != null || r.data == null) { Toast.makeText(this, r.error != null ? r.error.message : getString(R.string.admin_fb_image_error), Toast.LENGTH_LONG).show(); return; }
            ImageView view = new ImageView(this); view.setAdjustViewBounds(true);
            view.setContentDescription(getString(R.string.admin_fb_image_desc, text(item,"ai_label"), text(item,"correct_label")));
            // Không ghi ảnh người dùng vào cache đĩa của máy admin.
            Glide.with(this).load(text(r.data,"url")).diskCacheStrategy(DiskCacheStrategy.NONE).skipMemoryCache(true).into(view);
            trackDialog(new MaterialAlertDialogBuilder(this).setView(view).setPositiveButton(R.string.admin_close, null).show());
        });
    }

    // ---------- A07 ----------
    private void usage(JsonObject data) {
        section(body, getString(R.string.admin_ai_overview, vm.days), null);
        LinearLayout total = card(body, null);
        info(total, getString(R.string.admin_ai_calls), text(data,"total"));
        info(total, getString(R.string.admin_ai_edit_rate), rate(data.getAsJsonObject("edit")));
        caption(total, getString(R.string.admin_ai_edit_rate_hint));
        JsonArray kinds = rows(data,"by_kind");
        if (kinds.size() > 0) section(body, getString(R.string.admin_ai_by_kind), null);
        for (JsonElement e : kinds) {
            JsonObject k = e.getAsJsonObject();
            LinearLayout c = card(body, kindLabel(text(k,"kind")));
            info(c, getString(R.string.admin_ai_total), text(k,"total")); info(c, getString(R.string.admin_ai_success), text(k,"success"));
            info(c, getString(R.string.admin_ai_error), text(k,"error")); info(c, getString(R.string.admin_ai_quota), text(k,"quota"));
            info(c, getString(R.string.admin_ai_fallback), text(k,"fallback"));
            info(c, getString(R.string.admin_ai_latency), text(k,"avg_ms") + " / " + text(k,"p95_ms") + " ms");
        }
        JsonArray errors = rows(data,"errors");
        if (errors.size() > 0) {
            section(body, getString(R.string.admin_ai_errors), null);
            LinearLayout list = group(body);
            for (JsonElement e : errors) rowCount(row(list, text(e.getAsJsonObject(),"code"), null, null), text(e.getAsJsonObject(),"count"), false);
        }
    }
    private String kindLabel(String kind) {
        switch (kind) {
            case "recognize": return getString(R.string.admin_ai_kind_recognize);
            case "chat": return getString(R.string.admin_ai_kind_chat);
            case "menu": return getString(R.string.admin_ai_kind_menu);
            case "review": return getString(R.string.admin_ai_kind_review);
            default: return kind;
        }
    }
    private String rate(JsonObject o) {
        int items = o.get("items").getAsInt();
        return items == 0 ? getString(R.string.admin_no_data) : Math.round(100.0 * o.get("edited").getAsInt() / items) + "% (" + o.get("edited").getAsInt() + "/" + items + ")";
    }

    // ---------- A08 ----------
    private void reported(LinearLayout parent, JsonObject item) {
        LinearLayout c = card(parent, getString("assistant".equals(text(item,"role")) ? R.string.admin_chat_from_ai : R.string.admin_chat_from_user));
        quote(c, text(item,"content"));
        info(c, getString(R.string.admin_chat_reason), text(item,"report_reason"));
        info(c, getString(R.string.admin_chat_time), time(text(item,"created_at")));
        space(c, 4);
        if (item.get("report_reviewed_at").isJsonNull()) button(c, getString(R.string.admin_chat_mark), Style.TONAL, R.drawable.ic_check,
                () -> vm.write(vm.api().reviewChat(item.get("id").getAsLong())));
        else badge(c, getString(R.string.admin_chat_reviewed), Tone.NEUTRAL);
    }

    // ---------- A13, A08 ----------
    private void settings(JsonObject data) {
        JsonObject values = data.has("values") ? data.getAsJsonObject("values") : new JsonObject();
        caption(body, getString(R.string.admin_settings_hint)).setPadding(0, 0, 0, dp(this, 4));
        section(body, getString(R.string.admin_settings_values), null);
        LinearLayout list = group(body);
        for (Map.Entry<String,Integer> s : SETTINGS.entrySet()) {
            JsonElement value = values.get(s.getKey());
            String label = getString(s.getValue());
            String shown = value == null ? getString(R.string.admin_settings_default) : value.isJsonPrimitive() ? value.getAsString() : value.toString();
            View row = row(list, label, shown.length() > 80 ? shown.substring(0, 80) + "…" : shown, () -> edit(s.getKey(), label, value));
            ((TextView) row.findViewById(R.id.adminRowSubtitle)).setTypeface(android.graphics.Typeface.MONOSPACE);
        }
        Resource<JsonObject> versions = vm.prompts.getValue();
        if (versions == null || versions.data == null) return;
        JsonArray items = rows(versions.data,"items");
        if (items.size() == 0) return;
        section(body, getString(R.string.admin_prompt_versions), String.valueOf(items.size()));
        caption(body, getString(R.string.admin_prompt_hint)).setPadding(dp(this, 4), 0, dp(this, 4), dp(this, 6));
        LinearLayout c = group(body);
        for (JsonElement e : items) {
            JsonObject v = e.getAsJsonObject();
            String content = text(v,"content");
            LinearLayout item = new LinearLayout(this); item.setOrientation(LinearLayout.VERTICAL);
            item.setPadding(dp(this, 16), dp(this, 12), dp(this, 12), dp(this, 4)); c.addView(item);
            text(item, time(text(v,"created_at")), com.google.android.material.R.attr.textAppearanceTitleSmall);
            caption(item, content.length() > 160 ? content.substring(0, 160) + "…" : content).setPadding(0, dp(this, 2), 0, 0);
            LinearLayout actions = hrow(item);
            button(actions, getString(R.string.admin_prompt_preview), Style.TEXT, 0, () -> previewPrompt(content));
            button(actions, getString(R.string.admin_prompt_restore), Style.TEXT, 0, () -> trackDialog(new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.admin_prompt_restore)
                    .setMessage(R.string.admin_prompt_restore_confirm)
                    .setPositiveButton(R.string.admin_prompt_restore, (d, w) -> vm.write(vm.api().restorePrompt(v.get("id").getAsLong())))
                    .setNegativeButton(R.string.admin_cancel, null).show()));
        }
    }
    private void edit(String key, String label, JsonElement current) {
        boolean plain = key.equals("chat_system_prompt");
        LinearLayout form = form();
        caption(form, key).setTypeface(android.graphics.Typeface.MONOSPACE);
        String start = current == null ? "" : plain && current.isJsonPrimitive() ? current.getAsString() : current.toString();
        TextInputLayout box = box(form, label, start, v -> { });
        box.setHelperText(getString(plain ? R.string.admin_settings_plain_helper : R.string.admin_settings_json_helper));
        input(box).setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        ScrollView scroll = new ScrollView(this); scroll.addView(form);
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this).setTitle(R.string.admin_settings_edit).setView(scroll)
                .setPositiveButton(R.string.admin_save, null).setNegativeButton(R.string.admin_cancel, null).create();
        dialog.setOnShowListener(v -> dialog.getButton(-1).setOnClickListener(w -> {
            JsonObject b = new JsonObject();
            try { b.add("value", plain ? new JsonPrimitive(value(box)) : JsonParser.parseString(value(box))); }
            catch (JsonParseException error) { box.setError(getString(R.string.admin_settings_json_error)); return; }
            vm.write(vm.api().saveSetting(key, b)); dialog.dismiss();
        })); dialog.show(); trackDialog(dialog);
    }
    private void previewPrompt(String content) {
        JsonObject b = new JsonObject(); b.addProperty("content", content);
        vm.execute(vm.api().previewPrompt(b), r -> {
            if (handleError(r) || access == null) return;
            if (r.data == null) { Toast.makeText(this, r.error != null ? r.error.message : getString(R.string.admin_prompt_preview_error), Toast.LENGTH_LONG).show(); return; }
            trackDialog(new MaterialAlertDialogBuilder(this).setTitle(R.string.admin_prompt_preview_title).setMessage(text(r.data,"content"))
                    .setPositiveButton(R.string.admin_close, null).show());
        });
    }

    // ---------- A11 ----------
    private void report(JsonObject data) {
        section(body, getString(R.string.admin_report_quality), null);
        LinearLayout q = card(body, null);
        info(q, getString(R.string.admin_ai_edit_rate), rate(data.getAsJsonObject("ai_quality")));
        JsonArray periods = rows(data,"periods");
        if (periods.size() == 0) { state(body, State.EMPTY, getString(R.string.admin_empty_section), null, null); return; }
        section(body, getString("month".equals(vm.group) ? R.string.admin_report_by_month : R.string.admin_report_by_week), String.valueOf(periods.size()));
        LinearLayout list = group(body);
        for (JsonElement e : periods) {
            JsonObject p = e.getAsJsonObject();
            View row = row(list, getString("month".equals(vm.group) ? R.string.admin_report_month_from : R.string.admin_report_week_from, text(p,"period")), null, null);
            rowMeta(row, getString(R.string.admin_report_period_meta, text(p,"new_users"), text(p,"scans"), text(p,"successful_scans")));
        }
        JsonArray top = rows(data,"top_foods");
        if (top.size() > 0) {
            section(body, getString(R.string.admin_dash_top_foods), null);
            LinearLayout foods = group(body);
            for (JsonElement e : top) rowCount(row(foods, text(e.getAsJsonObject(),"name"), null, null), text(e.getAsJsonObject(),"count"), false);
        }
    }

    // ---------- Xuất file ----------
    private void export(Uri uri) {
        if (uri == null) return;
        long generation = AdminMemory.epoch();
        android.content.ContentResolver resolver = getApplicationContext().getContentResolver();
        Handler main = new Handler(Looper.getMainLooper());
        android.content.Context context = getApplicationContext();
        Toast.makeText(context, R.string.admin_export_running, Toast.LENGTH_SHORT).show();
        vm.execute(vm.exportCall(), r -> {
            if (handleError(r)) return;
            if (r.data == null) { Toast.makeText(context, r.error != null ? r.error.message : context.getString(R.string.admin_export_error), Toast.LENGTH_LONG).show(); return; }
            ExecutorService worker = Executors.newSingleThreadExecutor();
            worker.execute(() -> {
                String message = context.getString(R.string.admin_export_saved);
                try (okhttp3.ResponseBody file = r.data; OutputStream out = resolver.openOutputStream(uri)) {
                    if (out == null || generation != AdminMemory.epoch()) throw new java.io.IOException();
                    out.write(file.bytes());
                } catch (Exception error) { message = context.getString(R.string.admin_export_save_error); }
                String shown = message;
                main.post(() -> Toast.makeText(context, shown, Toast.LENGTH_LONG).show());
                worker.shutdown();
            });
        });
    }

    // ---------- Tiện ích ----------
    private LinearLayout form() {
        LinearLayout form = new LinearLayout(this); form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(this, 24), dp(this, 8), dp(this, 24), 0);
        return form;
    }
    private static String value(TextInputLayout box) {
        CharSequence value = input(box).getText();
        return value == null ? "" : value.toString().trim();
    }
    private static String plainOrEmpty(JsonObject o, String key) {
        String value = text(o, key);
        return value.equals("—") ? "" : value;
    }
}
