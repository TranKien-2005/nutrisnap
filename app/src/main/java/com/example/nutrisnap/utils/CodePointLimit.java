package com.example.nutrisnap.utils;

/** Python đếm Unicode code point; Java length() đếm UTF-16. */
public final class CodePointLimit {
    private CodePointLimit() { }
    public static String fit(String source,String destination,int start,int end,int max) {
        String kept=destination.substring(0,start)+destination.substring(end);
        int room=Math.max(0,max-kept.codePointCount(0,kept.length()));
        int count=source.codePointCount(0,source.length());
        return count<=room?source:source.substring(0,source.offsetByCodePoints(0,room));
    }
}
