package com.ssaid.changer.core;

public final class SettingsLogic {
    public static final String THEME_SYSTEM = "system";
    public static final String THEME_LIGHT = "light";
    public static final String THEME_DARK = "dark";
    public static final String THEME_DYNAMIC = "dynamic";

    public static final String LANGUAGE_SYSTEM = "system";
    public static final String LANGUAGE_ENGLISH = "en";
    public static final String LANGUAGE_ARABIC = "ar";

    public static final int INSTANT_INACTIVE = 0;
    public static final int INSTANT_UNCONFIRMED = 1;
    public static final int INSTANT_CONFIRMED = 2;

    public static final int FILTER_ALL = 0;
    public static final int FILTER_WITH_ID = 1;
    public static final int FILTER_NO_ID = 2;
    public static final int FILTER_FAVORITES = 3;
    public static final int FILTER_APPS = FILTER_ALL;

    private SettingsLogic() {}

    public static int clampScroll(int scrollY, int contentHeight,
                                  int viewportHeight) {
        int max = Math.max(0, contentHeight - viewportHeight);
        if (scrollY < 0) {
            return 0;
        }
        return Math.min(scrollY, max);
    }

    public static int classifyInstantApply(boolean moduleLoaded,
                                           boolean hookConfirmed) {
        if (!moduleLoaded) {
            return INSTANT_INACTIVE;
        }
        return hookConfirmed ? INSTANT_CONFIRMED : INSTANT_UNCONFIRMED;
    }

    public static final int DIAGNOSTIC_INACTIVE = 0;
    public static final int DIAGNOSTIC_UNCONFIRMED = 1;
    public static final int DIAGNOSTIC_CONFIRMED = 2;
    public static final int DIAGNOSTIC_SWITCH_OFF = 3;

    public static int instantDiagnosticKind(boolean moduleLoaded,
                                            boolean hookConfirmed,
                                            boolean enabled) {
        if (!enabled) {
            return DIAGNOSTIC_SWITCH_OFF;
        }
        int state = classifyInstantApply(moduleLoaded, hookConfirmed);
        if (state == INSTANT_CONFIRMED) {
            return DIAGNOSTIC_CONFIRMED;
        }
        if (state == INSTANT_UNCONFIRMED) {
            return DIAGNOSTIC_UNCONFIRMED;
        }
        return DIAGNOSTIC_INACTIVE;
    }

    public static final class HookSignal {
        public final int hookedCount;
        public final int pid;
        public final long startTicks;
        public final boolean cloneFailed;
        public final boolean legacy;

        HookSignal(int hookedCount, int pid, long startTicks,
                   boolean cloneFailed, boolean legacy) {
            this.hookedCount = hookedCount;
            this.pid = pid;
            this.startTicks = startTicks;
            this.cloneFailed = cloneFailed;
            this.legacy = legacy;
        }

        public boolean candidate() {
            return hookedCount > 0 && !cloneFailed;
        }

        public boolean hasSessionToken() {
            return !legacy && pid > 0 && startTicks > 0;
        }
    }

    public static String formatHookSignal(int hookedCount, int pid,
                                          long startTicks,
                                          boolean cloneFailed) {
        StringBuilder out = new StringBuilder();
        out.append(Math.max(0, hookedCount)).append(':')
                .append(Math.max(0, pid)).append(':')
                .append(Math.max(0L, startTicks));
        if (cloneFailed) {
            out.append(":clone-failed");
        }
        return out.toString();
    }

    public static HookSignal parseHookSignal(String value) {
        if (value == null) {
            return new HookSignal(0, 0, 0L, false, false);
        }
        String[] parts = value.trim().split(":", -1);
        try {
            int count = Integer.parseInt(parts[0].trim());
            if (parts.length == 1) {
                return new HookSignal(count, 0, 0L, false, true);
            }
            if (parts.length == 3 || parts.length == 4) {
                int pid = Integer.parseInt(parts[1].trim());
                long start = Long.parseLong(parts[2].trim());
                boolean cloneFailed = parts.length == 4
                        && "clone-failed".equals(parts[3].trim());
                if (parts.length == 4 && !cloneFailed) {
                    return new HookSignal(0, 0, 0L, false, false);
                }
                return new HookSignal(count, pid, start,
                        cloneFailed, false);
            }
        } catch (NumberFormatException ignored) {

        }
        return new HookSignal(0, 0, 0L, false, false);
    }

    public static boolean hookConfirmedFromProperty(String value) {
        return parseHookSignal(value).candidate();
    }

    public static long procStatStartTicks(String stat) {
        if (stat == null) {
            return -1L;
        }
        int close = stat.lastIndexOf(')');
        if (close < 0 || close + 2 >= stat.length()) {
            return -1L;
        }
        String[] fields = stat.substring(close + 2).trim()
                .split("\\s+");
        if (fields.length < 20) {
            return -1L;
        }
        try {
            return Long.parseLong(fields[19]);
        } catch (NumberFormatException ignored) {
            return -1L;
        }
    }

