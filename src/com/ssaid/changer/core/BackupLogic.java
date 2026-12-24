package com.ssaid.changer.core;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class BackupLogic {
    private static final Pattern USER_IN_NAME = Pattern.compile(
            "^settings_ssaid-user([0-9]+)-.+\\.bak$");
    private static final Pattern ANY_BACKUP = Pattern.compile(
            "^settings_ssaid(-user[0-9]+)?-.+\\.bak$");

    public static final int MAX_BACKUPS_PER_USER = 20;

    private BackupLogic() {}

    public static java.util.List<File> pruneCandidates(
            java.util.List<File> backupsNewestFirst, int keep) {
        return pruneCandidates(backupsNewestFirst, keep, null);
    }

    public static java.util.List<File> pruneCandidates(
            java.util.List<File> backupsNewestFirst, int keep,
            java.util.Set<File> protectedBackups) {
        java.util.List<File> excess = new java.util.ArrayList<>();
        if (backupsNewestFirst == null || keep < 0) {
            return excess;
        }
        java.util.Set<String> protectedNames =
                new java.util.HashSet<>();
        if (protectedBackups != null) {
            for (File protectedBackup : protectedBackups) {
                if (protectedBackup != null) {
                    protectedNames.add(protectedBackup.getName());
                }
            }
        }
        for (int i = keep; i < backupsNewestFirst.size(); i++) {
            File candidate = backupsNewestFirst.get(i);
            if (candidate != null
                    && !protectedNames.contains(candidate.getName())) {
                excess.add(candidate);
            }
        }
        return excess;
    }

    public static String fileName(int userId, String stamp) {
        return "settings_ssaid-user" + userId + "-" + stamp + ".bak";
    }

    public static boolean isBackupName(String name) {
        return name != null && ANY_BACKUP.matcher(name).matches();
    }

    public static int userIdFromName(String name) {
        if (name == null) {
            return -1;
        }
        Matcher matcher = USER_IN_NAME.matcher(name);
        if (!matcher.matches()) {
            return -1;
        }
        try {
            int userId = Integer.parseInt(matcher.group(1));
            return TransferLogic.isValidUserId(userId) ? userId : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static boolean deleteBackup(File backupDir, File backup) {
        if (backupDir == null || backup == null
                || !isBackupName(backup.getName())) {
            return false;
        }
        try {
            String canonicalDir = backupDir.getCanonicalPath();
            String canonicalBackup = backup.getCanonicalPath();
            if (!canonicalBackup.startsWith(
                    canonicalDir + File.separator)
                    || !backup.isFile()) {
                return false;
            }
            return backup.delete();
        } catch (Exception e) {
            return false;
        }
    }

    public static String formatSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format(java.util.Locale.US, "%.1f KB",
                    bytes / 1024.0);
        }
        return String.format(java.util.Locale.US, "%.1f MB",
                bytes / (1024.0 * 1024.0));
    }

    public static final class MigrationResult {
        public final int migrated;
        public final int retained;
        public final List<String> retainedNames;

        MigrationResult(int migrated, List<String> retainedNames) {
            this.migrated = migrated;
            this.retainedNames = retainedNames;
            this.retained = retainedNames.size();
        }
    }

    public static String sha256Hex(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[8192];
        try (InputStream in = new FileInputStream(file)) {
            int read;
            while ((read = in.read(buffer)) > 0) {
                digest.update(buffer, 0, read);
            }
        }
        StringBuilder out = new StringBuilder();
        for (byte value : digest.digest()) {
            out.append(String.format(java.util.Locale.US, "%02x",
                    value & 0xFF));
        }
        return out.toString();
    }

    public static boolean sameContent(File first, File second) {
        try {
            return first != null && second != null
                    && first.isFile() && second.isFile()
                    && first.length() == second.length()
                    && sha256Hex(first).equals(sha256Hex(second));
        } catch (Exception ignored) {
            return false;
        }
    }

    public static MigrationResult migrateBackups(File legacyDir,
                                                 File internalDir) {
        List<String> retained = new ArrayList<>();
        int migrated = 0;
        if (legacyDir == null || internalDir == null) {
            return new MigrationResult(0, retained);
        }
        try {
            if (legacyDir.getCanonicalPath().equals(
                    internalDir.getCanonicalPath())) {
                return new MigrationResult(0, retained);
            }
        } catch (IOException ignored) {

        }
        File[] legacyFiles = legacyDir.listFiles();
        if (legacyFiles == null || legacyFiles.length == 0) {
            return new MigrationResult(0, retained);
        }
        if (!internalDir.isDirectory() && !internalDir.mkdirs()
                && !internalDir.isDirectory()) {
            for (File legacy : legacyFiles) {
                if (legacy.isFile()
                        && isBackupName(legacy.getName())) {
                    retained.add(legacy.getName());
                }
            }
            return new MigrationResult(0, retained);
        }
        java.util.Arrays.sort(legacyFiles,
                (a, b) -> a.getName().compareTo(b.getName()));
        for (File legacy : legacyFiles) {
            if (!legacy.isFile() || !isBackupName(legacy.getName())
                    || java.nio.file.Files.isSymbolicLink(
                            legacy.toPath())) {
                continue;
            }
            File target = new File(internalDir, legacy.getName());
            try {
                if (target.exists() && sameContent(legacy, target)) {
                    if (legacy.delete()) {
                        migrated++;
                    } else {
                        retained.add(legacy.getName());
                    }
                    continue;
                }
                if (target.exists()) {
                    String base = legacy.getName().substring(0,
                            legacy.getName().length()
                                    - ".bak".length());
                    int suffix = 1;
                    File candidate = new File(internalDir,
                            base + "-legacy.bak");
                    while (candidate.exists()
                            && !sameContent(legacy, candidate)) {
                        suffix++;
                        candidate = new File(internalDir,
                                base + "-legacy" + suffix + ".bak");
                    }
                    if (candidate.exists()) {
                        if (legacy.delete()) {
                            migrated++;
                        } else {
                            retained.add(legacy.getName());
                        }
                        continue;
                    }
                    target = candidate;
                }
                File staging = new File(internalDir,
                        legacy.getName() + ".migrating");
                if (staging.exists() && !staging.delete()) {
                    retained.add(legacy.getName());
                    continue;
                }
                try {
                    copyFile(legacy, staging);
                    if (!sameContent(legacy, staging)) {
                        staging.delete();
                        retained.add(legacy.getName());
                        continue;
                    }
                    if (!staging.renameTo(target)) {
                        staging.delete();
                        retained.add(legacy.getName());
                        continue;
                    }
                } catch (Exception copyError) {
                    staging.delete();
                    retained.add(legacy.getName());
                    continue;
                }
                if (!sameContent(legacy, target)) {
                    retained.add(legacy.getName());
                    continue;
                }
                target.setLastModified(legacy.lastModified());
                restrictPrivate(target);
                if (legacy.delete()) {
                    migrated++;
                } else {
                    retained.add(legacy.getName());
                }
            } catch (Exception ignored) {
                retained.add(legacy.getName());
            }
        }
        return new MigrationResult(migrated, retained);
    }

    private static void copyFile(File source, File target)
            throws IOException {
        byte[] buffer = new byte[8192];
        try (InputStream in = new FileInputStream(source);
             FileOutputStream out =
                     new FileOutputStream(target)) {
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            out.flush();
            out.getFD().sync();
        }
    }

    private static void restrictPrivate(File file) {
        file.setReadable(false, false);
        file.setWritable(false, false);
        file.setReadable(true, true);
        file.setWritable(true, true);
    }

    public static List<File> listBackups(File internalDir,
                                         File legacyDir) {
        Map<String, File> byName = new LinkedHashMap<>();
        addBackups(byName, legacyDir);
        addBackups(byName, internalDir);
        List<File> result = new ArrayList<>(byName.values());
        result.sort((a, b) -> {
            int byTime = Long.compare(b.lastModified(),
                    a.lastModified());
            return byTime != 0 ? byTime
                    : b.getName().compareTo(a.getName());
        });
        return result;
    }

    private static void addBackups(Map<String, File> byName,
                                   File dir) {
        if (dir == null) {
            return;
        }
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        for (File file : files) {
            if (file.isFile() && isBackupName(file.getName())) {
                byName.put(file.getName(), file);
            }
        }
    }

    public static boolean isInsideDir(File dir, File file) {
        if (dir == null || file == null) {
            return false;
        }
        try {
            return file.getCanonicalPath().startsWith(
                    dir.getCanonicalPath() + File.separator);
        } catch (IOException ignored) {
            return false;
        }
    }
}
