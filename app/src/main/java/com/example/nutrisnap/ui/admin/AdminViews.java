package com.example.nutrisnap.ui.admin;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.*;
import android.view.*;
import android.widget.*;
import androidx.annotation.*;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import com.example.nutrisnap.R;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.*;
import com.google.android.material.textfield.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.function.Consumer;

/** Thành phần giao diện quản trị dựng bằng mã. Mọi nội dung từ server được đặt như văn bản thuần. */
final class AdminViews {
    private AdminViews() { }
    enum Tone { SUCCESS, INFO, WARNING, ERROR, NEUTRAL }
    enum Style { FILLED, TONAL, OUTLINED, TEXT }
    enum State { LOADING, EMPTY, ERROR }
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    static int dp(Context c, float value) { return Math.round(value * c.getResources().getDisplayMetrics().density); }
    private static <T extends View> T inflate(ViewGroup parent, @LayoutRes int layout) {
        @SuppressWarnings("unchecked") T v = (T) LayoutInflater.from(parent.getContext()).inflate(layout, parent, false);
        return v;
    }
    static int bg(Context c, Tone t) {
        switch (t) {
            case SUCCESS: return ContextCompat.getColor(c, R.color.admin_success_bg);
            case INFO: return ContextCompat.getColor(c, R.color.admin_info_bg);
            case WARNING: return ContextCompat.getColor(c, R.color.admin_warning_bg);
            case ERROR: return ContextCompat.getColor(c, R.color.admin_error_bg);
            default: return ContextCompat.getColor(c, R.color.admin_neutral_bg);
        }
    }
    static int fg(Context c, Tone t) {
        switch (t) {
            case SUCCESS: return ContextCompat.getColor(c, R.color.admin_success_fg);
            case INFO: return ContextCompat.getColor(c, R.color.admin_info_fg);
            case WARNING: return ContextCompat.getColor(c, R.color.admin_warning_fg);
            case ERROR: return ContextCompat.getColor(c, R.color.admin_error_fg);
            default: return ContextCompat.getColor(c, R.color.admin_neutral_fg);
        }
    }
    /** Tô nền bo góc (bg_admin_badge/bg_admin_diff) và chữ theo sắc thái. */
    static void tone(View v, Tone t) {
        ViewCompat.setBackgroundTintList(v, ColorStateList.valueOf(bg(v.getContext(), t)));
        if (v instanceof TextView) ((TextView) v).setTextColor(fg(v.getContext(), t));
    }

    static TextView text(ViewGroup parent, String value) { return text(parent, value, com.google.android.material.R.attr.textAppearanceBodyMedium); }
    static TextView text(ViewGroup parent, String value, @AttrRes int appearance) {
        TextView v = new TextView(parent.getContext());
        android.util.TypedValue tv = new android.util.TypedValue();
        if (parent.getContext().getTheme().resolveAttribute(appearance, tv, true)) v.setTextAppearance(tv.resourceId);
        v.setText(value); v.setAutoLinkMask(0); v.setLinksClickable(false); v.setSaveEnabled(false);
        parent.addView(v); return v;
    }
    static TextView caption(ViewGroup parent, String value) {
        TextView v = text(parent, value, com.google.android.material.R.attr.textAppearanceBodySmall);
        v.setTextColor(color(parent.getContext(), com.google.android.material.R.attr.colorOnSurfaceVariant));
        return v;
    }
    /** Tiêu đề nhóm trong trang (ngoài thẻ). */
    static TextView heading(ViewGroup parent, String value) {
        TextView v = text(parent, value, com.google.android.material.R.attr.textAppearanceTitleMedium);
        v.setPadding(0, dp(v.getContext(), 8), 0, dp(v.getContext(), 8));
        ViewCompat.setAccessibilityHeading(v, true);
        return v;
    }
    static int color(Context c, @AttrRes int attr) {
        android.util.TypedValue tv = new android.util.TypedValue();
        c.getTheme().resolveAttribute(attr, tv, true);
        return tv.resourceId != 0 ? ContextCompat.getColor(c, tv.resourceId) : tv.data;
    }
    static TextView badge(ViewGroup parent, String label, Tone t) {
        TextView v = inflate(parent, R.layout.admin_badge);
        v.setText(label); tone(v, t); parent.addView(v); return v;
    }

    /** Thẻ nhóm; trả về phần thân để thêm nội dung. title null: không có tiêu đề. */
    static LinearLayout card(ViewGroup parent, @Nullable String title) {
        MaterialCardView card = inflate(parent, R.layout.admin_card);
        TextView t = card.findViewById(R.id.adminCardTitle);
        if (title != null) { t.setText(title); t.setVisibility(View.VISIBLE); }
        parent.addView(card);
        return card.findViewById(R.id.adminCardBody);
    }

