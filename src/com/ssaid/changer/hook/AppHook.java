package com.ssaid.changer.hook;

import android.content.ContentResolver;
import android.content.Context;
import android.os.Process;
import android.os.SystemClock;
import android.provider.Settings;

import com.ssaid.changer.core.HookCandidateLogic;
import com.ssaid.changer.core.OverrideKeys;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

final class AppHook {
    private static final java.util.Set<String> HOOKED_PACKAGES =
            java.util.Collections.newSetFromMap(
                    new ConcurrentHashMap<>());
    private static final Map<String, LinkedHashSet<String>>
            CANDIDATES_BY_PACKAGE = new ConcurrentHashMap<>();
    private static final long LOG_INTERVAL_MS = 60000L;
    private static volatile long lastLogMs;
    private static volatile int suppressedErrors;

    private static volatile boolean hookInstalled;

    private AppHook() {}

    static boolean install(final String pkg) {
        synchronized (AppHook.class) {
            if (hookInstalled) {
                HOOKED_PACKAGES.add(pkg);
                return true;
            }
        }
        try {
            final OverrideReader overrides = new OverrideReader();
            XC_MethodHook hook = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        if (param.hasThrowable()) {
                            return;
                        }
                        if (param.args == null || param.args.length < 2) {
                            return;
                        }
                        if (!Settings.Secure.ANDROID_ID.equals(param.args[1])) {
                            return;
                        }
                        int userId = OverrideKeys.userIdFromUid(
                                Process.myUid());
                        if (param.args.length >= 3
                                && param.args[2] instanceof Integer) {
                            int argUserId = (Integer) param.args[2];
                            if (argUserId >= 0) {
                                userId = argUserId;
                            }
                        }
                        java.util.Set<String> identified =
                                new LinkedHashSet<>(HOOKED_PACKAGES);
                        java.util.Set<String> candidates =
                                new LinkedHashSet<>();
                        for (String hooked : identified) {
                            candidates.addAll(
                                    candidatePackages(hooked));
                        }
                        for (String candidate : HookCandidateLogic
                                .order(identified, candidates)) {
                            String override = overrides.overrideFor(
                                    userId, candidate);
                            if (override != null) {
                                param.setResult(override);
                                break;
                            }
                        }
                    } catch (Throwable t) {
                        logHookError(t);
                    }
                }
            };
            int hooked = 0;
            try {
                XposedHelpers.findAndHookMethod(Settings.Secure.class, "getString",
                        ContentResolver.class, String.class, hook);
                hooked++;
            } catch (Throwable t) {
                XposedBridge.log(HookEntry.TAG + ": getString hook failed: " + t);
            }
            try {
                XposedHelpers.findAndHookMethod(Settings.Secure.class,
                        "getStringForUser",
                        ContentResolver.class, String.class, int.class, hook);
                hooked++;
            } catch (Throwable ignored) {

            }
            if (hooked == 0) {
                return false;
            }
            synchronized (AppHook.class) {
                hookInstalled = true;
                HOOKED_PACKAGES.add(pkg);
            }
            return true;
        } catch (Throwable t) {
            try {
                XposedBridge.log(HookEntry.TAG + ": app hook setup failed: " + t);
            } catch (Throwable ignored) {

            }
            return false;
        }
    }

    private static LinkedHashSet<String> candidatePackages(String pkg) {
        LinkedHashSet<String> cached = CANDIDATES_BY_PACKAGE.get(pkg);
        if (cached != null) {
            return cached;
        }
        boolean resolved = false;
        java.util.List<String> uidPackages = new java.util.ArrayList<>();
        try {
            Object app = Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
            if (app instanceof Context) {
                Context context = (Context) app;
                String[] pkgs = context.getPackageManager()
                        .getPackagesForUid(Process.myUid());
                if (pkgs != null) {
                    for (String candidate : pkgs) {
                        if (candidate != null) {
                            uidPackages.add(candidate);
                        }
                    }
                    resolved = true;
                }
            }
        } catch (Throwable ignored) {

        }
        LinkedHashSet<String> candidates = HookCandidateLogic
                .candidateSet(pkg, uidPackages);
        if (resolved) {
            LinkedHashSet<String> existing =
                    CANDIDATES_BY_PACKAGE.putIfAbsent(pkg, candidates);
            if (existing != null) {
                return existing;
            }
        }
        return candidates;
    }

    private static void logHookError(Throwable t) {
        long now = SystemClock.elapsedRealtime();
        synchronized (AppHook.class) {
            if (lastLogMs != 0 && now - lastLogMs < LOG_INTERVAL_MS) {
                suppressedErrors++;
                return;
            }
            int suppressed = suppressedErrors;
            suppressedErrors = 0;
            lastLogMs = now;
            try {
                XposedBridge.log(HookEntry.TAG + ": app hook error"
                        + (suppressed > 0
                                ? " (" + suppressed
                                        + " similar suppressed)"
                                : "")
                        + ": " + t);
            } catch (Throwable ignored) {

            }
        }
    }
}
