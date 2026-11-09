package com.example.nutrisnap.ui.admin;

import android.content.Intent;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.core.view.*;
import androidx.core.widget.NestedScrollView;
import androidx.lifecycle.ViewModelProvider;
import com.example.nutrisnap.R;
import com.example.nutrisnap.ui.common.UiMotion;
import com.example.nutrisnap.data.remote.ApiError;
import com.example.nutrisnap.data.remote.admin.*;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.admin.AdminListViewModel;
import com.github.mikephil.charting.charts.BarChart;
import com.github.mikephil.charting.components.*;
import com.github.mikephil.charting.data.*;
import com.github.mikephil.charting.formatter.*;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.*;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.divider.MaterialDivider;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.*;
import com.google.gson.*;
import java.io.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.Executors;
import static com.example.nutrisnap.ui.admin.AdminViews.*;
import static com.example.nutrisnap.data.remote.admin.AdminModels.*;

/** A01/A02/A03/A04/A12. Chỉ trình bày; mọi dữ liệu và thao tác đi qua ViewModel. */
public class AdminActivity extends BaseAdminActivity {
    private static final int PREVIEW_PAGE = 100;
    private static final String[] ROLES = {"user","support","content_admin","super_admin"};
    private AdminListViewModel vm;
    private LinearLayout header, body;
    private NestedScrollView scroll;
    private BottomNavigationView nav;
    private MaterialToolbar bar;
    private MaterialButton filterToggle;
    private boolean syncingNav;
    private int previewLimit = PREVIEW_PAGE;
    /** Nút Back hệ thống đóng chi tiết người dùng trước khi rời khu quản trị. */
    private final OnBackPressedCallback closeDetail = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() { vm.detail.setValue(null); }
    };
    private final ActivityResultLauncher<String[]> csvPicker = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), this::readCsv);
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state); setContentView(R.layout.activity_admin);
        vm = new ViewModelProvider(this).get(AdminListViewModel.class);
        header = findViewById(R.id.adminHeader); body = findViewById(R.id.adminBody);
        scroll = findViewById(R.id.adminScroll); nav = findViewById(R.id.adminNav);
        bar = findViewById(R.id.adminToolbar); bar.setTitle(R.string.admin_title);
        bar.setNavigationOnClickListener(v -> finish());
        nav.setOnItemSelectedListener(item -> { if (!syncingNav) openSection(section(item.getItemId())); return true; });
        nav.setOnItemReselectedListener(item -> scroll.smoothScrollTo(0, 0));
        getOnBackPressedDispatcher().addCallback(this, closeDetail);
        hideNavWithKeyboard();
        vm.page.observe(this, r -> { if (!handleError(r) && access != null) render(); });
        vm.preview.observe(this, r -> { if (!handleError(r) && access != null) render(); });
        vm.detail.observe(this, r -> { if (!handleError(r) && access != null) render(); });
        vm.pending.observe(this, p -> { if (access != null && vm.section.equals("dashboard")) render(); });
        vm.mutation.observe(this, event -> {
            if (event == null) return;
            Resource<JsonObject> r = event.getIfNotHandled();
            if (r == null || handleError(r)) return;
            // Toast không chặn chạm: bấm lại ngay (vd. thử lại sau lỗi mạng) không bị lớp thông báo che.
            Toast.makeText(this, r.error == null ? getString(R.string.admin_done_logged) : r.error.message, Toast.LENGTH_LONG).show();
            if (access != null) render();
        });
    }
    @Override protected boolean hasScreenPermission(Access a) { return !a.menu().isEmpty(); }
    @Override protected void onAuthorized() {
        findViewById(R.id.adminGuardStatus).setVisibility(View.GONE);
        if (!access.menu().contains(vm.section)) vm.section = access.menu().get(0);
        buildNav(access.menu());
        bar.setSubtitle(roleLabel(this, access.role));
        buildHeader(); bar.setTitle(label(vm.section));
        vm.load();
        // load() có thể gặp 403 ngay (fake đồng bộ hoặc cache) và denied() đã đặt access = null.
        if (access != null && vm.section.equals("dashboard")) vm.loadPending(access.moreSections());
    }

    // ---------- Điều hướng ----------
    private String label(String key) {
        switch (key) {
            case "foods": return getString(R.string.admin_nav_foods);
            case "users": return getString(R.string.admin_nav_users);
            case "audit-logs": return getString(R.string.admin_nav_audit);
            case "more": return getString(R.string.admin_nav_more);
            default: return getString(R.string.admin_nav_dashboard);
        }
    }
    private static int navId(String key) {
        switch (key) {
            case "foods": return R.id.admin_nav_foods;
            case "users": return R.id.admin_nav_users;
            case "audit-logs": return R.id.admin_nav_audit;
            case "more": return R.id.admin_nav_more;
            default: return R.id.admin_nav_dashboard;
        }
    }
    private static int navIcon(String key) {
        switch (key) {
            case "foods": return R.drawable.ic_admin_food;
            case "users": return R.drawable.ic_admin_users;
            case "audit-logs": return R.drawable.ic_admin_history;
            case "more": return R.drawable.ic_admin_more;
            default: return R.drawable.ic_admin_dashboard;
        }
    }
    private static String section(int id) {
        if (id == R.id.admin_nav_foods) return "foods";
        if (id == R.id.admin_nav_users) return "users";
        if (id == R.id.admin_nav_audit) return "audit-logs";
        if (id == R.id.admin_nav_more) return "more";
        return "dashboard";
    }
    /** Chỉ tạo tab cho mục server cho phép, nên mục bị ẩn không để lại chỗ trống. */
    private void buildNav(List<String> sections) {
        syncingNav = true;
        Menu menu = nav.getMenu();
        List<Integer> current = new ArrayList<>();
        for (int i = 0; i < menu.size(); i++) current.add(menu.getItem(i).getItemId());
        List<Integer> wanted = new ArrayList<>();
        for (String s : sections) wanted.add(navId(s));
        if (!current.equals(wanted)) {
            menu.clear();
            for (int i = 0; i < sections.size(); i++)
                menu.add(Menu.NONE, navId(sections.get(i)), i, label(sections.get(i))).setIcon(navIcon(sections.get(i)));
        }
        nav.setSelectedItemId(navId(vm.section));
        syncingNav = false;
    }
    private void openSection(String section) {
        if (section.equals(vm.section)) return;
        vm.filtersOpen = false; previewLimit = PREVIEW_PAGE;
        // select() đưa trang về loading trước khi vẽ: không hiện dữ liệu của tab trước.
        vm.select(section);
        if (access != null && section.equals("dashboard")) vm.loadPending(access.moreSections());
        buildHeader(); bar.setTitle(label(section));
        scroll.scrollTo(0, 0);
        if (access != null) UiMotion.enter(scroll);
    }
    /** Ẩn thanh điều hướng khi bàn phím mở để ô nhập không bị đẩy lên quá cao. */
    private void hideNavWithKeyboard() {
        View root = findViewById(android.R.id.content);
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(root);
            boolean ime = insets != null && insets.isVisible(WindowInsetsCompat.Type.ime());
            int wanted = ime ? View.GONE : View.VISIBLE;
            if (nav.getVisibility() != wanted) nav.setVisibility(wanted);
        });
    }

    // ---------- Phần đầu: tìm kiếm, bộ lọc, thao tác ----------
    private void buildHeader() {
        header.removeAllViews(); filterToggle = null;
        switch (vm.section) {
            case "dashboard": dashboardHeader(); break;
            case "more": return;
            case "foods":
                search(getString(R.string.admin_foods_search));
                if (access.allows("foods.write")) {
                    space(header, 8);
                    LinearLayout actions = hrow(header);
                    MaterialButton add = button(actions, getString(R.string.admin_food_add), Style.FILLED, R.drawable.ic_add,
                            () -> startActivity(new Intent(this, FoodEditorActivity.class)));
                    weight(add, 1, 0);
                    if (access.allows("foods.import")) {
                        MaterialButton csv = button(actions, getString(R.string.admin_csv_import), Style.OUTLINED, R.drawable.ic_upload, this::pickCsv);
                        weight(csv, 1, 8);
                        caption(header, getString(R.string.admin_csv_limit_hint)).setPadding(0, dp(this, 4), 0, 0);
                    }
                }
                break;
            case "users": search(getString(R.string.admin_users_search)); break;
            default: search(getString(R.string.admin_audit_search));
        }
        space(header, 8);
    }
    private void dashboardHeader() {
        MaterialButtonToggleGroup group = new MaterialButtonToggleGroup(this);
        group.setSingleSelection(true); group.setSelectionRequired(true);
        int[] ids = new int[2];
        for (int i = 0; i < 2; i++) {
            int days = i == 0 ? 7 : 30;
            MaterialButton b = (MaterialButton) getLayoutInflater().inflate(R.layout.admin_button_segment, group, false);
            b.setText(getString(R.string.admin_days, days));
            group.addView(b);
            b.setId(View.generateViewId()); ids[i] = b.getId();
            weight(b, 1, 0);
        }
        group.check(vm.days == 7 ? ids[0] : ids[1]);
        header.addView(group, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView range = caption(header, rangeText());
        range.setPadding(0, dp(this, 6), 0, 0);
        group.addOnButtonCheckedListener((g, id, checked) -> {
            if (!checked) return;
            int days = id == ids[0] ? 7 : 30;
            if (days == vm.days) return;
            vm.days = days; range.setText(rangeText()); vm.load();
        });
    }
    private String rangeText() {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        DateTimeFormatter f = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        return getString(R.string.admin_range, today.minusDays(vm.days - 1).format(f), today.format(f));
    }
    private void search(String hint) {
        View v = LayoutInflater.from(this).inflate(R.layout.admin_search, header, false);
        header.addView(v);
        TextInputLayout layout = v.findViewById(R.id.adminSearchLayout);
        TextInputEditText edit = v.findViewById(R.id.adminSearch);
        edit.setHint(hint); edit.setText(vm.query);
        edit.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s,int a,int b,int c) { }
            public void onTextChanged(CharSequence s,int a,int b,int c) { vm.query = s.toString(); }
            public void afterTextChanged(android.text.Editable e) { }
        });
        edit.setOnEditorActionListener((t, action, e) -> { if (action == EditorInfo.IME_ACTION_SEARCH) { apply(); return true; } return false; });
        layout.setEndIconOnClickListener(w -> { edit.setText(""); apply(); });
        layout.setEndIconContentDescription(getString(R.string.admin_search_clear));
        LinearLayout panel = v.findViewById(R.id.adminFilterPanel);
        filterFields(v.findViewById(R.id.adminFilterFields));
        panel.setVisibility(vm.filtersOpen ? View.VISIBLE : View.GONE);
        filterToggle = v.findViewById(R.id.adminFilterToggle);
        filterToggle.setOnClickListener(w -> {
            vm.filtersOpen = !vm.filtersOpen;
            panel.setVisibility(vm.filtersOpen ? View.VISIBLE : View.GONE);
            updateFilterLabel();
        });
        v.findViewById(R.id.adminFilterApply).setOnClickListener(w -> apply());
        v.findViewById(R.id.adminFilterClear).setOnClickListener(w -> {
            if (vm.section.equals("foods")) { vm.category = ""; vm.filter = ""; vm.deleted = "false"; }
            else if (vm.section.equals("users")) { vm.filter = ""; vm.category = ""; }
            else { vm.actor = ""; vm.entity = ""; vm.from = ""; vm.to = ""; }
            buildHeader(); apply();
        });
        updateFilterLabel();
    }
    private void filterFields(LinearLayout p) {
        if (vm.section.equals("foods")) {
            field(p, getString(R.string.admin_food_category), vm.category, v -> vm.category = v);
            choices(p, getString(R.string.admin_food_review_status), new String[]{"","approved","pending","rejected"},
                    new String[]{getString(R.string.admin_all), getString(R.string.admin_status_approved), getString(R.string.admin_status_pending),
                            getString(R.string.admin_status_rejected)}, vm.filter, v -> vm.filter = v);
            choices(p, getString(R.string.admin_food_visibility), new String[]{"false","true"},
                    new String[]{getString(R.string.admin_food_active), getString(R.string.admin_food_deleted_list)}, vm.deleted, v -> vm.deleted = v);
        } else if (vm.section.equals("users")) {
            String[] values = {"","user","support","content_admin","super_admin"};
            String[] labels = new String[values.length]; labels[0] = getString(R.string.admin_all);
            for (int i = 1; i < values.length; i++) labels[i] = roleLabel(this, values[i]);
            choices(p, getString(R.string.admin_user_role), values, labels, vm.filter, v -> vm.filter = v);
            choices(p, getString(R.string.admin_user_account_status), new String[]{"","false","true"},
                    new String[]{getString(R.string.admin_all), getString(R.string.admin_user_active_filter), getString(R.string.admin_user_locked)},
                    vm.category, v -> vm.category = v);
        } else {
            field(p, getString(R.string.admin_audit_actor), vm.actor, v -> vm.actor = v);
            field(p, getString(R.string.admin_audit_entity), vm.entity, v -> vm.entity = v);
            box(p, getString(R.string.admin_audit_from), vm.from, v -> vm.from = v).setHelperText(getString(R.string.admin_audit_from_hint));
            box(p, getString(R.string.admin_audit_to), vm.to, v -> vm.to = v).setHelperText(getString(R.string.admin_audit_to_hint));
        }
    }
    private int activeFilters() {
        int n = 0;
        if (vm.section.equals("foods")) {
            if (!vm.category.trim().isEmpty()) n++; if (!vm.filter.isEmpty()) n++; if ("true".equals(vm.deleted)) n++;
        } else if (vm.section.equals("users")) {
            if (!vm.filter.isEmpty()) n++; if (!vm.category.isEmpty()) n++;
        } else for (String s : new String[]{vm.actor, vm.entity, vm.from, vm.to}) if (!s.trim().isEmpty()) n++;
        return n;
    }
    private void updateFilterLabel() {
        if (filterToggle == null) return;
        int n = activeFilters();
        filterToggle.setText(n == 0 ? getString(R.string.admin_filters) : getString(R.string.admin_filters) + " · " + n);
        filterToggle.setIconResource(vm.filtersOpen ? R.drawable.ic_expand_less : R.drawable.ic_tune);
        filterToggle.setContentDescription(getString(vm.filtersOpen ? R.string.admin_filters_close : R.string.admin_filters_open)
                + (n == 0 ? "" : getString(R.string.admin_filters_active, n)));
    }
    private void apply() {
        hideKeyboard();
        vm.offset = 0; vm.detail.setValue(null); vm.load();
        updateFilterLabel();
    }
    private void hideKeyboard() {
        View focus = getCurrentFocus();
        if (focus == null) return;
        InputMethodManager imm = ContextCompat.getSystemService(this, InputMethodManager.class);
        if (imm != null) imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
        focus.clearFocus();
    }

    // ---------- Nội dung ----------
    private void render() {
        if (access == null) return;
        body.removeAllViews();
        boolean detailOpen = vm.section.equals("users") && vm.detail.getValue() != null;
        header.setVisibility(detailOpen ? View.GONE : View.VISIBLE);
        closeDetail.setEnabled(detailOpen);
        if (vm.section.equals("dashboard")) { dashboard(); return; }
        if (vm.section.equals("more")) {
            LinearLayout list = group(body);
            for (String s : access.moreSections()) row(list, sectionTitle(this, s), null, () -> startActivity("community".equals(s)
                    ? new Intent(this, AdminCommunityActivity.class)
                    : new Intent(this, AdminSectionActivity.class).putExtra(AdminSectionActivity.EXTRA_SECTION, s)));
            return;
        }
        if (detailOpen) { userDetail(); return; }
        if (vm.section.equals("foods") && access.allows("foods.write") && access.allows("foods.import")) preview();
        Resource<JsonObject> r = vm.page.getValue();
        if (!ready(r)) return;
        JsonArray items = rows(r.data,"items");
        JsonElement totalValue = r.data.get("total");
        int total = totalValue != null && totalValue.isJsonPrimitive() ? totalValue.getAsInt() : items.size();
        if (items.size() == 0) {
            // Rỗng do bộ lọc khác rỗng do chưa có dữ liệu: chỉ đưa nút xóa bộ lọc khi thật sự đang lọc.
            boolean filtered = activeFilters() > 0 || !vm.query.trim().isEmpty();
            if (filtered) state(body, State.EMPTY, getString(R.string.admin_empty_filtered), getString(R.string.admin_filters_clear), this::clearFilters);
            else state(body, State.EMPTY, getString(R.string.admin_empty), null, null);
            return;
        }
        AdminViews.section(body, label(vm.section), getResources().getQuantityString(R.plurals.admin_results, total, total));
        LinearLayout list = vm.section.equals("audit-logs") ? body : group(body);
        for (JsonElement e : items) {
            JsonObject item = e.getAsJsonObject();
            if (vm.section.equals("foods")) foodRow(list, item);
            else if (vm.section.equals("users")) userRow(list, item);
            else audit(item);
        }
        pager(body, vm.offset, items.size(), total, 20,
                () -> { vm.offset -= 20; vm.load(); scroll.scrollTo(0, 0); },
                () -> { vm.offset += 20; vm.load(); scroll.scrollTo(0, 0); });
    }
    private void clearFilters() {
        if (vm.section.equals("foods")) { vm.category = ""; vm.filter = ""; vm.deleted = "false"; }
        else if (vm.section.equals("users")) { vm.filter = ""; vm.category = ""; }
        else { vm.actor = ""; vm.entity = ""; vm.from = ""; vm.to = ""; }
        vm.query = "";
        buildHeader(); apply();
    }
    /** false: đã vẽ trạng thái đang tải / lỗi (kèm Thử lại), chưa có dữ liệu để hiển thị. */
    private boolean ready(Resource<JsonObject> r) {
        if (r == null || r.status == Resource.Status.LOADING) { state(body, State.LOADING, getString(R.string.admin_loading), null, null); return false; }
        if (r.error != null) { state(body, State.ERROR, r.error.message, getString(R.string.admin_retry), vm::load); return false; }
        return r.data != null;
    }
    private void foodRow(LinearLayout list, JsonObject item) {
        View row = row(list, text(item,"name_vi"), text(item,"code"),
                () -> startActivity(new Intent(this,FoodEditorActivity.class).putExtra("food_id",item.get("id").getAsLong())));
        ((TextView) row.findViewById(R.id.adminRowSubtitle)).setTypeface(android.graphics.Typeface.MONOSPACE);
        List<String> meta = new ArrayList<>();
        String kind = kindLabel(this, text(item,"food_kind")), category = text(item,"category"), kcal = text(item,"kcal_100g");
        if (!kind.equals("—")) meta.add(kind);
        if (!category.equals("—")) meta.add(category);
        if (!kcal.equals("—")) meta.add(getString(R.string.admin_kcal_per_100g, kcal));
        if (!meta.isEmpty()) rowMeta(row, android.text.TextUtils.join(" · ", meta));
        statusBadge(row, text(item,"status"));
        if (Boolean.TRUE.equals(bool(item,"needs_verification"))) rowBadge(row, getString(R.string.admin_food_needs_verify), Tone.WARNING);
        if (Boolean.TRUE.equals(bool(item,"is_deleted"))) rowBadge(row, getString(R.string.admin_food_deleted), Tone.NEUTRAL);
    }
    static String kindLabel(android.content.Context c, String kind) {
        switch (kind) {
            case "dish": return c.getString(R.string.admin_kind_dish);
            case "ingredient": return c.getString(R.string.admin_kind_ingredient);
            case "drink": return c.getString(R.string.admin_kind_drink);
            case "snack": return c.getString(R.string.admin_kind_snack);
            default: return kind;
        }
    }
    static void statusBadge(View row, String status) {
        android.content.Context c = row.getContext();
        switch (status) {
            case "approved": rowBadge(row, c.getString(R.string.admin_status_approved), Tone.SUCCESS); break;
            case "pending": rowBadge(row, c.getString(R.string.admin_status_pending), Tone.WARNING); break;
            case "rejected": rowBadge(row, c.getString(R.string.admin_status_rejected), Tone.ERROR); break;
            default: rowBadge(row, status, Tone.NEUTRAL);
        }
    }
    private void userRow(LinearLayout list, JsonObject item) {
        String name = text(item,"display_name"), email = text(item,"email");
        View row = row(list, name.equals("—") ? email : name, email, () -> vm.user(item.get("id").getAsString()));
        rowMeta(row, getString(R.string.admin_user_created, time(text(item,"created_at"))));
        String role = text(item,"role");
        rowBadge(row, roleLabel(this, role), role.equals("user") ? Tone.NEUTRAL : Tone.INFO);
        Boolean locked = bool(item,"is_locked");
        if (locked != null) rowBadge(row, getString(locked ? R.string.admin_user_locked : R.string.admin_user_active), locked ? Tone.ERROR : Tone.SUCCESS);
    }
    static String roleLabel(android.content.Context c, String role) {
        switch (role) {
            case "user": return c.getString(R.string.admin_role_user);
            case "support": return c.getString(R.string.admin_role_support);
            case "content_admin": return c.getString(R.string.admin_role_content);
            case "super_admin": return c.getString(R.string.admin_role_super);
            default: return role;
        }
    }

    // ---------- Tổng quan ----------
    /** Thứ tự: việc cần xử lý → tác vụ thường dùng → số liệu → xu hướng. Mọi con số lấy từ server. */
    private void dashboard() {
        pendingWork();
        quickActions();
        Resource<JsonObject> r = vm.page.getValue(); if (!ready(r)) return;
        JsonObject o = r.data;
        double scans = number(o,"scans"), ok = number(o,"successful_scans");
        AdminViews.section(body, getString(R.string.admin_dash_numbers, vm.days), null);
        LinearLayout numbers = group(body);
        LinearLayout row1 = hrow(numbers), row2 = hrow(numbers);
        metric(row1, getString(R.string.admin_dash_total_users), text(o,"total_users"), getString(R.string.admin_dash_all_time));
        metric(row1, getString(R.string.admin_dash_new_users), text(o,"new_users"), getString(R.string.admin_dash_last_days, vm.days));
        metric(row2, getString(R.string.admin_dash_scans), text(o,"scans"), getString(R.string.admin_dash_last_days, vm.days));
        metric(row2, getString(R.string.admin_dash_scans_ok), text(o,"successful_scans"), getString(R.string.admin_dash_scans_ok_hint));

        LinearLayout rate = vertical(numbers);
        text(rate, getString(R.string.admin_dash_success_rate), com.google.android.material.R.attr.textAppearanceLabelLarge)
                .setTextColor(color(this, com.google.android.material.R.attr.colorOnSurfaceVariant));
        JsonElement rateValue = o.get("success_rate");
        if (rateValue == null || rateValue.isJsonNull()) caption(rate, getString(R.string.admin_dash_no_scans));
        else {
            double value = rateValue.getAsDouble();
            text(rate, String.format(Locale.US, "%.1f%%", value*100), com.google.android.material.R.attr.textAppearanceTitleLarge);
            progress(rate, (int) Math.round(value*100), Tone.SUCCESS);
            caption(rate, getString(R.string.admin_dash_success_detail, (long) ok, (long) scans));
        }

        LinearLayout ai = vertical(numbers);
        text(ai, getString(R.string.admin_dash_ai_budget), com.google.android.material.R.attr.textAppearanceLabelLarge)
                .setTextColor(color(this, com.google.android.material.R.attr.colorOnSurfaceVariant));
        JsonObject aiToday = o.has("ai_today") && o.get("ai_today").isJsonObject() ? o.getAsJsonObject("ai_today") : new JsonObject();
        double used = number(aiToday,"used"), budget = number(aiToday,"budget");
        text(ai, getString(R.string.admin_dash_ai_used, text(aiToday,"used"), text(aiToday,"budget")), com.google.android.material.R.attr.textAppearanceTitleLarge);
        boolean high = budget > 0 && used >= budget * .8;
        if (budget > 0) progress(ai, (int) Math.min(100, Math.round(used / budget * 100)), high ? Tone.WARNING : Tone.INFO);
        if (high) { space(ai, 4); badge(ai, getString(R.string.admin_dash_ai_high), Tone.WARNING); }

        AdminViews.section(body, getString(R.string.admin_dash_daily), null);
        LinearLayout chartCard = card(body, null);
        JsonArray daily = rows(o,"daily");
        if (daily.size() == 0) caption(chartCard, getString(R.string.admin_dash_no_scans_range));
        else {
            chart(chartCard, daily);
            LinearLayout list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); list.setVisibility(View.GONE);
            MaterialButton toggle = button(chartCard, getString(R.string.admin_dash_daily_show), Style.TEXT, R.drawable.ic_expand_more, () -> { });
            toggle.setOnClickListener(w -> {
                boolean open = list.getVisibility() != View.VISIBLE;
                list.setVisibility(open ? View.VISIBLE : View.GONE);
                toggle.setText(open ? R.string.admin_dash_daily_hide : R.string.admin_dash_daily_show);
                toggle.setIconResource(open ? R.drawable.ic_expand_less : R.drawable.ic_expand_more);
            });
            chartCard.addView(list);
            for (JsonElement e : daily) { JsonObject d = e.getAsJsonObject(); info(list, time(text(d,"day")), getString(R.string.admin_times, text(d,"scans"))); }
        }

        JsonArray foods = rows(o,"top_foods");
        AdminViews.section(body, getString(R.string.admin_dash_top_foods), null);
        if (foods.size() == 0) { caption(card(body, null), getString(R.string.admin_no_data)); return; }
        LinearLayout top = group(body);
        int i = 0;
        for (JsonElement e : foods) {
            JsonObject f = e.getAsJsonObject();
            View row = row(top, (++i) + ". " + text(f,"name"), null, null);
            rowCount(row, text(f,"n"), false);
            row.setContentDescription(text(f,"name") + ": " + getString(R.string.admin_times, text(f,"n")));
        }
    }
    /** Số việc đang chờ ở các mục vai trò được mở; lỗi một mục chỉ ghi ở dòng đó, không chặn cả trang. */
    private void pendingWork() {
        Map<String,Resource<Integer>> p = vm.pending.getValue();
        if (p == null || p.isEmpty()) return;
        AdminViews.section(body, getString(R.string.admin_dash_pending), null);
        LinearLayout list = group(body);
        for (Map.Entry<String,Resource<Integer>> e : p.entrySet()) {
            String key = e.getKey(); Resource<Integer> r = e.getValue();
            View row = row(list, pendingLabel(key), null,
                    () -> startActivity(new Intent(this, AdminSectionActivity.class).putExtra(AdminSectionActivity.EXTRA_SECTION, key)));
            if (r.status == Resource.Status.LOADING) rowMeta(row, getString(R.string.admin_dash_pending_loading));
            else if (r.error != null || r.data == null) {
                rowMeta(row, getString(R.string.admin_dash_pending_error));
                ((TextView) row.findViewById(R.id.adminRowMeta)).setTextColor(fg(this, Tone.ERROR));
            } else {
                int n = r.data;
                rowCount(row, String.valueOf(n), n > 0);
                rowMeta(row, getString(n > 0 ? R.string.admin_dash_pending_some : R.string.admin_dash_pending_none));
                row.setContentDescription(pendingLabel(key) + ": " + n + ". " + getString(n > 0 ? R.string.admin_dash_pending_some : R.string.admin_dash_pending_none));
            }
        }
    }
    private String pendingLabel(String key) {
        switch (key) {
            case "tickets": return getString(R.string.admin_pending_tickets);
            case "suggestions": return getString(R.string.admin_pending_suggestions);
            case "feedback": return getString(R.string.admin_pending_feedback);
            default: return getString(R.string.admin_pending_chat);
        }
    }
    /** Lối tắt cho việc làm thường xuyên; chỉ hiện nút vai trò được phép. */
    private void quickActions() {
        boolean add = access.allows("foods.write") && access.menu().contains("foods");
        boolean csv = add && access.allows("foods.import");
        boolean users = access.menu().contains("users");
        if (!add && !users) return;
        LinearLayout line = hrow(body);
        line.setPadding(0, 0, 0, dp(this, 8));
        if (add) weight(button(line, getString(R.string.admin_food_add), Style.OUTLINED, R.drawable.ic_add,
                () -> startActivity(new Intent(this, FoodEditorActivity.class))), 1, 0);
        if (csv) weight(button(line, getString(R.string.admin_csv_import), Style.OUTLINED, R.drawable.ic_upload,
                () -> { nav.setSelectedItemId(R.id.admin_nav_foods); pickCsv(); }), 1, 8);
        else if (users) weight(button(line, getString(R.string.admin_quick_users), Style.OUTLINED, R.drawable.ic_admin_users,
                () -> nav.setSelectedItemId(R.id.admin_nav_users)), 1, add ? 8 : 0);
    }
    private LinearLayout vertical(LinearLayout parent) {
        LinearLayout v = new LinearLayout(this); v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(dp(this, 16), dp(this, 12), dp(this, 16), dp(this, 12));
        parent.addView(v); return v;
    }
    private static double number(JsonObject o, String k) {
        JsonElement e = o.get(k);
        try { return e != null && e.isJsonPrimitive() ? e.getAsDouble() : 0; } catch (NumberFormatException ex) { return 0; }
    }
    private void metric(LinearLayout row, String label, String value, String hint) {
        View v = LayoutInflater.from(this).inflate(R.layout.admin_metric, row, false);
        ((TextView) v.findViewById(R.id.adminMetricLabel)).setText(label);
        ((TextView) v.findViewById(R.id.adminMetricValue)).setText(value);
        TextView h = v.findViewById(R.id.adminMetricHint); h.setText(hint); h.setVisibility(View.VISIBLE);
        v.setContentDescription(label + ": " + value + ", " + hint);
        row.addView(v);
    }
    private void progress(LinearLayout parent, int percent, Tone t) {
        LinearProgressIndicator p = new LinearProgressIndicator(this);
        p.setMax(100); p.setProgressCompat(Math.max(0, Math.min(100, percent)), false);
        p.setIndicatorColor(fg(this, t)); p.setTrackColor(bg(this, t));
        p.setTrackThickness(dp(this, 6)); p.setTrackCornerRadius(dp(this, 3));
        p.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(this, 6); lp.bottomMargin = dp(this, 4);
        parent.addView(p, lp);
    }
    private void chart(LinearLayout parent, JsonArray daily) {
        List<BarEntry> entries = new ArrayList<>(); List<String> dates = new ArrayList<>();
        int i = 0; long sum = 0;
        for (JsonElement e : daily) {
            JsonObject d = e.getAsJsonObject();
            float scans = (float) number(d,"scans"); sum += (long) scans;
            entries.add(new BarEntry(i++, scans));
            String day = text(d,"day");
            try { day = LocalDate.parse(day).format(DateTimeFormatter.ofPattern("dd/MM")); } catch (RuntimeException ignored) { }
            dates.add(day);
        }
        int textColor = ContextCompat.getColor(this, R.color.chart_text), grid = ContextCompat.getColor(this, R.color.chart_grid);
        BarDataSet set = new BarDataSet(entries, getString(R.string.admin_dash_daily));
        set.setColor(color(this, androidx.appcompat.R.attr.colorPrimary));
        set.setDrawValues(entries.size() <= 10); set.setValueTextColor(textColor); set.setValueTextSize(11f);
        set.setValueFormatter(new ValueFormatter() {
            @Override public String getFormattedValue(float value) { return String.valueOf((int) value); }
        });
        set.setHighlightEnabled(false);
        BarData data = new BarData(set); data.setBarWidth(0.6f);
        BarChart chart = new BarChart(this);
        chart.setData(data); chart.setFitBars(true);
        chart.getDescription().setEnabled(false); chart.getLegend().setEnabled(false);
        chart.setTouchEnabled(false); chart.setExtraBottomOffset(4f);
        chart.getAxisRight().setEnabled(false);
        YAxis left = chart.getAxisLeft();
        left.setAxisMinimum(0); left.setGranularity(1f); left.setTextColor(textColor); left.setGridColor(grid); left.setDrawAxisLine(false);
        XAxis x = chart.getXAxis();
        x.setPosition(XAxis.XAxisPosition.BOTTOM); x.setGranularity(1f); x.setDrawGridLines(false);
        x.setTextColor(textColor); x.setValueFormatter(new IndexAxisValueFormatter(dates));
        x.setLabelCount(Math.min(dates.size(), 7));
        chart.setContentDescription(getString(R.string.admin_dash_chart_desc, dates.size(), sum));
        parent.addView(chart, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(this, 200)));
    }

    // ---------- Nhật ký ----------
    private void audit(JsonObject item) {
        LinearLayout c = card(body, null);
        ((ViewGroup.MarginLayoutParams) ((View) c.getParent()).getLayoutParams()).bottomMargin = dp(this, 8);
        LinearLayout top = hrow(c);
        TextView action = badge(top, text(item,"action"), Tone.INFO);
        action.setTypeface(android.graphics.Typeface.MONOSPACE);
        TextView when = caption(top, time(text(item,"created_at")));
        when.setGravity(Gravity.END); weight(when, 1, 8);
        space(c, 6);
        String entityId = text(item,"entity_id");
        text(c, getString(R.string.admin_audit_target, text(item,"entity") + (entityId.equals("—") ? "" : " #" + entityId)));
        TextView actor = caption(c, getString(R.string.admin_audit_actor_value, text(item,"actor_id")));
        actor.setSingleLine(true); actor.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        JsonObject before = item.has("before") && item.get("before").isJsonObject() ? item.getAsJsonObject("before") : new JsonObject();
        JsonObject after = item.has("after") && item.get("after").isJsonObject() ? item.getAsJsonObject("after") : new JsonObject();
        Set<String> keys = new TreeSet<>(before.keySet()); keys.addAll(after.keySet());
        if (keys.isEmpty()) { caption(c, getString(R.string.admin_audit_no_diff)).setPadding(0, dp(this, 6), 0, 0); return; }
        LinearLayout diff = new LinearLayout(this); diff.setOrientation(LinearLayout.VERTICAL); diff.setVisibility(View.GONE);
        String closed = getString(R.string.admin_audit_show_diff, keys.size());
        MaterialButton toggle = button(c, closed, Style.TEXT, R.drawable.ic_expand_more, () -> { });
        toggle.setOnClickListener(w -> {
            boolean open = diff.getVisibility() != View.VISIBLE;
            diff.setVisibility(open ? View.VISIBLE : View.GONE);
            toggle.setText(open ? getString(R.string.admin_audit_hide_diff) : closed);
            toggle.setIconResource(open ? R.drawable.ic_expand_less : R.drawable.ic_expand_more);
        });
        c.addView(diff);
        for (String key : keys) {
            View d = LayoutInflater.from(this).inflate(R.layout.admin_diff_row, diff, false);
            String old = text(before,key), now = text(after,key);
            boolean same = old.equals(now);
            ((TextView) d.findViewById(R.id.adminDiffKey)).setText(key);
            ((TextView) d.findViewById(R.id.adminDiffBeforeValue)).setText(old);
            ((TextView) d.findViewById(R.id.adminDiffAfterValue)).setText(now);
            paint(d.findViewById(R.id.adminDiffBefore), d.findViewById(R.id.adminDiffBeforeLabel), d.findViewById(R.id.adminDiffBeforeValue), same ? Tone.NEUTRAL : Tone.ERROR);
            paint(d.findViewById(R.id.adminDiffAfter), d.findViewById(R.id.adminDiffAfterLabel), d.findViewById(R.id.adminDiffAfterValue), same ? Tone.NEUTRAL : Tone.SUCCESS);
            d.setContentDescription(getString(R.string.admin_audit_diff_desc, key, old, now));
            diff.addView(d);
        }
    }
    private void paint(View box, TextView label, TextView value, Tone t) {
        tone(box, t); label.setTextColor(fg(this, t)); value.setTextColor(fg(this, t));
    }

    // ---------- Người dùng ----------
    private void userDetail() {
        Resource<JsonObject> r=vm.detail.getValue(); if(r==null) return;
        MaterialButton back = button(body, getString(R.string.admin_user_back), Style.TEXT, R.drawable.ic_chevron_left, () -> vm.detail.setValue(null));
        back.setContentDescription(getString(R.string.admin_user_back_desc));
        if(r.status==Resource.Status.LOADING) { state(body, State.LOADING, getString(R.string.admin_loading), null, null); return; }
        if(r.error!=null) { state(body, State.ERROR, r.error.message, getString(R.string.admin_retry), () -> vm.user(vm.selectedUserId)); return; }
        if(r.data==null) return;
        JsonObject u=r.data;
        String name = text(u,"display_name"), email = text(u,"email"), role = text(u,"role");
        Boolean lockedState=bool(u,"is_locked");
        String stateLabel = lockedState == null ? getString(R.string.admin_unknown)
                : getString(lockedState ? R.string.admin_user_locked : R.string.admin_user_active);
        LinearLayout c = card(body, null);
        LinearLayout top = hrow(c);
        TextView avatar = new TextView(this);
        avatar.setBackgroundResource(R.drawable.bg_admin_avatar); avatar.setGravity(Gravity.CENTER);
        avatar.setTextAppearance(R.style.TextAppearance_NutriSnap_TitleMedium);
        avatar.setTextColor(color(this, com.google.android.material.R.attr.colorOnPrimaryContainer));
        avatar.setText(initials(name.equals("—") ? email : name)); avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        top.addView(avatar, new LinearLayout.LayoutParams(dp(this, 48), dp(this, 48)));
        LinearLayout names = new LinearLayout(this); names.setOrientation(LinearLayout.VERTICAL);
        top.addView(names); weight(names, 1, 12);
        text(names, name, com.google.android.material.R.attr.textAppearanceTitleMedium);
        TextView mail = text(names, email); mail.setTextColor(color(this, com.google.android.material.R.attr.colorOnSurfaceVariant));
        ChipGroup badges = new ChipGroup(this); badges.setChipSpacingHorizontal(dp(this, 6));
        c.addView(badges); badges.setPadding(0, dp(this, 12), 0, dp(this, 4));
        badge(badges, roleLabel(this, role), role.equals("user") ? Tone.NEUTRAL : Tone.INFO);
        if (lockedState != null) badge(badges, stateLabel, lockedState ? Tone.ERROR : Tone.SUCCESS);
        c.addView(new MaterialDivider(this)); space(c, 4);
        info(c, getString(R.string.admin_user_id), text(u,"id"));
        info(c, getString(R.string.admin_user_email), email);
        info(c, getString(R.string.admin_user_role), roleLabel(this, role));
        info(c, getString(R.string.admin_user_status), stateLabel);
        info(c, getString(R.string.admin_user_created_label), time(text(u,"created_at")));

        boolean targetAdmin=!role.equals("user");
        boolean root="super_admin".equals(access.role);
        // Thiếu trạng thái khóa thì không đoán chiều thao tác, chỉ hiện thông tin.
        boolean canLock = access.allows("users.lock") && (!targetAdmin || root) && lockedState!=null;
        boolean canRole = root && access.allows("users.role");
        // Cùng quy tắc backend: support chỉ gửi cho tài khoản user.
        boolean canReset = access.allows("users.reset_password") && (!targetAdmin || root);
        AdminViews.section(body, getString(R.string.admin_user_actions), null);
        LinearLayout actions = card(body, null);
        if (!canLock && !canRole && !canReset) { caption(actions, getString(R.string.admin_user_view_only)); return; }
        caption(actions, getString(R.string.admin_user_actions_hint)).setPadding(0, 0, 0, dp(this, 8));
        // Thao tác thường trước, thao tác nguy hiểm (khóa) cuối cùng và có màu lỗi.
        if (canReset) {
            MaterialButton b = button(actions, getString(R.string.admin_user_reset), Style.OUTLINED, R.drawable.ic_key,
                    () -> confirmUser(u, "reset-password", getString(R.string.admin_user_reset), null));
            b.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (canRole) {
            MaterialButton b = button(actions, getString(R.string.admin_user_change_role), Style.OUTLINED, R.drawable.ic_swap_role, () -> chooseRole(u));
            b.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (canLock) {
            boolean locked=lockedState;
            MaterialButton b = locked
                    ? button(actions, getString(R.string.admin_user_unlock), Style.TONAL, R.drawable.ic_lock_open,
                        () -> confirmUser(u,"lock",getString(R.string.admin_user_unlock_short),null))
                    : danger(actions, getString(R.string.admin_user_lock), R.drawable.ic_lock,
                        () -> confirmUser(u,"lock",getString(R.string.admin_user_lock_short),null));
            b.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }
    private static String initials(String name) {
        StringBuilder out = new StringBuilder();
        for (String part : name.trim().split("[\\s@._-]+")) {
            if (!part.isEmpty() && out.length() < 2) out.appendCodePoint(Character.toUpperCase(part.codePointAt(0)));
        }
        return out.length() == 0 ? "?" : out.toString();
    }
    /** Đọc boolean của server; thiếu, null hoặc sai kiểu trả null thay vì làm app đóng. */
    public static Boolean bool(JsonObject o,String k) {
        com.google.gson.JsonElement e=o.get(k);
        return e!=null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean() ? e.getAsBoolean() : null;
    }
    private void chooseRole(JsonObject u) {
        String current = text(u,"role");
        List<String> values = new ArrayList<>(); List<String> labels = new ArrayList<>();
        for (String role : ROLES) if (!role.equals(current)) { values.add(role); labels.add(roleLabel(this, role)); }
        trackDialog(new MaterialAlertDialogBuilder(this).setTitle(R.string.admin_user_pick_role)
                .setItems(labels.toArray(new String[0]), (d, w) -> confirmUser(u, "role",
                        getString(R.string.admin_user_role_change, roleLabel(this, current), roleLabel(this, values.get(w))), values.get(w)))
                .setNegativeButton(R.string.admin_cancel, null).show());
    }
    private void confirmUser(JsonObject u,String operation,String action,String role) {
        LinearLayout form=new LinearLayout(this); form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(this, 24), dp(this, 8), dp(this, 24), 0);
        text(form, action, com.google.android.material.R.attr.textAppearanceTitleSmall);
        text(form, text(u,"display_name") + "\n" + text(u,"email"));
        caption(form, "ID: " + text(u,"id")).setPadding(0, dp(this, 2), 0, dp(this, 12));
        TextInputLayout box = box(form,getString(R.string.admin_reason_required),"",v -> {});
        box.setCounterEnabled(true); box.setCounterMaxLength(500);
        box.setHelperText(getString(R.string.admin_reason_logged));
        TextInputEditText reason = input(box);
        reason.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        androidx.appcompat.app.AlertDialog dialog=new MaterialAlertDialogBuilder(this).setTitle(R.string.admin_user_confirm_title)
                .setView(form).setPositiveButton(R.string.admin_confirm,null).setNegativeButton(R.string.admin_cancel,null).create();
        dialog.setOnShowListener(v -> dialog.getButton(-1).setOnClickListener(w -> {
            String why=reason.getText()==null ? "" : reason.getText().toString().trim();
            if(why.length()<5 || why.length()>500) { box.setError(getString(R.string.admin_reason_error)); return; }
            JsonObject b=new JsonObject(); b.addProperty("reason",why);
            if(operation.equals("reset-password")) { vm.write(vm.api().resetPassword(text(u,"id"),b)); dialog.dismiss(); return; }
            if(role!=null) b.addProperty("role",role); else b.addProperty("is_locked",!Boolean.TRUE.equals(bool(u,"is_locked")));
            vm.write(vm.api().changeUser(text(u,"id"),operation,b)); dialog.dismiss();
        })); dialog.show(); trackDialog(dialog);
    }

    // ---------- CSV ----------
    private void pickCsv() {
        if (!vm.writing && !vm.readingCsv) csvPicker.launch(new String[]{"text/*","application/csv","application/vnd.ms-excel"});
    }
    private static String plain(JsonElement e) { return e.isJsonPrimitive() ? e.getAsString() : e.toString(); }
    private String[] csvSteps() {
        return new String[]{getString(R.string.admin_csv_step_pick), getString(R.string.admin_csv_step_preview), getString(R.string.admin_csv_step_confirm)};
    }
    /** Chọn file → xem trước (dòng lỗi) → xác nhận. Không ghi gì trước bước xác nhận. */
    private void preview() {
        Resource<JsonObject> r=vm.preview.getValue(); if(r==null) return;
        LinearLayout c = card(body, getString(R.string.admin_csv_preview));
        if(r.status==Resource.Status.LOADING) {
            steps(c, 2, csvSteps());
            state(c, State.LOADING, getString(R.string.admin_csv_checking), null, null); return;
        }
        if(r.error!=null) {
            steps(c, 1, csvSteps());
            state(c, State.ERROR, r.error.message, getString(R.string.admin_csv_pick_other), this::pickCsv);
            button(c, getString(R.string.admin_csv_close), Style.TEXT, R.drawable.ic_close, vm::clearPreview);
            return;
        }
        JsonArray all = rows(r.data,"rows");
        int add = 0, update = 0, errors = 0, warnings = 0;
        for (JsonElement e : all) {
            JsonObject row = e.getAsJsonObject(); String action = text(row,"action");
            if (action.equals("add")) add++; else if (action.equals("update")) update++; else if (action.equals("error")) errors++;
            if (rows(row,"warnings").size() > 0) warnings++;
        }
        boolean commit = vm.canCommit();
        steps(c, commit ? 3 : 2, csvSteps());
        TextView note = badge(c, getString(R.string.admin_csv_not_written), Tone.WARNING);
        ((LinearLayout.LayoutParams) note.getLayoutParams()).bottomMargin = dp(this, 8);
        ChipGroup summary = new ChipGroup(this); summary.setChipSpacingHorizontal(dp(this, 6)); c.addView(summary);
        badge(summary, getString(R.string.admin_csv_count_add, add), Tone.SUCCESS);
        badge(summary, getString(R.string.admin_csv_count_update, update), Tone.INFO);
        badge(summary, getString(R.string.admin_csv_count_error, errors), errors > 0 ? Tone.ERROR : Tone.NEUTRAL);
        badge(summary, getString(R.string.admin_csv_count_warning, warnings), warnings > 0 ? Tone.WARNING : Tone.NEUTRAL);
        if (!commit) notice(c, getString(errors > 0 || hasRowErrors(all) ? R.string.admin_csv_has_errors : R.string.admin_csv_expired), Tone.ERROR);
        space(c, 8);
        choices(c, null, new String[]{"all","add","update","error","warning"},
                new String[]{getString(R.string.admin_csv_filter_all, all.size()), getString(R.string.admin_csv_filter_add, add),
                        getString(R.string.admin_csv_filter_update, update), getString(R.string.admin_csv_filter_error, errors),
                        getString(R.string.admin_csv_filter_warning, warnings)},
                vm.previewFilter, v -> { vm.previewFilter = v; previewLimit = PREVIEW_PAGE; body.post(this::render); });
        TextInputLayout query = box(c, getString(R.string.admin_csv_search), vm.previewQuery, v -> vm.previewQuery = v);
        query.setEndIconMode(TextInputLayout.END_ICON_CUSTOM); query.setEndIconDrawable(R.drawable.ic_search);
        query.setEndIconContentDescription(getString(R.string.admin_csv_search_desc));
        query.setEndIconOnClickListener(w -> { hideKeyboard(); previewLimit = PREVIEW_PAGE; render(); });
        input(query).setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input(query).setOnEditorActionListener((t, a, e) -> {
            if (a != EditorInfo.IME_ACTION_SEARCH) return false;
            hideKeyboard(); previewLimit = PREVIEW_PAGE; render(); return true;
        });
        int shown = 0, matched = 0;
        for(JsonElement e:all) {
            JsonObject row=e.getAsJsonObject(); String value=row.toString(); String action=text(row,"action");
            boolean warning=rows(row,"warnings").size()>0;
            if(!value.toLowerCase(Locale.ROOT).contains(vm.previewQuery.toLowerCase(Locale.ROOT))) continue;
            if(!vm.previewFilter.equals("all") && !(vm.previewFilter.equals("warning") ? warning : vm.previewFilter.equals(action))) continue;
            matched++;
            if (shown < previewLimit) { previewRow(c, row, action, warning); shown++; }
        }
        if (matched == 0) caption(c, getString(R.string.admin_csv_no_match)).setPadding(0, dp(this, 8), 0, dp(this, 8));
        if (matched > shown) {
            int rest = matched - shown;
            button(c, getResources().getQuantityString(R.plurals.admin_csv_more, rest, rest), Style.TEXT, R.drawable.ic_expand_more, () -> { previewLimit += PREVIEW_PAGE; render(); });
        }
        space(c, 8);
        LinearLayout actions = hrow(c);
        MaterialButton cancel = button(actions, getString(R.string.admin_csv_cancel), Style.OUTLINED, 0, vm::clearPreview);
        weight(cancel, 1, 0);
        int total = all.size(); int added = add, updated = update;
        MaterialButton confirm = button(actions, getResources().getQuantityString(R.plurals.admin_csv_commit, total, total), Style.FILLED, R.drawable.ic_check, () -> {
            if(!vm.canCommit()) { Toast.makeText(this,R.string.admin_csv_invalid,Toast.LENGTH_LONG).show(); return; }
            trackDialog(new MaterialAlertDialogBuilder(this).setTitle(R.string.admin_csv_confirm_title)
                    .setMessage(getString(R.string.admin_csv_confirm_message, added, updated, total))
                    .setPositiveButton(R.string.admin_csv_confirm,(d,w) -> vm.commit()).setNegativeButton(R.string.admin_cancel,null).show());
        });
        weight(confirm, 1, 8); confirm.setEnabled(commit);
    }
    private static boolean hasRowErrors(JsonArray all) {
        for (JsonElement e : all) if (rows(e.getAsJsonObject(),"errors").size() > 0) return true;
        return false;
    }
    private void previewRow(LinearLayout parent, JsonObject row, String action, boolean warning) {
        MaterialDivider divider = new MaterialDivider(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(this, 8); parent.addView(divider, lp);
        LinearLayout block = new LinearLayout(this); block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(0, dp(this, 8), 0, 0); parent.addView(block);
        String code = text(row,"code");
        String actionLabel=getString(action.equals("add") ? R.string.admin_csv_action_add : action.equals("update") ? R.string.admin_csv_action_update : R.string.admin_csv_action_error);
        text(block, getString(R.string.admin_csv_row_title, text(row,"line"), code.isEmpty() ? getString(R.string.admin_csv_no_code) : code),
                com.google.android.material.R.attr.textAppearanceTitleSmall);
        ChipGroup badges = new ChipGroup(this); badges.setChipSpacingHorizontal(dp(this, 6)); block.addView(badges);
        badge(badges, actionLabel, action.equals("add") ? Tone.SUCCESS : action.equals("update") ? Tone.INFO : Tone.ERROR);
        if (warning) badge(badges, getString(R.string.admin_csv_action_warning), Tone.WARNING);
        for (JsonElement e : rows(row,"errors")) line(block, getString(R.string.admin_csv_row_error, plain(e)), Tone.ERROR);
        for (JsonElement e : rows(row,"warnings")) line(block, getString(R.string.admin_csv_row_warning, plain(e)), Tone.WARNING);
        for (JsonElement e : rows(row,"duplicates")) caption(block, getString(R.string.admin_csv_row_duplicate, plain(e))).setPadding(0, dp(this, 4), 0, 0);
    }
    private void line(LinearLayout parent, String value, Tone t) {
        TextView v = text(parent, value); v.setTextColor(fg(this, t)); v.setPadding(0, dp(this, 4), 0, 0);
    }
    private void readCsv(Uri uri) {
        if(uri==null || vm.writing) return;
        vm.clearPreview(); vm.readingCsv=true; previewLimit = PREVIEW_PAGE;
        AdminListViewModel target=vm; long generation=AdminMemory.epoch();
        android.content.ContentResolver resolver=getApplicationContext().getContentResolver();
        java.util.concurrent.ExecutorService worker=Executors.newSingleThreadExecutor();
        worker.execute(() -> {
            try(InputStream in=resolver.openInputStream(uri); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                if(in==null) throw new IOException();
                byte[] buffer=new byte[8192]; int n;
                while((n=in.read(buffer))!=-1) {
                    if(out.size()+n>AdminListViewModel.MAX_CSV_BYTES) throw new IOException("CSV_TOO_LARGE"); out.write(buffer,0,n);
                }
                byte[] bytes=out.toByteArray();
                new Handler(Looper.getMainLooper()).post(() -> { if(generation==AdminMemory.epoch()) target.csv(bytes); });
            } catch(Exception error) {
                new Handler(Looper.getMainLooper()).post(() -> {
                    if(generation!=AdminMemory.epoch()) return;
                    target.readingCsv=false;
                    target.preview.setValue(Resource.error(new ApiError(ApiError.Kind.HTTP,0,null,getString(R.string.admin_csv_read_error))));
                });
            } finally { worker.shutdown(); }
        });
    }
}
