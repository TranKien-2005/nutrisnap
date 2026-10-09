package com.example.nutrisnap.utils;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Kiểm tra đầu vào ngay trên app (phản hồi nhanh, không tốn lượt gọi server).
 * Quy tắc mật khẩu khớp với Supabase và backend (app/core/validators.py): BR01.
 * Không phụ thuộc Android nên chạy được trong unit test JUnit thường.
 */
public final class Validators {

    public static final int PASSWORD_MIN = 8;
    public static final int PASSWORD_MAX = 72;
    private static final String SPECIAL = "!@#$%^&*()_+-=[]{};'\\:\"|<>?,./`~";
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private Validators() { }

    public static boolean isValidEmail(String email) {
        return email != null && email.trim().length() <= 254 && EMAIL.matcher(email.trim()).matches();
    }

    /** Danh sách điều kiện mật khẩu chưa đạt; rỗng nghĩa là hợp lệ. */
    public static List<String> passwordProblems(String pw) {
        List<String> problems = new ArrayList<>();
        if (pw == null) pw = "";
        if (pw.length() < PASSWORD_MIN) problems.add("tối thiểu " + PASSWORD_MIN + " ký tự");
        if (pw.length() > PASSWORD_MAX) problems.add("tối đa " + PASSWORD_MAX + " ký tự");
        boolean lower = false, upper = false, digit = false, special = false;
        for (char c : pw.toCharArray()) {
            if (Character.isLowerCase(c)) lower = true;
            else if (Character.isUpperCase(c)) upper = true;
            else if (Character.isDigit(c)) digit = true;
            if (SPECIAL.indexOf(c) >= 0) special = true;
        }
        if (!lower) problems.add("chữ thường");
        if (!upper) problems.add("chữ hoa");
        if (!digit) problems.add("chữ số");
        if (!special) problems.add("ký tự đặc biệt (! @ # $...)");
        return problems;
    }

    /** Thông báo lỗi mật khẩu tiếng Việt, null nếu hợp lệ. */
    public static String passwordError(String pw) {
        List<String> p = passwordProblems(pw);
        return p.isEmpty() ? null : "Mật khẩu cần có: " + String.join(", ", p);
    }

    /** Đọc số từ ô nhập (chấp nhận dấu phẩy kiểu Việt Nam), null nếu trống / sai. */
    public static Double parseNumber(String text) {
        if (text == null) return null;
        String t = text.trim().replace(',', '.');
        if (t.isEmpty()) return null;
        try {
            return Double.parseDouble(t);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
