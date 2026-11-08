package com.example.nutrisnap.ui.community;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.PopupMenu;
import android.widget.ScrollView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;

import com.bumptech.glide.Glide;
import com.example.nutrisnap.R;
import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.model.CommunityModels;
import com.example.nutrisnap.data.remote.ApiError;
import com.example.nutrisnap.utils.CommunityFormat;
import com.example.nutrisnap.utils.DateUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Hiển thị và hộp thoại dùng chung của cộng đồng. */
public final class CommunityUi {
    private CommunityUi() { }

    static final String[] REASONS = {"spam", "sexual", "violence", "hate", "self_harm", "privacy", "misinformation", "other"};
    static final int[] REASON_LABELS = {R.string.cm_reason_spam, R.string.cm_reason_sexual, R.string.cm_reason_violence,
            R.string.cm_reason_hate, R.string.cm_reason_self_harm, R.string.cm_reason_privacy,
            R.string.cm_reason_misinformation, R.string.cm_reason_other};

    static int dp(Context c, int v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static MaterialAlertDialogBuilder dialog(Context c) {
        return new MaterialAlertDialogBuilder(c, R.style.ThemeOverlay_NutriSnap_Community_Dialog);
    }

    static void systemBars(Activity activity) {
        boolean light = (activity.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK) != android.content.res.Configuration.UI_MODE_NIGHT_YES;
        androidx.core.view.WindowInsetsControllerCompat bars = androidx.core.view.WindowCompat.getInsetsController(
                activity.getWindow(), activity.getWindow().getDecorView());
        bars.setAppearanceLightStatusBars(light);
        bars.setAppearanceLightNavigationBars(light);
    }

    /** Reuse menu actions in a thumb-accessible sheet, preserving their existing callbacks. */
    static void actions(Context c, int title, PopupMenu popup) {
        BottomSheetDialog dialog = new BottomSheetDialog(c);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(c, 12), 0, dp(c, 24));
        TextView heading = new TextView(c);
        heading.setText(title);
        heading.setTextAppearance(c, R.style.TextAppearance_NutriSnap_TitleLarge);
        heading.setPadding(dp(c, 20), dp(c, 12), dp(c, 20), dp(c, 16));
        ViewCompat.setAccessibilityHeading(heading, true);
        box.addView(heading);
        Menu menu = popup.getMenu();
        for (int i = 0; i < menu.size(); i++) {
            MenuItem item = menu.getItem(i);
            if (!item.isVisible()) continue;
            View row = android.view.LayoutInflater.from(c).inflate(R.layout.item_community_action, box, false);
            TextView label = row.findViewById(R.id.cmActionTitle);
            ImageView icon = row.findViewById(R.id.cmActionIcon);
            label.setText(item.getTitle());
            String value = item.getTitle().toString();
            int image = R.drawable.ic_more_vert;
            if (value.equals(c.getString(R.string.cm_edit)) || value.equals(c.getString(R.string.cm_comment_edit))) image = R.drawable.ic_edit;
            else if (value.equals(c.getString(R.string.cm_saved))) image = R.drawable.ic_bookmark;
            else if (value.equals(c.getString(R.string.cm_my_posts)) || value.equals(c.getString(R.string.cm_view_profile))) image = R.drawable.ic_person;
            else if (value.equals(c.getString(R.string.cm_report))) image = R.drawable.ic_flag;
            else if (value.equals(c.getString(R.string.cm_rules)) || value.equals(c.getString(R.string.cm_appeal))) image = R.drawable.ic_shield;
            else if (value.equals(c.getString(R.string.cm_blocked)) || value.equals(c.getString(R.string.cm_delete))
                    || value.equals(c.getString(R.string.cm_comment_delete)) || item.getItemId() == 6) image = R.drawable.ic_block;
            icon.setImageResource(image);
            icon.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(c, R.color.ns_on_surface)));
            if (value.equals(c.getString(R.string.cm_delete)) || value.equals(c.getString(R.string.cm_comment_delete))) {
                label.setTextColor(ContextCompat.getColor(c, R.color.ns_error));
                icon.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(c, R.color.ns_error)));
            }
            row.setEnabled(item.isEnabled());
            row.setOnClickListener(v -> { dialog.dismiss(); menu.performIdentifierAction(item.getItemId(), 0); });
            box.addView(row);
        }
        ScrollView scroll = new ScrollView(c);
        scroll.addView(box);
        dialog.setContentView(scroll);
        dialog.show();
    }

    public static String time(Context c, @Nullable String iso) {
        if (iso == null) return "";
        CommunityFormat.Age a = CommunityFormat.age(iso, ZonedDateTime.now(DateUtils.VN));
        switch (a.unit) {
            case JUST_NOW: return c.getString(R.string.cm_time_now);
            case MINUTES: return c.getString(R.string.cm_time_minutes, (int) a.value);
            case HOURS: return c.getString(R.string.cm_time_hours, (int) a.value);
            case YESTERDAY: return c.getString(R.string.cm_time_yesterday);
            case DAYS: return c.getString(R.string.cm_time_days, (int) a.value);
            default: return a.date;
        }
    }

    static String dateTime(@Nullable String iso) {
        if (iso == null) return "";
        return DateUtils.parse(iso).withZoneSameInstant(DateUtils.VN).format(DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy"));
    }

    public static String statusLabel(Context c, @Nullable String status) {
        if (status == null) return "";
        switch (status) {
            case CommunityModels.PENDING: return c.getString(R.string.cm_status_pending);
            case CommunityModels.REVIEW: return c.getString(R.string.cm_status_review);
            case CommunityModels.BLOCKED: return c.getString(R.string.cm_status_blocked);
            case CommunityModels.HIDDEN: return c.getString(R.string.cm_status_hidden);
            default: return c.getString(R.string.cm_status_published);
        }
    }

    /** Nhãn trạng thái luôn có chữ (không chỉ dựa vào màu). */
    static void badge(TextView v, String status) {
        Context c = v.getContext();
        int bg, fg;
        switch (status) {
            case CommunityModels.BLOCKED: case CommunityModels.HIDDEN:
                bg = R.color.ns_error_container; fg = R.color.ns_on_error_container; break;
            case CommunityModels.PENDING: case CommunityModels.REVIEW:
                bg = R.color.status_warning_bg; fg = R.color.status_warning; break;
            default:
                bg = R.color.brand_primary_container; fg = R.color.brand_on_primary_container;
        }
        ViewCompat.setBackgroundTintList(v, ColorStateList.valueOf(ContextCompat.getColor(c, bg)));
        v.setTextColor(ContextCompat.getColor(c, fg));
        v.setText(statusLabel(c, status));
        v.setVisibility(View.VISIBLE);
    }

    static void avatar(ImageView view, @Nullable String url) {
        if (url == null) {
            Glide.with(view).clear(view);
            view.setImageResource(R.drawable.ic_person);
            view.setBackgroundResource(R.drawable.bg_cm_avatar);
            view.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(view.getContext(), R.color.brand_on_secondary_container)));
            view.setPadding(dp(view.getContext(), 6), dp(view.getContext(), 6), dp(view.getContext(), 6), dp(view.getContext(), 6));
        } else {
            view.setImageTintList(null);
            view.setPadding(0, 0, 0, 0);
            view.setBackground(null);
            Glide.with(view).load(url).circleCrop().placeholder(R.drawable.ic_person).into(view);
        }
    }

    @Nullable static String mealTitle(Context c, @Nullable CommunityModels.Meal m) {
        if (m == null) return null;
        StringBuilder s = new StringBuilder(m.label == null ? "" : m.label);
        if (m.date != null) s.append(" · ").append(DateUtils.fromApi(m.date).format(DateTimeFormatter.ofPattern("dd/MM")));
        if (m.kcal != null) s.append(" · ").append(c.getString(R.string.cm_meal_kcal, num(m.kcal)));
        return s.toString();
    }

    static String mealBody(Context c, CommunityModels.Meal m) {
        StringBuilder s = new StringBuilder();
        if (m.items != null) for (CommunityModels.MealItem i : m.items) {
            if (s.length() > 0) s.append(", ");
            s.append(i.name);
            if (i.grams != null) s.append(" (").append(num(i.grams)).append(" g)");
        }
        if (m.protein != null) {
            if (s.length() > 0) s.append('\n');
            s.append(c.getString(R.string.cm_meal_macros, num(m.protein), num(m.carb), num(m.fat)));
        }
        return s.toString();
    }

    static String num(@Nullable Double v) {
        if (v == null) return "0";
        return v == Math.rint(v) ? String.valueOf(v.longValue()) : String.format(Locale.forLanguageTag("vi"), "%.1f", v);
    }

    /** Ảnh bài: 1 ảnh rộng cả thẻ; 2–4 ảnh xếp lưới 2 cột. Bấm để xem lớn. */
    static void images(LinearLayout box, List<CommunityModels.Image> images) {
        box.removeAllViews();
        if (images == null || images.isEmpty()) { box.setVisibility(View.GONE); return; }
        box.setVisibility(View.VISIBLE);
        Context c = box.getContext();
        int gap = dp(c, 4);
        int total = images.size();
        for (int row = 0; row < (total == 1 ? 1 : (total + 1) / 2); row++) {
            LinearLayout line = new LinearLayout(c);
            line.setOrientation(LinearLayout.HORIZONTAL);
            int screenWidth = c.getResources().getDisplayMetrics().widthPixels;
            int height = total == 1 ? Math.min(dp(c, 360), Math.max(dp(c, 220), (int) ((screenWidth - dp(c, 32)) * 0.8f))) : dp(c, 150);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height);
            if (row > 0) lp.topMargin = gap;
            box.addView(line, lp);
            for (int col = 0; col < (total == 1 ? 1 : 2); col++) {
                int index = row * 2 + col;
                if (index >= total) { line.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1)); continue; }
                CommunityModels.Image img = images.get(index);
                ImageView iv = new ImageView(c);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setBackgroundResource(R.drawable.bg_cm_image);
                iv.setClipToOutline(true);
                iv.setContentDescription(c.getString(R.string.cm_post_image, index + 1, total));
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
                if (col > 0) p.setMarginStart(gap);
                line.addView(iv, p);
                if (img.url != null) Glide.with(iv).load(img.url).centerCrop().into(iv);
                iv.setOnClickListener(v -> showImage(c, img.url));
            }
        }
    }

    public static void showImage(Context c, @Nullable String url) {
        if (url == null) return;
        Dialog d = new Dialog(c, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        ImageView iv = new ImageView(c);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setContentDescription(c.getString(R.string.cm_post_title));
        iv.setOnClickListener(v -> d.dismiss());
        android.widget.FrameLayout frame = new android.widget.FrameLayout(c);
        frame.addView(iv, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        android.widget.ImageButton close = new androidx.appcompat.widget.AppCompatImageButton(c);
        close.setImageResource(R.drawable.ic_close);
        close.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(c, R.color.ns_on_surface)));
        close.setBackgroundResource(R.drawable.bg_cm_surface);
        close.setPadding(dp(c, 12), dp(c, 12), dp(c, 12), dp(c, 12));
        close.setContentDescription(c.getString(R.string.cm_design_close));
        android.widget.FrameLayout.LayoutParams closeParams = new android.widget.FrameLayout.LayoutParams(dp(c, 48), dp(c, 48), android.view.Gravity.TOP | android.view.Gravity.END);
        closeParams.setMargins(dp(c, 16), dp(c, 24), dp(c, 16), dp(c, 16));
        frame.addView(close, closeParams);
        close.setOnClickListener(v -> d.dismiss());
        d.setContentView(frame);
        Glide.with(iv).load(url).into(iv);
        d.show();
    }

    // ---------- Hộp thoại ----------
    static void rules(Context c, CommunityModels.Status s, Runnable accept) {
        String text = s.rules == null ? "" : s.rules.text;
        dialog(c).setIcon(R.drawable.ic_shield).setTitle(R.string.cm_rules_title).setMessage(text)
                .setPositiveButton(R.string.cm_rules_accept, (d, w) -> accept.run())
                .setNegativeButton(R.string.cm_rules_later, null).show();
    }

    static void showRulesOnly(Context c, @Nullable CommunityModels.Status s) {
        dialog(c).setIcon(R.drawable.ic_shield).setTitle(R.string.cm_rules_title)
                .setMessage(s == null || s.rules == null ? "" : s.rules.text)
                .setPositiveButton(android.R.string.ok, null).show();
    }

    /** reason → (reason, detail). */
    static void report(Context c, BiConsumer<String, String> send) {
        LinearLayout box = form(c);
        hint(c, box, R.string.cm_design_report_hint);
        TextView note = new TextView(c);
        note.setText(R.string.cm_report_private);
        note.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
        box.addView(note);
        RadioGroup group = new RadioGroup(c);
        for (int i = 0; i < REASONS.length; i++) {
            RadioButton rb = new com.google.android.material.radiobutton.MaterialRadioButton(c);
            rb.setId(View.generateViewId());
            rb.setText(REASON_LABELS[i]);
            rb.setTag(REASONS[i]);
            rb.setMinHeight(dp(c, 48));
            group.addView(rb);
            if (i == 0) rb.setChecked(true);
        }
        box.addView(group);
        TextInputLayout detail = input(c, box, c.getString(R.string.cm_report_detail), 500, 2);
        dialog(c).setIcon(R.drawable.ic_flag).setTitle(R.string.cm_report_title).setView(scroll(c, box))
                .setPositiveButton(R.string.cm_report_send, (d, w) -> {
                    View checked = group.findViewById(group.getCheckedRadioButtonId());
                    send.accept(checked == null ? "other" : (String) checked.getTag(), text(detail));
                })
                .setNegativeButton(R.string.action_cancel, null).show();
    }

    static void appeal(Context c, Consumer<String> send) {
        LinearLayout box = form(c);
        hint(c, box, R.string.cm_design_appeal_hint);
        TextInputLayout reason = input(c, box, c.getString(R.string.cm_appeal_hint), 1000, 4);
        androidx.appcompat.app.AlertDialog dialog = dialog(c).setIcon(R.drawable.ic_shield).setTitle(R.string.cm_appeal_title).setView(scroll(c, box))
                .setPositiveButton(R.string.cm_appeal_send, null).setNegativeButton(R.string.action_cancel, null).create();
        dialog.setOnShowListener(x -> dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String value = text(reason);
            if (!CommunityFormat.validAppeal(value)) { reason.setError(c.getString(R.string.cm_appeal_invalid)); return; }
            dialog.dismiss();
            send.accept(value);
        }));
        dialog.show();
    }

    static void confirm(Context c, String message, int positive, Runnable yes) {
        dialog(c).setTitle(R.string.cm_design_confirm).setMessage(message).setPositiveButton(positive, (d, w) -> yes.run())
                .setNegativeButton(R.string.action_cancel, null).show();
    }

    static LinearLayout form(Context c) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = dp(c, 20);
        box.setPadding(p, dp(c, 8), p, 0);
        return box;
    }

    private static void hint(Context c, LinearLayout box, int value) {
        TextView hint = new TextView(c);
        hint.setText(value);
        hint.setTextAppearance(c, R.style.TextAppearance_NutriSnap_BodyMedium);
        hint.setTextColor(ContextCompat.getColor(c, R.color.ns_on_surface_variant));
        hint.setPadding(0, 0, 0, dp(c, 12));
        box.addView(hint);
    }

    static View scroll(Context c, View child) {
        android.widget.ScrollView s = new android.widget.ScrollView(c);
        s.addView(child);
        return s;
    }

    static TextInputLayout input(Context c, LinearLayout parent, String hint, int max, int lines) {
        TextInputLayout layout = new TextInputLayout(c);
        layout.setHint(hint);
        layout.setCounterEnabled(true);
        layout.setCounterMaxLength(max);
        TextInputEditText edit = new TextInputEditText(layout.getContext());
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        edit.setMinLines(lines);
        layout.addView(edit);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, 8);
        parent.addView(layout, lp);
        return layout;
    }

    static String text(TextInputLayout l) {
        return l.getEditText() == null || l.getEditText().getText() == null ? "" : l.getEditText().getText().toString().trim();
    }

    // ---------- Thông báo ----------
    static String message(Context c, String key) {
        switch (key) {
            case "saved": return c.getString(R.string.cm_msg_saved);
            case "unsaved": return c.getString(R.string.cm_msg_unsaved);
            case "deleted": return c.getString(R.string.cm_msg_deleted);
            case "reported": return c.getString(R.string.cm_msg_reported);
            case "appealed": return c.getString(R.string.cm_msg_appealed);
            case "blocked": return c.getString(R.string.cm_msg_blocked);
            case "unblocked": return c.getString(R.string.cm_msg_unblocked);
            case "comment_deleted": return c.getString(R.string.cm_msg_comment_deleted);
            default: return key;
        }
    }

    /** Lỗi 401: phiên hết hạn thì về đăng nhập; còn lại hiện câu tiếng Việt từ backend. */
    static void error(Activity a, @Nullable ApiError e) {
        if (e == null) return;
        if (e.httpStatus == 401) {
            ServiceLocator.session().clear();
            a.startActivity(new Intent(a, com.example.nutrisnap.ui.auth.LoginActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            return;
        }
        Toast.makeText(a, e.message, Toast.LENGTH_LONG).show();
    }

    static String restriction(Context c, CommunityModels.Restriction r) {
        int title = "no_post".equals(r.kind) ? R.string.cm_restricted_no_post
                : "no_comment".equals(r.kind) ? R.string.cm_restricted_no_comment : R.string.cm_restricted_warning;
        StringBuilder s = new StringBuilder(c.getString(title)).append(". ");
        if (r.reason != null) s.append(c.getString(R.string.cm_status_reason, r.reason)).append(". ");
        if (!"warning".equals(r.kind)) {
            s.append(r.endsAt == null ? c.getString(R.string.cm_restricted_forever)
                    : c.getString(R.string.cm_restricted_until, dateTime(r.endsAt))).append(' ');
            s.append(c.getString(R.string.cm_restricted_note));
        }
        if ("open".equals(r.appeal)) s.append('\n').append(c.getString(R.string.cm_appeal_open));
        return s.toString().trim();
    }

    @Nullable static String appealLabel(Context c, @Nullable String status) {
        if (status == null) return null;
        switch (status) {
            case "open": return c.getString(R.string.cm_appeal_open);
            case "upheld": return c.getString(R.string.cm_appeal_upheld);
            case "reversed": return c.getString(R.string.cm_appeal_reversed);
            default: return null;
        }
    }
}
