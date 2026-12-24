package com.ssaid.changer.core;

import java.security.SecureRandom;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

public final class SsaidIds {
    private static final Pattern VALID = Pattern.compile("[0-9a-f]{16}");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_RANDOM_TRIES = 100;

    public static final class IdHolder {
        public final String packageName;
        public final String label;
        public final int userId;
        public final String signingDigest;
        public final String androidId;

        public IdHolder(String packageName, String label, int userId,
                        String signingDigest, String androidId) {
            this.packageName = packageName;
            this.label = label;
            this.userId = userId;
            this.signingDigest = signingDigest;
            this.androidId = androidId;
        }
    }

    private SsaidIds() {}

    public static boolean isValid(String id) {
        return id != null && VALID.matcher(id).matches();
    }

    public static String normalize(String input) {
        if (input == null) {
            return null;
        }
        String id = input.trim().toLowerCase(Locale.US);
        return isValid(id) ? id : null;
    }

    public static String random() {
        byte[] bytes = new byte[8];
        RANDOM.nextBytes(bytes);
        StringBuilder sb = new StringBuilder(16);
        for (byte b : bytes) {
            sb.append(String.format(Locale.US, "%02x", b));
        }
        return sb.toString();
    }

    public static String collisionLabel(String candidate,
                                        String selfPackage,
                                        int selfUserId,
                                        String selfDigest,
                                        List<IdHolder> holders) {
        if (!isValid(candidate) || holders == null) {
            return null;
        }
        for (IdHolder holder : holders) {
            if (holder == null || holder.userId != selfUserId
                    || !candidate.equals(holder.androidId)) {
                continue;
            }
            if (holder.packageName != null
                    && holder.packageName.equals(selfPackage)) {
                continue;
            }
            if (selfDigest != null
                    && selfDigest.equals(holder.signingDigest)) {
                continue;
            }
            if (holder.label != null && !holder.label.isEmpty()) {
                return holder.label;
            }
            return holder.packageName;
        }
        return null;
    }

    public static String randomAvoiding(Set<String> taken) {
        return randomAvoiding(taken, SsaidIds::random);
    }

    public static String randomAvoiding(Set<String> taken,
                                        Supplier<String> supplier) {
        String candidate = supplier.get();
        if (taken == null || taken.isEmpty()) {
            return candidate;
        }
        for (int i = 0; i < MAX_RANDOM_TRIES
                && taken.contains(candidate); i++) {
            candidate = supplier.get();
        }
        return candidate;
    }
}
