package com.ssaid.changer.hook;

import android.os.SystemClock;

import com.ssaid.changer.core.OverrideKeys;
import com.ssaid.changer.core.Overrides;
import com.ssaid.changer.core.SsaidIds;

import java.io.File;

import de.robv.android.xposed.XSharedPreferences;
import de.robv.android.xposed.XposedBridge;

final class OverrideReader {
    static final String SELF_PACKAGE = "com.ssaid.changer";
    private static final long REFRESH_INTERVAL_MS = 150L;
    private static final long DIAGNOSTIC_INTERVAL_MS = 1000L;

    private XSharedPreferences prefs;
    private long lastRefreshMs;
    private long lastDiagnosticMs;
    private String lastDiagnostic;

    synchronized String overrideFor(int userId, String packageName) {
        try {
            if (packageName == null || SELF_PACKAGE.equals(packageName)) {
                return null;
            }
            XSharedPreferences current = refreshIfNeeded();
            boolean enabled = !"false".equals(current.getString(
                    Overrides.KEY_INSTANT_APPLY_ENABLED, null));
            String valid = null;
            if (enabled) {
                String value = current.getString(
                        OverrideKeys.key(userId, packageName), null);
                if (value == null && userId == 0) {
                    value = current.getString(packageName, null);
                }
                valid = SsaidIds.isValid(value) ? value : null;
            }
            logDiagnostic(current, enabled, packageName, valid);
            return valid;
        } catch (Throwable t) {
            return null;
        }
    }

    private XSharedPreferences refreshIfNeeded() {
        long now = SystemClock.elapsedRealtime();
        if (prefs == null || lastRefreshMs == 0
                || now - lastRefreshMs >= REFRESH_INTERVAL_MS) {
            prefs = new XSharedPreferences(
                    SELF_PACKAGE, Overrides.PREFS_OVERRIDES);
            lastRefreshMs = now;
        }
        return prefs;
    }

    private void logDiagnostic(XSharedPreferences current, boolean enabled,
            String packageName, String valid) {
        try {
            String path = "null";
            boolean canRead = false;
            long modified = -1L;
            long size = -1L;
            File file = current.getFile();
            if (file != null) {
                path = file.getAbsolutePath();
                canRead = file.canRead();
                modified = file.lastModified();
                size = file.length();
            }
            String result = valid == null
                    ? "miss" : "hit " + valid.substring(0, 4);
            String diagnostic = "overrides prefs path=" + path
                    + " canRead=" + canRead
                    + " mtime=" + modified
                    + " size=" + size
                    + " enabled=" + enabled
                    + " package=" + packageName
                    + " " + result;
            long now = SystemClock.elapsedRealtime();
            if (!diagnostic.equals(lastDiagnostic)
                    && now - lastDiagnosticMs >= DIAGNOSTIC_INTERVAL_MS) {
                lastDiagnostic = diagnostic;
                lastDiagnosticMs = now;
                XposedBridge.log(HookEntry.TAG + ": " + diagnostic);
            }
        } catch (Throwable ignored) {

        }
    }
}
