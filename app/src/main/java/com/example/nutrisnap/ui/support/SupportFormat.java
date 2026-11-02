package com.example.nutrisnap.ui.support;

import com.example.nutrisnap.utils.DateUtils;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/** Thời gian trong màn Hỗ trợ theo giờ Việt Nam. */
final class SupportFormat {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");

    private SupportFormat() { }

    static String time(String iso) {
        try {
            return OffsetDateTime.parse(iso).atZoneSameInstant(DateUtils.VN).format(TIME);
        } catch (DateTimeParseException e) {
            return iso;
        }
    }
}