    /** Tên mục trong tab Thêm theo ngôn ngữ app (Access.sectionLabel chỉ có tiếng Việt, giữ cho tầng dữ liệu). */
    static String sectionTitle(Context c, String key) {
        switch (key) {
            case "community": return c.getString(R.string.admin_section_community);
            case "tickets": return c.getString(R.string.admin_section_tickets);
            case "suggestions": return c.getString(R.string.admin_section_suggestions);
            case "feedback": return c.getString(R.string.admin_section_feedback);
            case "ai": return c.getString(R.string.admin_section_ai);
            case "chat": return c.getString(R.string.admin_section_chat);
            case "settings": return c.getString(R.string.admin_section_settings);
            case "reports": return c.getString(R.string.admin_section_reports);
            default: return key;
        }
    }
    /** Khối danh sách; các dòng thêm vào phần thân được ngăn bằng đường kẻ. */
    static LinearLayout group(ViewGroup parent) {
        MaterialCardView card = inflate(parent, R.layout.admin_group);
        parent.addView(card);
        return card.findViewById(R.id.adminGroupBody);
    }
    /** Tiêu đề nhóm ngoài khối, kèm chữ phụ ở cuối (vd. số kết quả); trailing null: không có. */
    static TextView section(ViewGroup parent, String title, @Nullable String trailing) {
        LinearLayout line = hrow(parent);
        line.setPadding(dp(parent.getContext(), 4), dp(parent.getContext(), 8), dp(parent.getContext(), 4), dp(parent.getContext(), 6));
        TextView t = text(line, title, com.google.android.material.R.attr.textAppearanceLabelLarge);
        t.setTextAppearance(R.style.TextAppearance_NutriSnap_Admin_Section);
        ViewCompat.setAccessibilityHeading(t, true);
        weight(t, 1, 0);
        if (trailing != null) caption(line, trailing);
        return t;
    }
    /** Dòng danh sách (thêm vào khối group); trả về dòng để gắn nhãn hoặc thông tin phụ. */
    static View row(ViewGroup parent, String title, @Nullable String subtitle, @Nullable Runnable click) {
        View row = inflate(parent, R.layout.admin_row);
        ((TextView) row.findViewById(R.id.adminRowTitle)).setText(title);
        TextView sub = row.findViewById(R.id.adminRowSubtitle);
        if (subtitle == null) sub.setVisibility(View.GONE); else sub.setText(subtitle);
        if (click != null) {
            android.util.TypedValue ripple = new android.util.TypedValue();
            row.getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
            row.setBackgroundResource(ripple.resourceId);
            row.setClickable(true); row.setFocusable(true);
            row.setOnClickListener(v -> click.run());
            row.findViewById(R.id.adminRowChevron).setVisibility(View.VISIBLE);
        }
        parent.addView(row); return row;
    }
    /** Số ở cuối dòng; attention: tô màu nhấn khi có việc cần làm (số vẫn đọc được không cần màu). */
    static void rowCount(View row, String value, boolean attention) {
        TextView v = row.findViewById(R.id.adminRowCount);
        v.setText(value); v.setVisibility(View.VISIBLE);
        v.setTextColor(attention ? ContextCompat.getColor(v.getContext(), R.color.admin_attention)
                : color(v.getContext(), com.google.android.material.R.attr.colorOnSurfaceVariant));
    }
    static void rowMeta(View row, String meta) {
        TextView v = row.findViewById(R.id.adminRowMeta); v.setText(meta); v.setVisibility(View.VISIBLE);
    }
    static TextView rowBadge(View row, String label, Tone t) {
        ViewGroup group = row.findViewById(R.id.adminRowBadges); group.setVisibility(View.VISIBLE);
        return badge(group, label, t);
    }

    /** Đang tải / rỗng / lỗi theo cùng một kiểu; action null: không có nút. */
    static View state(ViewGroup parent, State kind, String message, @Nullable String action, @Nullable Runnable run) {
        View v = inflate(parent, R.layout.admin_state);
        v.findViewById(R.id.adminStateProgress).setVisibility(kind == State.LOADING ? View.VISIBLE : View.GONE);
        ImageView icon = v.findViewById(R.id.adminStateIcon);
        if (kind != State.LOADING) {
            icon.setVisibility(View.VISIBLE);
            icon.setImageResource(kind == State.ERROR ? R.drawable.ic_error_outline : R.drawable.ic_inbox);
            if (kind == State.ERROR) icon.setImageTintList(ColorStateList.valueOf(color(v.getContext(), androidx.appcompat.R.attr.colorError)));
        }
        ((TextView) v.findViewById(R.id.adminStateText)).setText(message);
        MaterialButton b = v.findViewById(R.id.adminStateAction);
        if (action != null && run != null) { b.setText(action); b.setVisibility(View.VISIBLE); b.setOnClickListener(w -> run.run()); }
        parent.addView(v); return v;
    }

