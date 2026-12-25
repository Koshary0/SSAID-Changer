package com.ssaid.changer.core;

import java.util.LinkedHashMap;
import java.util.Map;

public final class OverrideKeys {
    public static final int PER_USER_RANGE = 100000;

    private OverrideKeys() {}

    public static String key(int userId, String packageName) {
        return "u" + userId + ":" + packageName;
    }

    public static boolean isUserKey(String key) {
        if (key == null || key.length() < 4 || key.charAt(0) != 'u') {
            return false;
        }
        int colon = key.indexOf(':');
        if (colon <= 1 || colon == key.length() - 1) {
            return false;
        }
        for (int i = 1; i < colon; i++) {
            char c = key.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    public static int userIdFromUid(int uid) {
        return uid < 0 ? 0 : uid / PER_USER_RANGE;
    }

    public static Map<String, Object> migratedEntries(
            Map<String, ?> stored) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (stored == null) {
            return result;
        }
        for (Map.Entry<String, ?> entry : stored.entrySet()) {
            if (isUserKey(entry.getKey())) {
                result.put(entry.getKey(), entry.getValue());
            }
        }
        for (Map.Entry<String, ?> entry : stored.entrySet()) {
            String legacy = entry.getKey();
            if (legacy == null || isUserKey(legacy)) {
                continue;
            }
            String migrated = key(0, legacy);
            if (!result.containsKey(migrated)) {
                result.put(migrated, entry.getValue());
            }
        }
        return result;
    }
}
