package com.ssaid.changer.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class AppCatalog {
    public static final int STATE_HAS_ENTRY = 0;
    public static final int STATE_SHARED_ENTRY = 1;
    public static final int STATE_NO_ENTRY = 2;
    public static final int STATE_NOT_LOADED = 3;
    public static final int STATE_UNRESOLVED = 4;
    public static final int STATE_OTHER_USER_NO_FILE = 5;

    public static final int PER_USER_RANGE = 100000;
    public static final int UNKNOWN_UID = -1;

    private AppCatalog() {}

    public static Map<String, Integer> parsePmListPackages(String output) {
        Map<String, Integer> packages = new LinkedHashMap<>();
        if (output == null) {
            return packages;
        }
        for (String rawLine : output.split("\n")) {
            String line = rawLine.trim();
            if (!line.startsWith("package:")) {
                continue;
            }
            String rest = line.substring("package:".length()).trim();
            if (rest.isEmpty()) {
                continue;
            }
            String[] tokens = rest.split("\\s+");
            String name = tokens[0];
            int equals = name.lastIndexOf('=');
            if (equals >= 0 && equals + 1 < name.length()) {
                name = name.substring(equals + 1);
            }
            if (name.isEmpty() || name.contains("/")) {
                continue;
            }
            int uid = UNKNOWN_UID;
            for (int i = 1; i < tokens.length; i++) {
                if (tokens[i].startsWith("uid:")) {
                    uid = parseUid(tokens[i].substring("uid:".length()));
                }
            }
            Integer existing = packages.get(name);
            if (existing == null || (existing == UNKNOWN_UID && uid != UNKNOWN_UID)) {
                packages.put(name, uid);
            }
        }
        return packages;
    }

    public static int parseUid(String value) {
        if (value == null) {
            return UNKNOWN_UID;
        }
        String first = value.trim().split(",")[0].trim();
        try {
            int uid = Integer.parseInt(first);
            return uid > 0 ? uid : UNKNOWN_UID;
        } catch (NumberFormatException ignored) {
            return UNKNOWN_UID;
        }
    }

    public static String parsePmPath(String output) {
        if (output == null) {
            return null;
        }
        for (String rawLine : output.split("\n")) {
            String line = rawLine.trim();
            if (line.startsWith("package:")) {
                String path = line.substring("package:".length()).trim();
                if (path.startsWith("/") && path.endsWith(".apk")) {
                    return path;
                }
            }
        }
        return null;
    }

    public static List<Integer> parseUserIds(String output) {
        List<Integer> users = new ArrayList<>();
        if (output != null) {
            for (String token : output.trim().split("\\s+")) {
                try {
                    int user = Integer.parseInt(token);
                    if (user >= 0 && !users.contains(user)) {
                        users.add(user);
                    }
                } catch (NumberFormatException ignored) {

                }
            }
        }
        users.sort(null);
        return users;
    }

    public static final class RootListing {
        public final List<Integer> users = new ArrayList<>();
        public final Map<String, Map<String, Integer>> sections =
                new LinkedHashMap<>();
        public final Map<String, String> paths =
                new LinkedHashMap<>();

        public Map<String, Integer> section(int userId,
                                            boolean uninstalled) {
            Map<String, Integer> section =
                    sections.get(userId + "|" + (uninstalled ? 1 : 0));
            return section == null
                    ? new LinkedHashMap<>() : section;
        }

        public String pathFor(int userId, String packageName) {
            return paths.get(userId + "|" + packageName);
        }

        public String pathForAny(String packageName) {
            String bestKey = null;
            String bestPath = null;
            int bestUser = Integer.MAX_VALUE;
            for (Map.Entry<String, String> entry : paths.entrySet()) {
                String key = entry.getKey();
                int cut = key.indexOf('|');
                if (cut <= 0
                        || !packageName.equals(key.substring(cut + 1))) {
                    continue;
                }
                try {
                    int user = Integer.parseInt(key.substring(0, cut));
                    if (user < bestUser) {
                        bestUser = user;
                        bestKey = key;
                        bestPath = entry.getValue();
                    }
                } catch (NumberFormatException ignored) {

                }
            }
            return bestKey == null ? null : bestPath;
        }
    }

    public static RootListing parseRootPackageListing(String output) {
        RootListing listing = new RootListing();
        if (output == null) {
            return listing;
        }
        StringBuilder sectionText = null;
        String sectionKey = null;
        for (String rawLine : output.split("\n")) {
            String line = rawLine.trim();
            if (line.startsWith("@user ")) {
                if (sectionKey != null) {
                    listing.sections.put(sectionKey,
                            parsePmListPackages(sectionText.toString()));
                    collectPaths(listing, sectionUser(sectionKey),
                            sectionText.toString());
                }
                String[] tokens = line.split("\\s+");
                sectionKey = null;
                sectionText = new StringBuilder();
                if (tokens.length == 3) {
                    try {
                        int user = Integer.parseInt(tokens[1]);
                        int uninstalled = Integer.parseInt(tokens[2]);
                        if (user >= 0
                                && (uninstalled == 0
                                        || uninstalled == 1)) {
                            sectionKey = user + "|" + uninstalled;
                            if (!listing.users.contains(user)) {
                                listing.users.add(user);
                            }
                        }
                    } catch (NumberFormatException ignored) {

                    }
                }
            } else if (sectionKey != null) {
                sectionText.append(rawLine).append('\n');
            } else {
                for (int user : parseUserIds(line)) {
                    if (!listing.users.contains(user)) {
                        listing.users.add(user);
                    }
                }
            }
        }
        if (sectionKey != null) {
            listing.sections.put(sectionKey,
                    parsePmListPackages(sectionText.toString()));
            collectPaths(listing, sectionUser(sectionKey),
                            sectionText.toString());
        }
        listing.users.sort(null);
        return listing;
    }

    private static int sectionUser(String sectionKey) {
        if (sectionKey == null) {
            return -1;
        }
        try {
            return Integer.parseInt(
                    sectionKey.substring(0, sectionKey.indexOf('|')));
        } catch (Exception ignored) {
            return -1;
        }
    }

    private static void collectPaths(RootListing listing, int userId,
                                     String output) {
        if (userId < 0) {
            return;
        }
        for (String rawLine : output.split("\n")) {
            String line = rawLine.trim();
            if (!line.startsWith("package:")) {
                continue;
            }
            String rest = line.substring("package:".length()).trim();
            String first = rest.split("\\s+")[0];
            int equals = first.lastIndexOf('=');
            if (equals <= 0 || equals + 1 >= first.length()) {
                continue;
            }
            String path = first.substring(0, equals);
            String name = first.substring(equals + 1);
            if (path.startsWith("/") && path.endsWith(".apk")
                    && !name.contains("/")
                    && !listing.paths.containsKey(
                            userId + "|" + name)) {
                listing.paths.put(userId + "|" + name, path);
            }
        }
    }

    public static int appIdOf(int uid) {
        return uid > 0 ? uid % PER_USER_RANGE : UNKNOWN_UID;
    }

    public static int userOf(int uid) {
        return uid > 0 ? uid / PER_USER_RANGE : UNKNOWN_UID;
    }

    public static int classify(boolean ssaidLoaded, boolean hasValue,
                               boolean sharedValue, boolean metadataResolved,
                               boolean hasLoadedFileForAppUsers) {
        if (!ssaidLoaded) {
            return STATE_NOT_LOADED;
        }
        if (hasValue) {
            return sharedValue ? STATE_SHARED_ENTRY : STATE_HAS_ENTRY;
        }
        if (!metadataResolved) {
            return STATE_UNRESOLVED;
        }
        if (!hasLoadedFileForAppUsers) {
            return STATE_OTHER_USER_NO_FILE;
        }
        return STATE_NO_ENTRY;
    }
}