    static MaterialButton button(ViewGroup parent, String label, Style style, @DrawableRes int icon, Runnable action) {
        int layout = style == Style.FILLED ? R.layout.admin_button_filled : style == Style.TONAL ? R.layout.admin_button_tonal
                : style == Style.OUTLINED ? R.layout.admin_button_outlined : R.layout.admin_button_text;
        MaterialButton v = inflate(parent, layout);
        v.setText(label); if (icon != 0) v.setIconResource(icon);
        v.setOnClickListener(w -> action.run());
        parent.addView(v); return v;
    }
    /** Nút nguy hiểm (xóa, khóa): viền và chữ màu lỗi, vẫn có chữ mô tả rõ. */
    static MaterialButton danger(ViewGroup parent, String label, @DrawableRes int icon, Runnable action) {
        MaterialButton b = button(parent, label, Style.OUTLINED, icon, action);
        int error = color(parent.getContext(), androidx.appcompat.R.attr.colorError);
        b.setTextColor(error); b.setIconTint(ColorStateList.valueOf(error)); b.setStrokeColor(ColorStateList.valueOf(error));
        return b;
    }
    /** Hàng ngang chia đều chỗ cho các nút/thẻ con (dùng weight). */
    static LinearLayout hrow(ViewGroup parent) {
        LinearLayout row = new LinearLayout(parent.getContext());
        row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }
    static void weight(View v, float weight, int marginStartDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        lp.setMarginStart(dp(v.getContext(), marginStartDp)); v.setLayoutParams(lp);
    }
    static void space(ViewGroup parent, int heightDp) {
        View v = new View(parent.getContext());
        parent.addView(v, new LinearLayout.LayoutParams(1, dp(parent.getContext(), heightDp)));
    }

