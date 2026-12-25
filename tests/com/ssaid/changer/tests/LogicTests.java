package com.ssaid.changer.tests;

import com.ssaid.changer.core.AbxDecoder;
import com.ssaid.changer.core.AppCatalog;
import com.ssaid.changer.core.BackupLogic;
import com.ssaid.changer.core.HookRestoreLogic;
import com.ssaid.changer.core.HookSettingLogic;
import com.ssaid.changer.core.LogLogic;
import com.ssaid.changer.core.OverrideKeys;
import com.ssaid.changer.core.RootManager;
import com.ssaid.changer.core.RootShell;
import com.ssaid.changer.core.SsaidStore;
import com.ssaid.changer.core.AppLibraryLogic;
import com.ssaid.changer.core.AppEntry;
import com.ssaid.changer.core.BatchLogic;
import com.ssaid.changer.core.SettingsLogic;
import com.ssaid.changer.core.SsaidIds;
import com.ssaid.changer.core.TransferLogic;
import com.ssaid.changer.core.PendingResultLogic;
import com.ssaid.changer.core.HookCandidateLogic;
import com.ssaid.changer.core.ExportLogic;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class LogicTests {
    private static int checks;

    private LogicTests() {}

    public static void main(String[] args) {
        ssaidIds();
        instantStatus();
        filters();
        settings();
        library();
        catalog();
        overrideKeys();
        storeCopy();
        rootManager();
        dynamicThemeRoles();
        logLogic();
        transfer();
        backupLogic();
        scrollRestore();
        rootProbeAndPrune();
        abxDecoder();
        abxRoundTripVerification();
        boundedReads();
        shellCommands();
        batchLogic();
        storeCoreFixes();
        committedResultLogic();
        hookRestoreLogic();
        forceStopBatch();
        contrast();
        v138();
        v139();
        auditRegressions();
        System.out.println("LogicTests: " + checks + " checks passed");
    }

    private static void check(boolean condition, String name) {
        checks++;
        if (!condition) {
            throw new AssertionError("Failed: " + name);
        }
    }

    private static void ssaidIds() {
        check(SsaidIds.isValid("0123456789abcdef"), "valid id");
        check(!SsaidIds.isValid("0123456789abcdeg"), "non-hex rejected");
        check(!SsaidIds.isValid("0123456789abcde"), "short rejected");
        check(!SsaidIds.isValid("0123456789abcdef0"), "long rejected");
        check(!SsaidIds.isValid("0123456789ABCDEF"), "uppercase not valid");
        check(!SsaidIds.isValid(null), "null rejected");
        check("0123456789abcdef".equals(
                SsaidIds.normalize(" 0123456789ABCDEF ")), "normalize");
        check(SsaidIds.normalize("xyz") == null, "normalize invalid");
        check(SsaidIds.normalize(null) == null, "normalize null");
        for (int i = 0; i < 200; i++) {
            check(SsaidIds.isValid(SsaidIds.random()), "random valid");
        }
        java.util.List<SsaidIds.IdHolder> holders =
                java.util.Arrays.asList(
                        new SsaidIds.IdHolder("com.self", "Self", 0,
                                "digest-self", "aaaaaaaaaaaaaaaa"),
                        new SsaidIds.IdHolder("com.other", "Other", 0,
                                "digest-other", "bbbbbbbbbbbbbbbb"),
                        new SsaidIds.IdHolder("com.samekey", "SameKey", 0,
                                "digest-self", "cccccccccccccccc"),
                        new SsaidIds.IdHolder("com.work", "Work", 10,
                                "digest-work", "dddddddddddddddd"),
                        new SsaidIds.IdHolder("com.nodigest", "NoDigest",
                                0, null, "eeeeeeeeeeeeeeee"));
        check("Other".equals(SsaidIds.collisionLabel(
                "bbbbbbbbbbbbbbbb", "com.self", 0, "digest-self",
                holders)), "collision other app same user");
        check(SsaidIds.collisionLabel("aaaaaaaaaaaaaaaa", "com.self",
                0, "digest-self", holders) == null,
                "collision self excluded");
        check(SsaidIds.collisionLabel("cccccccccccccccc", "com.self",
                0, "digest-self", holders) == null,
                "collision signing group excluded");
        check(SsaidIds.collisionLabel("dddddddddddddddd", "com.self",
                0, "digest-self", holders) == null,
                "collision other user excluded");
        check("Work".equals(SsaidIds.collisionLabel(
                "dddddddddddddddd", "com.self", 10, "digest-self",
                holders)), "collision same work user");
        check("NoDigest".equals(SsaidIds.collisionLabel(
                "eeeeeeeeeeeeeeee", "com.self", 0, "digest-self",
                holders)), "collision unknown digest not excluded");
        check(SsaidIds.collisionLabel("ffffffffffffffff", "com.self",
                0, "digest-self", holders) == null,
                "collision free id");
        check(SsaidIds.collisionLabel("not-an-id", "com.self", 0,
                "digest-self", holders) == null,
                "collision invalid candidate");
        check(SsaidIds.collisionLabel("bbbbbbbbbbbbbbbb", "com.self",
                0, "digest-self", null) == null,
                "collision no holders");
        java.util.Iterator<String> sequence =
                java.util.Arrays.asList("aaaaaaaaaaaaaaaa",
                        "bbbbbbbbbbbbbbbb",
                        "1234567890abcdef").iterator();
        check("1234567890abcdef".equals(SsaidIds.randomAvoiding(
                new java.util.HashSet<>(java.util.Arrays.asList(
                        "aaaaaaaaaaaaaaaa", "bbbbbbbbbbbbbbbb")),
                sequence::next)), "random avoids taken ids");
        check(SsaidIds.isValid(SsaidIds.randomAvoiding(
                java.util.Collections.singleton(
                        "aaaaaaaaaaaaaaaa"))),
                "random avoiding valid");
        check("aaaaaaaaaaaaaaaa".equals(SsaidIds.randomAvoiding(
                java.util.Collections.emptySet(),
                () -> "aaaaaaaaaaaaaaaa")),
                "random avoiding empty taken");
    }

    private static void instantStatus() {
        check(SettingsLogic.classifyInstantApply(false, false)
                == SettingsLogic.INSTANT_INACTIVE, "inactive");
        check(SettingsLogic.classifyInstantApply(false, true)
                == SettingsLogic.INSTANT_INACTIVE,
                "stale property does not activate");
        check(SettingsLogic.classifyInstantApply(true, false)
                == SettingsLogic.INSTANT_UNCONFIRMED, "unconfirmed");
        check(SettingsLogic.classifyInstantApply(true, true)
                == SettingsLogic.INSTANT_CONFIRMED, "confirmed");
        check(SettingsLogic.hookConfirmedFromProperty("1"), "prop 1");
        check(SettingsLogic.hookConfirmedFromProperty(" 2 "), "prop 2");
        check(!SettingsLogic.hookConfirmedFromProperty("0"), "prop 0");
        check(!SettingsLogic.hookConfirmedFromProperty(""), "prop empty");
        check(!SettingsLogic.hookConfirmedFromProperty(null), "prop null");
        check(!SettingsLogic.hookConfirmedFromProperty("yes"), "prop text");
        check("success".equals(SettingsLogic.moduleStatusTone(
                SettingsLogic.INSTANT_CONFIRMED)), "tone success");
        check("warning".equals(SettingsLogic.moduleStatusTone(
                SettingsLogic.INSTANT_UNCONFIRMED)), "tone warning");
        check("error".equals(SettingsLogic.moduleStatusTone(
                SettingsLogic.INSTANT_INACTIVE)), "tone error");
        check("confirmed".equals(SettingsLogic.instantStatusName(
                SettingsLogic.INSTANT_CONFIRMED)), "name confirmed");
        check(SettingsLogic.instantDiagnosticKind(true, true, true)
                == SettingsLogic.DIAGNOSTIC_CONFIRMED,
                "diagnostic confirmed");
        check(SettingsLogic.instantDiagnosticKind(true, false, true)
                == SettingsLogic.DIAGNOSTIC_UNCONFIRMED,
                "diagnostic unconfirmed");
        check(SettingsLogic.instantDiagnosticKind(false, true, true)
                == SettingsLogic.DIAGNOSTIC_INACTIVE,
                "diagnostic inactive despite stale property");
        check(SettingsLogic.instantDiagnosticKind(true, true, false)
                == SettingsLogic.DIAGNOSTIC_SWITCH_OFF,
                "diagnostic switch off");
    }

    private static void filters() {
        check(SettingsLogic.normalizeFilterMode(0)
                == SettingsLogic.FILTER_ALL, "all kept");
        check(SettingsLogic.normalizeFilterMode(1)
                == SettingsLogic.FILTER_WITH_ID, "with id kept");
        check(SettingsLogic.normalizeFilterMode(2)
                == SettingsLogic.FILTER_NO_ID, "no id kept");
        check(SettingsLogic.normalizeFilterMode(3)
                == SettingsLogic.FILTER_FAVORITES, "favorites kept");
        check(SettingsLogic.normalizeFilterMode(4)
                == SettingsLogic.FILTER_FAVORITES,
                "old favorites remapped");
        check(SettingsLogic.normalizeFilterMode(99)
                == SettingsLogic.FILTER_ALL, "unknown filter falls back");
        check(SettingsLogic.normalizeFilterMode(-1)
                == SettingsLogic.FILTER_ALL, "negative filter falls back");
        check(SettingsLogic.matchesFilter(
                SettingsLogic.FILTER_ALL, false, false), "all matches");
        check(SettingsLogic.matchesFilter(
                SettingsLogic.FILTER_WITH_ID, true, false),
                "with id matches entry");
        check(!SettingsLogic.matchesFilter(
                SettingsLogic.FILTER_WITH_ID, false, true),
                "with id rejects no entry");
        check(SettingsLogic.matchesFilter(
                SettingsLogic.FILTER_NO_ID, false, false),
                "no id matches no entry");
        check(!SettingsLogic.matchesFilter(
                SettingsLogic.FILTER_NO_ID, true, false),
                "no id rejects entry");
        check(SettingsLogic.matchesFilter(
                SettingsLogic.FILTER_FAVORITES, false, true),
                "favorites matches favorite");
        check(!SettingsLogic.matchesFilter(
                SettingsLogic.FILTER_FAVORITES, true, false),
                "favorites rejects other");
    }

    private static void rootManager() {
        check(RootManager.MAMBOSU.equals(RootManager.classify(
                setOf(RootManager.PKG_MAMBOSU,
                        RootManager.PKG_KERNELSU),
                setOf("/data/adb/ksu"))),
                "mambosu package beats generic kernelsu path");
        check(RootManager.MAMBOSU.equals(RootManager.classify(
                setOf(RootManager.PKG_KERNELSU),
                setOf("/data/adb/ksu"), null,
                setOf("MamboSU"))),
                "mambosu label beats generic kernelsu package");
        check(RootManager.RESUKISU.equals(RootManager.classify(
                setOf(RootManager.PKG_SUKISU_ULTRA),
                setOf("/data/adb/ksu"), null,
                setOf("ReSukiSU"))),
                "resukisu label beats sukisu package");
        check(RootManager.SUKISU_ULTRA.equals(RootManager.classify(
                setOf(RootManager.PKG_SUKISU_ULTRA,
                        RootManager.PKG_KERNELSU),
                setOf("/data/adb/ksu"))),
                "sukisu ultra package beats kernelsu path");
        check(RootManager.SUKISU_NOVA.equals(RootManager.classify(
                setOf(RootManager.PKG_SUKISU_NOVA),
                setOf("/data/adb/ksu"))),
                "sukisu nova package detected");
        check(RootManager.KERNELSU_NEXT.equals(RootManager.classify(
                setOf(RootManager.PKG_KERNELSU_NEXT,
                        RootManager.PKG_KERNELSU),
                setOf("/data/adb/ksu"))),
                "kernelsu next beats generic kernelsu");
        check(RootManager.MAGISK.equals(RootManager.classify(
                setOf(), setOf("/data/adb/magisk"))), "magisk path");
        check(RootManager.KERNELSU.equals(RootManager.classify(
                setOf(), setOf("/data/adb/ksud"))), "kernelsu path");
        check(RootManager.APATCH.equals(RootManager.classify(
                setOf(), setOf("/data/adb/ap"))), "apatch path");
        check(RootManager.APATCH.equals(RootManager.classify(
                setOf(RootManager.PKG_APATCH), setOf())),
                "apatch package");
        check(RootManager.MAGISK.equals(RootManager.classify(
                setOf(RootManager.PKG_MAGISK), setOf())),
                "magisk package");
        check(RootManager.UNKNOWN.equals(RootManager.classify(
                setOf(), setOf())), "unknown manager");
        check(RootManager.UNKNOWN.equals(RootManager.classify(
                null, null)), "null inputs unknown");
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put(RootManager.PKG_KERNELSU, "MamboSU");
        check(RootManager.MAMBOSU.equals(RootManager.classify(
                setOf(RootManager.PKG_KERNELSU),
                setOf("/data/adb/ksu"), labels, setOf())),
                "installed manager label preferred");
        labels.put(RootManager.PKG_KERNELSU, "SomeForkSU");
        check("SomeForkSU".equals(RootManager.classify(
                setOf(RootManager.PKG_KERNELSU),
                setOf("/data/adb/ksu"), labels, setOf())),
                "unknown fork label shown");
        check(RootManager.KERNELSU_NEXT.equals(
                RootManager.labelMatch("KernelSU Next")),
                "label match longest name first");
        check(RootManager.labelMatch("KernelSU module helper")
                == null, "label match rejects helper apps");
        check(RootManager.MAMBOSU.equals(
                RootManager.labelMatch("MamboSU Manager")),
                "label match manager suffix");
        check(RootManager.labelMatch("MagiskHide") == null,
                "label match needs word boundary");
        check(RootManager.labelMatch(null) == null,
                "label match null");
        check(RootManager.KITSUNE_MASK.equals(RootManager.classify(
                setOf(RootManager.PKG_KITSUNE_MASK,
                        RootManager.PKG_MAGISK),
                setOf("/data/adb/magisk"))),
                "kitsune package beats generic magisk path");
        check(RootManager.MAGISK_ALPHA.equals(RootManager.classify(
                setOf(RootManager.PKG_MAGISK),
                setOf("/data/adb/magisk"), null,
                setOf("Magisk Alpha"))),
                "magisk alpha label beats generic magisk");
        check(RootManager.KITSUNE_MASK.equals(
                RootManager.labelMatch("Magisk Delta")),
                "magisk delta alias is kitsune");
        check(RootManager.FOLKPATCH.equals(RootManager.classify(
                setOf(RootManager.PKG_FOLKPATCH,
                        RootManager.PKG_APATCH),
                setOf("/data/adb/ap"))),
                "folkpatch package beats generic apatch path");
        check(RootManager.APATCH_NEXT.equals(RootManager.classify(
                setOf(RootManager.PKG_APATCH),
                setOf("/data/adb/ap"), null,
                setOf("APatch Next"))),
                "apatch next label beats generic apatch");
        check(RootManager.KERNELSU.equals(RootManager.classify(
                setOf(RootManager.PKG_KITSUNE_MASK),
                setOf("/data/adb/ksu"))),
                "inactive magisk fork does not mislabel kernelsu");
        check(RootManager.MAGISK.equals(RootManager.classify(
                setOf(RootManager.PKG_MAMBOSU),
                setOf("/data/adb/magisk"))),
                "inactive kernelsu fork does not mislabel magisk");
        check(RootManager.APATCH.equals(RootManager.classify(
                setOf(RootManager.PKG_MAMBOSU),
                setOf("/data/adb/ap"))),
                "inactive kernelsu fork does not mislabel apatch");
        check(RootManager.FOLKPATCH.equals(RootManager.classify(
                setOf(RootManager.PKG_FOLKPATCH), setOf())),
                "folkpatch package alone");
        check(RootManager.KITSUNE_MASK.equals(RootManager.classify(
                setOf(RootManager.PKG_KITSUNE_MASK), setOf())),
                "kitsune package alone");
        Set<String> parsed = RootManager.parseProbeOutput(
                "path:/data/adb/ksu\nnoise\npath:/data/adb/ap\n");
        check(parsed.size() == 2 && parsed.contains("/data/adb/ksu"),
                "probe output parsed");
        check(RootManager.probeCommand().contains("/data/adb/magisk"),
                "probe covers magisk");
        check(RootManager.probeCommand().contains("pm list packages")
                && !RootManager.probeCommand().contains("pm path"),
                "probe uses one package listing");
    }

    private static void dynamicThemeRoles() {
        Map<String, String> light = roleMap(
                SettingsLogic.dynamicColorRoles(false));
        check("system_neutral1_10".equals(light.get("surface")),
                "light surface near white");
        check("system_neutral1_900".equals(light.get("on_surface")),
                "light on surface near black");
        check("system_accent1_600".equals(light.get("primary")),
                "light primary mid tone");
        check("system_accent1_0".equals(light.get("on_primary")),
                "light on primary white");
        check("system_accent1_100".equals(
                light.get("primary_container")),
                "light primary container light");
        check("system_accent1_900".equals(
                light.get("on_primary_container")),
                "light on primary container dark");
        Map<String, String> dark = roleMap(
                SettingsLogic.dynamicColorRoles(true));
        check("system_neutral1_900".equals(dark.get("surface")),
                "dark surface dark");
        check("system_accent1_200".equals(dark.get("primary")),
                "dark primary light tone");
        Map<String, String> inverted = roleMap(
                SettingsLogic.dynamicColorRoles(false, true));
        check("system_neutral1_990".equals(inverted.get("surface")),
                "inverted palette flips tones");
        check(SettingsLogic.paletteInverted(0xFF000000, 0xFFFFFFFF),
                "inverted palette detected");
        check(!SettingsLogic.paletteInverted(0xFFFFFFFF, 0xFF000000),
                "standard palette not inverted");
        Map<String, Integer> sample = new LinkedHashMap<>();
        sample.put("system_accent1_0", 0xFFFFFFFF);
        sample.put("system_accent1_100", 0xFFDCE6FF);
        sample.put("system_accent1_200", 0xFFB9C6FF);
        sample.put("system_accent1_300", 0xFF8FA8FF);
        sample.put("system_accent1_600", 0xFF2F5BD7);
        sample.put("system_accent1_700", 0xFF1E439F);
        sample.put("system_accent1_800", 0xFF12306F);
        sample.put("system_accent1_900", 0xFF081C42);
        sample.put("system_neutral1_10", 0xFFFAFBFF);
        sample.put("system_neutral1_50", 0xFFF0F2FA);
        sample.put("system_neutral1_100", 0xFFE3E7F2);
        sample.put("system_neutral1_800", 0xFF2A2E3E);
        sample.put("system_neutral1_900", 0xFF171A26);
        sample.put("system_neutral2_50", 0xFFEDF0F8);
        sample.put("system_neutral2_100", 0xFFDFE4F0);
        sample.put("system_neutral2_200", 0xFFC9CEDD);
        sample.put("system_neutral2_700", 0xFF3F4457);
        sample.put("system_neutral2_800", 0xFF2C3040);
        sample.put("system_neutral2_900", 0xFF1B1E2A);
        String[][] pairs = {
                {"on_surface", "surface"},
                {"on_surface", "surface_container_low"},
                {"on_surface_variant", "surface_container"},
                {"on_primary", "primary"},
                {"on_primary_container", "primary_container"},
                {"on_accent_solid", "accent_solid"},
                {"primary", "surface"},
        };
        for (Map<String, String> roles
                : new Map[]{light, dark}) {
            for (String[] pair : pairs) {
                Integer foreground = sample.get(roles.get(pair[0]));
                Integer background = sample.get(roles.get(pair[1]));
                check(foreground != null && background != null
                        && SettingsLogic.contrastRatio(
                                foreground, background) >= 4.5,
                        "contrast " + pair[0] + " on " + pair[1]);
            }
        }
        check(SettingsLogic.contrastRatio(0xFF000000, 0xFFFFFFFF)
                > 20.0, "black white contrast");
    }

    private static Map<String, String> roleMap(String[][] roles) {
        Map<String, String> map = new LinkedHashMap<>();
        for (String[] role : roles) {
            map.put(role[0], role[1]);
        }
        return map;
    }

    private static Set<String> setOf(String... values) {
        Set<String> out = new LinkedHashSet<>();
        java.util.Collections.addAll(out, values);
        return out;
    }

    private static void logLogic() {
        LogLogic.RingBuffer buffer = new LogLogic.RingBuffer(3);
        buffer.add("a");
        buffer.add("b");
        buffer.add("c");
        buffer.add("d");
        check(buffer.size() == 3, "ring buffer bounded");
        check(buffer.snapshot().get(0).equals("b"),
                "ring buffer drops oldest");
        String event = LogLogic.formatEvent("2026-12-23 23:00:00.000",
                "I", "Save", "saved com.example");
        check(event.contains("I/Save: saved com.example"),
                "event formatted");
        check(!LogLogic.sanitize("password=hunter2").contains("hunter2"),
                "password redacted");
        check(!LogLogic.sanitize("Authorization: Bearer abc.def")
                .contains("abc.def"), "bearer redacted");
        check(LogLogic.sanitize("Android ID 0123456789abcdef")
                .contains("0123456789abcdef"),
                "android id kept as stated");
        check(LogLogic.logFileName("20261223-230000")
                .equals("ssaid-changer-logs-20261223-230000.txt"),
                "log file name");
        check(LogLogic.section("Crash", "").contains("(none)"),
                "empty section marked");
        check(!LogLogic.sanitize(
                "{\"password\": \"hunter2\"}").contains("hunter2"),
                "json password redacted");
        check(!LogLogic.sanitize("cookie: sessionid=abc123")
                .contains("abc123"), "cookie redacted");
        check(!LogLogic.sanitize(
                "token ghp_" + "a".repeat(24)).contains("ghp_"),
                "github token redacted");
        check(!LogLogic.sanitize(
                "https://user:pass123@example.com/x")
                .contains("pass123"), "url credentials redacted");
        check(!LogLogic.sanitize("-----BEGIN PRIVATE KEY-----\n"
                + "abc123\n-----END PRIVATE KEY-----")
                .contains("abc123"), "private key redacted");
        check(LogLogic.sanitize("saved com.example user 0")
                .contains("com.example"), "package kept in logs");
    }

    private static void settings() {
        check("system".equals(SettingsLogic.normalizeTheme(null)),
                "theme default");
        check("dark".equals(SettingsLogic.normalizeTheme("dark")),
                "theme dark");
        check("system".equals(SettingsLogic.normalizeTheme("blue")),
                "theme unknown");
        check(SettingsLogic.useNightMode("dark", false), "night dark");
        check(!SettingsLogic.useNightMode("light", true), "night light");
        check(SettingsLogic.useNightMode("system", true), "night system");
        check("ar".equals(SettingsLogic.localeTag("ar")), "locale ar");
        check(SettingsLogic.localeTag("system") == null, "locale system");
        check(SettingsLogic.isRtlLanguage("ar"), "rtl ar");
        check(!SettingsLogic.isRtlLanguage("en"), "rtl en");
        check(SettingsLogic.themeAtIndex(
                SettingsLogic.indexOfTheme("light")).equals("light"),
                "theme index round trip");
        check("dynamic".equals(SettingsLogic.normalizeTheme("dynamic")),
                "dynamic theme kept");
        check(SettingsLogic.themeAtIndex(
                SettingsLogic.indexOfTheme("dynamic"))
                .equals("dynamic"), "dynamic index round trip");
        check(SettingsLogic.useNightMode("dynamic", true),
                "dynamic follows system dark");
        check(!SettingsLogic.useNightMode("dynamic", false),
                "dynamic follows system light");
        check(SettingsLogic.dynamicThemeSupported(31),
                "dynamic supported on Android 12");
        check(!SettingsLogic.dynamicThemeSupported(30),
                "dynamic falls back before Android 12");
        check(SettingsLogic.dynamicColorRoles(false).length == 22,
                "dynamic light roles complete");
        check(SettingsLogic.dynamicColorRoles(true).length == 22,
                "dynamic dark roles complete");
        check("system_accent1_600".equals(
                SettingsLogic.dynamicColorRoles(false)[0][1]),
                "dynamic light primary tone");
        check("system_accent1_200".equals(
                SettingsLogic.dynamicColorRoles(true)[0][1]),
                "dynamic dark primary tone");
        check("system_neutral1_900".equals(
                SettingsLogic.dynamicColorRoles(true)[14][1]),
                "dynamic dark surface tone");
        check(SettingsLogic.languageAtIndex(
                SettingsLogic.indexOfLanguage("ar")).equals("ar"),
                "language index round trip");
        check(SettingsLogic.appearanceChanged("system|system",
                "dark", "system"), "appearance changed");
        check(!SettingsLogic.appearanceChanged("dark|ar", "dark", "ar"),
                "appearance same");
        check(SettingsLogic.shouldVibrate(true), "vibrate on");
        check(!SettingsLogic.shouldVibrate(false), "vibrate off");
        check(SettingsLogic.powerOptionIsSoft(0), "power soft");
        check(!SettingsLogic.powerOptionIsSoft(1), "power full");
        check(SettingsLogic.powerOptionValid(1), "power valid");
        check(!SettingsLogic.powerOptionValid(2), "power invalid");
        check(SettingsLogic.rebootCommand(true).contains("zygote"),
                "soft reboot command");
        check(SettingsLogic.rebootCommand(false).contains("reboot"),
                "reboot command");
        String diagnostics = SettingsLogic.buildDiagnostics(
                "1.12", "14", 34, "device", true,
                SettingsLogic.INSTANT_UNCONFIRMED, true, 10, 1,
                "dark", "en");
        check(diagnostics.contains("Instant Apply state: unconfirmed"),
                "diagnostics state");
    }

    private static void library() {
        Set<String> favorites = AppLibraryLogic.parseFavorites(
                "com.a, com.b,,com.a");
        check(favorites.size() == 2, "favorites parse");
        check("0|com.a,0|com.b".equals(
                AppLibraryLogic.encodeFavorites(favorites)),
                "favorites migrated to user zero");
        check(AppLibraryLogic.isFavorite(favorites, 0, "com.a"),
                "favorite user zero");
        check(!AppLibraryLogic.isFavorite(favorites, 10, "com.a"),
                "favorite not other profile");
        check(!AppLibraryLogic.toggleFavorite(favorites, 0, "com.a"),
                "favorite off");
        check(AppLibraryLogic.toggleFavorite(favorites, 10, "com.a"),
                "favorite on other profile");
        check(AppLibraryLogic.isFavorite(favorites, 10, "com.a")
                && !AppLibraryLogic.isFavorite(favorites, 0, "com.a"),
                "favorite per profile independent");
        String stored = AppLibraryLogic.appendHistory("", 1000L, 0,
                "com.a", "App A", "aaaaaaaaaaaaaaaa",
                "bbbbbbbbbbbbbbbb", false);
        stored = AppLibraryLogic.appendHistory(stored, 2000L, 10,
                "com.b", "App|B", "cccccccccccccccc",
                "dddddddddddddddd", true);
        List<AppLibraryLogic.HistoryEntry> entries =
                AppLibraryLogic.parseHistory(stored);
        check(entries.size() == 2, "history size");
        check(entries.get(0).restore, "history newest first");
        check(entries.get(0).userId == 10, "history user kept");
        check(entries.get(1).userId == 0, "history user zero");
        check("App B".equals(entries.get(0).label),
                "history label sanitized");
        check("\"'=SUM(A1)\"".equals(
                AppLibraryLogic.csvField("=SUM(A1)")),
                "csv formula field neutralized");
        check("\"a\"\"b\"".equals(
                AppLibraryLogic.csvField("a\"b")),
                "csv quotes escaped");
        String historyCsv = AppLibraryLogic.buildHistoryExport(
                AppLibraryLogic.parseHistory(stored));
        check(historyCsv.startsWith("time_utc,user_id,package,"),
                "history export header");
        check(historyCsv.contains("com.b"),
                "history export rows");
        check(AppLibraryLogic.parseHistory("garbage\n1|2|3").isEmpty(),
                "history malformed skipped");
        String capped = "";
        for (int i = 0; i < 60; i++) {
            capped = AppLibraryLogic.appendHistory(capped, i, 0,
                    "com.a", "A", "", "aaaaaaaaaaaaaaaa", false);
        }
        check(AppLibraryLogic.parseHistory(capped).size()
                == AppLibraryLogic.HISTORY_LIMIT, "history capped");
        check(AppLibraryLogic.parseFavorites(null).isEmpty(),
                "favorites null");
        Set<String> empty = new LinkedHashSet<>();
        check("".equals(AppLibraryLogic.encodeFavorites(empty)),
                "favorites empty encode");
    }

    private static void catalog() {
        Map<String, Integer> packages =
                AppCatalog.parsePmListPackages(
                        "package:com.a uid:10123\n"
                                + "package:com.b\n"
                                + "package:/data/app/com.c.apk uid:10456\n"
                                + "noise\n");
        check(packages.get("com.a") == 10123, "pm uid");
        check(packages.get("com.b") == AppCatalog.UNKNOWN_UID,
                "pm no uid");
        check(AppCatalog.parseUid("10123,10124") == 10123, "uid first");
        check(AppCatalog.parseUid("0") == AppCatalog.UNKNOWN_UID,
                "uid zero");
        check(AppCatalog.parseUid("x") == AppCatalog.UNKNOWN_UID,
                "uid text");
        check("/data/app/com.a.apk".equals(AppCatalog.parsePmPath(
                "package:/data/app/com.a.apk")), "pm path");
        check(AppCatalog.parsePmPath("package:com.a") == null,
                "pm path invalid");
        check(AppCatalog.parseUserIds("10 0 10 x").toString()
                .equals("[0, 10]"), "user ids");
        check(AppCatalog.appIdOf(1010123) == 10123, "app id");
        check(AppCatalog.userOf(1010123) == 10, "user of uid");
        check(AppCatalog.classify(false, true, false, true, true)
                == AppCatalog.STATE_NOT_LOADED, "classify not loaded");
        check(AppCatalog.classify(true, true, false, true, true)
                == AppCatalog.STATE_HAS_ENTRY, "classify entry");
        check(AppCatalog.classify(true, true, true, true, true)
                == AppCatalog.STATE_SHARED_ENTRY, "classify shared");
        check(AppCatalog.classify(true, false, false, false, true)
                == AppCatalog.STATE_UNRESOLVED, "classify unresolved");
        check(AppCatalog.classify(true, false, false, true, false)
                == AppCatalog.STATE_OTHER_USER_NO_FILE,
                "classify other user");
        check(AppCatalog.classify(true, false, false, true, true)
                == AppCatalog.STATE_NO_ENTRY, "classify no entry");
        AppCatalog.RootListing listing =
                AppCatalog.parseRootPackageListing(
                        "0 10\n"
                                + "@user 0 0\n"
                                + "package:com.a uid:10123\n"
                                + "@user 0 1\n"
                                + "package:com.a uid:10123\n"
                                + "package:com.gone uid:10456\n"
                                + "@user 10 0\n"
                                + "package:com.work uid:1010123\n"
                                + "@user x 0\n"
                                + "package:com.bad uid:1\n");
        check(listing.users.toString().equals("[0, 10]"),
                "root listing users");
        check(listing.section(0, false).get("com.a") == 10123,
                "root listing installed section");
        check(listing.section(0, true).containsKey("com.gone"),
                "root listing uninstalled section");
        check(listing.section(10, false).get("com.work") == 1010123,
                "root listing other user");
        check(listing.section(10, true).isEmpty(),
                "root listing missing section empty");
        check(AppCatalog.parseRootPackageListing(null).users.isEmpty(),
                "root listing null");
        check(SsaidStore.parseUserFiles(
                "0 10\nfile:10\nfile:0\nfile:10\nfile:x\n")
                .toString().equals("[0, 10]"), "user files parsed");
        check(SsaidStore.parseUserFiles(null).isEmpty(),
                "user files null");
        check(SsaidStore.parseUserFiles("0\n").isEmpty(),
                "user files none");
    }

    private static void overrideKeys() {
        check("u0:com.a".equals(OverrideKeys.key(0, "com.a")),
                "key user 0");
        check("u10:com.a".equals(OverrideKeys.key(10, "com.a")),
                "key user 10");
        check(OverrideKeys.isUserKey("u10:com.a"), "user key detected");
        check(!OverrideKeys.isUserKey("com.a"), "legacy key detected");
        check(!OverrideKeys.isUserKey("u:com.a"), "empty user rejected");
        check(!OverrideKeys.isUserKey("ux:com.a"), "text user rejected");
        check(OverrideKeys.userIdFromUid(1010123) == 10,
                "user from uid");
        check(OverrideKeys.userIdFromUid(10123) == 0,
                "user 0 from uid");
        Map<String, Object> stored = new LinkedHashMap<>();
        stored.put("com.a", "aaaaaaaaaaaaaaaa");
        stored.put("u10:com.a", "bbbbbbbbbbbbbbbb");
        stored.put("com.b", "cccccccccccccccc");
        stored.put("u0:com.b", "dddddddddddddddd");
        Map<String, Object> migrated =
                OverrideKeys.migratedEntries(stored);
        check("aaaaaaaaaaaaaaaa".equals(migrated.get("u0:com.a")),
                "legacy migrates to user 0");
        check("bbbbbbbbbbbbbbbb".equals(migrated.get("u10:com.a")),
                "user key preserved");
        check("dddddddddddddddd".equals(migrated.get("u0:com.b")),
                "existing user key wins over legacy");
        check(!migrated.containsKey("com.a"), "legacy key removed");
        check(OverrideKeys.migratedEntries(null).isEmpty(),
                "migration null safe");
        List<AppLibraryLogic.HistoryEntry> legacy =
                AppLibraryLogic.parseHistory(
                        "1000|com.a|A|aaaaaaaaaaaaaaaa|"
                                + "bbbbbbbbbbbbbbbb|0");
        check(legacy.size() == 1 && legacy.get(0).userId == 0,
                "legacy history defaults to user 0");
    }

    private static void storeCopy() {
        try {
            String xml = "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
                    + "<settings version=\"200\">"
                    + "<setting id=\"1\" name=\"10123\" "
                    + "value=\"aaaaaaaaaaaaaaaa\" package=\"com.a\" "
                    + "defaultValue=\"aaaaaaaaaaaaaaaa\" />"
                    + "</settings>";
            org.w3c.dom.Document original = SsaidStore.parseDocument(
                    xml.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            org.w3c.dom.Document working =
                    SsaidStore.cloneDocument(original);
            SsaidStore.ensureEntry(working, "com.a", 10123, 0,
                    "bbbbbbbbbbbbbbbb");
            check("aaaaaaaaaaaaaaaa".equals(SsaidStore
                    .entriesFromDocument(0, original).get(0).value),
                    "failed save copy leaves original untouched");
            check("bbbbbbbbbbbbbbbb".equals(SsaidStore
                    .entriesFromDocument(0, working).get(0).value),
                    "working copy carries the change");
        } catch (Exception e) {
            throw new AssertionError("store copy failed: " + e);
        }
        check(!SsaidStore.loadShouldFail(1, 1),
                "one bad user file does not abort load");
        check(SsaidStore.loadShouldFail(0, 1),
                "no loaded files still fails");
        check(SsaidStore.loadShouldFail(0, 0),
                "missing files still fails");
    }

    private static void expectDecodeFailure(String text, String name) {
        boolean failed = false;
        try {
            TransferLogic.decode(text);
        } catch (IllegalArgumentException e) {
            failed = true;
        }
        check(failed, name);
    }

    private static void transfer() {
        Map<String, String> overrides = new LinkedHashMap<>();
        overrides.put("u10:com.b", "bbbbbbbbbbbbbbbb");
        overrides.put("u0:com.a", "aaaaaaaaaaaaaaaa");
        overrides.put("com.legacy", "cccccccccccccccc");
        overrides.put("u0:bad", "dddddddddddddddd");
        overrides.put("u0:com.bad", "XYZ");
        Map<String, String> originals = new LinkedHashMap<>();
        originals.put("u0:com.a", "1111111111111111");
        originals.put("u10:com.b", "not-valid");
        List<TransferLogic.Entry> entries =
                TransferLogic.entriesFromMaps(overrides, originals);
        check(entries.size() == 3, "transfer filters invalid entries");
        check(entries.get(0).userId == 0
                && "com.a".equals(entries.get(0).packageName),
                "transfer sorted by user then package");
        check("1111111111111111".equals(entries.get(0).original),
                "transfer keeps original");
        check(entries.get(2).original == null,
                "transfer drops invalid original");
        String encoded = TransferLogic.encode(entries);
        List<TransferLogic.Entry> decoded =
                TransferLogic.decode(encoded);
        check(decoded.size() == 3, "transfer round trip count");
        check("bbbbbbbbbbbbbbbb".equals(decoded.get(2).override),
                "transfer round trip value");
        check(TransferLogic.decode(TransferLogic.encode(
                new java.util.ArrayList<>())).isEmpty(),
                "transfer empty round trip");
        expectDecodeFailure("", "transfer empty rejected");
        expectDecodeFailure("{}", "transfer missing format rejected");
        expectDecodeFailure(encoded.replace(
                "\"version\": 1", "\"version\": 2"),
                "transfer version rejected");
        expectDecodeFailure(encoded.replace(
                "aaaaaaaaaaaaaaaa", "AAAAAAAAAAAAAAAa"),
                "transfer uppercase id rejected");
        expectDecodeFailure(encoded.replace(
                "\"com.a\"", "\"not a package\""),
                "transfer package rejected");
        expectDecodeFailure(encoded.replace(
                "\"userId\": 0", "\"userId\": -1"),
                "transfer negative user rejected");
        expectDecodeFailure(encoded.replace(
                "\"userId\": 10", "\"userId\": 100001"),
                "transfer huge user rejected");
        expectDecodeFailure(encoded + "x",
                "transfer trailing data rejected");
        expectDecodeFailure(encoded.replace(
                "\"entries\":", "\"extra\": 1, \"entries\":"),
                "transfer unknown field rejected");
        String duplicate = "{\"format\":\""
                + TransferLogic.FORMAT
                + "\",\"version\":1,\"entries\":["
                + "{\"userId\":0,\"package\":\"com.a\","
                + "\"override\":\"aaaaaaaaaaaaaaaa\"},"
                + "{\"userId\":0,\"package\":\"com.a\","
                + "\"override\":\"bbbbbbbbbbbbbbbb\"}]}";
        expectDecodeFailure(duplicate,
                "transfer duplicate rejected");
        expectDecodeFailure(duplicate.replace(
                "\"override\":\"bbbbbbbbbbbbbbbb\"",
                "\"override\":\"bbbbbbbbbbbbbbbb\","
                        + "\"original\":\"bad\""),
                "transfer invalid original rejected");
        check(TransferLogic.isValidPackage("com.example.app"),
                "package valid");
        check(!TransferLogic.isValidPackage("example"),
                "package needs a dot");
        check(!TransferLogic.isValidPackage("1com.example"),
                "package segment start rejected");
        check(TransferLogic.decode("\uFEFF" + encoded).size() == 3,
                "transfer bom accepted");
        Map<String, String> dupOverrides = new LinkedHashMap<>();
        dupOverrides.put("com.a", "cccccccccccccccc");
        dupOverrides.put("u0:com.a", "aaaaaaaaaaaaaaaa");
        List<TransferLogic.Entry> deduped =
                TransferLogic.entriesFromMaps(dupOverrides, originals);
        check(deduped.size() == 1
                && "aaaaaaaaaaaaaaaa".equals(deduped.get(0).override),
                "transfer legacy duplicate deduped");
        check(TransferLogic.decode(
                TransferLogic.encode(deduped)).size() == 1,
                "transfer deduped export importable");
        String selfEntry = "{\"format\":\""
                + TransferLogic.FORMAT
                + "\",\"version\":1,\"entries\":["
                + "{\"userId\":0,\"package\":\""
                + TransferLogic.SELF_PACKAGE
                + "\",\"override\":\"aaaaaaaaaaaaaaaa\"}]}";
        expectDecodeFailure(selfEntry,
                "transfer self package rejected on import");
        check(TransferLogic.validateEntry(new TransferLogic.Entry(
                0, TransferLogic.SELF_PACKAGE,
                "aaaaaaaaaaaaaaaa", null)) != null,
                "transfer self entry invalid");
        Map<String, String> selfOverrides = new LinkedHashMap<>();
        selfOverrides.put("u0:" + TransferLogic.SELF_PACKAGE,
                "aaaaaaaaaaaaaaaa");
        selfOverrides.put("u0:com.a", "bbbbbbbbbbbbbbbb");
        List<TransferLogic.Entry> selfFiltered =
                TransferLogic.entriesFromMaps(selfOverrides, null);
        check(selfFiltered.size() == 1
                && "com.a".equals(selfFiltered.get(0).packageName),
                "transfer self package excluded from export");
    }

    private static void backupLogic() {
        check("settings_ssaid-user10-20261223-010203-004.bak"
                .equals(BackupLogic.fileName(10,
                        "20261223-010203-004")),
                "backup name encodes user");
        check(BackupLogic.userIdFromName(
                "settings_ssaid-user10-20261223-010203-004.bak")
                == 10, "backup user parsed");
        check(BackupLogic.userIdFromName(
                "settings_ssaid-20261223-010203-004.bak") == -1,
                "legacy backup user unknown");
        check(BackupLogic.isBackupName(
                "settings_ssaid-20261223-010203.bak"),
                "legacy backup name accepted");
        check(!BackupLogic.isBackupName("other.bak"),
                "foreign file rejected as backup");
        check(!BackupLogic.isBackupName(
                "settings_ssaid-user10-x.bak.txt"),
                "backup suffix enforced");
        check("512 B".equals(BackupLogic.formatSize(512)),
                "backup size bytes");
        check("1.5 KB".equals(BackupLogic.formatSize(1536)),
                "backup size kb");
        try {
            java.io.File dir = java.nio.file.Files
                    .createTempDirectory("backups").toFile();
            java.io.File backup = new java.io.File(dir,
                    BackupLogic.fileName(0, "20261223-010203-004"));
            java.nio.file.Files.write(backup.toPath(),
                    new byte[]{1});
            java.io.File foreign = new java.io.File(dir, "keep.txt");
            java.nio.file.Files.write(foreign.toPath(),
                    new byte[]{1});
            check(!BackupLogic.deleteBackup(dir, foreign)
                    && foreign.isFile(),
                    "foreign file not deleted as backup");
            check(BackupLogic.deleteBackup(dir, backup)
                    && !backup.exists(), "backup deleted");
            check(!BackupLogic.deleteBackup(dir, backup),
                    "missing backup delete reports false");
            java.io.File outside = new java.io.File(
                    dir.getParentFile(),
                    BackupLogic.fileName(0, "20261223-010203-005"));
            java.nio.file.Files.write(outside.toPath(),
                    new byte[]{1});
            check(!BackupLogic.deleteBackup(dir, outside)
                    && outside.isFile(),
                    "backup outside folder not deleted");
            outside.delete();
            foreign.delete();
            dir.delete();
        } catch (Exception e) {
            throw new AssertionError("backup delete failed: " + e);
        }
        try {
            String xml = "<settings version=\"200\">"
                    + "<setting id=\"0\" name=\"userkey\" "
                    + "value=\"abcdef\" />"
                    + "<setting id=\"1\" name=\"10123\" "
                    + "value=\"aaaaaaaaaaaaaaaa\" "
                    + "package=\"com.a\" "
                    + "defaultValue=\"aaaaaaaaaaaaaaaa\" />"
                    + "</settings>";
            Map<String, String> values = SsaidStore.validateDocument(
                    SsaidStore.parseDocument(xml.getBytes(
                            java.nio.charset.StandardCharsets.UTF_8)));
            check(values.size() == 2
                    && "aaaaaaaaaaaaaaaa".equals(
                            values.get("10123"))
                    && "abcdef".equals(values.get("userkey")),
                    "backup document validated with userkey");
            boolean failed = false;
            try {
                SsaidStore.validateDocument(
                        SsaidStore.parseDocument(
                                xml.replace("aaaaaaaaaaaaaaaa",
                                        "not-an-id").getBytes(
                                        java.nio.charset
                                                .StandardCharsets
                                                .UTF_8)));
            } catch (Exception e) {
                failed = true;
            }
            check(failed, "backup invalid value rejected");
            failed = false;
            try {
                SsaidStore.validateDocument(
                        SsaidStore.parseDocument(
                                ("<settings>"
                                        + "<setting name=\"userkey\" "
                                        + "value=\"abcdef\" />"
                                        + "<setting name=\"1\" "
                                        + "value=\"aaaaaaaaaaaaaaaa\" />"
                                        + "<setting name=\"1\" "
                                        + "value=\"bbbbbbbbbbbbbbbb\" />"
                                        + "</settings>").getBytes(
                                        java.nio.charset
                                                .StandardCharsets
                                                .UTF_8)));
            } catch (Exception e) {
                failed = true;
            }
            check(failed, "backup duplicate entry rejected");
        } catch (Exception e) {
            throw new AssertionError("backup validation failed: " + e);
        }
    }

    private static void scrollRestore() {
        check(SettingsLogic.clampScroll(500, 2000, 800) == 500,
                "scroll within range kept");
        check(SettingsLogic.clampScroll(5000, 2000, 800) == 1200,
                "scroll clamped to content end");
        check(SettingsLogic.clampScroll(-50, 2000, 800) == 0,
                "negative scroll clamped");
        check(SettingsLogic.clampScroll(300, 600, 800) == 0,
                "short content scrolls to top");
        check(SettingsLogic.clampScroll(0, 0, 0) == 0,
                "empty content scroll");
    }

    private static void rootProbeAndPrune() {
        String probe = "path:/data/adb/ksu\n"
                + "manager_uid:10234\n"
                + "pkg:com.rapli.mambosu\n"
                + "su_version:3.0\n";
        check(RootManager.parseManagerUid(probe) == 10234,
                "manager uid parsed");
        check(RootManager.parseProbePackages(probe)
                .contains("com.rapli.mambosu"),
                "probed package parsed");
        check(RootManager.parseManagerUid("junk") == -1,
                "manager uid absent");
        check("MamboSU".equals(RootManager.nameForPackage(
                "com.rapli.mambosu")), "fork name by package");
        check("Kitsune Mask".equals(RootManager.nameForPackage(
                "io.github.huskydg.magisk")), "kitsune by package");
        check(RootManager.nameForPackage("com.example") == null,
                "unknown package no name");
        java.util.List<java.io.File> backups =
                new java.util.ArrayList<>();
        for (int i = 0; i < 25; i++) {
            backups.add(new java.io.File("b" + i));
        }
        check(BackupLogic.pruneCandidates(backups, 20).size() == 5,
                "prune excess count");
        check(BackupLogic.pruneCandidates(backups, 25).isEmpty(),
                "prune none at limit");
        check(BackupLogic.MAX_BACKUPS_PER_USER == 20,
                "backup keep limit");
    }

    private static final class AbxWriter {
        final java.io.ByteArrayOutputStream bytes =
                new java.io.ByteArrayOutputStream();
        final java.io.DataOutputStream out =
                new java.io.DataOutputStream(bytes);
        final java.util.List<String> interned =
                new java.util.ArrayList<>();

        void interned(String value) throws Exception {
            int id = interned.indexOf(value);
            if (id >= 0) {
                out.writeShort(id);
            } else {
                interned.add(value);
                out.writeShort(0xFFFF);
                out.writeUTF(value);
            }
        }

        void startTag(String name) throws Exception {
            out.writeByte(0x32);
            interned(name);
        }

        void endTag(String name) throws Exception {
            out.writeByte(0x33);
            interned(name);
        }

        void attrString(String name, String value) throws Exception {
            out.writeByte(0x2F);
            interned(name);
            out.writeUTF(value);
        }

        void attrInt(String name, int value) throws Exception {
            out.writeByte(0x6F);
            interned(name);
            out.writeInt(value);
        }

        void attrBool(String name, boolean value) throws Exception {
            out.writeByte(value ? 0xCF : 0xDF);
            interned(name);
        }

        byte[] build() throws Exception {
            out.flush();
            return bytes.toByteArray();
        }
    }

    private static byte[] sampleAbx() throws Exception {
        AbxWriter writer = new AbxWriter();
        writer.out.write(new byte[]{'A', 'B', 'X', 0});
        writer.out.writeByte(0x10);
        writer.startTag("settings");
        writer.attrInt("version", 200);
        writer.startTag("setting");
        writer.attrString("id", "0");
        writer.attrString("name", "userkey");
        writer.attrString("value", "abcdef0123456789");
        writer.attrString("package", "android");
        writer.endTag("setting");
        writer.startTag("setting");
        writer.attrString("id", "1");
        writer.attrString("name", "10123");
        writer.attrString("value", "aaaaaaaaaaaaaaaa");
        writer.attrString("package", "com.a");
        writer.attrString("defaultValue", "aaaaaaaaaaaaaaaa");
        writer.attrBool("defaultSysSet", false);
        writer.attrString("tag", "null");
        writer.endTag("setting");
        writer.startTag("setting");
        writer.attrString("id", "2");
        writer.attrString("name", "10456");
        writer.attrString("value", "bbbbbbbbbbbbbbbb");
        writer.attrString("package", "com.b");
        writer.attrBool("defaultSysSet", true);
        writer.endTag("setting");
        writer.endTag("settings");
        writer.out.writeByte(0x11);
        return writer.build();
    }

    private static void abxDecoder() {
        try {
            org.w3c.dom.Document doc = AbxDecoder.decode(sampleAbx());
            check("settings".equals(
                    doc.getDocumentElement().getTagName()),
                    "abx root");
            check("200".equals(doc.getDocumentElement()
                    .getAttribute("version")), "abx int attribute");
            java.util.List<SsaidStore.Entry> entries =
                    SsaidStore.entriesFromDocument(0, doc);
            check(entries.size() == 2, "abx entry count");
            check("aaaaaaaaaaaaaaaa".equals(entries.get(0).value)
                    && "com.a".equals(entries.get(0).packageName),
                    "abx first entry");
            check("bbbbbbbbbbbbbbbb".equals(entries.get(1).value)
                    && "com.b".equals(entries.get(1).packageName),
                    "abx interned reuse entry");
            check(SsaidStore.validateDocument(doc).size() == 3,
                    "abx document validates with userkey");
            org.w3c.dom.NodeList settings =
                    doc.getElementsByTagName("setting");
            check("false".equals(((org.w3c.dom.Element) settings
                    .item(1)).getAttribute("defaultSysSet")),
                    "abx boolean false");
            check("true".equals(((org.w3c.dom.Element) settings
                    .item(2)).getAttribute("defaultSysSet")),
                    "abx boolean true");
            check("null".equals(((org.w3c.dom.Element) settings
                    .item(1)).getAttribute("tag")),
                    "abx null string kept");
        } catch (Exception e) {
            throw new AssertionError("abx decode failed: " + e);
        }
        try {
            AbxWriter wrapped = new AbxWriter();
            wrapped.out.write(new byte[]{'A', 'B', 'X', 0});
            wrapped.out.writeByte(0x10);
            wrapped.startTag("settings");
            wrapped.attrInt("version", -1);
            wrapped.startTag("setting");
            wrapped.attrString("id", "0");
            wrapped.attrString("name", "userkey");
            wrapped.attrString("value",
                    "0123456789ABCDEF0123456789ABCDEF"
                            + "0123456789ABCDEF0123456789ABCDEF");
            wrapped.attrString("package", "android");
            wrapped.endTag("setting");
            wrapped.startTag("setting");
            wrapped.attrString("id", "1");
            wrapped.attrString("name", "10123");
            wrapped.attrString("value", "aaaaaaaaaaaaaaaa");
            wrapped.attrString("package", "com.a");
            wrapped.endTag("setting");
            wrapped.endTag("settings");
            wrapped.startTag("namespaceHashes");
            wrapped.endTag("namespaceHashes");
            wrapped.out.writeByte(0x11);
            org.w3c.dom.Document extracted =
                    SsaidStore.decodeAbxDocument(wrapped.build());
            check(extracted != null
                    && "settings".equals(extracted
                            .getDocumentElement().getTagName()),
                    "abx wrapped settings extracted");
            check(extracted != null
                    && SsaidStore.entriesFromDocument(0, extracted)
                            .size() == 1,
                    "abx wrapped userkey skipped");
            check(SsaidStore.decodeAbxDocument(sampleAbx()) != null,
                    "abx plain settings document accepted");
        } catch (Exception e) {
            throw new AssertionError("abx wrapped failed: " + e);
        }
        checkAbxRejected(new byte[]{'A', 'B', 'X', 0, 0x10},
                "abx truncated rejected");
        checkAbxRejected("<settings/>".getBytes(
                java.nio.charset.StandardCharsets.UTF_8),
                "abx plain xml rejected");
        try {
            AbxWriter writer = new AbxWriter();
            writer.out.write(new byte[]{'A', 'B', 'X', 0});
            writer.out.writeByte(0x10);
            writer.startTag("settings");
            writer.out.writeByte(0x4F);
            writer.interned("blob");
            writer.out.writeShort(2);
            writer.out.write(new byte[]{1, 2});
            writer.endTag("settings");
            writer.out.writeByte(0x11);
            checkAbxRejected(writer.build(),
                    "abx bytes attribute rejected for fallback");
            AbxWriter mismatch = new AbxWriter();
            mismatch.out.write(new byte[]{'A', 'B', 'X', 0});
            mismatch.out.writeByte(0x10);
            mismatch.startTag("settings");
            mismatch.endTag("other");
            mismatch.out.writeByte(0x11);
            checkAbxRejected(mismatch.build(),
                    "abx mismatched end tag rejected");
            AbxWriter duplicate = new AbxWriter();
            duplicate.out.write(new byte[]{'A', 'B', 'X', 0});
            duplicate.out.writeByte(0x10);
            duplicate.startTag("settings");
            duplicate.attrString("version", "1");
            duplicate.attrString("version", "2");
            duplicate.endTag("settings");
            duplicate.out.writeByte(0x11);
            checkAbxRejected(duplicate.build(),
                    "abx duplicate attribute rejected");
            AbxWriter manyAttrs = new AbxWriter();
            manyAttrs.out.write(new byte[]{'A', 'B', 'X', 0});
            manyAttrs.out.writeByte(0x10);
            manyAttrs.startTag("settings");
            for (int i = 0; i < 65; i++) {
                manyAttrs.attrString("a" + i, "v");
            }
            manyAttrs.endTag("settings");
            manyAttrs.out.writeByte(0x11);
            checkAbxRejected(manyAttrs.build(),
                    "abx attributes per element capped");
            AbxWriter manyText = new AbxWriter();
            manyText.out.write(new byte[]{'A', 'B', 'X', 0});
            manyText.out.writeByte(0x10);
            manyText.startTag("settings");
            String chunk = "x".repeat(20000);
            for (int i = 0; i < 60; i++) {
                manyText.out.writeByte(0x24);
                manyText.out.writeUTF(chunk);
            }
            manyText.endTag("settings");
            manyText.out.writeByte(0x11);
            checkAbxRejected(manyText.build(),
                    "abx total text capped");
            AbxWriter manyInterned = new AbxWriter();
            manyInterned.out.write(new byte[]{'A', 'B', 'X', 0});
            manyInterned.out.writeByte(0x10);
            manyInterned.out.writeByte(0x32);
            manyInterned.out.writeShort(0xFFFF);
            manyInterned.out.writeUTF("settings");
            for (int i = 0; i < 60001; i++) {
                manyInterned.out.writeByte(0x32);
                manyInterned.out.writeShort(0xFFFF);
                manyInterned.out.writeUTF("t" + i);
                manyInterned.out.writeByte(0x33);
                manyInterned.out.writeShort(i + 1);
            }
            manyInterned.out.writeByte(0x33);
            manyInterned.out.writeShort(0);
            manyInterned.out.writeByte(0x11);
            checkAbxRejected(manyInterned.build(),
                    "abx interned strings capped");
        } catch (Exception e) {
            throw new AssertionError("abx writer failed: " + e);
        }
    }

    private static void checkAbxRejected(byte[] data, String name) {
        boolean failed = false;
        try {
            AbxDecoder.decode(data);
        } catch (Exception e) {
            failed = true;
        }
        check(failed, name);
    }

    private static String sampleWorkingXml() {
        return "<settings version=\"200\">"
                + "<setting id=\"0\" name=\"userkey\" "
                + "value=\"abcdef0123456789\" package=\"android\"/>"
                + "<setting id=\"1\" name=\"10123\" "
                + "value=\"aaaaaaaaaaaaaaaa\" package=\"com.a\" "
                + "defaultValue=\"aaaaaaaaaaaaaaaa\" "
                + "defaultSysSet=\"false\" tag=\"null\"/>"
                + "<setting id=\"2\" name=\"10456\" "
                + "value=\"bbbbbbbbbbbbbbbb\" package=\"com.b\" "
                + "defaultSysSet=\"true\"/>"
                + "</settings>";
    }

    private static byte[] sampleAbxVariant(boolean nullTypedTag,
                                           boolean extraElement)
            throws Exception {
        AbxWriter writer = new AbxWriter();
        writer.out.write(new byte[]{'A', 'B', 'X', 0});
        writer.out.writeByte(0x10);
        writer.startTag("settings");
        writer.attrInt("version", 200);
        writer.startTag("setting");
        writer.attrString("id", "0");
        writer.attrString("name", "userkey");
        writer.attrString("value", "abcdef0123456789");
        writer.attrString("package", "android");
        writer.endTag("setting");
        writer.startTag("setting");
        writer.attrString("id", "1");
        writer.attrString("name", "10123");
        writer.attrString("value", "aaaaaaaaaaaaaaaa");
        writer.attrString("package", "com.a");
        writer.attrString("defaultValue", "aaaaaaaaaaaaaaaa");
        writer.attrBool("defaultSysSet", false);
        if (nullTypedTag) {
            writer.out.writeByte(0x1F);
            writer.interned("tag");
        } else {
            writer.attrString("tag", "null");
        }
        writer.endTag("setting");
        writer.startTag("setting");
        writer.attrString("id", "2");
        writer.attrString("name", "10456");
        writer.attrString("value", "bbbbbbbbbbbbbbbb");
        writer.attrString("package", "com.b");
        writer.attrBool("defaultSysSet", true);
        writer.endTag("setting");
        if (extraElement) {
            writer.startTag("namespaceHashes");
            writer.attrInt("version", 1);
            writer.endTag("namespaceHashes");
        }
        writer.endTag("settings");
        writer.out.writeByte(0x11);
        return writer.build();
    }

    private static String expectVerifyFailure(
            byte[] payload, org.w3c.dom.Document working,
            String name) {
        String message = null;
        try {
            SsaidStore.verifyAbxPayload(payload, working);
        } catch (Exception e) {
            message = String.valueOf(e.getMessage());
        }
        check(message != null, name);
        return message == null ? "" : message;
    }

    private static void abxRoundTripVerification() {
        try {
            byte[] payload = sampleAbx();
            String xml = sampleWorkingXml();
            SsaidStore.verifyAbxPayload(payload, docOf(xml));
            check(true, "abx round trip exact payload accepted");
            SsaidStore.verifyAbxPayload(payload, docOf(
                    xml.replace("<setting id=\"2\" name=\"10456\" "
                                    + "value=\"bbbbbbbbbbbbbbbb\" "
                                    + "package=\"com.b\" "
                                    + "defaultSysSet=\"true\"/>",
                            "<setting defaultSysSet=\"true\" "
                                    + "tag=\"\" defaultValue=\"\" "
                                    + "package=\"com.b\" "
                                    + "value=\"bbbbbbbbbbbbbbbb\" "
                                    + "name=\"10456\" id=\"2\"/>")));
            check(true, "abx round trip ignores attribute order "
                    + "and empty absent attributes");
            String message = expectVerifyFailure(payload, docOf(
                    xml.replace("value=\"aaaaaaaaaaaaaaaa\"",
                            "value=\"cccccccccccccccc\"")),
                    "abx round trip value diff rejected");
            check(message.contains("10123"),
                    "abx round trip value diff names entry");
            message = expectVerifyFailure(payload, docOf(
                    xml.replace("abcdef0123456789",
                            "0123456789abcdef")),
                    "abx round trip userkey diff rejected");
            check(message.contains("userkey")
                            && !message.contains("abcdef0123456789")
                            && !message.contains("0123456789abcdef"),
                    "abx round trip userkey diff hides values");
            expectVerifyFailure(payload, docOf(xml.replace(
                    "package=\"com.a\"", "package=\"com.z\"")),
                    "abx round trip package diff rejected");
            expectVerifyFailure(payload, docOf(xml.replace(
                    "defaultValue=\"aaaaaaaaaaaaaaaa\"",
                    "defaultValue=\"cccccccccccccccc\"")),
                    "abx round trip default value diff rejected");
            expectVerifyFailure(payload, docOf(xml.replace(
                    "defaultSysSet=\"false\"",
                    "defaultSysSet=\"true\"")),
                    "abx round trip defaultSysSet diff rejected");
            expectVerifyFailure(payload, docOf(xml.replace(
                    "tag=\"null\"", "tag=\"other\"")),
                    "abx round trip tag diff rejected");
            expectVerifyFailure(payload, docOf(xml.replace(
                    "id=\"1\"", "id=\"9\"")),
                    "abx round trip id diff rejected");
            message = expectVerifyFailure(payload, docOf(xml.replace(
                    "<setting id=\"2\" name=\"10456\" "
                            + "value=\"bbbbbbbbbbbbbbbb\" "
                            + "package=\"com.b\" "
                            + "defaultSysSet=\"true\"/>", "")),
                    "abx round trip extra payload entry rejected");
            check(message.contains("10456"),
                    "abx round trip extra entry named");
            message = expectVerifyFailure(payload, docOf(xml.replace(
                    "</settings>",
                    "<setting id=\"3\" name=\"10789\" "
                            + "value=\"cccccccccccccccc\" "
                            + "package=\"com.c\"/></settings>")),
                    "abx round trip missing payload entry rejected");
            check(message.contains("10789"),
                    "abx round trip missing entry named");
            message = expectVerifyFailure(payload, docOf(xml.replace(
                    "version=\"200\"", "version=\"201\"")),
                    "abx round trip root version diff rejected");
            check(message.contains("version"),
                    "abx round trip root diff names attribute");
            message = expectVerifyFailure(payload, docOf(xml.replace(
                    "</settings>",
                    "<namespaceHashes version=\"1\"/></settings>")),
                    "abx round trip dropped element rejected");
            check(message.contains("non-entry"),
                    "abx round trip dropped element reported");
            SsaidStore.verifyAbxPayload(
                    sampleAbxVariant(false, true), docOf(xml.replace(
                            "</settings>",
                            "<namespaceHashes version=\"1\"/>"
                                    + "</settings>")));
            check(true, "abx round trip matching extra element "
                    + "accepted");
            byte[] nullTag = sampleAbxVariant(true, false);
            org.w3c.dom.Document nullTagDoc =
                    AbxDecoder.decode(nullTag);
            check("null".equals(((org.w3c.dom.Element) nullTagDoc
                            .getElementsByTagName("setting").item(1))
                            .getAttribute("tag")),
                    "abx null typed attribute decoded as null");
            SsaidStore.verifyAbxPayload(nullTag, docOf(xml));
            check(true, "abx round trip null typed tag accepted");
            expectVerifyFailure(null, docOf(xml),
                    "abx round trip null payload rejected");
            expectVerifyFailure(new byte[0], docOf(xml),
                    "abx round trip empty payload rejected");
            expectVerifyFailure(xml.getBytes(
                            java.nio.charset.StandardCharsets.UTF_8),
                    docOf(xml),
                    "abx round trip plain xml payload rejected");
            expectVerifyFailure(java.util.Arrays.copyOf(payload,
                            payload.length - 3), docOf(xml),
                    "abx round trip truncated payload rejected");
            byte[] mutated = payload.clone();
            int valueAt = -1;
            for (int i = 0; i + 16 <= mutated.length; i++) {
                if (mutated[i] == 'a' && mutated[i + 15] == 'a') {
                    valueAt = i;
                    break;
                }
            }
            check(valueAt >= 0, "abx sample value located");
            mutated[valueAt] = 'z';
            message = expectVerifyFailure(mutated, docOf(xml),
                    "abx round trip invalid value rejected");
            check(message.contains("invalid"),
                    "abx round trip invalid value reported");
            AbxWriter duplicate = new AbxWriter();
            duplicate.out.write(new byte[]{'A', 'B', 'X', 0});
            duplicate.out.writeByte(0x10);
            duplicate.startTag("settings");
            duplicate.attrInt("version", 200);
            duplicate.startTag("setting");
            duplicate.attrString("id", "0");
            duplicate.attrString("name", "userkey");
            duplicate.attrString("value", "abcdef0123456789");
            duplicate.attrString("package", "android");
            duplicate.endTag("setting");
            for (int i = 0; i < 2; i++) {
                duplicate.startTag("setting");
                duplicate.attrString("id", "1");
                duplicate.attrString("name", "10123");
                duplicate.attrString("value", "aaaaaaaaaaaaaaaa");
                duplicate.attrString("package", "com.a");
                duplicate.attrString("defaultValue",
                        "aaaaaaaaaaaaaaaa");
                duplicate.attrBool("defaultSysSet", false);
                duplicate.attrString("tag", "null");
                duplicate.endTag("setting");
            }
            duplicate.endTag("settings");
            duplicate.out.writeByte(0x11);
            String trimmed = xml.replace(
                    "<setting id=\"2\" name=\"10456\" "
                            + "value=\"bbbbbbbbbbbbbbbb\" "
                            + "package=\"com.b\" "
                            + "defaultSysSet=\"true\"/>", "");
            message = expectVerifyFailure(duplicate.build(),
                    docOf(trimmed),
                    "abx round trip duplicate entry rejected");
            check(message.contains("duplicate"),
                    "abx round trip duplicate entry reported");
            AbxWriter wrapped = new AbxWriter();
            wrapped.out.write(new byte[]{'A', 'B', 'X', 0});
            wrapped.out.writeByte(0x10);
            wrapped.startTag("settings");
            wrapped.attrInt("version", 200);
            wrapped.startTag("setting");
            wrapped.attrString("id", "0");
            wrapped.attrString("name", "userkey");
            wrapped.attrString("value", "abcdef0123456789");
            wrapped.attrString("package", "android");
            wrapped.endTag("setting");
            wrapped.endTag("settings");
            wrapped.startTag("namespaceHashes");
            wrapped.endTag("namespaceHashes");
            wrapped.out.writeByte(0x11);
            expectVerifyFailure(wrapped.build(), docOf(xml),
                    "abx round trip wrapped payload rejected");
            expectVerifyFailure(payload, docOf(xml.replace(
                    "value=\"abcdef0123456789\"", "value=\"\"")),
                    "abx round trip invalid working document "
                            + "rejected");
            java.io.File dir = java.nio.file.Files
                    .createTempDirectory("abx verify").toFile();
            java.io.File payloadFile = new java.io.File(dir,
                    "payload.abx");
            java.nio.file.Files.write(payloadFile.toPath(), payload);
            SsaidStore.verifyAbxPayload(payloadFile, docOf(xml));
            check(true, "abx round trip payload file accepted");
            boolean failed = false;
            try {
                SsaidStore.verifyAbxPayload(payloadFile, docOf(xml),
                        payload.length - 1);
            } catch (Exception e) {
                failed = String.valueOf(e.getMessage())
                        .contains("too large");
            }
            check(failed, "abx round trip payload file capped");
            failed = false;
            try {
                SsaidStore.verifyAbxPayload(
                        new java.io.File(dir, "missing.abx"),
                        docOf(xml));
            } catch (Exception e) {
                failed = true;
            }
            check(failed, "abx round trip missing payload file "
                    + "rejected");
            byte[] huge = new byte[
                    SsaidStore.MAX_CONVERTER_OUTPUT_BYTES + 1];
            huge[0] = 'A';
            huge[1] = 'B';
            huge[2] = 'X';
            message = expectVerifyFailure(huge, docOf(xml),
                    "abx round trip oversized payload rejected");
            check(message.contains("too large"),
                    "abx round trip oversized payload reported");
            failed = false;
            try {
                SsaidStore.parseDocument(huge);
            } catch (Exception e) {
                failed = String.valueOf(e.getMessage())
                        .contains("too large");
            }
            check(failed, "oversized document input rejected");
        } catch (Exception e) {
            throw new AssertionError(
                    "abx round trip verification: " + e);
        }
    }

    private static void boundedReads() {
        check(SsaidStore.MAX_CONVERTER_OUTPUT_BYTES
                        == 64 * 1024 * 1024,
                "converter output cap is 64 MiB");
        check(SsaidStore.MAX_BACKUP_BYTES == 16 * 1024 * 1024,
                "backup cap is 16 MiB");
        try {
            java.io.File dir = java.nio.file.Files
                    .createTempDirectory("bounded reads").toFile();
            java.io.File file = new java.io.File(dir, "data.bin");
            java.nio.file.Files.write(file.toPath(),
                    "hello".getBytes(
                            java.nio.charset.StandardCharsets.UTF_8));
            check("hello".equals(new String(
                            SsaidStore.readBounded(file, 5),
                            java.nio.charset.StandardCharsets.UTF_8)),
                    "bounded read at limit accepted");
            check(SsaidStore.readBounded(file, 64).length == 5,
                    "bounded read under limit accepted");
            boolean failed = false;
            try {
                SsaidStore.readBounded(file, 4);
            } catch (Exception e) {
                failed = String.valueOf(e.getMessage())
                        .contains("too large");
            }
            check(failed, "bounded read over limit rejected");
            failed = false;
            try {
                SsaidStore.readBounded(file, 0);
            } catch (Exception e) {
                failed = String.valueOf(e.getMessage())
                        .contains("too large");
            }
            check(failed, "bounded read zero limit rejected");
            java.io.File empty = new java.io.File(dir, "empty.bin");
            java.nio.file.Files.write(empty.toPath(), new byte[0]);
            check(SsaidStore.readBounded(empty, 0).length == 0,
                    "bounded read empty file accepted");
            failed = false;
            try {
                SsaidStore.readBounded(file, -1);
            } catch (IllegalArgumentException e) {
                failed = true;
            }
            check(failed, "bounded read negative limit rejected");
            failed = false;
            try {
                SsaidStore.readBounded(
                        new java.io.File(dir, "missing.bin"), 64);
            } catch (Exception e) {
                failed = true;
            }
            check(failed, "bounded read missing file rejected");
            java.io.File abx = new java.io.File(dir, "out.abx");
            java.nio.file.Files.write(abx.toPath(), sampleAbx());
            check(SsaidStore.validateConverted(abx, false) == null,
                    "converter abx output accepted");
            String failure = SsaidStore.validateConverted(abx, false,
                    (int) abx.length() - 1);
            check(failure != null && failure.contains("too large"),
                    "converter abx output capped");
            check(SsaidStore.validateConverted(abx, true) != null,
                    "converter abx output rejected as xml");
            java.io.File xmlFile = new java.io.File(dir, "out.xml");
            java.nio.file.Files.write(xmlFile.toPath(),
                    sampleWorkingXml().getBytes(
                            java.nio.charset.StandardCharsets.UTF_8));
            check(SsaidStore.validateConverted(xmlFile, true)
                            == null,
                    "converter xml output accepted");
            failure = SsaidStore.validateConverted(xmlFile, true,
                    (int) xmlFile.length() - 1);
            check(failure != null && failure.contains("too large"),
                    "converter xml output capped");
            check(SsaidStore.validateConverted(xmlFile, false)
                            != null,
                    "converter xml output rejected as abx");
            check(SsaidStore.validateConverted(empty, true) != null
                            && SsaidStore.validateConverted(empty,
                                    false) != null,
                    "converter empty output rejected");
            check(SsaidStore.validateConverted(
                            new java.io.File(dir, "missing.out"),
                            true) != null,
                    "converter missing output rejected");
        } catch (Exception e) {
            throw new AssertionError("bounded reads: " + e);
        }
    }

    private static String[] runShell(String command) throws Exception {
        Process process = new ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(true).start();
        String output = new String(process.getInputStream()
                .readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8);
        int code = process.waitFor();
        return new String[]{String.valueOf(code), output};
    }


    private static AppEntry batchApp(String pkg, int appId, int user,
                                     String ssaid, String digest) {
        return new AppEntry(pkg, pkg, appId,
                user * 100000 + appId, user, ssaid, true, false, null,
                false, digest, null, 1,
                ssaid == null ? AppCatalog.STATE_NO_ENTRY
                        : AppCatalog.STATE_HAS_ENTRY, null, true);
    }

    private static void batchLogic() {
        AppEntry a = batchApp("com.a", 10101, 0,
                "aaaaaaaaaaaaaaaa", "digest-1");
        AppEntry b = batchApp("com.b", 10102, 0,
                "aaaaaaaaaaaaaaaa", "digest-1");
        AppEntry c = batchApp("com.c", 10103, 0,
                "bbbbbbbbbbbbbbbb", "digest-2");
        AppEntry work = batchApp("com.a", 10101, 10,
                "cccccccccccccccc", "digest-1");
        AppEntry broken = batchApp("com.broken", -1, 0, null, null);
        List<AppEntry> all = java.util.Arrays.asList(a, b, c, work,
                broken);
        Map<Integer, Set<String>> taken = new LinkedHashMap<>();
        taken.put(0, new LinkedHashSet<>(java.util.Arrays.asList(
                "aaaaaaaaaaaaaaaa", "bbbbbbbbbbbbbbbb",
                "dddddddddddddddd")));
        taken.put(10, new LinkedHashSet<>(
                java.util.Collections.singleton("cccccccccccccccc")));
        java.util.Iterator<String> sequence = java.util.Arrays.asList(
                "dddddddddddddddd", "1111111111111111",
                "1111111111111111", "2222222222222222",
                "3333333333333333").iterator();
        BatchLogic.Plan plan = BatchLogic.plan(all,
                java.util.Arrays.asList(a, c, work, broken, a),
                taken, sequence::next);
        check(plan.groups.size() == 3, "batch group count");
        check(plan.skipped.size() == 1
                && plan.skipped.get(0) == broken,
                "batch skipped unknown app id");
        check(plan.groups.get(0).members.size() == 2
                && plan.groups.get(0).expanded()
                && plan.groups.get(0).shared(),
                "batch expands signing group");
        check("1111111111111111".equals(plan.groups.get(0).newId),
                "batch avoids taken id");
        check("2222222222222222".equals(plan.groups.get(1).newId),
                "batch distinct id per group");
        check(plan.groups.get(2).userId == 10
                && plan.groups.get(2).members.size() == 1,
                "batch keeps users separate");
        check(plan.groups.get(0).undoable()
                && "aaaaaaaaaaaaaaaa".equals(
                        plan.groups.get(0).previousId),
                "batch undo previous id");
        check(plan.memberCount() == 4, "batch member count");
        check(BatchLogic.groupsByUser(plan).size() == 2,
                "batch groups by user");
        BatchLogic.Plan empty = BatchLogic.plan(all,
                java.util.Collections.singletonList(broken), taken);
        check(empty.groups.isEmpty() && empty.skipped.size() == 1,
                "batch all skipped");
        try {
            java.nio.file.Path dir = java.nio.file.Files
                    .createTempDirectory("ssaid batch store");
            SsaidStore store = new SsaidStore(dir.toFile(),
                    dir.toFile(), 1000);
            boolean failed = false;
            try {
                store.setAssignments(java.util.Arrays.asList(
                        new SsaidStore.Assignment(
                                new SsaidStore.Target("com.a", 10101, 0),
                                "1111111111111111"),
                        new SsaidStore.Assignment(
                                new SsaidStore.Target("com.a", 10101, 0),
                                "2222222222222222")));
            } catch (Exception e) {
                failed = e.getMessage() != null
                        && e.getMessage().contains("Conflicting");
            }
            check(failed, "batch conflicting assignments rejected");
            failed = false;
            try {
                store.setAssignments(java.util.Arrays.asList(
                        new SsaidStore.Assignment(
                                new SsaidStore.Target("com.a", 10101, 0),
                                "1111111111111111"),
                        new SsaidStore.Assignment(
                                new SsaidStore.Target("com.b", 10102, 10),
                                "2222222222222222")));
            } catch (Exception e) {
                failed = e.getMessage() != null
                        && e.getMessage().contains("same user");
            }
            check(failed, "batch mixed users rejected per write");
            org.w3c.dom.Document doc = SsaidStore.parseDocument(
                    ("<settings version=\"121\">"
                            + "<setting id=\"1\" name=\"10101\""
                            + " value=\"aaaaaaaaaaaaaaaa\""
                            + " package=\"com.a\""
                            + " defaultValue=\"aaaaaaaaaaaaaaaa\"/>"
                            + "<setting id=\"2\" name=\"10102\""
                            + " value=\"bbbbbbbbbbbbbbbb\""
                            + " package=\"com.b\""
                            + " defaultValue=\"bbbbbbbbbbbbbbbb\"/>"
                            + "<setting id=\"3\" name=\"userkey\""
                            + " value=\"cccccccccccccccc\""
                            + " package=\"android\"/>"
                            + "</settings>")
                            .getBytes(java.nio.charset
                                    .StandardCharsets.UTF_8));
            check(SsaidStore.removeEntry(doc, "com.a", 10101, 0)
                    == 1, "batch undo removes created entry");
            check(SsaidStore.entriesFromDocument(0, doc).size() == 1
                    && "com.b".equals(SsaidStore
                            .entriesFromDocument(0, doc)
                            .get(0).packageName),
                    "batch undo keeps other entries");
            check(SsaidStore.removeEntry(doc, "com.a", 10101, 0)
                    == 0, "batch undo remove missing entry");
        } catch (Exception e) {
            throw new AssertionError("batch store tests: " + e);
        }
    }

    private static org.w3c.dom.Document docOf(String xml)
            throws Exception {
        return SsaidStore.parseDocument(xml.getBytes(
                java.nio.charset.StandardCharsets.UTF_8));
    }

    private static void expectValidateFailure(String xml, String name) {
        boolean failed = false;
        try {
            SsaidStore.validateDocument(docOf(xml));
        } catch (Exception e) {
            failed = true;
        }
        check(failed, name);
    }

    private static void storeCoreFixes() {
        String userkey = "<setting id=\"0\" name=\"userkey\" "
                + "value=\"abcdef0123\" package=\"android\"/>";
        String entry = "<setting id=\"1\" name=\"10123\" "
                + "value=\"aaaaaaaaaaaaaaaa\" package=\"com.a\" "
                + "defaultValue=\"aaaaaaaaaaaaaaaa\" "
                + "defaultSysSet=\"false\"/>";
        try {
            Map<String, String> values = SsaidStore.validateDocument(
                    docOf("<settings version=\"200\">" + userkey
                            + entry + "</settings>"));
            check("abcdef0123".equals(values.get("userkey")),
                    "validate keeps userkey value");
            expectValidateFailure("<settings>" + entry + "</settings>",
                    "validate requires a userkey");
            expectValidateFailure("<settings>"
                    + userkey.replace("abcdef0123", "") + entry
                    + "</settings>", "validate rejects empty userkey");
            expectValidateFailure("<settings>" + userkey + userkey
                    + entry + "</settings>",
                    "validate rejects duplicate userkey");
            Map<String, String> base = SsaidStore.entryAttributes(
                    docOf("<settings>" + userkey + entry
                            + "</settings>"));
            check(!base.equals(SsaidStore.entryAttributes(docOf(
                    "<settings>"
                            + userkey.replace("abcdef0123", "0123abcdef")
                            + entry + "</settings>"))),
                    "full attributes compare userkey");
            check(!base.equals(SsaidStore.entryAttributes(docOf(
                    "<settings>" + userkey
                            + entry.replace("com.a", "com.b")
                            + "</settings>"))),
                    "full attributes compare package");
            check(!base.equals(SsaidStore.entryAttributes(docOf(
                    "<settings>" + userkey + entry.replace(
                            "defaultValue=\"aaaaaaaaaaaaaaaa\"",
                            "defaultValue=\"bbbbbbbbbbbbbbbb\"")
                            + "</settings>"))),
                    "full attributes compare default value");
            check(!base.equals(SsaidStore.entryAttributes(docOf(
                    "<settings>" + userkey + entry.replace(
                            "defaultSysSet=\"false\"",
                            "defaultSysSet=\"true\"")
                            + "</settings>"))),
                    "full attributes compare defaultSysSet");
            check(SsaidStore.entryAttributes(docOf(
                    "<settings>" + userkey
                            + "<setting id=\"1\" name=\"10123\" "
                            + "value=\"aaaaaaaaaaaaaaaa\" "
                            + "package=\"com.a\"/></settings>"))
                    .equals(SsaidStore.entryAttributes(docOf(
                            "<settings>" + userkey
                                    + "<setting package=\"com.a\" "
                                    + "defaultValue=\"\" "
                                    + "value=\"aaaaaaaaaaaaaaaa\" "
                                    + "name=\"10123\" id=\"1\"/>"
                                    + "</settings>"))),
                    "full attributes ignore order and empty absent");
            org.w3c.dom.Document androidDoc = docOf(
                    "<settings version=\"200\">" + userkey + entry
                            + "</settings>");
            SsaidStore.ensureEntry(androidDoc, "android", 1000, 0,
                    "bbbbbbbbbbbbbbbb");
            check("abcdef0123".equals(SsaidStore
                    .validateDocument(androidDoc).get("userkey")),
                    "ensureEntry leaves userkey value");
            check(SsaidStore.validateDocument(androidDoc)
                    .containsKey("1000"),
                    "ensureEntry does not reuse userkey for android");
            check("bbbbbbbbbbbbbbbb".equals(SsaidStore.matchEntry(
                    SsaidStore.entriesFromDocument(0, androidDoc),
                    "android", 1000, 0).value),
                    "ensureEntry creates android entry beside userkey");
            org.w3c.dom.Document duplicateDoc = docOf(
                    "<settings version=\"200\">" + userkey + entry
                            + entry.replace("id=\"1\"", "id=\"2\"")
                                    .replace("aaaaaaaaaaaaaaaa",
                                            "cccccccccccccccc")
                            + "</settings>");
            check("aaaaaaaaaaaaaaaa".equals(SsaidStore.matchEntry(
                    SsaidStore.entriesFromDocument(0, duplicateDoc),
                    "com.a", 10123, 0).value),
                    "duplicate canonical reads first entry");
            SsaidStore.ensureEntry(duplicateDoc, "com.a", 10123, 0,
                    "bbbbbbbbbbbbbbbb");
            check(SsaidStore.entriesFromDocument(0, duplicateDoc)
                    .size() == 1
                    && "bbbbbbbbbbbbbbbb".equals(SsaidStore.matchEntry(
                            SsaidStore.entriesFromDocument(
                                    0, duplicateDoc),
                            "com.a", 10123, 0).value),
                    "duplicate canonical collapsed to first entry");
            SsaidStore.validateDocument(duplicateDoc);
            check(true, "collapsed duplicate document validates");
            org.w3c.dom.Document legacyDoc = docOf(
                    "<settings version=\"200\">" + userkey
                            + entry.replace("name=\"10123\"",
                                    "name=\"1010123\"")
                            + entry.replace("id=\"1\"", "id=\"2\"")
                                    .replace("aaaaaaaaaaaaaaaa",
                                            "cccccccccccccccc")
                            + "</settings>");
            SsaidStore.ensureEntry(legacyDoc, "com.a", 10123, 10,
                    "bbbbbbbbbbbbbbbb");
            check(SsaidStore.entriesFromDocument(10, legacyDoc)
                    .size() == 1
                    && "1010123".equals(SsaidStore
                            .entriesFromDocument(10, legacyDoc)
                            .get(0).name),
                    "canonical entry wins and legacy entry removed");
            org.w3c.dom.Document legacyOnlyDoc = docOf(
                    "<settings version=\"200\">" + userkey + entry
                            + entry.replace("id=\"1\"", "id=\"2\"")
                                    .replace("aaaaaaaaaaaaaaaa",
                                            "cccccccccccccccc")
                            + "</settings>");
            SsaidStore.ensureEntry(legacyOnlyDoc, "com.a", 10123, 10,
                    "bbbbbbbbbbbbbbbb");
            check(SsaidStore.entriesFromDocument(10, legacyOnlyDoc)
                    .size() == 1
                    && "1010123".equals(SsaidStore
                            .entriesFromDocument(10, legacyOnlyDoc)
                            .get(0).name),
                    "duplicate legacy entries collapsed to canonical");
            String pre = SsaidStore.preCommitWriteCommand(
                    "/cache dir/out.xml",
                    "/data/system/users/0/settings_ssaid.xml.tmp-ssaid",
                    "/data/system/users/0/settings_ssaid.xml");
            String post = SsaidStore.postCommitWriteCommand(
                    "/data/system/users/0/settings_ssaid.xml");
            check(pre.contains("cp '/cache dir/out.xml'")
                    && pre.indexOf("cp ") < pre.indexOf(" mv ")
                    && pre.contains("mv "
                            + "'/data/system/users/0/"
                            + "settings_ssaid.xml.tmp-ssaid' "
                            + "'/data/system/users/0/"
                            + "settings_ssaid.xml'"),
                    "pre-commit command moves tmp over target");
            check(pre.indexOf("sync '/data/system/users/0/"
                            + "settings_ssaid.xml.tmp-ssaid'")
                            < pre.indexOf(" mv ")
                    && pre.indexOf(" mv ")
                            < pre.indexOf("sync "
                                    + "'/data/system/users/0'"),
                    "pre-commit syncs tmp before move and dir after");
            check(pre.contains("|| echo 'sync failed:"),
                    "sync failure is logged best-effort");
            String backupCommand = SsaidStore.backupCopyCommand(
                    "/data/system/users/0/settings_ssaid.xml",
                    "/backups dir/settings_ssaid-user0-x.bak",
                    "/backups dir", 10123);
            check(backupCommand.contains(
                            "sync '/backups dir/"
                                    + "settings_ssaid-user0-x.bak'")
                    && backupCommand.contains(
                            "sync '/backups dir'")
                    && backupCommand.indexOf("chmod 600")
                            < backupCommand.indexOf("sync "),
                    "backup copy syncs file and directory");
            check(!pre.contains("chmod 660 "
                    + "'/data/system/users/0/settings_ssaid.xml'"),
                    "pre-commit command does not fix up target");
            check(post.contains("chmod 660 "
                    + "'/data/system/users/0/settings_ssaid.xml'")
                    && post.contains("chown system:system ")
                    && !post.contains(" mv "),
                    "post-commit command only fixes up target");
            java.util.List<java.io.File> backups =
                    new java.util.ArrayList<>();
            for (int i = 0; i < 25; i++) {
                backups.add(new java.io.File("b" + i));
            }
            java.util.List<java.io.File> pruned =
                    BackupLogic.pruneCandidates(backups, 20,
                            java.util.Collections.singleton(
                                    new java.io.File("b24")));
            check(pruned.size() == 4
                    && !pruned.contains(new java.io.File("b24")),
                    "prune never selects protected restore source");
            check(BackupLogic.pruneCandidates(backups, 20,
                    java.util.Collections.singleton(
                            new java.io.File("b0"))).size() == 5,
                    "prune protection inside keep set is harmless");
            java.lang.reflect.Field lockField =
                    SsaidStore.class.getDeclaredField("STORE_LOCK");
            check(java.lang.reflect.Modifier.isStatic(
                    lockField.getModifiers()),
                    "store lock is process-wide");
            lockField.setAccessible(true);
            java.util.concurrent.locks.ReentrantLock lock =
                    (java.util.concurrent.locks.ReentrantLock)
                            lockField.get(null);
            java.io.File dir = java.nio.file.Files
                    .createTempDirectory("ssaid store lock").toFile();
            SsaidStore second = new SsaidStore(dir, dir, 1000);
            java.util.concurrent.CountDownLatch started =
                    new java.util.concurrent.CountDownLatch(1);
            Thread blocked = new Thread(() -> {
                started.countDown();
                second.fileCount();
            });
            blocked.setDaemon(true);
            lock.lock();
            try {
                blocked.start();
                check(started.await(2,
                        java.util.concurrent.TimeUnit.SECONDS),
                        "second instance thread started");
                Thread.sleep(100);
                check(blocked.isAlive(),
                        "second instance waits for process-wide lock");
            } finally {
                lock.unlock();
            }
            blocked.join(2000);
            check(!blocked.isAlive(),
                    "second instance proceeds after lock release");
        } catch (Exception e) {
            throw new AssertionError("store core fixes: " + e);
        }
    }

    private static void committedResultLogic() {
        try {
            String userkey = "<setting id=\"0\" name=\"userkey\" "
                    + "value=\"abcdef0123\" package=\"android\"/>";
            String entryA = "<setting id=\"1\" name=\"10101\" "
                    + "value=\"aaaaaaaaaaaaaaaa\" package=\"com.a\"/>";
            org.w3c.dom.Document fresh = docOf(
                    "<settings version=\"200\">" + userkey + entryA
                            + "</settings>");
            org.w3c.dom.Document same = docOf(
                    "<settings version=\"200\">" + userkey + entryA
                            + "</settings>");
            org.w3c.dom.Document different = docOf(
                    "<settings version=\"200\">" + userkey
                            + entryA.replace("aaaaaaaaaaaaaaaa",
                                    "bbbbbbbbbbbbbbbb")
                            + "</settings>");
            check(SsaidStore.documentsMatch(fresh, same),
                    "documents match identical working copy");
            check(!SsaidStore.documentsMatch(fresh, different),
                    "documents match rejects different value");
            check(!SsaidStore.documentsMatch(fresh, null),
                    "documents match rejects null");
            List<SsaidStore.Entry> entries =
                    SsaidStore.entriesFromDocument(0, fresh);
            List<SsaidStore.Target> targets =
                    java.util.Arrays.asList(
                            new SsaidStore.Target("com.a", 10101, 0),
                            new SsaidStore.Target("com.b", 10102, 0),
                            new SsaidStore.Target("com.c", 10103, 0));
            List<SsaidStore.Assignment> assignments =
                    java.util.Arrays.asList(
                            new SsaidStore.Assignment(targets.get(0),
                                    "cccccccccccccccc"),
                            new SsaidStore.Assignment(targets.get(1),
                                    "cccccccccccccccc"),
                            new SsaidStore.Assignment(targets.get(2),
                                    "dddddddddddddddd"));
            Map<String, String> previous =
                    SsaidStore.previousValues(entries, assignments,
                            targets);
            check("aaaaaaaaaaaaaaaa".equals(previous.get("com.a")),
                    "previous value from fresh document");
            check("aaaaaaaaaaaaaaaa".equals(previous.get("com.b")),
                    "previous value shared with signing group member");
            check(previous.containsKey("com.c")
                    && previous.get("com.c") == null,
                    "previous value null without fresh entry");
            check(SsaidStore.joinWarnings(
                    java.util.Arrays.asList(null, "  ", "one", "two"))
                    .equals("one; two"),
                    "warnings joined without blanks");
            check(SsaidStore.joinWarnings(
                    java.util.Collections.emptyList()) == null,
                    "no warnings joins to null");
        } catch (Exception e) {
            throw new AssertionError("committed result logic: " + e);
        }
    }

    private static void hookRestoreLogic() {
        HookRestoreLogic tracker = new HookRestoreLogic();
        Object setting = new Object();
        HookRestoreLogic.Decision decision =
                tracker.applyOverride(setting, null,
                        "aaaaaaaaaaaaaaaa");
        check(decision.write
                && "aaaaaaaaaaaaaaaa".equals(decision.value),
                "hook applies override over null original");
        decision = tracker.clearOverride(setting,
                "aaaaaaaaaaaaaaaa");
        check(decision.write && decision.value == null,
                "hook restores null original");
        check(!tracker.hasRecord(setting),
                "hook record cleared after restore");
        decision = tracker.applyOverride(setting, "not-an-id",
                "bbbbbbbbbbbbbbbb");
        check(decision.write, "hook applies over invalid original");
        decision = tracker.clearOverride(setting,
                "bbbbbbbbbbbbbbbb");
        check(decision.write
                && "not-an-id".equals(decision.value),
                "hook restores invalid original exactly");
        tracker.applyOverride(setting, "1111111111111111",
                "aaaaaaaaaaaaaaaa");
        decision = tracker.clearOverride(setting,
                "2222222222222222");
        check(!decision.write,
                "hook does not clobber externally changed value");
        decision = tracker.applyOverride(setting,
                "aaaaaaaaaaaaaaaa", "aaaaaaaaaaaaaaaa");
        check(!decision.write && !tracker.hasRecord(setting),
                "hook natural equal value records nothing");
        decision = tracker.clearOverride(setting,
                "aaaaaaaaaaaaaaaa");
        check(!decision.write,
                "hook clear without record writes nothing");
        tracker.applyOverride(setting, "1111111111111111",
                "aaaaaaaaaaaaaaaa");
        tracker.applyOverride(setting, "aaaaaaaaaaaaaaaa",
                "bbbbbbbbbbbbbbbb");
        decision = tracker.clearOverride(setting,
                "bbbbbbbbbbbbbbbb");
        check(decision.write
                && "1111111111111111".equals(decision.value),
                "hook override change keeps first original");
        tracker.applyOverride(setting, "1111111111111111",
                "aaaaaaaaaaaaaaaa");
        tracker.applyOverride(setting, "3333333333333333",
                "aaaaaaaaaaaaaaaa");
        decision = tracker.clearOverride(setting,
                "aaaaaaaaaaaaaaaa");
        check(decision.write
                && "3333333333333333".equals(decision.value),
                "hook external change becomes restored original");
    }

    private static void forceStopBatch() {
        check(RootShell.parseForceStopped(
                "stopped:0:com.a:0\nstopped:10:com.a:0\n"
                        + "stopped:10:com.b:1\njunk\n")
                .toString().equals("[0|com.a, 10|com.a]"),
                "force stop parse keeps user dimension");
        String command = RootShell.forceStopCommand(
                java.util.Collections.singletonList(
                        new String[]{"com.a", "10"}));
        check(command.contains("am force-stop --user 10 'com.a'")
                        && command.contains(
                                "stopped:10:com.a:$?"),
                "force stop command marker has user");
        String deduped = RootShell.forceStopCommand(
                java.util.Arrays.asList(
                        new String[]{"com.a", "10"},
                        new String[]{"com.a", "10"},
                        new String[]{"com.a", "0"}));
        check(deduped.indexOf("stopped:10:com.a")
                        == deduped.lastIndexOf("stopped:10:com.a")
                        && deduped.contains("stopped:0:com.a"),
                "force stop command dedupes per user");
        boolean failed = false;
        try {
            RootShell.forceStopCommand(java.util.Collections
                    .singletonList(new String[]{"bad;rm", "0"}));
        } catch (IllegalArgumentException e) {
            failed = true;
        }
        check(failed, "force stop rejects bad package");
    }

    private static Map<String, String> readColors(String path) {
        Map<String, String> colors = new LinkedHashMap<>();
        try {
            String text = java.nio.file.Files.readString(
                    java.nio.file.Paths.get(path));
            java.util.regex.Matcher matcher = java.util.regex.Pattern
                    .compile("<color name=\"([^\"]+)\">"
                            + "(#[0-9A-Fa-f]{6})</color>")
                    .matcher(text);
            while (matcher.find()) {
                colors.put(matcher.group(1), matcher.group(2));
            }
        } catch (Exception e) {
            throw new AssertionError("read colors " + path + ": " + e);
        }
        return colors;
    }

    private static double contrastRatio(String first, String second) {
        double a = SettingsLogic.luminance(
                Integer.parseInt(first.substring(1), 16));
        double b = SettingsLogic.luminance(
                Integer.parseInt(second.substring(1), 16));
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }

    private static void contrast() {
        String[][] pairs = {
                {"on_surface", "surface"},
                {"on_surface_variant", "surface"},
                {"on_surface_variant", "surface_container_high"},
                {"primary", "surface"},
                {"on_primary", "primary"},
                {"on_accent_solid", "accent_solid"},
                {"on_primary_container", "primary_container"},
                {"on_secondary_container", "secondary_container"},
                {"on_tertiary_container", "tertiary_container"},
                {"error", "surface"},
                {"on_error_solid", "error_solid"},
                {"on_status_active_container",
                        "status_active_container"},
                {"on_status_inactive_container",
                        "status_inactive_container"},
                {"on_status_warning_container",
                        "status_warning_container"},
        };
        for (String path : new String[]{"res/values/colors.xml",
                "res/values-night/colors.xml"}) {
            Map<String, String> colors = readColors(path);
            for (String[] pair : pairs) {
                check(colors.containsKey(pair[0])
                        && colors.containsKey(pair[1]),
                        "contrast colors present " + path + " "
                                + pair[0]);
                check(contrastRatio(colors.get(pair[0]),
                        colors.get(pair[1])) >= 4.5,
                        "contrast AA " + path + " " + pair[0]
                                + " on " + pair[1]);
            }
        }
    }

    private static void shellCommands() {
        try {
            java.nio.file.Path root = java.nio.file.Files
                    .createTempDirectory("ssaid shell test ");
            java.nio.file.Path users = root.resolve("users dir");
            java.nio.file.Path cache = root.resolve("cache dir");
            java.nio.file.Files.createDirectories(users.resolve("0"));
            java.nio.file.Files.createDirectories(users.resolve("10"));
            java.nio.file.Files.createDirectories(users.resolve("abc"));
            java.nio.file.Files.createDirectories(users.resolve("20"));
            java.nio.file.Files.createDirectories(cache);
            java.nio.file.Files.writeString(users.resolve("0")
                    .resolve("settings_ssaid.xml"), "user-zero");
            java.nio.file.Files.writeString(users.resolve("10")
                    .resolve("settings_ssaid.xml"), "user-ten");
            java.nio.file.Files.writeString(users.resolve("abc")
                    .resolve("settings_ssaid.xml"), "ignored");
            String owner = runShell("id -u")[1].trim() + ":"
                    + runShell("id -g")[1].trim();
            String[] result = runShell(SsaidStore.userFilesCommand(
                    users.toString(), cache.toString(), owner));
            check("0".equals(result[0]),
                    "shell user files exit: " + result[1]);
            check(SsaidStore.parseUserFiles(result[1]).toString()
                    .equals("[0, 10]"), "shell user files parsed");
            check(SsaidStore.parseUserFileErrors(result[1]).isEmpty(),
                    "shell user files no errors");
            check("user-zero".equals(java.nio.file.Files.readString(
                    cache.resolve("ssaid_0.raw"))),
                    "shell user zero copied");
            check("user-ten".equals(java.nio.file.Files.readString(
                    cache.resolve("ssaid_10.raw"))),
                    "shell user ten copied");
            check(!java.nio.file.Files.exists(
                    cache.resolve("ssaid_abc.raw")),
                    "shell non numeric user skipped");
            java.util.Set<java.nio.file.attribute.PosixFilePermission>
                    permissions = java.nio.file.Files
                            .getPosixFilePermissions(
                                    cache.resolve("ssaid_0.raw"));
            check(permissions.size() == 2
                    && permissions.contains(java.nio.file.attribute
                            .PosixFilePermission.OWNER_READ)
                    && permissions.contains(java.nio.file.attribute
                            .PosixFilePermission.OWNER_WRITE),
                    "shell copied file private");
            java.nio.file.Path victim = root.resolve("victim.txt");
            java.nio.file.Files.writeString(victim, "untouched");
            java.nio.file.Files.delete(cache.resolve("ssaid_0.raw"));
            java.nio.file.Files.createSymbolicLink(
                    cache.resolve("ssaid_0.raw"), victim);
            String[] relinked = runShell(SsaidStore.userFilesCommand(
                    users.toString(), cache.toString(), owner));
            check("0".equals(relinked[0]),
                    "shell symlink rerun exit: " + relinked[1]);
            check("untouched".equals(
                    java.nio.file.Files.readString(victim)),
                    "shell symlink target untouched");
            check("user-zero".equals(java.nio.file.Files.readString(
                    cache.resolve("ssaid_0.raw"))),
                    "shell symlink replaced by copy");
            String[] missing = runShell(SsaidStore.userFilesCommand(
                    root.resolve("no such dir").toString(),
                    cache.toString(), owner));
            check(!"0".equals(missing[0]),
                    "shell missing users dir fails");

            java.nio.file.Path stubPm = root.resolve("pm stub");
            java.nio.file.Files.writeString(stubPm,
                    "#!/bin/sh\n"
                            + "case \"$*\" in\n"
                            + "*\" -u \"*) echo "
                            + "\"package:/data/app/com.gone-1/base.apk"
                            + "=com.gone uid:10456\" ;;\n"
                            + "*) echo "
                            + "\"package:/data/app/com.a-1/base.apk"
                            + "=com.a uid:10123\" ;;\n"
                            + "esac\n");
            check(stubPm.toFile().setExecutable(true),
                    "shell stub pm executable");
            String[] listing = runShell(RootShell.allPackagesCommand(
                    users.toString(),
                    "'" + stubPm.toString() + "'"));
            check("0".equals(listing[0]),
                    "shell root listing exit: " + listing[1]);
            AppCatalog.RootListing parsed = AppCatalog
                    .parseRootPackageListing(listing[1]);
            check(parsed.users.toString().equals("[0, 10, 20]"),
                    "shell root listing users");
            check(parsed.section(0, false).get("com.a") == 10123,
                    "shell root listing installed");
            check(parsed.section(0, true).containsKey("com.gone"),
                    "shell root listing uninstalled");
            check("/data/app/com.a-1/base.apk".equals(
                    parsed.paths.get("0|com.a"))
                            && "/data/app/com.a-1/base.apk".equals(
                                    parsed.pathFor(0, "com.a")),
                    "shell root listing apk path keyed by user");

            java.nio.file.Path binDir = root.resolve("bin dir");
            java.nio.file.Files.createDirectories(binDir);
            java.nio.file.Path tool = binDir.resolve("abx2xml");
            java.nio.file.Files.writeString(tool, "stub");
            check(tool.toFile().setExecutable(true),
                    "shell stub tool executable");
            String[] probe = runShell(
                    SsaidStore.converterProbeCommand("abx2xml",
                            root.resolve("empty").toString(),
                            binDir.toString()));
            check(probe[1].contains(tool.toString()),
                    "shell converter probe finds tool");
            boolean failed = false;
            try {
                SsaidStore.converterProbeCommand("rm -rf /",
                        binDir.toString());
            } catch (IllegalArgumentException e) {
                failed = true;
            }
            check(failed, "shell converter probe rejects bad tool");

            java.nio.file.Path probeBin = root.resolve("probe bin");
            java.nio.file.Files.createDirectories(probeBin);
            java.nio.file.Files.writeString(probeBin.resolve("pm"),
                    "#!/bin/sh\n"
                            + "echo package:com.rapli.mambosu\n"
                            + "echo package:com.example.other\n"
                            + "echo package:com.topjohnwu.magisk\n");
            java.nio.file.Files.writeString(probeBin.resolve("su"),
                    "#!/bin/sh\necho stub-su 1.0\n");
            check(probeBin.resolve("pm").toFile().setExecutable(true),
                    "shell stub probe pm executable");
            check(probeBin.resolve("su").toFile().setExecutable(true),
                    "shell stub probe su executable");
            String[] probeResult = runShell("PATH='"
                    + probeBin + "':\"$PATH\"; export PATH; "
                    + RootManager.probeCommand());
            check(probeResult[1].contains("pkg:com.rapli.mambosu"),
                    "shell root probe finds manager: "
                            + probeResult[1]);
            check(probeResult[1].contains(
                    "pkg:com.topjohnwu.magisk"),
                    "shell root probe finds second manager");
            check(!probeResult[1].contains("com.example.other"),
                    "shell root probe ignores other packages");

            String[] storeCopy = runShell(
                    SsaidStore.userFilesCommand(users.toString(),
                            cache.toString(), owner));
            check(SsaidStore.parseUserFiles(storeCopy[1])
                    .toString().equals("[0, 10]"),
                    "shell store users: " + storeCopy[1]);
            check(java.nio.file.Files.readString(
                    cache.resolve("ssaid_0.raw")).equals("user-zero"),
                    "shell store copy");
            check(!RootManager.probeCommand().contains("su --version"),
                    "shell root probe has no nested su spawn");
        } catch (Exception e) {
            throw new AssertionError("shell commands failed: " + e);
        }
    }

    private static void v138() {
        check(HookSettingLogic.classify(true, "10123", false)
                == HookSettingLogic.CANONICAL,
                "canonical exact class");
        check(HookSettingLogic.classify(true, "android_id", false)
                == HookSettingLogic.CANONICAL,
                "canonical exact class android_id name");
        check(HookSettingLogic.classify(false, "10123", false)
                == HookSettingLogic.CANONICAL,
                "canonical uid name subclass");
        check(HookSettingLogic.classify(false, null, true)
                == HookSettingLogic.CANONICAL,
                "canonical null setting");
        check(HookSettingLogic.classify(false, "android_id", false)
                == HookSettingLogic.MASCARADE,
                "masquerade subclass");
        check(HookSettingLogic.classifyClassName(
                HookSettingLogic.SETTING_CLASS, "10123", false)
                == HookSettingLogic.CANONICAL,
                "canonical class name");
        check(HookSettingLogic.classifyClassName(
                HookSettingLogic.SETTING_CLASS + "$1",
                "android_id", false)
                == HookSettingLogic.MASCARADE,
                "masquerade anonymous class name");
        check(HookSettingLogic.shouldClone(
                HookSettingLogic.CANONICAL, true),
                "clone canonical with override");
        check(!HookSettingLogic.shouldClone(
                HookSettingLogic.CANONICAL, false),
                "no clone canonical without override");
        check(!HookSettingLogic.shouldMutateInPlace(
                HookSettingLogic.CANONICAL, true),
                "never mutate canonical in place");
        check(HookSettingLogic.shouldMutateInPlace(
                HookSettingLogic.MASCARADE, false),
                "masquerade restore in place");

        String signal = SettingsLogic.formatHookSignal(
                2, 1234, 987654L, false);
        check("2:1234:987654".equals(signal), "signal format");
        SettingsLogic.HookSignal parsed =
                SettingsLogic.parseHookSignal(signal);
        check(parsed.candidate() && parsed.hasSessionToken()
                && parsed.pid == 1234
                && parsed.startTicks == 987654L,
                "signal parse token");
        check(SettingsLogic.hookConfirmedFromProperty(signal),
                "signal candidate confirmed parse");
        String cloneSignal = SettingsLogic.formatHookSignal(
                2, 1234, 987654L, true);
        check(SettingsLogic.parseHookSignal(cloneSignal).cloneFailed
                && !SettingsLogic.hookConfirmedFromProperty(
                        cloneSignal),
                "clone failed never confirmed");
        check(SettingsLogic.parseHookSignal("2").legacy
                && SettingsLogic.hookConfirmedFromProperty("2"),
                "legacy signal compatible");
        check(SettingsLogic.hookConfirmedFromProperty("2:0:0"),
                "tokenless new signal parses as candidate");
        check(!SettingsLogic.parseHookSignal("2:0:0")
                .hasSessionToken(), "zero token rejected");
        check(!SettingsLogic.hookConfirmedFromProperty("2:1:2:bad"),
                "bad signal suffix rejected");
        StringBuilder stat = new StringBuilder("1234 (system_server) S");
        for (int i = 0; i < 18; i++) {
            stat.append(" 1");
        }
        stat.append(" 987654 5");
        check(SettingsLogic.procStatStartTicks(stat.toString())
                == 987654L, "proc stat start ticks");
        check(SettingsLogic.hookSessionMatches(parsed,
                stat.toString()), "session token matches");
        check(!SettingsLogic.hookSessionMatches(parsed,
                stat.toString().replace("987654", "111111")),
                "stale session token rejected");
        check(SettingsLogic.procStatStartTicks("junk") == -1L,
                "proc stat junk");

        Set<String> migrated = AppLibraryLogic.parseFavorites(
                "com.a,10|com.a,10|com.b,bad|com.c,-1|com.d,|com.e");
        check(migrated.size() == 3
                && AppLibraryLogic.isFavorite(migrated, 0, "com.a")
                && AppLibraryLogic.isFavorite(migrated, 10, "com.a")
                && AppLibraryLogic.isFavorite(migrated, 10, "com.b"),
                "favorites migration mixed");

        try {
            java.nio.file.Path root = java.nio.file.Files
                    .createTempDirectory("ssaid v138");
            java.nio.file.Path legacy = root.resolve("legacy");
            java.nio.file.Path internal = root.resolve("internal");
            java.nio.file.Files.createDirectories(legacy);
            java.nio.file.Files.createDirectories(internal);
            String name = "settings_ssaid-user0-20260101-000000.bak";
            java.nio.file.Files.writeString(
                    legacy.resolve(name), "backup-one");
            java.nio.file.Files.writeString(legacy.resolve(
                    "settings_ssaid-user10-20260101-000000.bak"),
                    "backup-ten");
            java.nio.file.Files.writeString(
                    legacy.resolve("notes.txt"), "keep");
            BackupLogic.MigrationResult result =
                    BackupLogic.migrateBackups(legacy.toFile(),
                            internal.toFile());
            check(result.migrated == 2 && result.retained == 0,
                    "backup migration count");
            check("backup-one".equals(java.nio.file.Files
                    .readString(internal.resolve(name))),
                    "backup migration content verified");
            check(!java.nio.file.Files.exists(legacy.resolve(name))
                    && java.nio.file.Files.exists(
                            legacy.resolve("notes.txt")),
                    "backup migration deletes external backup only");
            check(BackupLogic.listBackups(internal.toFile(),
                    legacy.toFile()).size() == 2,
                    "backup list internal");
            java.nio.file.Files.writeString(
                    legacy.resolve(name), "different");
            BackupLogic.MigrationResult collision =
                    BackupLogic.migrateBackups(legacy.toFile(),
                            internal.toFile());
            check(collision.migrated == 1
                    && collision.retained == 0,
                    "backup migration collision migrated");
            check(BackupLogic.listBackups(internal.toFile(),
                    legacy.toFile()).size() == 3,
                    "backup collision retained as legacy copy listed");
            check("backup-one".equals(java.nio.file.Files
                    .readString(internal.resolve(name))),
                    "backup collision does not overwrite");
            java.nio.file.Path payload = root.resolve("payload");
            java.nio.file.Path target = root.resolve("target");
            java.nio.file.Path tmp = root.resolve("target.tmp");
            java.nio.file.Files.writeString(payload, "new-doc");
            java.nio.file.Files.writeString(target, "old-doc");
            byte[] oldBytes = "old-doc".getBytes(
                    java.nio.charset.StandardCharsets.UTF_8);
            String sha = SsaidStore.hashHex("SHA-256", oldBytes);
            String md5 = SsaidStore.hashHex("MD5", oldBytes);
            check(sha != null && sha.length() == 64
                    && md5 != null && md5.length() == 32,
                    "hash hex lengths");
            String command = SsaidStore.preCommitWriteCommand(
                    payload.toString(), tmp.toString(),
                    target.toString(), sha, md5);
            check(command.indexOf("sha256sum")
                    < command.indexOf("then mv")
                    && command.contains(SsaidStore.CHANGED_MARKER)
                    && command.contains("exit "
                            + SsaidStore.CHANGED_EXIT_CODE),
                    "hash guard before mv");
            String[] okRun = runShell(command.replace(
                    "chown system:system", "true"));
            check("0".equals(okRun[0])
                    && "new-doc".equals(java.nio.file.Files
                            .readString(target)),
                    "hash guard matching file moves: " + okRun[1]);
            java.nio.file.Files.writeString(target, "system-new");
            String[] changedRun = runShell(command.replace(
                    "chown system:system", "true"));
            check(String.valueOf(SsaidStore.CHANGED_EXIT_CODE)
                    .equals(changedRun[0])
                    && changedRun[1].contains(
                            SsaidStore.CHANGED_MARKER)
                    && "system-new".equals(java.nio.file.Files
                            .readString(target))
                    && !java.nio.file.Files.exists(tmp),
                    "hash guard mismatch aborts without overwrite");
            check(SsaidStore.isConcurrentChange(
                    SsaidStore.CHANGED_EXIT_CODE,
                    SsaidStore.CHANGED_MARKER),
                    "concurrent change distinct");
            check(!SsaidStore.isConcurrentChange(1,
                    SsaidStore.CHANGED_MARKER),
                    "concurrent change needs exit code");
            String backupCommand = SsaidStore.backupCopyCommand(
                    "/data/system/users/0/settings_ssaid.xml",
                    "/internal/backups/x.bak", "/internal/backups",
                    10123);
            check(backupCommand.contains(
                    "restorecon '/internal/backups/x.bak'")
                    && backupCommand.contains(
                            "restorecon '/internal/backups'"),
                    "backup copy restorecon");
        } catch (Exception e) {
            throw new AssertionError("v138 failed: " + e);
        }
    }

    private static void v139() {
        PendingResultLogic.Result single =
                new PendingResultLogic.Result();
        single.kind = PendingResultLogic.KIND_SINGLE;
        single.packageName = "com.a";
        single.userId = 10;
        single.newId = "1111111111111111";
        single.previousId = "aaaaaaaaaaaaaaaa";
        single.restore = false;
        single.instantKind = "unconfirmed";
        single.cleared = true;
        single.backup = "backup\tname\n.bak";
        single.warning = "warn\u00e9";
        PendingResultLogic.Result decodedSingle =
                PendingResultLogic.decode(
                        PendingResultLogic.encode(single));
        check(decodedSingle != null
                        && decodedSingle.userId == 10
                        && "com.a".equals(decodedSingle.packageName)
                        && "1111111111111111".equals(
                                decodedSingle.newId)
                        && "aaaaaaaaaaaaaaaa".equals(
                                decodedSingle.previousId)
                        && decodedSingle.cleared
                        && single.backup.equals(decodedSingle.backup)
                        && single.warning.equals(
                                decodedSingle.warning),
                "pending single result roundtrip");
        PendingResultLogic.Result batch =
                new PendingResultLogic.Result();
        batch.kind = PendingResultLogic.KIND_BATCH;
        batch.restore = false;
        batch.overridesOk = false;
        PendingResultLogic.Outcome outcome =
                new PendingResultLogic.Outcome();
        outcome.success = true;
        outcome.backup = "b.bak";
        outcome.groupUserId = 10;
        outcome.previousId = null;
        outcome.newId = "2222222222222222";
        outcome.members.add(new PendingResultLogic.Member(
                10, "com.a", "App\tA\n\u0633", true));
        outcome.members.add(new PendingResultLogic.Member(
                10, "com.b", "App B", false));
        outcome.selectedKeys.add("10|com.a");
        batch.outcomes.add(outcome);
        PendingResultLogic.Result decodedBatch =
                PendingResultLogic.decode(
                        PendingResultLogic.encode(batch));
        check(decodedBatch != null && !decodedBatch.overridesOk
                        && decodedBatch.outcomes.size() == 1
                        && decodedBatch.outcomes.get(0).members
                                .size() == 2
                        && "App\tA\n\u0633".equals(decodedBatch
                                .outcomes.get(0).members.get(0).label)
                        && decodedBatch.outcomes.get(0).previousId
                                == null
                        && decodedBatch.outcomes.get(0).selectedKeys
                                .toString().equals("[10|com.a]"),
                "pending batch result roundtrip");
        PendingResultLogic.Result message =
                new PendingResultLogic.Result();
        message.kind = PendingResultLogic.KIND_MESSAGE;
        message.message = "done\nnow";
        message.dataChanged = true;
        PendingResultLogic.Result decodedMessage =
                PendingResultLogic.decode(
                        PendingResultLogic.encode(message));
        check(decodedMessage != null && decodedMessage.dataChanged
                        && "done\nnow".equals(decodedMessage.message),
                "pending message roundtrip");
        PendingResultLogic.Result imported =
                new PendingResultLogic.Result();
        imported.kind = PendingResultLogic.KIND_IMPORT;
        imported.importJson = "{\"entries\":[]}";
        check("{\"entries\":[]}".equals(PendingResultLogic.decode(
                        PendingResultLogic.encode(imported))
                        .importJson),
                "pending import roundtrip");
        check(PendingResultLogic.decode(null) == null
                        && PendingResultLogic.decode("junk") == null
                        && PendingResultLogic.decode(
                                "v1\nsingle\t0\tbad") == null,
                "pending result invalid rejected");
        PendingResultLogic.EditorState editor =
                new PendingResultLogic.EditorState();
        editor.userId = 10;
        editor.packageName = "com.a";
        editor.typedId = "abc123";
        editor.clearData = true;
        editor.forceStop = false;
        PendingResultLogic.EditorState decodedEditor =
                PendingResultLogic.decodeEditor(
                        PendingResultLogic.encodeEditor(editor));
        check(decodedEditor != null && decodedEditor.userId == 10
                        && "abc123".equals(decodedEditor.typedId)
                        && decodedEditor.clearData
                        && !decodedEditor.forceStop,
                "editor sheet state roundtrip");
        PendingResultLogic.BatchState batchState =
                new PendingResultLogic.BatchState();
        batchState.preview = true;
        batchState.selectedKeys.add("0|com.a");
        batchState.selectedKeys.add("10|com.a");
        batchState.previewIds.put("0|digest|d1",
                "3333333333333333");
        PendingResultLogic.BatchState decodedBatchState =
                PendingResultLogic.decodeBatch(
                        PendingResultLogic.encodeBatch(batchState));
        check(decodedBatchState != null && decodedBatchState.preview
                        && decodedBatchState.selectedKeys.size() == 2
                        && "3333333333333333".equals(
                                decodedBatchState.previewIds.get(
                                        "0|digest|d1")),
                "batch sheet state roundtrip");
        check(HookCandidateLogic.order(
                        java.util.Arrays.asList("com.z", "com.a"),
                        java.util.Arrays.asList("com.m", "com.z",
                                "com.a", "com.m"))
                        .toString().equals("[com.a, com.z, com.m]"),
                "hook candidates identified first deterministic");
        check(HookCandidateLogic.candidateSet("com.z",
                        java.util.Arrays.asList("com.m", "com.a",
                                "com.z"))
                        .toString().equals("[com.z, com.a, com.m]"),
                "hook candidate set identified first sorted rest");
        check(ExportLogic.deletePendingOnDestroy(true, false)
                        && !ExportLogic.deletePendingOnDestroy(
                                false, false)
                        && !ExportLogic.deletePendingOnDestroy(
                                true, true),
                "pending export deleted on finish not rotation");
        check(ExportLogic.deletePendingOnFreshCreate(false)
                        && !ExportLogic.deletePendingOnFreshCreate(
                                true),
                "pending export orphan cleanup fresh create only");
        check("x.csv".equals(ExportLogic.safeFileName(
                        "../x.csv"))
                        && "export.bin".equals(
                                ExportLogic.safeFileName("..")),
                "share staging safe file name");
        check(ExportLogic.staleShareNames(
                        java.util.Arrays.asList("a.csv", "b.csv",
                                "a.csv"), "b.csv")
                        .toString().equals("[a.csv]"),
                "share staging stale copies pruned");
        AppCatalog.RootListing paths =
                AppCatalog.parseRootPackageListing(
                        "@user 0 0\n"
                                + "package:/data/app/a0/base.apk"
                                + "=com.a uid:10101\n"
                                + "@user 10 0\n"
                                + "package:/data/app/a10/base.apk"
                                + "=com.a uid:1010101\n"
                                + "@user 10 1\n"
                                + "package:/data/app/a10-old/base.apk"
                                + "=com.a uid:1010101\n");
        check("/data/app/a0/base.apk".equals(
                        paths.pathFor(0, "com.a"))
                        && "/data/app/a10/base.apk".equals(
                                paths.pathFor(10, "com.a"))
                        && "/data/app/a0/base.apk".equals(
                                paths.pathForAny("com.a")),
                "catalog apk paths keyed by user");
        AppEntry a = batchApp("com.a", 10101, 0,
                "aaaaaaaaaaaaaaaa", "digest-1");
        AppEntry b = batchApp("com.b", 10102, 0,
                "aaaaaaaaaaaaaaaa", "digest-1");
        Map<String, String> previewIds = new LinkedHashMap<>();
        previewIds.put(BatchLogic.groupKey(a),
                "4444444444444444");
        BatchLogic.Plan restoredPlan = BatchLogic.planWithPreviewIds(
                java.util.Arrays.asList(a, b),
                java.util.Collections.singletonList(a),
                new LinkedHashMap<>(), previewIds);
        check(restoredPlan.groups.size() == 1
                        && "4444444444444444".equals(
                                restoredPlan.groups.get(0).newId),
                "batch preview id restored not regenerated");
    }

    private static void auditRegressions() {
        check(!OverrideKeys.isUserKey("u\u0660:com.example.app"),
                "OverrideKeys rejects Arabic-Indic digit");
        check(!OverrideKeys.isUserKey("u\u0661\u0660:com.example.app"),
                "OverrideKeys rejects multi Arabic-Indic digits");
        check(OverrideKeys.isUserKey("u0:com.example.app"),
                "OverrideKeys accepts ASCII user 0");
        check(OverrideKeys.isUserKey("u10:com.example.app"),
                "OverrideKeys accepts ASCII user 10");

        boolean rejectedArabicVersion = false;
        try {
            TransferLogic.decode(
                    "{\"format\":\"ssaid-changer-overrides\",\"version\":\u0661,\"entries\":[]}");
        } catch (IllegalArgumentException expected) {
            rejectedArabicVersion = true;
        }
        check(rejectedArabicVersion,
                "TransferLogic rejects Arabic-Indic version digit");

        boolean rejectedArabicUserId = false;
        try {
            TransferLogic.decode(
                    "{\"format\":\"ssaid-changer-overrides\",\"version\":1,\"entries\":["
                            + "{\"userId\":\u0660,\"package\":\"com.example.app\","
                            + "\"override\":\"0123456789abcdef\"}]}");
        } catch (IllegalArgumentException expected) {
            rejectedArabicUserId = true;
        }
        check(rejectedArabicUserId,
                "TransferLogic rejects Arabic-Indic userId digit");

        String preCommit = SsaidStore.preCommitWriteCommand(
                "/cache/out.abx",
                "/data/system/users/0/settings_ssaid.xml.tmp-ssaid",
                "/data/system/users/0/settings_ssaid.xml",
                "abc123", "def456");
        int rmPos = preCommit.indexOf("rm -f ");
        int cpPos = preCommit.indexOf(" && cp ");
        check(rmPos == 0 && cpPos > rmPos,
                "preCommitWriteCommand cleans stale tmp file before cp");
        check(preCommit.contains("chmod 660 ")
                        && preCommit.contains("chown system:system ")
                        && preCommit.contains("restorecon ")
                        && preCommit.contains("mv "),
                "preCommitWriteCommand preserves permissions, ownership, SELinux, and atomic mv");

        check("export.bin".equals(ExportLogic.safeFileName("")),
                "ExportLogic empty name fallback");
        check("export.bin".equals(ExportLogic.safeFileName(".")),
                "ExportLogic dot fallback");
        check("export.bin".equals(ExportLogic.safeFileName("..")),
                "ExportLogic dotdot fallback");
        check("file.csv".equals(ExportLogic.safeFileName("dir\\sub\\file.csv")),
                "ExportLogic strips backslash traversal");
    }
}