    public static boolean hookSessionMatches(HookSignal signal,
                                             String procStat) {
        return signal != null && signal.hasSessionToken()
                && procStatStartTicks(procStat)
                        == signal.startTicks;
    }

    public static int normalizeFilterMode(int saved) {
        if (saved >= FILTER_ALL && saved <= FILTER_FAVORITES) {
            return saved;
        }
        if (saved == 4) {
            return FILTER_FAVORITES;
        }
        return FILTER_ALL;
    }

    public static boolean matchesFilter(int mode, boolean hasEntry,
                                        boolean favorite) {
        if (mode == FILTER_WITH_ID) {
            return hasEntry;
        }
        if (mode == FILTER_NO_ID) {
            return !hasEntry;
        }
        if (mode == FILTER_FAVORITES) {
            return favorite;
        }
        return true;
    }

    public static String instantStatusName(int state) {
        if (state == INSTANT_CONFIRMED) {
            return "confirmed";
        }
        if (state == INSTANT_UNCONFIRMED) {
            return "unconfirmed";
        }
        return "inactive";
    }

    public static String normalizeTheme(String value) {
        if (THEME_LIGHT.equals(value) || THEME_DARK.equals(value)
                || THEME_DYNAMIC.equals(value)) {
            return value;
        }
        return THEME_SYSTEM;
    }

    public static String normalizeLanguage(String value) {
        if (LANGUAGE_ENGLISH.equals(value)
                || LANGUAGE_ARABIC.equals(value)) {
            return value;
        }
        return LANGUAGE_SYSTEM;
    }

    public static String localeTag(String language) {
        String normalized = normalizeLanguage(language);
        return LANGUAGE_SYSTEM.equals(normalized) ? null : normalized;
    }

    public static boolean isRtlLanguage(String language) {
        return LANGUAGE_ARABIC.equals(normalizeLanguage(language));
    }

    public static boolean useNightMode(String theme, boolean systemNight) {
        String normalized = normalizeTheme(theme);
        if (THEME_DARK.equals(normalized)) {
            return true;
        }
        if (THEME_LIGHT.equals(normalized)) {
            return false;
        }
        return systemNight;
    }

    public static int indexOfTheme(String theme) {
        String normalized = normalizeTheme(theme);
        if (THEME_LIGHT.equals(normalized)) {
            return 1;
        }
        if (THEME_DARK.equals(normalized)) {
            return 2;
        }
        if (THEME_DYNAMIC.equals(normalized)) {
            return 3;
        }
        return 0;
    }

    public static String themeAtIndex(int index) {
        if (index == 1) {
            return THEME_LIGHT;
        }
        if (index == 2) {
            return THEME_DARK;
        }
        if (index == 3) {
            return THEME_DYNAMIC;
        }
        return THEME_SYSTEM;
    }

    public static boolean dynamicThemeSupported(int sdkInt) {
        return sdkInt >= 31;
    }

    public static String[][] dynamicColorRoles(boolean night) {
        return dynamicColorRoles(night, false);
    }

    public static String[][] dynamicColorRoles(boolean night,
                                               boolean inverted) {
        String[][] roles = night ? new String[][]{
                {"primary", "system_accent1_200"},
                {"on_primary", "system_accent1_800"},
                {"primary_container", "system_accent1_700"},
                {"on_primary_container", "system_accent1_100"},
                {"accent_solid", "system_accent1_300"},
                {"on_accent_solid", "system_accent1_900"},
                {"secondary", "system_accent2_200"},
                {"on_secondary", "system_accent2_800"},
                {"secondary_container", "system_accent2_700"},
                {"on_secondary_container", "system_accent2_100"},
                {"tertiary", "system_accent3_200"},
                {"on_tertiary", "system_accent3_800"},
                {"tertiary_container", "system_accent3_700"},
                {"on_tertiary_container", "system_accent3_100"},
                {"surface", "system_neutral1_900"},
                {"on_surface", "system_neutral1_100"},
                {"on_surface_variant", "system_neutral2_200"},
                {"surface_container_low", "system_neutral2_900"},
                {"surface_container", "system_neutral1_800"},
                {"surface_container_high", "system_neutral2_800"},
                {"outline", "system_neutral2_400"},
                {"outline_variant", "system_neutral2_700"},
        } : new String[][]{
                {"primary", "system_accent1_600"},
                {"on_primary", "system_accent1_0"},
                {"primary_container", "system_accent1_100"},
                {"on_primary_container", "system_accent1_900"},
                {"accent_solid", "system_accent1_600"},
                {"on_accent_solid", "system_accent1_0"},
                {"secondary", "system_accent2_600"},
                {"on_secondary", "system_accent2_0"},
                {"secondary_container", "system_accent2_100"},
                {"on_secondary_container", "system_accent2_900"},
                {"tertiary", "system_accent3_600"},
                {"on_tertiary", "system_accent3_0"},
                {"tertiary_container", "system_accent3_100"},
                {"on_tertiary_container", "system_accent3_900"},
                {"surface", "system_neutral1_10"},
                {"on_surface", "system_neutral1_900"},
                {"on_surface_variant", "system_neutral2_700"},
                {"surface_container_low", "system_neutral1_50"},
                {"surface_container", "system_neutral2_50"},
                {"surface_container_high", "system_neutral2_100"},
                {"outline", "system_neutral2_500"},
                {"outline_variant", "system_neutral2_200"},
        };
        if (inverted) {
            for (String[] role : roles) {
                role[1] = invertToneName(role[1]);
            }
        }
        return roles;
    }

