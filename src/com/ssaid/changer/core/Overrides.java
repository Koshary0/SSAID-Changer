package com.ssaid.changer.core;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Overrides {
    public static final String PREFS_OVERRIDES = "overrides";
    public static final String KEY_INSTANT_APPLY_ENABLED =
            "__instant_apply_enabled";
    private static final String PREFS_BACKUPS = "backups";
    private static final String PREFS_SETTINGS = "settings";
    private static final String KEY_INSTANT_APPLY = "instant_apply";
    private static final Object PUBLISH_LOCK = new Object();

    private final Context context;
    private final SharedPreferences overrides;
    private final SharedPreferences backups;
    private final SharedPreferences settings;

    public Overrides(Context context) {
        this.context = context.getApplicationContext();
        this.overrides = openOverrides(this.context);
        this.backups = this.context.getSharedPreferences(
                PREFS_BACKUPS, Context.MODE_PRIVATE);
        this.settings = this.context.getSharedPreferences(
                PREFS_SETTINGS, Context.MODE_PRIVATE);
        migrateLegacyKeys(overrides);
        migrateLegacyKeys(backups);
        publishInstantApplyEnabledAsync(
                this.context, settings, overrides);
    }

    static SharedPreferences openOverrides(Context context) {
        try {
            return context.getSharedPreferences(
                    PREFS_OVERRIDES, Context.MODE_WORLD_READABLE);
        } catch (SecurityException e) {
            return context.getSharedPreferences(
                    PREFS_OVERRIDES, Context.MODE_PRIVATE);
        }
    }

    private static void migrateLegacyKeys(SharedPreferences prefs) {
        Map<String, ?> stored = prefs.getAll();
        boolean hasLegacy = false;
        for (String key : stored.keySet()) {
            if (!OverrideKeys.isUserKey(key)
                    && !KEY_INSTANT_APPLY_ENABLED.equals(key)) {
                hasLegacy = true;
                break;
            }
        }
        if (!hasLegacy) {
            return;
        }
        Map<String, Object> migrated = OverrideKeys.migratedEntries(stored);
        SharedPreferences.Editor editor = prefs.edit();
        for (String key : stored.keySet()) {
            if (!OverrideKeys.isUserKey(key)
                    && !KEY_INSTANT_APPLY_ENABLED.equals(key)) {
                editor.remove(key);
            }
        }
        for (Map.Entry<String, Object> entry : migrated.entrySet()) {
            if (entry.getValue() instanceof String
                    && !OverrideKeys.key(0, KEY_INSTANT_APPLY_ENABLED)
                            .equals(entry.getKey())
                    && !stored.containsKey(entry.getKey())) {
                editor.putString(entry.getKey(),
                        (String) entry.getValue());
            }
        }
        editor.commit();
    }

    public String overrideValue(int userId, String packageName) {
        String value = overrides.getString(
                OverrideKeys.key(userId, packageName), null);
        if (value == null && userId == 0) {
            value = overrides.getString(packageName, null);
        }
        return value;
    }

    public int overrideCount() {
        return overridesSnapshot().size();
    }

    public int clearAllOverrides() {
        int cleared = overrideCount();
        if (cleared == 0) {
            return 0;
        }
        SharedPreferences.Editor editor = overrides.edit().clear();
        editor.putString(KEY_INSTANT_APPLY_ENABLED,
                Boolean.toString(instantApplyEnabled()));
        boolean written = editor.commit();
        return written ? cleared : -1;
    }

    public boolean hasOverride(int userId, String packageName) {
        return overrides.contains(OverrideKeys.key(userId, packageName))
                || (userId == 0 && overrides.contains(packageName));
    }

    public boolean setOverride(int userId, String packageName,
                               String ssaidOrNull) {
        SharedPreferences.Editor editor = overrides.edit();
        String key = OverrideKeys.key(userId, packageName);
        if (ssaidOrNull == null) {
            editor.remove(key);
        } else {
            editor.putString(key, ssaidOrNull);
        }
        if (userId == 0) {
            editor.remove(packageName);
        }
        boolean written = editor.commit();
        return written;
    }

    public boolean setOverridesBatch(
            java.util.Map<String, String> valuesByUserPackage) {
        SharedPreferences.Editor editor = overrides.edit();
        for (java.util.Map.Entry<String, String> entry
                : valuesByUserPackage.entrySet()) {
            String key = entry.getKey();
            if (entry.getValue() == null) {
                editor.remove(key);
            } else {
                editor.putString(key, entry.getValue());
            }
            if (key.startsWith("u0:")) {
                editor.remove(key.substring(3));
            }
        }
        boolean written = editor.commit();
        return written;
    }

    public void rememberOriginalsBatch(
            java.util.Map<String, String> valuesByUserPackage) {
        SharedPreferences.Editor editor = backups.edit();
        boolean changed = false;
        for (java.util.Map.Entry<String, String> entry
                : valuesByUserPackage.entrySet()) {
            String key = entry.getKey();
            if (entry.getValue() != null && !backups.contains(key)
                    && !(key.startsWith("u0:")
                            && backups.contains(key.substring(3)))) {
                editor.putString(key, entry.getValue());
                changed = true;
            }
        }
        if (changed) {
            editor.commit();
        }
    }

    public void rememberOriginal(int userId, String packageName,
                                 String ssaid) {
        String key = OverrideKeys.key(userId, packageName);
        if (ssaid != null && !backups.contains(key)
                && !(userId == 0 && backups.contains(packageName))) {
            backups.edit().putString(key, ssaid).commit();
        }
    }

    public String original(int userId, String packageName) {
        String value = backups.getString(
                OverrideKeys.key(userId, packageName), null);
        if (value == null && userId == 0) {
            value = backups.getString(packageName, null);
        }
        return value;
    }

    public boolean instantApplyEnabled() {
        return settings.getBoolean(KEY_INSTANT_APPLY, true);
    }

    public void setInstantApplyEnabled(boolean enabled) {
        settings.edit().putBoolean(KEY_INSTANT_APPLY, enabled).commit();
        publishInstantApplyEnabled(context, settings, overrides);
    }

    static void publishInstantApplyEnabledSync(
            Context context, SharedPreferences settings,
            SharedPreferences overrides) {
        publishInstantApplyEnabled(context, settings, overrides);
    }

    static void publishInstantApplyEnabledAsync(
            final Context context,
            final SharedPreferences settings,
            final SharedPreferences overrides) {
        new Thread(() -> publishInstantApplyEnabled(
                context, settings, overrides),
                "instant-apply-publish").start();
    }

    private static void publishInstantApplyEnabled(
            Context context, SharedPreferences settings,
            SharedPreferences overrides) {
        synchronized (PUBLISH_LOCK) {
            try {
                String value = Boolean.toString(settings.getBoolean(
                        KEY_INSTANT_APPLY, true));
                if (!value.equals(overrides.getString(
                        KEY_INSTANT_APPLY_ENABLED, null))
                        && overrides.edit()
                                .putString(KEY_INSTANT_APPLY_ENABLED,
                                        value)
                                .commit()) {
                }
            } catch (Throwable ignored) {

            }
        }
    }

    public Map<String, String> overridesSnapshot() {
        return snapshot(overrides);
    }

    public Map<String, String> originalsSnapshot() {
        return snapshot(backups);
    }

    private static Map<String, String> snapshot(
            SharedPreferences prefs) {
        Map<String, String> result = new LinkedHashMap<>();
        for (boolean userKeys : new boolean[]{true, false}) {
            for (Map.Entry<String, ?> entry
                    : prefs.getAll().entrySet()) {
                if (KEY_INSTANT_APPLY_ENABLED.equals(entry.getKey())
                        || OverrideKeys.isUserKey(entry.getKey())
                                != userKeys
                        || !(entry.getValue() instanceof String)) {
                    continue;
                }
                String key = userKeys ? entry.getKey()
                        : OverrideKeys.key(0, entry.getKey());
                if (!result.containsKey(key)) {
                    result.put(key, (String) entry.getValue());
                }
            }
        }
        return result;
    }

    public int clearOverridesForUser(int userId) {
        SharedPreferences.Editor editor = overrides.edit();
        int cleared = 0;
        String prefix = "u" + userId + ":";
        for (String key : overrides.getAll().keySet()) {
            if (key.startsWith(prefix)
                    || (userId == 0
                            && !OverrideKeys.isUserKey(key)
                            && !KEY_INSTANT_APPLY_ENABLED.equals(key))) {
                editor.remove(key);
                cleared++;
            }
        }
        if (cleared == 0) {
            return 0;
        }
        boolean written = editor.commit();
        return written ? cleared : -1;
    }

    public String applyImported(List<TransferLogic.Entry> entries) {
        SharedPreferences.Editor originalsEditor = backups.edit();
        boolean hasOriginals = false;
        for (TransferLogic.Entry entry : entries) {
            if (TransferLogic.SELF_PACKAGE.equals(
                    entry.packageName)) {
                continue;
            }
            String key = OverrideKeys.key(
                    entry.userId, entry.packageName);
            if (entry.original != null) {
                originalsEditor.putString(key, entry.original);
            } else {
                originalsEditor.remove(key);
                if (entry.userId == 0) {
                    originalsEditor.remove(entry.packageName);
                }
            }
            hasOriginals = true;
        }
        if (hasOriginals && !originalsEditor.commit()) {
            return "originals";
        }
        SharedPreferences.Editor overridesEditor = overrides.edit();
        for (TransferLogic.Entry entry : entries) {
            if (TransferLogic.SELF_PACKAGE.equals(
                    entry.packageName)) {
                continue;
            }
            overridesEditor.putString(OverrideKeys.key(
                    entry.userId, entry.packageName), entry.override);
            if (entry.userId == 0) {
                overridesEditor.remove(entry.packageName);
            }
        }
        boolean written = overridesEditor.commit();
        return written ? null : "overrides";
    }
}
