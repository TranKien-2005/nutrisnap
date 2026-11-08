package com.example.nutrisnap.ui.admin;

import static com.example.nutrisnap.data.remote.admin.AdminModels.*;
import static com.example.nutrisnap.ui.admin.AdminViews.*;

import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.lifecycle.ViewModelProvider;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.example.nutrisnap.R;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.admin.AdminCommunityViewModel;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Quản trị cộng đồng (A15–A23): admin giám sát và xử lý ngoại lệ, không duyệt từng bài.
 * Thẻ hiện theo quyền vai trò; server kiểm lại quyền ở route và trong SQL. Admin không sửa nội dung của tác giả.
 */
public class AdminCommunityActivity extends BaseAdminActivity {
    private AdminCommunityViewModel vm;
    private LinearLayout header, body;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_admin);
        vm = new ViewModelProvider(this).get(AdminCommunityViewModel.class);
        header = findViewById(R.id.adminHeader);
        body = findViewById(R.id.adminBody);
        findViewById(R.id.adminNav).setVisibility(View.GONE);
        MaterialToolbar bar = findViewById(R.id.adminToolbar);
        bar.setTitle(R.string.admin_section_community);
        bar.setNavigationOnClickListener(v -> finish());
        vm.page.observe(this, r -> { if (!handleError(r) && access != null) render(); });
        vm.mutation.observe(this, e -> {
            if (e == null) return;
            Resource<JsonObject> r = e.getIfNotHandled();
            if (r == null || handleError(r)) return;
            Toast.makeText(this, r.error == null ? getString(R.string.admin_done_logged) : r.error.message, Toast.LENGTH_LONG).show();
        });
    }

    @Override protected boolean hasScreenPermission(Access a) { return a.allows("community.read"); }

    @Override protected void onAuthorized() {
        findViewById(R.id.adminGuardStatus).setVisibility(View.GONE);
        if (!tabs().contains(vm.tab)) vm.tab = "overview";
        buildHeader();
        if (vm.page.getValue() == null) vm.open(vm.tab); else render();
    }

    // ---------- Thẻ và bộ lọc ----------
    private List<String> tabs() {
        List<String> t = new ArrayList<>();
        t.add("overview");
        if (access.allows("community.review")) t.add("review");
        if (access.allows("community.reports")) t.add("reports");
        if (access.allows("community.appeals")) t.add("appeals");
        t.add("posts");
        t.add("comments");
        if (access.allows("community.restrict")) t.add("restrictions");
        if (access.allows("community.topics")) t.add("topics");
        if (access.allows("community.ai")) t.add("ai");
        return t;
    }

    private String tabLabel(String t) {
        switch (t) {
            case "review": return getString(R.string.acm_tab_review);
            case "reports": return getString(R.string.acm_tab_reports);
            case "appeals": return getString(R.string.acm_tab_appeals);
            case "posts": return getString(R.string.acm_tab_posts);
            case "comments": return getString(R.string.acm_tab_comments);
            case "restrictions": return getString(R.string.acm_tab_restrictions);
            case "topics": return getString(R.string.acm_tab_topics);
            case "ai": return getString(R.string.acm_tab_ai);
            default: return getString(R.string.acm_tab_overview);
        }
    }

    private void buildHeader() {
        header.removeAllViews();
        List<String> t = tabs();
        String[] values = t.toArray(new String[0]);
        String[] labels = new String[values.length];
        for (int i = 0; i < values.length; i++) labels[i] = tabLabel(values[i]);
        // Chip tự xuống dòng: tối đa 9 thẻ, không thẻ nào bị che (ChipGroup một hàng không cuộn được trong khung hẹp).
        choices(header, null, values, labels, vm.tab, v -> { vm.open(v); buildHeader(); });
        switch (vm.tab) {
            case "posts": case "comments":
                filter(new String[]{"", "published", "review", "pending", "blocked", "hidden", "deleted"});
                TextInputLayout search = box(header, getString(R.string.acm_search), vm.query, v -> vm.query = v);
                input(search).setInputType(InputType.TYPE_CLASS_TEXT);
                input(search).setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
                input(search).setOnEditorActionListener((v, a, e) -> { vm.offset = 0; vm.load(); return true; });
                break;
            case "reports": filter(new String[]{"open", "dismissed", "actioned"}); break;
            case "appeals": filter(new String[]{"open", "upheld", "reversed"}); break;
            case "restrictions":
                choices(header, null, new String[]{"", "active"}, new String[]{getString(R.string.cm_filter_all), getString(R.string.acm_active)},
                        vm.status, v -> { vm.status = v; vm.offset = 0; vm.load(); });
                break;
            case "ai":
                choices(header, null, new String[]{"", "30", "90"},
                        new String[]{getString(R.string.admin_days, 7), getString(R.string.admin_days, 30), getString(R.string.admin_days, 90)},
                        vm.status, v -> { vm.status = v; vm.load(); });
                break;
            default:
        }
        space(header, 6);
    }

    private void filter(String[] values) {
        String[] labels = new String[values.length];
        for (int i = 0; i < values.length; i++) labels[i] = statusName(values[i]);
        choices(header, getString(R.string.admin_status_label), values, labels, vm.status, v -> { vm.status = v; vm.offset = 0; vm.load(); });
    }

    private String statusName(String s) {
        switch (s) {
            case "": return getString(R.string.cm_filter_all);
            case "published": return getString(R.string.cm_status_published);
            case "review": return getString(R.string.cm_status_review);
            case "pending": return getString(R.string.cm_status_pending);
            case "blocked": return getString(R.string.cm_status_blocked);
            case "hidden": return getString(R.string.cm_status_hidden);
            case "deleted": return getString(R.string.action_delete);
            case "open": return getString(R.string.admin_ticket_open);
            case "dismissed": return getString(R.string.acm_dismiss);
            case "actioned": return getString(R.string.admin_done_logged);
            case "upheld": return getString(R.string.acm_uphold);
            case "reversed": return getString(R.string.acm_reverse);
            default: return s;
        }
    }

    private Tone tone(String status) {
        switch (status) {
            case "published": case "reversed": return Tone.SUCCESS;
            case "review": case "pending": case "open": return Tone.WARNING;
            case "blocked": case "hidden": return Tone.ERROR;
            default: return Tone.NEUTRAL;
        }
    }

    // ---------- Nội dung ----------
    private void render() {
        body.removeAllViews();
        Resource<JsonObject> r = vm.page.getValue();
        if (r == null || r.status == Resource.Status.LOADING) { state(body, State.LOADING, getString(R.string.admin_loading), null, null); return; }
        if (r.error != null) { state(body, State.ERROR, r.error.message, getString(R.string.admin_retry), vm::load); return; }
        JsonObject d = r.data;
        if (d == null) return;
        switch (vm.tab) {
            case "review": review(d); break;
            case "reports": reports(d); break;
            case "appeals": appeals(d); break;
            case "posts": posts(d); break;
            case "comments": comments(d); break;
            case "restrictions": restrictions(d); break;
            case "topics": topics(d); break;
            case "ai": ai(d); break;
            default: overview(d);
        }
    }

    private void overview(JsonObject d) {
        notice(body, getString(R.string.acm_monitor_note), Tone.INFO);
        LinearLayout g = group(body);
        metric(g, R.string.acm_review_posts, d, "review_posts", "review");
        metric(g, R.string.acm_review_comments, d, "review_comments", "review");
        metric(g, R.string.acm_open_reports, d, "open_reports", "reports");
        metric(g, R.string.acm_open_appeals, d, "open_appeals", "appeals");
        metric(g, R.string.acm_ai_errors, d, "ai_errors_24h", "ai");
        metric(g, R.string.acm_failed_jobs, d, "failed_jobs_7d", "ai");
        metric(g, R.string.acm_pending_jobs, d, "pending_jobs", "ai");
        LinearLayout g2 = group(body);
        metric(g2, R.string.acm_new_posts, d, "new_posts_24h", "posts");
        metric(g2, R.string.acm_published, d, "published_24h", "posts");
        metric(g2, R.string.acm_blocked_7d, d, "blocked_7d", "posts");
        metric(g2, R.string.acm_active_restrictions, d, "active_restrictions", "restrictions");
    }

    private void metric(LinearLayout g, int label, JsonObject d, String key, String tab) {
        boolean can = tabs().contains(tab);
        String n = text(d, key);
        boolean attention = !"0".equals(n) && !"posts".equals(tab) && !"restrictions".equals(tab);
        View row = row(g, getString(label), null, can ? () -> { vm.open(tab); buildHeader(); } : null);
        rowCount(row, n, attention);
        row.setContentDescription(getString(label) + ": " + n);
    }

    private String aiLine(JsonElement ai) {
        if (ai == null || !ai.isJsonObject()) return getString(R.string.acm_ai_none);
        JsonObject a = ai.getAsJsonObject();
        return getString(R.string.acm_ai_result, text(a, "decision"), text(a, "category"), text(a, "severity"), text(a, "confidence"))
                + (a.has("reason") && !a.get("reason").isJsonNull() ? "\n" + text(a, "reason") : "");
    }

    private void thumbs(LinearLayout parent, JsonObject item, JsonObject page) {
        JsonArray images = rows(item, "images");
        JsonObject urls = page.has("image_urls") && page.get("image_urls").isJsonObject() ? page.getAsJsonObject("image_urls") : new JsonObject();
        if (images.size() == 0) return;
        LinearLayout line = hrow(parent);
        line.setPadding(0, dp(this, 6), 0, dp(this, 2));
        for (JsonElement e : images) {
            String path = e.getAsString();
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackgroundResource(R.drawable.bg_cm_image);
            iv.setClipToOutline(true);
            iv.setContentDescription(getString(R.string.cm_post_image, line.getChildCount() + 1, images.size()));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(this, 72), dp(this, 72));
            lp.setMarginEnd(dp(this, 6));
            line.addView(iv, lp);
            if (urls.has(path)) {
                String url = urls.get(path).getAsString();
                // Ảnh có thể là nội dung chưa công khai: không lưu đệm trên đĩa.
                Glide.with(this).load(url).diskCacheStrategy(DiskCacheStrategy.NONE).centerCrop().into(iv);
                iv.setOnClickListener(v -> com.example.nutrisnap.ui.community.CommunityUi.showImage(this, url));
            }
        }
    }

    // ---------- Cần xem xét ----------
    private void review(JsonObject d) {
        JsonArray items = rows(d, "items");
        if (items.size() == 0) { state(body, State.EMPTY, getString(R.string.admin_empty_section), null, null); return; }
        section(body, getString(R.string.acm_tab_review), String.valueOf(items.size()));
        for (JsonElement e : items) {
            JsonObject it = e.getAsJsonObject();
            boolean post = "post".equals(text(it, "type"));
            LinearLayout c = card(body, getString(post ? R.string.acm_tab_posts : R.string.acm_tab_comments) + " #" + text(it, "id"));
            caption(c, getString(R.string.acm_by, text(it, "author_name"), time(text(it, "created_at"))));
            if (post && it.has("is_edit") && it.get("is_edit").getAsBoolean()) badge(c, getString(R.string.acm_is_edit), Tone.INFO);
            if (!post) caption(c, getString(R.string.acm_comment_on, text(it, "post_excerpt")));
            if (!plain(it, "content").isEmpty()) quote(c, plain(it, "content"));
            thumbs(c, it, d);
            caption(c, aiLine(it.get("ai")));
            space(c, 8);
            LinearLayout actions = hrow(c);
            String path = "review/" + text(it, "type") + "/" + text(it, "id");
            weight(button(actions, getString(R.string.acm_allow), Style.FILLED, R.drawable.ic_check, () -> {
                JsonObject b = new JsonObject(); b.addProperty("decision", "allow"); vm.post(path, b);
            }), 1, 0);
            weight(danger(actions, getString(R.string.acm_block), R.drawable.ic_block, () -> reason(R.string.acm_block, why -> {
                JsonObject b = new JsonObject(); b.addProperty("decision", "block"); b.addProperty("reason", why); vm.post(path, b);
            })), 1, 8);
        }
    }

    // ---------- Báo cáo ----------
    private String reasonLabel(String r) {
        String[] keys = {"spam", "sexual", "violence", "hate", "self_harm", "privacy", "misinformation", "other"};
        int[] labels = {R.string.cm_reason_spam, R.string.cm_reason_sexual, R.string.cm_reason_violence, R.string.cm_reason_hate,
                R.string.cm_reason_self_harm, R.string.cm_reason_privacy, R.string.cm_reason_misinformation, R.string.cm_reason_other};
        for (int i = 0; i < keys.length; i++) if (keys[i].equals(r)) return getString(labels[i]);
        return r;
    }

    private void reports(JsonObject d) {
        JsonArray items = rows(d, "items");
        if (items.size() == 0) { state(body, State.EMPTY, getString(R.string.admin_empty_section), null, null); return; }
        int total = d.has("total") ? d.get("total").getAsInt() : items.size();
        section(body, getString(R.string.acm_tab_reports), String.valueOf(total));
        for (JsonElement e : items) {
            JsonObject it = e.getAsJsonObject();
            String type = text(it, "target_type");
            LinearLayout c = card(body, getString("post".equals(type) ? R.string.acm_tab_posts : "comment".equals(type)
                    ? R.string.acm_tab_comments : R.string.cm_report_user) + " #" + text(it, "target_id"));
            caption(c, getString(R.string.acm_by, text(it, "target_user_name"), time(text(it, "created_at"))));
            badge(c, getString(R.string.acm_report_reason, reasonLabel(text(it, "reason"))), Tone.WARNING);
            if (!plain(it, "detail").isEmpty()) caption(c, plain(it, "detail"));
            JsonObject ev = it.has("evidence") && it.get("evidence").isJsonObject() ? it.getAsJsonObject("evidence") : new JsonObject();
            if (!plain(ev, "content").isEmpty()) quote(c, plain(ev, "content"));
            if (!plain(ev, "name").isEmpty()) quote(c, plain(ev, "name"));
            thumbs(c, ev, d);
            if (!plain(it, "current_status").isEmpty()) caption(c, getString(R.string.acm_current_status, statusName(text(it, "current_status"))));
            int same = it.has("same_target_open") ? it.get("same_target_open").getAsInt() : 1;
            if (same > 1) caption(c, getString(R.string.acm_report_same, same));
            if (!"open".equals(text(it, "status"))) { badge(c, statusName(text(it, "status")), Tone.NEUTRAL); if (!plain(it, "note").isEmpty()) caption(c, plain(it, "note")); continue; }
            space(c, 8);
            String path = "reports/" + text(it, "id");
            LinearLayout actions = hrow(c);
            weight(button(actions, getString(R.string.acm_dismiss), Style.OUTLINED, R.drawable.ic_check, () -> {
                JsonObject b = new JsonObject(); b.addProperty("outcome", "dismiss"); vm.post(path, b);
            }), 1, 0);
            if (!"user".equals(type)) weight(button(actions, getString(R.string.acm_hide_content), Style.TONAL, R.drawable.ic_block,
                    () -> reason(R.string.acm_hide_content, why -> outcome(path, "hide", why))), 1, 8);
            danger(c, getString(R.string.acm_warn), R.drawable.ic_flag, () -> reason(R.string.acm_warn, why -> outcome(path, "warn", why)));
        }
        pager(body, vm.offset, items.size(), total, 20, () -> { vm.offset -= 20; vm.load(); }, () -> { vm.offset += 20; vm.load(); });
    }

    private void outcome(String path, String outcome, String why) {
        JsonObject b = new JsonObject(); b.addProperty("outcome", outcome); b.addProperty("reason", why); vm.post(path, b);
    }

    // ---------- Khiếu nại ----------
    private void appeals(JsonObject d) {
        JsonArray items = rows(d, "items");
        if (items.size() == 0) { state(body, State.EMPTY, getString(R.string.admin_empty_section), null, null); return; }
        section(body, getString(R.string.acm_tab_appeals), String.valueOf(items.size()));
        for (JsonElement e : items) {
            JsonObject it = e.getAsJsonObject();
            String type = text(it, "target_type");
            LinearLayout c = card(body, getString(R.string.cm_appeal) + " #" + text(it, "id"));
            caption(c, getString(R.string.acm_by, text(it, "user_name"), time(text(it, "created_at"))));
            quote(c, plain(it, "reason"));
            JsonObject target = it.has("target") && it.get("target").isJsonObject() ? it.getAsJsonObject("target") : new JsonObject();
            String what = "restriction".equals(type) ? restrictionKind(text(target, "kind")) + " · " + plain(target, "reason")
                    : plain(target, "content");
            info(c, getString("post".equals(type) ? R.string.acm_tab_posts : "comment".equals(type) ? R.string.acm_tab_comments
                    : R.string.acm_tab_restrictions), what);
            if (!plain(target, "status_reason").isEmpty()) caption(c, getString(R.string.cm_status_reason, plain(target, "status_reason")));
            thumbs(c, target, d);
            caption(c, getString(R.string.acm_appeal_original, plain(it, "original_actor_name").isEmpty()
                    ? getString(R.string.acm_appeal_ai) : plain(it, "original_actor_name")));
            if (!"open".equals(text(it, "status"))) { badge(c, statusName(text(it, "status")), tone(text(it, "status"))); if (!plain(it, "note").isEmpty()) caption(c, plain(it, "note")); continue; }
            if (it.has("same_reviewer") && it.get("same_reviewer").getAsBoolean()) notice(c, getString(R.string.acm_same_reviewer), Tone.WARNING);
            space(c, 8);
            String path = "appeals/" + text(it, "id");
            LinearLayout actions = hrow(c);
            weight(button(actions, getString(R.string.acm_uphold), Style.OUTLINED, 0,
                    () -> reason(R.string.acm_uphold, why -> outcome(path, "uphold", why))), 1, 0);
            weight(button(actions, getString(R.string.acm_reverse), Style.FILLED, R.drawable.ic_check,
                    () -> reason(R.string.acm_reverse, why -> outcome(path, "reverse", why))), 1, 8);
        }
    }

    // ---------- Bài viết, bình luận ----------
    private void posts(JsonObject d) {
        JsonArray items = rows(d, "items");
        if (items.size() == 0) { state(body, State.EMPTY, getString(R.string.admin_empty_section), null, null); return; }
        for (JsonElement e : items) {
            JsonObject it = e.getAsJsonObject();
            String status = text(it, "status");
            LinearLayout c = card(body, null);
            caption(c, getString(R.string.acm_by, text(it, "author_name"), time(text(it, "created_at"))) + " · " + plain(it, "topic"));
            badge(c, statusName(status), tone(status));
            int reports = it.has("open_reports") ? it.get("open_reports").getAsInt() : 0;
            if (reports > 0) badge(c, getString(R.string.acm_open_reports_short, reports), Tone.WARNING);
            if (!plain(it, "content").isEmpty()) quote(c, plain(it, "content"));
            if (!plain(it, "status_reason").isEmpty()) caption(c, getString(R.string.cm_status_reason, plain(it, "status_reason")));
            caption(c, getString(R.string.cm_likes_count, text(it, "like_count")) + " · " + getString(R.string.cm_comments_count, text(it, "comment_count")));
            moderation(c, "posts/" + text(it, "id"), status, text(it, "author_id"), text(it, "author_name"));
        }
        pager(body, vm.offset, items.size(), vm.offset + items.size() + (items.size() == 20 ? 1 : 0), 20,
                () -> { vm.offset -= 20; vm.load(); }, () -> { vm.offset += 20; vm.load(); });
    }

    private void comments(JsonObject d) {
        JsonArray items = rows(d, "items");
        if (items.size() == 0) { state(body, State.EMPTY, getString(R.string.admin_empty_section), null, null); return; }
        for (JsonElement e : items) {
            JsonObject it = e.getAsJsonObject();
            String status = text(it, "status");
            LinearLayout c = card(body, null);
            caption(c, getString(R.string.acm_by, text(it, "author_name"), time(text(it, "created_at"))));
            badge(c, statusName(status), tone(status));
            caption(c, getString(R.string.acm_comment_on, plain(it, "post_excerpt")));
            quote(c, plain(it, "content"));
            if (!plain(it, "ai").isEmpty()) caption(c, "AI: " + plain(it, "ai"));
            moderation(c, "comments/" + text(it, "id"), status, text(it, "author_id"), text(it, "author_name"));
        }
        pager(body, vm.offset, items.size(), vm.offset + items.size() + (items.size() == 20 ? 1 : 0), 20,
                () -> { vm.offset -= 20; vm.load(); }, () -> { vm.offset += 20; vm.load(); });
    }

    /** Ẩn / khôi phục kèm lý do; hạn chế tác giả nếu vai trò được phép. */
    private void moderation(LinearLayout c, String path, String status, String authorId, String authorName) {
        boolean canHide = access.allows("community.moderate") && ("published".equals(status) || "hidden".equals(status));
        boolean canRestrict = access.allows("community.restrict");
        if (!canHide && !canRestrict) return;
        space(c, 6);
        LinearLayout actions = hrow(c);
        if (canHide) {
            boolean hide = "published".equals(status);
            int label = hide ? R.string.acm_hide : R.string.acm_restore;
            weight(button(actions, getString(label), hide ? Style.OUTLINED : Style.TONAL, hide ? R.drawable.ic_block : R.drawable.ic_check,
                    () -> reason(label, why -> { JsonObject b = new JsonObject(); b.addProperty("reason", why);
                        vm.post(path + (hide ? "/hide" : "/restore"), b); })), 1, 0);
        }
        if (canRestrict) weight(button(actions, getString(R.string.acm_restrict_author), Style.TEXT, R.drawable.ic_lock,
                () -> restrict(authorId, authorName)), 1, canHide ? 8 : 0);
    }

    // ---------- Hạn chế ----------
    private String restrictionKind(String k) {
        switch (k) {
            case "no_post": return getString(R.string.acm_kind_no_post);
            case "no_comment": return getString(R.string.acm_kind_no_comment);
            default: return getString(R.string.acm_kind_warning);
        }
    }

    private void restrictions(JsonObject d) {
        JsonArray items = rows(d, "items");
        if (items.size() == 0) { state(body, State.EMPTY, getString(R.string.admin_empty_section), null, null); return; }
        LinearLayout g = group(body);
        for (JsonElement e : items) {
            JsonObject it = e.getAsJsonObject();
            boolean active = it.has("active") && it.get("active").getAsBoolean();
            String until = "warning".equals(text(it, "kind")) ? "" : " · " + (plain(it, "ends_at").isEmpty()
                    ? getString(R.string.acm_forever) : getString(R.string.acm_until, time(text(it, "ends_at"))));
            View row = row(g, text(it, "user_name") + " · " + restrictionKind(text(it, "kind")) + until,
                    plain(it, "reason") + "\n" + getString(R.string.acm_by, plain(it, "created_by_name"), time(text(it, "created_at"))),
                    active && !"warning".equals(text(it, "kind")) ? () -> reason(R.string.acm_revoke, why -> {
                        JsonObject b = new JsonObject(); b.addProperty("reason", why); vm.post("restrictions/" + text(it, "id") + "/revoke", b);
                    }) : null);
            rowBadge(row, getString(active ? R.string.acm_active : R.string.acm_ended), active ? Tone.WARNING : Tone.NEUTRAL);
        }
        pager(body, vm.offset, items.size(), vm.offset + items.size() + (items.size() == 20 ? 1 : 0), 20,
                () -> { vm.offset -= 20; vm.load(); }, () -> { vm.offset += 20; vm.load(); });
    }

    private void restrict(String userId, String name) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(this, 20), dp(this, 8), dp(this, 20), 0);
        caption(form, name);
        String[] kind = {"no_comment"};
        choices(form, null, new String[]{"warning", "no_post", "no_comment"},
                new String[]{getString(R.string.acm_kind_warning), getString(R.string.acm_kind_no_post), getString(R.string.acm_kind_no_comment)},
                kind[0], v -> kind[0] = v);
        String[] days = {"super_admin".equals(access.role) ? "" : "3"};
        TextInputLayout daysBox = box(form, getString(R.string.acm_days), days[0], v -> days[0] = v);
        input(daysBox).setInputType(InputType.TYPE_CLASS_NUMBER);
        if (!"super_admin".equals(access.role)) daysBox.setHelperText(getString(R.string.acm_days_support));
        String[] why = {""};
        TextInputLayout reasonBox = box(form, getString(R.string.acm_reason), "", v -> why[0] = v);
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this).setTitle(R.string.acm_restrict_user)
                .setView(form).setPositiveButton(R.string.acm_restrict_user, null).setNegativeButton(R.string.admin_cancel, null).create();
        dialog.setOnShowListener(x -> dialog.getButton(-1).setOnClickListener(v -> {
            String r = why[0].trim();
            if (r.length() < 3 || r.length() > 500) { reasonBox.setError(getString(R.string.acm_reason_needed)); return; }
            JsonObject b = new JsonObject();
            b.addProperty("user_id", userId);
            b.addProperty("kind", kind[0]);
            b.addProperty("reason", r);
            if (!days[0].trim().isEmpty() && !"warning".equals(kind[0])) {
                try { b.addProperty("days", Integer.parseInt(days[0].trim())); }
                catch (NumberFormatException ex) { daysBox.setError(getString(R.string.acm_days)); return; }
            }
            dialog.dismiss();
            vm.post("restrictions", b);
        }));
        trackDialog(dialog);
        dialog.show();
    }

    // ---------- Chủ đề, nội quy ----------
    private void topics(JsonObject d) {
        section(body, getString(R.string.acm_tab_topics), null);
        LinearLayout g = group(body);
        for (JsonElement e : rows(d, "items")) {
            JsonObject t = e.getAsJsonObject();
            boolean on = t.get("is_active").getAsBoolean();
            View row = row(g, text(t, "name"), getString(R.string.acm_topic_posts, t.get("post_count").getAsInt()), () -> {
                JsonObject b = new JsonObject();
                b.addProperty("name", text(t, "name"));
                b.addProperty("sort_order", t.get("sort_order").getAsInt());
                b.addProperty("is_active", !on);
                trackDialog(new MaterialAlertDialogBuilder(this).setTitle(text(t, "name"))
                        .setPositiveButton(on ? R.string.acm_topic_toggle_off : R.string.acm_topic_toggle_on,
                                (x, w) -> vm.put("topics/" + text(t, "id"), b))
                        .setNegativeButton(R.string.admin_cancel, null).show());
            });
            rowBadge(row, getString(on ? R.string.acm_topic_active : R.string.acm_topic_inactive), on ? Tone.SUCCESS : Tone.NEUTRAL);
        }
        button(body, getString(R.string.acm_new_topic), Style.TONAL, R.drawable.ic_add, this::newTopic);
        JsonObject rules = d.has("rules") && d.get("rules").isJsonObject() ? d.getAsJsonObject("rules") : new JsonObject();
        section(body, getString(R.string.cm_rules), null);
        LinearLayout c = card(body, null);
        caption(c, getString(R.string.acm_rules_version, rules.has("version") ? rules.get("version").getAsInt() : 1));
        quote(c, plain(rules, "text"));
        button(c, getString(R.string.acm_rules_edit), Style.OUTLINED, R.drawable.ic_edit, () -> editRules(plain(rules, "text")));
    }

    private void newTopic() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(this, 20), dp(this, 8), dp(this, 20), 0);
        String[] name = {""};
        TextInputLayout box = box(form, getString(R.string.acm_topic_name), "", v -> name[0] = v);
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this).setTitle(R.string.acm_new_topic).setView(form)
                .setPositiveButton(R.string.acm_new_topic, null).setNegativeButton(R.string.admin_cancel, null).create();
        dialog.setOnShowListener(x -> dialog.getButton(-1).setOnClickListener(v -> {
            String n = name[0].trim();
            if (n.length() < 2 || n.length() > 40) { box.setError(getString(R.string.acm_topic_name)); return; }
            JsonObject b = new JsonObject(); b.addProperty("name", n); b.addProperty("sort_order", 50); b.addProperty("is_active", true);
            dialog.dismiss();
            vm.post("topics", b);
        }));
        trackDialog(dialog);
        dialog.show();
    }

    private void editRules(String current) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(this, 20), dp(this, 8), dp(this, 20), 0);
        String[] text = {current};
        TextInputLayout box = box(form, getString(R.string.cm_rules), current, v -> text[0] = v);
        input(box).setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input(box).setMinLines(6);
        box.setCounterEnabled(true);
        box.setCounterMaxLength(5000);
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this).setTitle(R.string.acm_rules_edit)
                .setView(new android.widget.ScrollView(this) {{ addView(form); }})
                .setPositiveButton(R.string.acm_rules_save, null).setNegativeButton(R.string.admin_cancel, null).create();
        dialog.setOnShowListener(x -> dialog.getButton(-1).setOnClickListener(v -> {
            String t = text[0].trim();
            if (t.length() < 20 || t.length() > 5000) { box.setError(getString(R.string.acm_reason_needed)); return; }
            JsonObject b = new JsonObject(); b.addProperty("text", t);
            dialog.dismiss();
            vm.put("rules", b);
        }));
        trackDialog(dialog);
        dialog.show();
    }

    // ---------- Giám sát AI ----------
    private void ai(JsonObject d) {
        JsonObject by = d.has("by_decision") && d.get("by_decision").isJsonObject() ? d.getAsJsonObject("by_decision") : new JsonObject();
        LinearLayout g = group(body);
        rowCount(row(g, getString(R.string.acm_ai_total), null, null), text(d, "total"), false);
        rowCount(row(g, getString(R.string.acm_ai_allow), null, null), by.has("allow") ? text(by, "allow") : "0", false);
        rowCount(row(g, getString(R.string.acm_ai_block), null, null), by.has("block") ? text(by, "block") : "0", false);
        rowCount(row(g, getString(R.string.acm_ai_review), null, null), by.has("review") ? text(by, "review") : "0", false);
        rowCount(row(g, getString(R.string.acm_ai_error), null, null), by.has("error") ? text(by, "error") : "0", by.has("error"));
        rowCount(row(g, getString(R.string.acm_ai_avg), null, null), text(d, "avg_latency_ms"), false);
        rowCount(row(g, getString(R.string.acm_ai_p95), null, null), text(d, "p95_latency_ms"), false);
        rowCount(row(g, getString(R.string.acm_pending_jobs), null, null), text(d, "pending_jobs"), false);
        rowCount(row(g, getString(R.string.acm_ai_retrying), null, null), text(d, "retrying_jobs"), !"0".equals(text(d, "retrying_jobs")));
        rowCount(row(g, getString(R.string.acm_failed_jobs), null, null), text(d, "failed_jobs"), !"0".equals(text(d, "failed_jobs")));
        button(body, getString(R.string.acm_ai_run), Style.TONAL, R.drawable.ic_send, () -> vm.post("ai/run", new JsonObject()));
        JsonObject cat = d.has("by_category") && d.get("by_category").isJsonObject() ? d.getAsJsonObject("by_category") : new JsonObject();
        if (cat.size() > 0) {
            section(body, getString(R.string.acm_ai_categories), null);
            LinearLayout cg = group(body);
            for (String k : cat.keySet()) rowCount(row(cg, k, null, null), text(cat, k), false);
        }
        section(body, getString(R.string.acm_ai_overrides), null);
        JsonArray over = rows(d, "overrides");
        if (over.size() == 0) { caption(body, getString(R.string.acm_ai_no_overrides)); return; }
        LinearLayout og = group(body);
        for (JsonElement e : over) {
            JsonObject o = e.getAsJsonObject();
            row(og, text(o, "target_type") + " #" + text(o, "target_id") + ": AI " + text(o, "ai_decision") + " → " + statusName(text(o, "new_status")),
                    plain(o, "reason") + "\n" + getString(R.string.acm_by, plain(o, "actor"), time(text(o, "created_at"))), null);
        }
    }

    // ---------- Lý do ----------
    private void reason(int title, Consumer<String> send) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(this, 20), dp(this, 8), dp(this, 20), 0);
        String[] value = {""};
        TextInputLayout box = box(form, getString(R.string.acm_reason), "", v -> value[0] = v);
        input(box).setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        box.setCounterEnabled(true);
        box.setCounterMaxLength(500);
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this).setTitle(title).setView(form)
                .setPositiveButton(title, null).setNegativeButton(R.string.admin_cancel, null).create();
        dialog.setOnShowListener(x -> dialog.getButton(-1).setOnClickListener(v -> {
            String r = value[0].trim();
            if (r.length() < 3 || r.length() > 500) { box.setError(getString(R.string.acm_reason_needed)); return; }
            dialog.dismiss();
            send.accept(r);
        }));
        trackDialog(dialog);
        dialog.show();
    }

    /** Chuỗi rỗng thay cho null/"—" để hiển thị gọn. */
    private static String plain(JsonObject o, String key) {
        JsonElement v = o == null ? null : o.get(key);
        return v == null || v.isJsonNull() ? "" : v.isJsonPrimitive() ? v.getAsString() : v.toString();
    }
}