    static String invertToneName(String name) {
        int cut = name.lastIndexOf('_');
        if (cut < 0) {
            return name;
        }
        try {
            int tone = Integer.parseInt(name.substring(cut + 1));
            return name.substring(0, cut + 1) + (1000 - tone);
        } catch (NumberFormatException ignored) {
            return name;
        }
    }

    public static boolean paletteInverted(int toneZeroColor,
                                          int toneThousandColor) {
        return luminance(toneZeroColor)
                < luminance(toneThousandColor);
    }

    public static double luminance(int color) {
        double red = channel((color >> 16) & 0xFF);
        double green = channel((color >> 8) & 0xFF);
        double blue = channel(color & 0xFF);
        return 0.2126 * red + 0.7152 * green + 0.0722 * blue;
    }

    private static double channel(int value) {
        double scaled = value / 255.0;
        return scaled <= 0.03928 ? scaled / 12.92
                : Math.pow((scaled + 0.055) / 1.055, 2.4);
    }

    public static double contrastRatio(int first, int second) {
        double lighter = Math.max(luminance(first), luminance(second));
        double darker = Math.min(luminance(first), luminance(second));
        return (lighter + 0.05) / (darker + 0.05);
    }

    public static int indexOfLanguage(String language) {
        String normalized = normalizeLanguage(language);
        if (LANGUAGE_ENGLISH.equals(normalized)) {
            return 1;
        }
        if (LANGUAGE_ARABIC.equals(normalized)) {
            return 2;
        }
        return 0;
    }

    public static String languageAtIndex(int index) {
        if (index == 1) {
            return LANGUAGE_ENGLISH;
        }
        if (index == 2) {
            return LANGUAGE_ARABIC;
        }
        return LANGUAGE_SYSTEM;
    }

    public static String buildDiagnostics(String appVersion,
                                          String androidVersion,
                                          int sdkInt, String deviceModel,
                                          boolean rootAvailable,
                                          int instantState,
                                          boolean instantApplyEnabled,
                                          int appCount, int ssaidFileCount,
                                          String theme, String language) {
        StringBuilder out = new StringBuilder();
        out.append("SSAID Changer diagnostics\n");
        out.append("App version: ").append(appVersion).append('\n');
        out.append("Android: ").append(androidVersion)
                .append(" (API ").append(sdkInt).append(")\n");
        out.append("Device: ").append(deviceModel).append('\n');
        out.append("Root available: ").append(yesNo(rootAvailable))
                .append('\n');
        out.append("Instant Apply state: ")
                .append(instantStatusName(instantState)).append('\n');
        out.append("Instant Apply enabled: ")
                .append(yesNo(instantApplyEnabled)).append('\n');
        out.append("Apps listed: ").append(appCount).append('\n');
        out.append("Android ID data files loaded: ").append(ssaidFileCount)
                .append('\n');
        out.append("Theme setting: ").append(normalizeTheme(theme))
                .append('\n');
        out.append("Language setting: ")
                .append(normalizeLanguage(language)).append('\n');
        return out.toString();
    }

    public static String appearanceSignature(String theme,
                                               String language) {
        return normalizeTheme(theme) + "|" + normalizeLanguage(language);
    }

    public static boolean appearanceChanged(String appliedSignature,
                                              String theme,
                                              String language) {
        return appliedSignature != null
                && !appliedSignature.equals(
                        appearanceSignature(theme, language));
    }

    public static String moduleStatusTone(int instantState) {
        if (instantState == INSTANT_CONFIRMED) {
            return "success";
        }
        if (instantState == INSTANT_UNCONFIRMED) {
            return "warning";
        }
        return "error";
    }

    public static boolean shouldVibrate(boolean hapticsEnabled) {
        return hapticsEnabled;
    }

    public static boolean powerOptionIsSoft(int index) {
        return index == 0;
    }

    public static boolean powerOptionValid(int index) {
        return index == 0 || index == 1;
    }

    public static String rebootCommand(boolean softReboot) {
        if (softReboot) {
            return "setprop ctl.restart zygote"
                    + " || setprop ctl.restart zygote_secondary"
                    + " || am restart"
                    + " || killall system_server";
        }
        return "svc power reboot || reboot";
    }

    private static String yesNo(boolean value) {
        return value ? "yes" : "no";
    }
}
