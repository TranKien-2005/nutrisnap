package com.example.nutrisnap.utils;

import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StyleSpan;

import androidx.annotation.NonNull;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hiển thị câu trả lời của AI: **đậm** và gạch đầu dòng "* " thành chữ đậm, dấu chấm tròn.
 * Chỉ chạy trên văn bản thuần: không Html, không link, không ảnh.
 */
public final class ChatText {

    private static final Pattern BOLD = Pattern.compile("\\*\\*(.+?)\\*\\*");
    private static final Pattern BULLET = Pattern.compile("(?m)^\\s*[*-]\\s+");

    private ChatText() { }

    /** Thay gạch đầu dòng bằng "• "; phần còn lại giữ nguyên. Tách riêng để test JVM được. */
    @NonNull
    public static String bullets(@NonNull String text) {
        return BULLET.matcher(text).replaceAll("• ");
    }

    @NonNull
    public static CharSequence format(@NonNull String text) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        Matcher m = BOLD.matcher(bullets(text));
        String source = bullets(text);
        int last = 0;
        while (m.find()) {
            out.append(source, last, m.start());
            int start = out.length();
            out.append(m.group(1));
            out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            last = m.end();
        }
        out.append(source, last, source.length());
        return out;
    }
}
