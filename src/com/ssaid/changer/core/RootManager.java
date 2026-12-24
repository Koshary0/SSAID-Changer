package com.ssaid.changer.core;

import java.util.Map;
import java.util.Set;

public final class RootManager {
    public static final String MAMBOSU = "MamboSU";
    public static final String RESUKISU = "ReSukiSU";
    public static final String SUKISU_ULTRA = "SukiSU Ultra";
    public static final String SUKISU_NOVA = "SukiSU Nova";
    public static final String KERNELSU_NEXT = "KernelSU Next";
    public static final String KERNELSU = "KernelSU";
    public static final String KITSUNE_MASK = "Kitsune Mask";
    public static final String MAGISK_ALPHA = "Magisk Alpha";
    public static final String MAGISK = "Magisk";
    public static final String FOLKPATCH = "FolkPatch";
    public static final String APATCH_NEXT = "APatch Next";
    public static final String APATCH = "APatch";
    public static final String UNKNOWN = "Unknown";

    public static final String PKG_MAMBOSU = "com.rapli.mambosu";
    public static final String PKG_SUKISU_ULTRA = "com.sukisu.ultra";
    public static final String PKG_SUKISU_NOVA = "com.sukisu.nova";
    public static final String PKG_KERNELSU_NEXT = "com.rifsxd.ksunext";
    public static final String PKG_KERNELSU = "me.weishu.kernelsu";
    public static final String PKG_KITSUNE_MASK =
            "io.github.huskydg.magisk";
    public static final String PKG_MAGISK = "com.topjohnwu.magisk";
    public static final String PKG_FOLKPATCH = "me.yuki.folk";
    public static final String PKG_APATCH = "me.bmax.apatch";

    public static final String[] MANAGER_PACKAGES = {
            PKG_MAMBOSU, PKG_SUKISU_ULTRA, PKG_SUKISU_NOVA,
            PKG_KERNELSU_NEXT, PKG_KERNELSU, PKG_KITSUNE_MASK,
            PKG_MAGISK, PKG_FOLKPATCH, PKG_APATCH,
    };

    private static final int FAMILY_KERNELSU = 0;
    private static final int FAMILY_MAGISK = 1;
    private static final int FAMILY_APATCH = 2;

    private static final String[] FORK_NAMES = {
            MAMBOSU, RESUKISU, SUKISU_ULTRA, SUKISU_NOVA,
            KERNELSU_NEXT, KITSUNE_MASK, MAGISK_ALPHA, FOLKPATCH,
            APATCH_NEXT,
    };
    private static final String[] FORK_PACKAGES = {
            PKG_MAMBOSU, null, PKG_SUKISU_ULTRA, PKG_SUKISU_NOVA,
            PKG_KERNELSU_NEXT, PKG_KITSUNE_MASK, null, PKG_FOLKPATCH,
            null,
    };
    private static final int[] FORK_FAMILIES = {
            FAMILY_KERNELSU, FAMILY_KERNELSU, FAMILY_KERNELSU,
            FAMILY_KERNELSU, FAMILY_KERNELSU, FAMILY_MAGISK,
            FAMILY_MAGISK, FAMILY_APATCH, FAMILY_APATCH,
    };
    private static final String[] GENERIC_NAMES = {
            KERNELSU, MAGISK, APATCH,
    };
    private static final String[] GENERIC_PACKAGES = {
            PKG_KERNELSU, PKG_MAGISK, PKG_APATCH,
    };
    private static final String[][] LABEL_ALIASES = {
            {"magisk delta", KITSUNE_MASK},
            {"kitsune magisk", KITSUNE_MASK},
    };

    private RootManager() {}

    public static String probePathsCommand() {
        return "for p in /data/adb/magisk /data/adb/magisk.db"
                + " /data/adb/ksu /data/adb/ksud /data/adb/ap"
                + " /data/adb/apd /data/adb/apatch /data/adb/mambosu;"
                + " do if [ -e \"$p\" ]; then echo \"path:$p\"; fi; done;"
                + " if [ -r /data/adb/ksu/.manager_uid ]; then"
                + " echo \"manager_uid:$(cat"
                + " /data/adb/ksu/.manager_uid 2>/dev/null)\"; fi;"
                + " true";
    }

    public static String probeCommand() {
        StringBuilder command = new StringBuilder(
                probePathsCommand());
        command.append("; pkgs=$(pm list packages 2>/dev/null);");
        command.append(" printf '%s\\n' \"$pkgs\""
                + " | grep -x -F");
        for (String pkg : MANAGER_PACKAGES) {
            command.append(" -e 'package:").append(pkg).append("'");
        }
        command.append(" 2>/dev/null"
                + " | sed 's/^package:/pkg:/'; true");
        return command.toString();
    }

    public static java.util.Set<String> parseProbePackages(
            String output) {
        java.util.Set<String> packages =
                new java.util.LinkedHashSet<>();
        if (output == null) {
            return packages;
        }
        for (String rawLine : output.split("\n")) {
            String line = rawLine.trim();
            if (line.startsWith("pkg:")) {
                packages.add(line.substring(4).trim());
            }
        }
        return packages;
    }

    public static int parseManagerUid(String output) {
        if (output == null) {
            return -1;
        }
        for (String rawLine : output.split("\n")) {
            String line = rawLine.trim();
            if (line.startsWith("manager_uid:")) {
                try {
                    return Integer.parseInt(
                            line.substring(12).trim());
                } catch (NumberFormatException e) {
                    return -1;
                }
            }
        }
        return -1;
    }