    /** Phân trang dùng chung: Trang trước · "Trang x/y" · Trang sau; chỉ hiện khi có hơn một trang. */
    static void pager(ViewGroup parent, int offset, int shown, int total, int size, Runnable prev, Runnable next) {
        Context c = parent.getContext();
        int pages = Math.max(1, (total + size - 1) / size);
        if (pages <= 1) return;
        LinearLayout line = hrow(parent);
        line.setPadding(0, dp(c, 4), 0, dp(c, 8));
        MaterialButton p = button(line, c.getString(R.string.admin_page_prev), Style.TEXT, R.drawable.ic_chevron_left, prev);
        p.setEnabled(offset > 0);
        TextView where = text(line, c.getString(R.string.admin_page_of, offset / size + 1, pages), com.google.android.material.R.attr.textAppearanceBodyMedium);
        where.setGravity(Gravity.CENTER); weight(where, 1, 0);
        MaterialButton n = button(line, c.getString(R.string.admin_page_next), Style.TEXT, R.drawable.ic_chevron_right, next);
        n.setIconGravity(MaterialButton.ICON_GRAVITY_END); n.setEnabled(offset + shown < total);
    }
    /** Nội dung cần xem xét (tin, yêu cầu, đề xuất): khối có vạch trái, chữ thường, không chứa liên kết. */
    static TextView quote(ViewGroup parent, String value) {
        TextView v = text(parent, value, com.google.android.material.R.attr.textAppearanceBodyLarge);
        v.setBackgroundResource(R.drawable.bg_admin_quote);
        v.setPadding(dp(v.getContext(), 14), dp(v.getContext(), 10), dp(v.getContext(), 12), dp(v.getContext(), 10));
        v.setTextIsSelectable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(v.getContext(), 6); lp.bottomMargin = dp(v.getContext(), 8);
        v.setLayoutParams(lp);
        return v;
    }
    /** Dải thông báo có nền theo sắc thái; nội dung luôn là chữ đầy đủ. */
    static TextView notice(ViewGroup parent, String value, Tone t) {
        TextView v = text(parent, value);
        v.setBackgroundResource(R.drawable.bg_admin_diff); tone(v, t);
        v.setPadding(dp(v.getContext(), 12), dp(v.getContext(), 10), dp(v.getContext(), 12), dp(v.getContext(), 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(v.getContext(), 4); lp.bottomMargin = dp(v.getContext(), 8);
        v.setLayoutParams(lp);
        return v;
    }
    /** Thanh bước (CSV): "Bước 2/3 · Xem trước" và danh sách bước, bước hiện tại in đậm. */
    static void steps(ViewGroup parent, int current, String... labels) {
        Context c = parent.getContext();
        TextView head = text(parent, c.getString(R.string.admin_step_of, current, labels.length, labels[current - 1]),
                com.google.android.material.R.attr.textAppearanceLabelLarge);
        head.setTextColor(color(c, androidx.appcompat.R.attr.colorPrimary));
        LinearLayout line = hrow(parent);
        line.setPadding(0, dp(c, 6), 0, dp(c, 10));
        for (int i = 0; i < labels.length; i++) {
            TextView step = text(line, (i + 1) + ". " + labels[i], com.google.android.material.R.attr.textAppearanceBodySmall);
            boolean now = i == current - 1, done = i < current - 1;
            step.setTypeface(null, now ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            step.setTextColor(now ? color(c, com.google.android.material.R.attr.colorOnSurface)
                    : color(c, com.google.android.material.R.attr.colorOnSurfaceVariant));
            step.setContentDescription(labels[i] + ": " + c.getString(now ? R.string.admin_step_now : done ? R.string.admin_step_done : R.string.admin_step_next));
            step.setMaxLines(2);
            weight(step, 1, i == 0 ? 0 : 6);
        }
    }

    static TextInputLayout box(ViewGroup parent, String label, String value, Consumer<String> changed) {
        TextInputLayout box = inflate(parent, R.layout.admin_field);
        box.setHint(label);
        TextInputEditText edit = box.findViewById(R.id.adminFieldInput);
        edit.setText(value);
        edit.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) { }
            public void onTextChanged(CharSequence s,int start,int before,int count) {
                changed.accept(s.toString());
                if (box.getError() != null) { box.setError(null); box.setErrorEnabled(false); }
            }
            public void afterTextChanged(Editable e) { }
        });
        parent.addView(box); return box;
    }
    static TextInputEditText field(ViewGroup parent, String label, String value, Consumer<String> changed) {
        return box(parent, label, value, changed).findViewById(R.id.adminFieldInput);
    }
    static TextInputEditText input(TextInputLayout box) { return box.findViewById(R.id.adminFieldInput); }

    /** Nhóm chip chọn một giá trị; nhãn tiếng Việt, giá trị gửi server giữ nguyên. */
    static ChipGroup choices(ViewGroup parent, @Nullable String label, String[] values, String[] labels, String selected, Consumer<String> changed) {
        if (label != null) text(parent, label, com.google.android.material.R.attr.textAppearanceLabelLarge).setPadding(0, dp(parent.getContext(), 4), 0, 0);
        ChipGroup group = new ChipGroup(parent.getContext());
        group.setSingleSelection(true); group.setSelectionRequired(true); group.setSaveEnabled(false);
        // Chip đã có vùng chạm 48dp; khoảng dọc mặc định làm hai hàng chip cách nhau quá xa.
        group.setChipSpacingVertical(0); group.setChipSpacingHorizontal(dp(parent.getContext(), 8));
        for (int i = 0; i < values.length; i++) {
            Chip chip = inflate(group, R.layout.admin_chip);
            chip.setId(View.generateViewId()); chip.setText(labels[i]);
            String value = values[i];
            chip.setChecked(value.equals(selected));
            chip.setOnCheckedChangeListener((c, checked) -> { if (checked) changed.accept(value); });
            group.addView(chip);
        }
        parent.addView(group); return group;
    }

    static void info(ViewGroup parent, String label, String value) {
        View v = inflate(parent, R.layout.admin_info_row);
        ((TextView) v.findViewById(R.id.adminInfoLabel)).setText(label);
        ((TextView) v.findViewById(R.id.adminInfoValue)).setText(value);
        parent.addView(v);
    }

    /** Thời điểm ISO của server → giờ Việt Nam dd/MM/yyyy HH:mm; không đọc được thì giữ nguyên chuỗi. */
    static String time(String iso) {
        if (iso == null) return "—";
        try { return OffsetDateTime.parse(iso).atZoneSameInstant(VN).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")); }
        catch (RuntimeException ignored) { }
        try { return LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("dd/MM/yyyy")); }
        catch (RuntimeException ignored) { }
        return iso;
    }
}
