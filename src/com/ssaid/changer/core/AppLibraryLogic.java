package com.ssaid.changer.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class AppLibraryLogic {
    public static final int HISTORY_LIMIT = 50;

    public static final class HistoryEntry {
        public final long timeMillis;
        public final int userId;
        public final String packageName;
        public final String label;
        public final String oldId;
        public final String newId;
        public final boolean restore;

        HistoryEntry(long timeMillis, int userId, String packageName,
                     String label, String oldId, String newId,
                     boolean restore) {
            this.timeMillis = timeMillis;
            this.userId = userId;
            this.packageName = packageName;
            this.label = label;
            this.oldId = oldId;
            this.newId = newId;
            this.restore = restore;
        }
    }

    private AppLibraryLogic() {}

    public static String favoriteKey(int userId, String packageName) {
        return userId + "|" + packageName;
    }

    public static Set<String> parseFavorites(String stored) {
        Set<String> result = new LinkedHashSet<>();
        if (stored == null) {
            return result;
        }
        for (String part : stored.split(",")) {
            String value = part.trim();
            if (value.isEmpty()) {
                continue;
            }
            int cut = value.indexOf('|');
            if (cut < 0) {
                result.add(favoriteKey(0, value));
                continue;
            }
            String packageName = value.substring(cut + 1).trim();
            if (packageName.isEmpty()
                    || packageName.indexOf('|') >= 0) {
                continue;
            }
            try {
                int userId = Integer.parseInt(
                        value.substring(0, cut).trim());
                if (userId >= 0) {
                    result.add(favoriteKey(userId, packageName));
                }
            } catch (NumberFormatException ignored) {

            }
        }
        return result;
    }

    public static String encodeFavorites(Set<String> favorites) {
        return favorites == null ? ""
                : String.join(",", parseFavorites(
                        String.join(",", favorites)));
    }

    public static boolean isFavorite(Set<String> favorites,
                                     int userId, String packageName) {
        return favorites != null && packageName != null
                && favorites.contains(
                        favoriteKey(userId, packageName));
    }

    public static boolean toggleFavorite(Set<String> favorites,
                                         int userId,
                                         String packageName) {
        String key = favoriteKey(userId, packageName);
        if (favorites.contains(key)) {
            favorites.remove(key);
            return false;
        }
        favorites.add(key);
        return true;
    }

    public static String appendHistory(String stored, long timeMillis,
                                       int userId, String packageName,
                                       String label, String oldId,
                                       String newId, boolean restore) {
        List<HistoryEntry> entries = parseHistory(stored);
        entries.add(0, new HistoryEntry(timeMillis, userId,
                clean(packageName), clean(label), clean(oldId),
                clean(newId), restore));
        while (entries.size() > HISTORY_LIMIT) {
            entries.remove(entries.size() - 1);
        }
        return encodeHistory(entries);
    }

    public static List<HistoryEntry> parseHistory(String stored) {
        List<HistoryEntry> result = new ArrayList<>();
        if (stored == null || stored.isEmpty()) {
            return result;
        }
        for (String line : stored.split("\n")) {
            String[] parts = line.split("\\|", -1);
            if (parts.length != 6 && parts.length != 7) {
                continue;
            }
            try {
                int offset = parts.length == 7 ? 1 : 0;
                int userId = offset == 1
                        ? Integer.parseInt(parts[1]) : 0;
                result.add(new HistoryEntry(Long.parseLong(parts[0]),
                        userId, parts[1 + offset], parts[2 + offset],
                        parts[3 + offset], parts[4 + offset],
                        "1".equals(parts[5 + offset])));
            } catch (NumberFormatException ignored) {

            }
            if (result.size() >= HISTORY_LIMIT) {
                break;
            }
        }
        return result;
    }

    public static String encodeHistory(List<HistoryEntry> entries) {
        StringBuilder out = new StringBuilder();
        for (HistoryEntry entry : entries) {
            if (out.length() > 0) {
                out.append('\n');
            }
            out.append(entry.timeMillis).append('|')
                    .append(entry.userId).append('|')
                    .append(clean(entry.packageName)).append('|')
                    .append(clean(entry.label)).append('|')
                    .append(clean(entry.oldId)).append('|')
                    .append(clean(entry.newId)).append('|')
                    .append(entry.restore ? '1' : '0');
        }
        return out.toString();
    }

    public static String csvField(String value) {
        String safe = value == null ? "" : value;
        if (!safe.isEmpty()
                && "=+-@\t\r".indexOf(safe.charAt(0)) >= 0) {
            safe = "'" + safe;
        }
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }

    public static String buildHistoryExport(
            List<HistoryEntry> entries) {
        StringBuilder out = new StringBuilder();
        out.append("time_utc,user_id,package,app_name,old_android_id,"
                + "new_android_id,restore\n");
        if (entries != null) {
            for (HistoryEntry entry : entries) {
                out.append(csvField(java.time.Instant
                                .ofEpochMilli(entry.timeMillis)
                                .toString()))
                        .append(',').append(entry.userId)
                        .append(',').append(csvField(entry.packageName))
                        .append(',').append(csvField(entry.label))
                        .append(',').append(csvField(entry.oldId))
                        .append(',').append(csvField(entry.newId))
                        .append(',').append(entry.restore ? "yes" : "no")
                        .append('\n');
            }
        }
        return out.toString();
    }

    private static String clean(String value) {
        if (value == null) {
            return "";
        }
        return value.replace('|', ' ').replace('\n', ' ')
                .replace('\r', ' ').trim();
    }
}