    public static String nameForPackage(String packageName) {
        if (packageName == null) {
            return null;
        }
        for (int i = 0; i < FORK_NAMES.length; i++) {
            if (packageName.equals(FORK_PACKAGES[i])) {
                return FORK_NAMES[i];
            }
        }
        for (int i = 0; i < GENERIC_NAMES.length; i++) {
            if (packageName.equals(GENERIC_PACKAGES[i])) {
                return GENERIC_NAMES[i];
            }
        }
        return null;
    }

    public static java.util.Set<String> parseProbeOutput(String output) {
        java.util.Set<String> paths = new java.util.LinkedHashSet<>();
        if (output == null) {
            return paths;
        }
        for (String rawLine : output.split("\n")) {
            String line = rawLine.trim();
            if (line.startsWith("path:")) {
                paths.add(line.substring("path:".length()).trim());
            }
        }
        return paths;
    }

    public static String labelMatch(String label) {
        if (label == null) {
            return null;
        }
        String normalized = label.trim()
                .toLowerCase(java.util.Locale.ROOT)
                .replace('-', ' ');
        for (String[] alias : LABEL_ALIASES) {
            if (normalized.equals(alias[0])
                    || normalized.equals(alias[0] + " manager")) {
                return alias[1];
            }
        }
        for (String name : FORK_NAMES) {
            String candidate = name.toLowerCase(java.util.Locale.ROOT);
            if (normalized.equals(candidate)
                    || normalized.equals(candidate + " manager")) {
                return name;
            }
        }
        for (String name : GENERIC_NAMES) {
            String candidate = name.toLowerCase(java.util.Locale.ROOT);
            if (normalized.equals(candidate)
                    || normalized.equals(candidate + " manager")) {
                return name;
            }
        }
        return null;
    }

    public static String classify(Set<String> installedPackages,
                                  Set<String> existingPaths) {
        return classify(installedPackages, existingPaths, null, null);
    }

    public static String classify(Set<String> installedPackages,
                                  Set<String> existingPaths,
                                  Map<String, String> labelsByPackage,
                                  Set<String> labelNames) {
        Set<String> packages = installedPackages == null
                ? java.util.Collections.emptySet() : installedPackages;
        Set<String> paths = existingPaths == null
                ? java.util.Collections.emptySet() : existingPaths;
        Set<String> labels = labelNames == null
                ? java.util.Collections.emptySet() : labelNames;
        int family = familyFromPaths(paths);
        if (family >= 0) {
            String fork = forkInFamily(family, packages, labels,
                    labelsByPackage);
            if (fork != null) {
                return fork;
            }
            String label = findLabel(labels, GENERIC_NAMES[family]);
            if (label != null) {
                return label;
            }
            return displayName(labelsByPackage,
                    GENERIC_PACKAGES[family], GENERIC_NAMES[family]);
        }
        for (int i = 0; i < FORK_NAMES.length; i++) {
            String label = findLabel(labels, FORK_NAMES[i]);
            if (label != null) {
                return label;
            }
        }
        for (int i = 0; i < FORK_NAMES.length; i++) {
            if (FORK_PACKAGES[i] != null
                    && packages.contains(FORK_PACKAGES[i])) {
                return displayName(labelsByPackage, FORK_PACKAGES[i],
                        FORK_NAMES[i]);
            }
        }
        for (int i = 0; i < GENERIC_NAMES.length; i++) {
            if (packages.contains(GENERIC_PACKAGES[i])) {
                return displayName(labelsByPackage,
                        GENERIC_PACKAGES[i], GENERIC_NAMES[i]);
            }
            String label = findLabel(labels, GENERIC_NAMES[i]);
            if (label != null) {
                return label;
            }
        }
        return UNKNOWN;
    }

    private static int familyFromPaths(Set<String> paths) {
        if (paths.contains("/data/adb/ap")
                || paths.contains("/data/adb/apd")
                || paths.contains("/data/adb/apatch")) {
            return FAMILY_APATCH;
        }
        if (paths.contains("/data/adb/magisk")
                || paths.contains("/data/adb/magisk.db")) {
            return FAMILY_MAGISK;
        }
        if (paths.contains("/data/adb/ksu")
                || paths.contains("/data/adb/ksud")
                || paths.contains("/data/adb/mambosu")) {
            return FAMILY_KERNELSU;
        }
        return -1;
    }

    private static String forkInFamily(int family,
                                       Set<String> packages,
                                       Set<String> labels,
                                       Map<String, String> byPackage) {
        for (int i = 0; i < FORK_NAMES.length; i++) {
            if (FORK_FAMILIES[i] != family) {
                continue;
            }
            String label = findLabel(labels, FORK_NAMES[i]);
            if (label != null) {
                return label;
            }
        }
        for (int i = 0; i < FORK_NAMES.length; i++) {
            if (FORK_FAMILIES[i] == family
                    && FORK_PACKAGES[i] != null
                    && packages.contains(FORK_PACKAGES[i])) {
                return displayName(byPackage, FORK_PACKAGES[i],
                        FORK_NAMES[i]);
            }
        }
        return null;
    }

    private static String findLabel(Set<String> labels, String name) {
        for (String label : labels) {
            if (name.equals(labelMatch(label))) {
                return label.trim();
            }
        }
        return null;
    }

    private static String displayName(
            Map<String, String> labelsByPackage, String packageName,
            String fallback) {
        if (labelsByPackage != null) {
            String label = labelsByPackage.get(packageName);
            if (label != null && !label.trim().isEmpty()
                    && !label.trim().equals(packageName)) {
                return label.trim();
            }
        }
        return fallback;
    }
}
