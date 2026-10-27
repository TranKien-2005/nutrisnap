package com.example.nutrisnap.data.remote.admin;

import java.util.concurrent.CopyOnWriteArrayList;

/** Chỉ giữ trong RAM, không ghi vai trò/PII/preview vào Bundle hay SharedPreferences. */
public final class AdminMemory {
    private AdminMemory() { }
    private static final CopyOnWriteArrayList<Runnable> cleaners = new CopyOnWriteArrayList<>();
    private static volatile long epoch;
    public static long lastInteraction;
    public static boolean loginVerified;
    public static long epoch() { return epoch; }
    public static void register(Runnable r) { cleaners.add(r); }
    public static void remove(Runnable r) { cleaners.remove(r); }
    public static synchronized void clear() {
        epoch++;
        lastInteraction = 0;
        loginVerified = false;
        for (Runnable cleaner : cleaners) cleaner.run();
    }
}
