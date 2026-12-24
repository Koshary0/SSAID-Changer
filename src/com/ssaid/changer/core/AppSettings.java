package com.ssaid.changer.core;

import android.content.Context;
import android.content.SharedPreferences;

public final class AppSettings {
    private static final String PREFS = "settings";
    private static final String KEY_THEME = "theme_mode";
    private static final String KEY_LANGUAGE = "language";
    private static final String KEY_INSTANT_APPLY = "instant_apply";
    private static final String KEY_CLEAR_DATA_DEFAULT =
            "clear_data_default";
    private static final String KEY_FORCE_STOP_DEFAULT =
            "force_stop_default";
    private static final String KEY_HAPTICS = "haptics";
    private static final String KEY_FAVORITES = "favorites";
    private static final String KEY_HISTORY = "change_history";
    private static final String KEY_SORT_BY_STATUS =
            "sort_by_status";
    private static final String KEY_DATA_CHANGED_PENDING =
            "data_changed_pending";

    private final Context context;
    private final SharedPreferences prefs;
    private final SharedPreferences overrides;

    public AppSettings(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = this.context
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        this.overrides = Overrides.openOverrides(this.context);
    }

    public String theme() {
        return SettingsLogic.normalizeTheme(
                prefs.getString(KEY_THEME, SettingsLogic.THEME_SYSTEM));
    }

    public void setTheme(String theme) {
        prefs.edit().putString(KEY_THEME,
                SettingsLogic.normalizeTheme(theme)).apply();
    }

    public String language() {
        return SettingsLogic.normalizeLanguage(prefs.getString(
                KEY_LANGUAGE, SettingsLogic.LANGUAGE_ENGLISH));
    }

    public void setLanguage(String language) {
        prefs.edit().putString(KEY_LANGUAGE,
                SettingsLogic.normalizeLanguage(language)).apply();
    }

    public boolean instantApplyEnabled() {
        return prefs.getBoolean(KEY_INSTANT_APPLY, true);
    }

    public void setInstantApplyEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_INSTANT_APPLY, enabled).commit();
        Overrides.publishInstantApplyEnabledSync(
                context, prefs, overrides);
    }

    public boolean clearDataDefault() {
        return prefs.getBoolean(KEY_CLEAR_DATA_DEFAULT, false);
    }

    public void setClearDataDefault(boolean enabled) {
        prefs.edit().putBoolean(KEY_CLEAR_DATA_DEFAULT, enabled).apply();
    }

    public boolean forceStopDefault() {
        return prefs.getBoolean(KEY_FORCE_STOP_DEFAULT, true);
    }

    public void setForceStopDefault(boolean enabled) {
        prefs.edit().putBoolean(KEY_FORCE_STOP_DEFAULT, enabled).apply();
    }

    public boolean hapticsEnabled() {
        return prefs.getBoolean(KEY_HAPTICS, true);
    }

    public void setHapticsEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_HAPTICS, enabled).apply();
    }

    public java.util.Set<String> favorites() {
        String stored = prefs.getString(KEY_FAVORITES, "");
        java.util.Set<String> favorites =
                AppLibraryLogic.parseFavorites(stored);
        String migrated = AppLibraryLogic.encodeFavorites(favorites);
        if (stored != null && !stored.isEmpty()
                && !migrated.equals(stored)) {
            prefs.edit().putString(KEY_FAVORITES, migrated).apply();
        }
        return favorites;
    }

    public boolean toggleFavorite(int userId, String packageName) {
        java.util.Set<String> favorites = favorites();
        boolean favorite = AppLibraryLogic.toggleFavorite(
                favorites, userId, packageName);
        prefs.edit().putString(KEY_FAVORITES,
                AppLibraryLogic.encodeFavorites(favorites)).apply();
        return favorite;
    }

    public java.util.List<AppLibraryLogic.HistoryEntry> history() {
        return AppLibraryLogic.parseHistory(
                prefs.getString(KEY_HISTORY, ""));
    }

    public void recordHistory(int userId, String packageName,
                              String label, String oldId, String newId,
                              boolean restore) {
        String stored = AppLibraryLogic.appendHistory(
                prefs.getString(KEY_HISTORY, ""),
                System.currentTimeMillis(), userId, packageName, label,
                oldId, newId, restore);
        prefs.edit().putString(KEY_HISTORY, stored).apply();
    }

    public void clearHistory() {
        prefs.edit().remove(KEY_HISTORY).apply();
    }

    public boolean sortByStatus() {
        return prefs.getBoolean(KEY_SORT_BY_STATUS, false);
    }

    public void setSortByStatus(boolean enabled) {
        prefs.edit().putBoolean(KEY_SORT_BY_STATUS, enabled).apply();
    }

    public void markDataChangedPending() {
        prefs.edit().putBoolean(KEY_DATA_CHANGED_PENDING, true)
                .commit();
    }

    public boolean consumeDataChangedPending() {
        if (!prefs.getBoolean(KEY_DATA_CHANGED_PENDING, false)) {
            return false;
        }
        prefs.edit().remove(KEY_DATA_CHANGED_PENDING).commit();
        return true;
    }
}
