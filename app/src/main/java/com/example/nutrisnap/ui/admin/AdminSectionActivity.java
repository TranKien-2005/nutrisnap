package com.example.nutrisnap.ui.admin;

import static com.example.nutrisnap.data.remote.admin.AdminModels.*;
import static com.example.nutrisnap.ui.admin.AdminViews.*;

import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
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
    private static final Map<String,String> SETTINGS = new LinkedHashMap<>();
    static {
        SETTINGS.put("chatbot_enabled","Bật chatbot (true/false)");
        SETTINGS.put("daily_chat_limit","Tin nhắn mỗi người/ngày");
        SETTINGS.put("chat_max_chars","Độ dài tối đa một tin");
        SETTINGS.put("chat_history_turns","Số lượt hội thoại gửi kèm");
        SETTINGS.put("chat_refuse_topics","Chủ đề từ chối (mảng JSON)");
        SETTINGS.put("chat_system_prompt","System prompt");
        SETTINGS.put("daily_scan_limit","Lượt quét mỗi người/ngày");
        SETTINGS.put("menu_daily_limit","Lượt gợi ý thực đơn/ngày");
        SETTINGS.put("ai_daily_budget","Ngân sách yêu cầu AI/ngày");
        SETTINGS.put("min_kcal","Calo tối thiểu (JSON male/female)");
        SETTINGS.put("crisis_support","Hỗ trợ khủng hoảng (JSON)");
        SETTINGS.put("food_kcal_warning_ratio","Ngưỡng cảnh báo kcal (tỷ lệ)");
        SETTINGS.put("food_kcal_warning_abs","Ngưỡng cảnh báo kcal (tuyệt đối)");
    }
    private AdminSectionViewModel vm;
    private LinearLayout header, body;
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
        MaterialToolbar bar = findViewById(R.id.adminToolbar);
        bar.setTitle(Access.sectionLabel(vm.section));
        bar.setNavigationOnClickListener(v -> finish());
        vm.page.observe(this, r -> { if (!handleError(r) && access != null) render(); });
        vm.prompts.observe(this, r -> { if (!handleError(r) && access != null) render(); });
        vm.mutation.observe(this, event -> {
            if (event == null) return;
            Resource<JsonObject> r = event.getIfNotHandled();
            if (r == null || handleError(r)) return;
            Toast.makeText(this, r.error == null ? "Đã thực hiện; thao tác được ghi trong nhật ký" : r.error.message, Toast.LENGTH_LONG).show();
        });
    }
    @Override protected boolean hasScreenPermission(Access a) { return a.moreSections().contains(vm.section); }
    @Override protected void onAuthorized() {
        findViewById(R.id.adminGuardStatus).setVisibility(View.GONE);
        buildHeader(); vm.load();
    }

    // ---------- Phần đầu ----------
    private void buildHeader() {
        header.removeAllViews();
        switch (vm.section) {
            case "tickets":
                choices(header, "Trạng thái", new String[]{"open","in_progress","done"}, new String[]{"Mới","Đang xử lý","Hoàn tất"},
                        vm.status, v -> { vm.status = v; vm.offset = 0; vm.load(); });
                break;
            case "feedback":
                choices(header, "Trạng thái", new String[]{"pending","accepted","rejected"}, new String[]{"Chờ xử lý","Đã nhận","Đã từ chối"},
                        vm.status, v -> { vm.status = v; vm.offset = 0; vm.load(); });
                if (access.allows("feedback.export")) button(header, "Xuất tập huấn luyện (ZIP)", Style.TONAL, R.drawable.ic_upload,
                        () -> saveZip.launch("training.zip"));
                break;
            case "chat":
                caption(header, "Chỉ hiển thị tin đã bị báo cáo, không kèm danh tính người dùng.");
                choices(header, null, new String[]{"false","true"}, new String[]{"Chưa xem","Tất cả"}, String.valueOf(vm.includeReviewed),
                        v -> { vm.includeReviewed = v.equals("true"); vm.offset = 0; vm.load(); });
                break;
            case "ai": days(); break;
            case "reports":
                days();
                choices(header, null, new String[]{"week","month"}, new String[]{"Theo tuần","Theo tháng"}, vm.group, v -> { vm.group = v; vm.load(); });
                button(header, "Xuất CSV ẩn danh", Style.TONAL, R.drawable.ic_upload, () -> saveCsv.launch("report.csv"));
                break;
            default:
        }
        space(header, 12);
    }
    private void days() {
        choices(header, null, new String[]{"7","30","90"}, new String[]{"7 ngày","30 ngày","90 ngày"}, String.valueOf(vm.days),
                v -> { vm.days = Integer.parseInt(v); vm.load(); });
    }

    // ---------- Nội dung ----------
    private void render() {
        body.removeAllViews();
        Resource<JsonObject> r = vm.page.getValue();
        if (r == null || r.status == Resource.Status.LOADING) { state(body, State.LOADING, getString(R.string.admin_loading), null, null); return; }
        if (r.error != null) { state(body, State.ERROR, r.error.message, "Thử lại", vm::load); return; }
        if (r.data == null) return;
        switch (vm.section) {
            case "tickets": list(r.data, this::ticket); break;
            case "suggestions": list(r.data, this::suggestion); break;
            case "feedback": list(r.data, this::feedback); break;
            case "chat": list(r.data, this::reported); break;
            case "ai": usage(r.data); break;
            case "settings": settings(r.data); break;
            default: report(r.data);
        }
    }
    private void list(JsonObject data, java.util.function.Consumer<JsonObject> draw) {
        JsonArray items = rows(data,"items");
        if (items.size() == 0) { state(body, State.EMPTY, getString(R.string.admin_empty), null, null); return; }
        int total = data.has("total") ? data.get("total").getAsInt() : items.size();
        caption(body, total + " kết quả").setPadding(0, 0, 0, dp(this, 8));
        for (JsonElement e : items) draw.accept(e.getAsJsonObject());
        LinearLayout pager = hrow(body);
        MaterialButton prev = button(pager, "Trang trước", Style.OUTLINED, R.drawable.ic_chevron_left, () -> { vm.offset -= 20; vm.load(); });
        weight(prev, 1, 0); prev.setEnabled(vm.offset > 0);
        MaterialButton next = button(pager, "Trang sau", Style.OUTLINED, R.drawable.ic_chevron_right, () -> { vm.offset += 20; vm.load(); });
        weight(next, 1, 8); next.setEnabled(vm.offset + items.size() < total);
    }

    // ---------- A14 ----------
    private void ticket(JsonObject item) {
        LinearLayout c = card(body, ("feedback".equals(text(item,"type")) ? "Góp ý" : "Sự cố") + " #" + text(item,"id"));
        caption(c, text(item,"user_name") + " · " + time(text(item,"created_at")));
        text(c, text(item,"content"));
        if (Boolean.TRUE.equals(AdminActivity.bool(item,"needs_reply"))) badge(c, "Cần trả lời", Tone.WARNING);
        button(c, "Mở trao đổi", Style.TONAL, R.drawable.ic_chat, () -> openTicket(item.get("id").getAsLong()));
    }
    private void openTicket(long id) {
        vm.execute(vm.api().ticket(id), r -> {
            if (handleError(r) || access == null) return;
            if (r.data == null) { Toast.makeText(this, r.error != null ? r.error.message : "Không tải được yêu cầu", Toast.LENGTH_LONG).show(); return; }
            showTicket(id, r.data);
        });
    }
    private void showTicket(long id, JsonObject data) {
        boolean closed = "done".equals(text(data,"status"));
        LinearLayout form = form();
        caption(form, text(data,"user_name") + " · " + time(text(data,"created_at")));
        text(form, text(data,"content"));
        for (JsonElement e : rows(data,"messages")) {
            JsonObject m = e.getAsJsonObject();
            space(form, 8);
            caption(form, ("admin".equals(text(m,"sender")) ? "Hỗ trợ" : "Người dùng") + " · " + time(text(m,"created_at")));
            text(form, text(m,"content"));
        }
        space(form, 8);
        TextInputLayout reply = closed ? null : box(form, "Trả lời người dùng", "", v -> { });
        if (reply != null) input(reply).setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        ScrollView scroll = new ScrollView(this); scroll.addView(form);
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(this).setTitle("Yêu cầu #" + id).setView(scroll)
                .setNegativeButton("Đóng", null)
                .setNeutralButton(closed ? "Mở lại" : "Hoàn tất", (d, w) -> {
                    JsonObject b = new JsonObject(); b.addProperty("status", closed ? "in_progress" : "done");
                    vm.write(vm.api().setTicketStatus(id, b));
                });
        if (!closed) builder.setPositiveButton("Gửi", null);
        androidx.appcompat.app.AlertDialog dialog = builder.create();
        if (!closed) dialog.setOnShowListener(v -> dialog.getButton(-1).setOnClickListener(w -> {
            String answer = value(reply);
            if (answer.isEmpty() || answer.length() > 2000) { reply.setError("Nhập nội dung 1–2000 ký tự"); return; }
            JsonObject b = new JsonObject(); b.addProperty("content", answer);
            vm.write(vm.api().replyTicket(id, b)); dialog.dismiss();
        }));
        dialog.show(); trackDialog(dialog);
    }

    // ---------- A05 ----------
    private void suggestion(JsonObject item) {
        LinearLayout c = card(body, text(item,"name_vi"));
        caption(c, text(item,"kcal_100g") + " kcal · P " + text(item,"protein_100g") + " · C " + text(item,"carb_100g") + " · F " + text(item,"fat_100g") + " /100 g");
        JsonArray duplicates = rows(item,"duplicates");
        if (duplicates.size() > 0) {
            StringBuilder names = new StringBuilder("Có thể trùng: ");
            for (int i = 0; i < duplicates.size(); i++) names.append(i == 0 ? "" : ", ").append(text(duplicates.get(i).getAsJsonObject(),"name_vi"));
            badge(c, names.toString(), Tone.WARNING);
        }
        LinearLayout actions = hrow(c);
        weight(button(actions, "Duyệt", Style.FILLED, R.drawable.ic_check, () -> approve(item)), 1, 0);
        weight(button(actions, "Từ chối", Style.OUTLINED, R.drawable.ic_close, () -> reason(item)), 1, 8);
        if (duplicates.size() > 0) button(c, "Gộp vào món đã có", Style.TEXT, 0, () -> merge(item, duplicates));
    }
    private void approve(JsonObject item) {
        LinearLayout form = form();
        TextInputLayout name = box(form, "Tên món", plainOrEmpty(item,"name_vi"), v -> { });
        TextInputLayout code = box(form, "Mã món (chữ thường, số, dấu -)", "", v -> { });
        code.setHelperText("Ví dụ: pho-bo");
        input(code).setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        TextInputLayout category = box(form, "Nhóm món", plainOrEmpty(item,"category"), v -> { });
        TextInputLayout kcal = box(form, "Năng lượng (kcal/100 g)", plainOrEmpty(item,"kcal_100g"), v -> { });
        TextInputLayout protein = box(form, "Protein (g/100 g)", plainOrEmpty(item,"protein_100g"), v -> { });
        TextInputLayout carb = box(form, "Carb (g/100 g)", plainOrEmpty(item,"carb_100g"), v -> { });
        TextInputLayout fat = box(form, "Chất béo (g/100 g)", plainOrEmpty(item,"fat_100g"), v -> { });
        TextInputLayout source = box(form, "Nguồn tham chiếu", plainOrEmpty(item,"source_ref"), v -> { });
        // Nhãn dị ứng dùng cho cảnh báo và gợi ý thực đơn, nên admin phải xem lại khi đưa món vào danh mục chung.
        text(form, "Thành phần dễ gây dị ứng", com.google.android.material.R.attr.textAppearanceLabelLarge);
        Set<String> tags = new LinkedHashSet<>();
        for (JsonElement e : rows(item,"ingredient_tags")) tags.add(e.getAsString());
        LinearLayout tagBoxes = new LinearLayout(this); tagBoxes.setOrientation(LinearLayout.VERTICAL); form.addView(tagBoxes);
        for (int i = 0; i < AdminFoodForm.TAGS.length; i++) {
            String tag = AdminFoodForm.TAGS[i];
            CheckBox check = new CheckBox(this); check.setText(FoodEditorActivity.TAG_LABELS[i]); check.setChecked(tags.contains(tag));
            check.setOnCheckedChangeListener((c, on) -> { if (on) tags.add(tag); else tags.remove(tag); });
            tagBoxes.addView(check);
        }
        ScrollView scroll = new ScrollView(this); scroll.addView(form);
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this).setTitle("Duyệt vào danh mục chung").setView(scroll)
                .setPositiveButton("Duyệt", null).setNegativeButton("Hủy", null).create();
        dialog.setOnShowListener(v -> dialog.getButton(-1).setOnClickListener(w -> {
            JsonObject b = new JsonObject();
            try {
                b.addProperty("name_vi", value(name)); b.addProperty("code", value(code)); b.addProperty("category", value(category));
                b.addProperty("kcal_100g", Double.parseDouble(value(kcal))); b.addProperty("protein_100g", Double.parseDouble(value(protein)));
                b.addProperty("carb_100g", Double.parseDouble(value(carb))); b.addProperty("fat_100g", Double.parseDouble(value(fat)));
            } catch (NumberFormatException error) { fat.setError("Nhập đủ số liệu dinh dưỡng"); return; }
            b.addProperty("source", "custom"); b.addProperty("source_ref", value(source));
            JsonArray selected = new JsonArray(); for (String t : tags) selected.add(t);
            b.add("ingredient_tags", selected);
            vm.write(vm.api().approveSuggestion(item.get("id").getAsLong(), b)); dialog.dismiss();
        })); dialog.show(); trackDialog(dialog);
    }
    private void reason(JsonObject item) {
        LinearLayout form = form();
        TextInputLayout box = box(form, "Lý do bắt buộc (5–500 ký tự)", "", v -> { });
        box.setHelperText("Người đề xuất sẽ thấy lý do này");
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this).setTitle("Từ chối: " + text(item,"name_vi")).setView(form)
                .setPositiveButton("Từ chối", null).setNegativeButton("Hủy", null).create();
        dialog.setOnShowListener(v -> dialog.getButton(-1).setOnClickListener(w -> {
            String why = value(box);
            if (why.length() < 5 || why.length() > 500) { box.setError("Nhập lý do 5–500 ký tự"); return; }
            JsonObject b = new JsonObject(); b.addProperty("reason", why);
            vm.write(vm.api().rejectSuggestion(item.get("id").getAsLong(), b)); dialog.dismiss();
        })); dialog.show(); trackDialog(dialog);
    }
    private void merge(JsonObject item, JsonArray duplicates) {
        String[] names = new String[duplicates.size()];
        for (int i = 0; i < names.length; i++) names[i] = text(duplicates.get(i).getAsJsonObject(),"name_vi");
        trackDialog(new MaterialAlertDialogBuilder(this).setTitle("Gộp vào món").setItems(names, (d, which) -> {
            JsonObject b = new JsonObject(); b.add("target_id", duplicates.get(which).getAsJsonObject().get("id"));
            vm.write(vm.api().mergeSuggestion(item.get("id").getAsLong(), b));
        }).setNegativeButton("Hủy", null).show());
    }

    // ---------- A06 ----------
    private void feedback(JsonObject item) {
        LinearLayout c = card(body, "AI: " + text(item,"ai_label"));
        text(c, "Người dùng sửa: " + text(item,"correct_label"));
        caption(c, time(text(item,"created_at")));
        boolean consent = Boolean.TRUE.equals(AdminActivity.bool(item,"can_use_for_training"));
        badge(c, consent ? "Đồng ý dùng để huấn luyện" : "Không có đồng ý: không xem/xuất ảnh", consent ? Tone.SUCCESS : Tone.NEUTRAL);
        if (Boolean.TRUE.equals(AdminActivity.bool(item,"has_image"))) button(c, "Xem ảnh", Style.TEXT, 0, () -> image(item));
        if (vm.status.equals("pending")) {
            LinearLayout actions = hrow(c);
            weight(button(actions, "Nhận", Style.FILLED, R.drawable.ic_check, () -> accept(item, consent)), 1, 0);
            weight(button(actions, "Từ chối", Style.OUTLINED, R.drawable.ic_close, () -> {
                JsonObject b = new JsonObject(); b.addProperty("status","rejected");
                vm.write(vm.api().reviewFeedback(item.get("id").getAsLong(), b));
            }), 1, 8);
        } else if (Boolean.TRUE.equals(AdminActivity.bool(item,"in_training"))) badge(c, "Trong tập huấn luyện", Tone.INFO);
    }
    private void accept(JsonObject item, boolean consent) {
        LinearLayout form = form();
        TextInputLayout label = box(form, "Nhãn đúng", plainOrEmpty(item,"correct_label"), v -> { });
        MaterialSwitch training = new MaterialSwitch(this);
        training.setText("Đưa vào tập huấn luyện"); training.setEnabled(consent); form.addView(training);
        if (!consent) caption(form, "Người dùng không đồng ý nên không thể đưa vào tập huấn luyện.");
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this).setTitle("Nhận phản hồi").setView(form)
                .setPositiveButton("Lưu", null).setNegativeButton("Hủy", null).create();
        dialog.setOnShowListener(v -> dialog.getButton(-1).setOnClickListener(w -> {
            if (value(label).isEmpty()) { label.setError("Nhập nhãn đúng"); return; }
            JsonObject b = new JsonObject(); b.addProperty("status","accepted"); b.addProperty("correct_label", value(label));
            b.addProperty("in_training", training.isChecked());
            vm.write(vm.api().reviewFeedback(item.get("id").getAsLong(), b)); dialog.dismiss();
        })); dialog.show(); trackDialog(dialog);
    }
    private void image(JsonObject item) {
        vm.execute(vm.api().feedbackImage(item.get("id").getAsLong()), r -> {
            if (handleError(r) || access == null) return;
            if (r.error != null || r.data == null) { Toast.makeText(this, r.error != null ? r.error.message : "Không tải được ảnh", Toast.LENGTH_LONG).show(); return; }
            ImageView view = new ImageView(this); view.setAdjustViewBounds(true);
            // Không ghi ảnh người dùng vào cache đĩa của máy admin.
            Glide.with(this).load(text(r.data,"url")).diskCacheStrategy(DiskCacheStrategy.NONE).skipMemoryCache(true).into(view);
            trackDialog(new MaterialAlertDialogBuilder(this).setView(view).setPositiveButton("Đóng", null).show());
        });
    }

    // ---------- A07 ----------
    private void usage(JsonObject data) {
        LinearLayout total = card(body, "Tổng quan " + vm.days + " ngày");
        info(total, "Lượt gọi AI", text(data,"total"));
        info(total, "Tỷ lệ chỉnh sửa", rate(data.getAsJsonObject("edit")));
        caption(total, "Món AI gợi ý mà người dùng đổi tên / tổng món có nhãn AI.");
        for (JsonElement e : rows(data,"by_kind")) {
            JsonObject k = e.getAsJsonObject();
            LinearLayout c = card(body, kindLabel(text(k,"kind")));
            info(c, "Tổng", text(k,"total")); info(c, "Thành công", text(k,"success"));
            info(c, "Lỗi", text(k,"error")); info(c, "Hết hạn mức", text(k,"quota"));
            info(c, "Mô hình dự phòng", text(k,"fallback"));
            info(c, "Độ trễ TB / p95", text(k,"avg_ms") + " / " + text(k,"p95_ms") + " ms");
        }
        JsonArray errors = rows(data,"errors");
        if (errors.size() > 0) {
            LinearLayout c = card(body, "Mã lỗi thường gặp");
            for (JsonElement e : errors) info(c, text(e.getAsJsonObject(),"code"), text(e.getAsJsonObject(),"count"));
        }
    }
    private static String kindLabel(String kind) {
        switch (kind) {
            case "recognize": return "Nhận diện ảnh";
            case "chat": return "Chatbot";
            case "menu": return "Thực đơn";
            case "review": return "Nhận xét";
            default: return kind;
        }
    }
    private static String rate(JsonObject o) {
        int items = o.get("items").getAsInt();
        return items == 0 ? "Chưa có dữ liệu" : Math.round(100.0 * o.get("edited").getAsInt() / items) + "% (" + o.get("edited").getAsInt() + "/" + items + ")";
    }

    // ---------- A08 ----------
    private void reported(JsonObject item) {
        LinearLayout c = card(body, "assistant".equals(text(item,"role")) ? "Tin của trợ lý" : "Tin của người dùng");
        text(c, text(item,"content"));
        caption(c, "Lý do báo cáo: " + text(item,"report_reason"));
        caption(c, time(text(item,"created_at")));
        if (item.get("report_reviewed_at").isJsonNull()) button(c, "Đánh dấu đã xem", Style.TONAL, R.drawable.ic_check,
                () -> vm.write(vm.api().reviewChat(item.get("id").getAsLong())));
        else badge(c, "Đã xem", Tone.NEUTRAL);
    }

    // ---------- A13, A08 ----------
    private void settings(JsonObject data) {
        JsonObject values = data.has("values") ? data.getAsJsonObject("values") : new JsonObject();
        caption(body, "Máy chủ kiểm tra kiểu và khoảng giá trị khi lưu. Thay đổi có hiệu lực trong tối đa 60 giây.").setPadding(0, 0, 0, dp(this, 8));
        for (Map.Entry<String,String> s : SETTINGS.entrySet()) {
            JsonElement value = values.get(s.getKey());
            String shown = value == null ? "Mặc định trong mã" : value.isJsonPrimitive() ? value.getAsString() : value.toString();
            row(body, s.getValue(), shown.length() > 80 ? shown.substring(0, 80) + "…" : shown, () -> edit(s.getKey(), s.getValue(), value));
        }
        Resource<JsonObject> versions = vm.prompts.getValue();
        if (versions == null || versions.data == null) return;
        JsonArray items = rows(versions.data,"items");
        if (items.size() == 0) return;
        LinearLayout c = card(body, "Phiên bản system prompt");
        caption(c, "Quy tắc an toàn cố định luôn được nối sau prompt và không chỉnh được ở đây.");
        for (JsonElement e : items) {
            JsonObject v = e.getAsJsonObject();
            String content = text(v,"content");
            text(c, time(text(v,"created_at")) + "\n" + (content.length() > 120 ? content.substring(0, 120) + "…" : content));
            LinearLayout actions = hrow(c);
            weight(button(actions, "Xem trước", Style.TEXT, 0, () -> previewPrompt(content)), 1, 0);
            weight(button(actions, "Khôi phục", Style.TEXT, 0, () -> trackDialog(new MaterialAlertDialogBuilder(this)
                    .setMessage("Khôi phục phiên bản này làm prompt đang dùng?")
                    .setPositiveButton("Khôi phục", (d, w) -> vm.write(vm.api().restorePrompt(v.get("id").getAsLong())))
                    .setNegativeButton("Hủy", null).show())), 1, 8);
        }
    }
    private void edit(String key, String label, JsonElement current) {
        boolean plain = key.equals("chat_system_prompt");
        LinearLayout form = form();
        String start = current == null ? "" : plain && current.isJsonPrimitive() ? current.getAsString() : current.toString();
        TextInputLayout box = box(form, label, start, v -> { });
        input(box).setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        ScrollView scroll = new ScrollView(this); scroll.addView(form);
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this).setTitle("Sửa cấu hình").setView(scroll)
                .setPositiveButton("Lưu", null).setNegativeButton("Hủy", null).create();
        dialog.setOnShowListener(v -> dialog.getButton(-1).setOnClickListener(w -> {
            JsonObject b = new JsonObject();
            try { b.add("value", plain ? new JsonPrimitive(value(box)) : JsonParser.parseString(value(box))); }
            catch (JsonParseException error) { box.setError("Giá trị JSON không hợp lệ"); return; }
            vm.write(vm.api().saveSetting(key, b)); dialog.dismiss();
        })); dialog.show(); trackDialog(dialog);
    }
    private void previewPrompt(String content) {
        JsonObject b = new JsonObject(); b.addProperty("content", content);
        vm.execute(vm.api().previewPrompt(b), r -> {
            if (handleError(r) || access == null) return;
            if (r.data == null) { Toast.makeText(this, r.error != null ? r.error.message : "Không xem trước được", Toast.LENGTH_LONG).show(); return; }
            trackDialog(new MaterialAlertDialogBuilder(this).setTitle("Prompt gửi cho AI").setMessage(text(r.data,"content"))
                    .setPositiveButton("Đóng", null).show());
        });
    }

    // ---------- A11 ----------
    private void report(JsonObject data) {
        LinearLayout q = card(body, "Chất lượng AI");
        info(q, "Tỷ lệ chỉnh sửa", rate(data.getAsJsonObject("ai_quality")));
        JsonArray periods = rows(data,"periods");
        if (periods.size() == 0) { state(body, State.EMPTY, getString(R.string.admin_empty), null, null); return; }
        for (JsonElement e : periods) {
            JsonObject p = e.getAsJsonObject();
            LinearLayout c = card(body, ("month".equals(vm.group) ? "Tháng từ " : "Tuần từ ") + text(p,"period"));
            info(c, "Người dùng mới", text(p,"new_users")); info(c, "Lượt quét", text(p,"scans"));
            info(c, "Quét thành công", text(p,"successful_scans"));
        }
        JsonArray top = rows(data,"top_foods");
        if (top.size() > 0) {
            LinearLayout c = card(body, "Món phổ biến");
            for (JsonElement e : top) info(c, text(e.getAsJsonObject(),"name"), text(e.getAsJsonObject(),"count"));
        }
    }

    // ---------- Xuất file ----------
    private void export(Uri uri) {
        if (uri == null) return;
        long generation = AdminMemory.epoch();
        android.content.ContentResolver resolver = getApplicationContext().getContentResolver();
        Handler main = new Handler(Looper.getMainLooper());
        android.content.Context context = getApplicationContext();
        vm.execute(vm.exportCall(), r -> {
            if (handleError(r)) return;
            if (r.data == null) { Toast.makeText(context, r.error != null ? r.error.message : "Không xuất được", Toast.LENGTH_LONG).show(); return; }
            ExecutorService worker = Executors.newSingleThreadExecutor();
            worker.execute(() -> {
                String message = "Đã lưu file";
                try (okhttp3.ResponseBody file = r.data; OutputStream out = resolver.openOutputStream(uri)) {
                    if (out == null || generation != AdminMemory.epoch()) throw new java.io.IOException();
                    out.write(file.bytes());
                } catch (Exception error) { message = "Không lưu được file"; }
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
