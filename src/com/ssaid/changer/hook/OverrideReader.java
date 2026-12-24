package com.ssaid.changer.hook;

import android.os.SystemClock;

import com.ssaid.changer.core.OverrideKeys;
import com.ssaid.changer.core.Overrides;
import com.ssaid.changer.core.SsaidIds;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import de.robv.android.xposed.XSharedPreferences;

final class OverrideReader {
    static final String SELF_PACKAGE = "com.ssaid.changer";
    private static final long CHECK_INTERVAL_MS = 100L;

    private final XSharedPreferences prefs;
    private final Map<String, String> cache = new HashMap<>();
    private long lastCheckMs;
    private long lastModified = -1L;
    private long lastSize = -1L;
    private boolean instantApplyEnabled = true;

    OverrideReader() {
        prefs = new XSharedPreferences(SELF_PACKAGE, Overrides.PREFS_OVERRIDES);
    }

    synchronized String overrideFor(int userId, String packageName) {
        try {
            if (packageName == null || SELF_PACKAGE.equals(packageName)) {
                return null;
            }
            refreshIfNeeded();
            if (!instantApplyEnabled) {
                return null;
            }
            String key = OverrideKeys.key(userId, packageName);
            if (cache.containsKey(key)) {
                return cache.get(key);
            }
            String value = prefs.getString(key, null);
            if (value == null && userId == 0) {
                value = prefs.getString(packageName, null);
            }
            String valid = SsaidIds.isValid(value) ? value : null;
            cache.put(key, valid);
            return valid;
        } catch (Throwable t) {
            return null;
        }
    }

    private void refreshIfNeeded() {
        long now = SystemClock.elapsedRealtime();
        if (lastCheckMs != 0 && now - lastCheckMs < CHECK_INTERVAL_MS) {
            return;
        }
        lastCheckMs = now;
        long modified = -1L;
        long size = -1L;
        try {
            File file = prefs.getFile();
            if (file != null) {
                modified = file.lastModified();
                size = file.length();
            }
        } catch (Throwable ignored) {

        }
        if (modified != lastModified || size != lastSize) {
            prefs.reload();
            cache.clear();
            lastModified = modified;
            lastSize = size;
            instantApplyEnabled = readInstantApplyEnabled();
        }
    }

    private boolean readInstantApplyEnabled() {
        try {
            return !"false".equals(prefs.getString(
                    Overrides.KEY_INSTANT_APPLY_ENABLED, null));
        } catch (Throwable t) {
            return true;
        }
    }
}
