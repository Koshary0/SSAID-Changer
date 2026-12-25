package com.ssaid.changer.core;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.locks.ReentrantLock;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

public final class SsaidStore {

    public static final class Entry {
        public final int userId;
        public final String name;
        public final String packageName;
        public final String value;
        public final String defaultValue;

        Entry(int userId, String name, String packageName, String value,
              String defaultValue) {
            this.userId = userId;
            this.name = name;
            this.packageName = packageName;
            this.value = value == null || value.isEmpty() ? null : value;
            this.defaultValue = defaultValue == null || defaultValue.isEmpty()
                    ? null : defaultValue;
        }
    }

    private static final class UserFile {
        final int userId;
        final String path;
        final boolean abx;
        final Document doc;
        final List<Entry> entries;
        final String sourceSha256;
        final String sourceMd5;

        UserFile(int userId, String path, boolean abx, Document doc) {
            this(userId, path, abx, doc, null, null);
        }

        UserFile(int userId, String path, boolean abx, Document doc,
                 String sourceSha256, String sourceMd5) {
            this.userId = userId;
            this.path = path;
            this.abx = abx;
            this.doc = doc;
            this.entries = entriesFromDocument(userId, doc);
            this.sourceSha256 = sourceSha256;
            this.sourceMd5 = sourceMd5;
        }
    }

    private static final String USERS_DIR = "/data/system/users";
    private static final String FILE_NAME = "settings_ssaid.xml";
    private static final String USER_KEY_NAME = "userkey";
    private static final int PER_USER_RANGE = 100000;
    public static final int MAX_FILE_BYTES = 64 * 1024 * 1024;
    public static final int MAX_CONVERTER_OUTPUT_BYTES = MAX_FILE_BYTES;
    public static final int MAX_BACKUP_BYTES = 16 * 1024 * 1024;

    private static final ReentrantLock STORE_LOCK = new ReentrantLock();

    private final File cacheDir;
    private final File backupDir;
    private final File legacyBackupDir;
    private final int appUid;
    private final List<UserFile> files = new ArrayList<>();
    private final List<String> loadWarnings = new ArrayList<>();
    private String lastLoadDetail = "";
    private static final Map<String, List<String>> PROBE_CACHE =
            new ConcurrentHashMap<>();
    private static final Map<String, String> PREFERRED_ATTEMPT =
            new ConcurrentHashMap<>();

    public SsaidStore(File cacheDir, File backupDir, int appUid) {
        this(cacheDir, backupDir, null, appUid);
    }

    public SsaidStore(File cacheDir, File backupDir,
                      File legacyBackupDir, int appUid) {
        this.cacheDir = cacheDir;
        this.backupDir = backupDir;
        this.legacyBackupDir = legacyBackupDir;
        this.appUid = appUid;
        STORE_LOCK.lock();
        try {
            cacheDir.mkdirs();
            backupDir.mkdirs();
        } finally {
            STORE_LOCK.unlock();
        }
    }

    public int fileCount() {
        STORE_LOCK.lock();
        try {
            return files.size();
        } finally {
            STORE_LOCK.unlock();
        }
    }

    public List<String> loadWarnings() {
        STORE_LOCK.lock();
        try {
            return new ArrayList<>(loadWarnings);
        } finally {
            STORE_LOCK.unlock();
        }
    }

    public static boolean loadShouldFail(int loadedFiles, int errors) {
        return loadedFiles == 0;
    }

    public String lastLoadDetail() {
        STORE_LOCK.lock();
        try {
            return lastLoadDetail;
        } finally {
            STORE_LOCK.unlock();
        }
    }

    public static String userFilesCommand(String usersDir,
                                          String cacheDir,
                                          String owner) {
        String chown = owner == null || owner.isEmpty() ? ""
                : " && chown " + owner + " "
                        + RootShell.quote(cacheDir)
                        + "/ssaid_$u.raw";
        return "ls " + RootShell.quote(usersDir)
                + " >/dev/null || exit 9;"
                + " for d in " + RootShell.quote(usersDir) + "/*/; do"
                + " u=${d%/}; u=${u##*/};"
                + " case \"$u\" in ''|*[!0-9]*) continue;; esac;"
                + " if [ -f \"${d}" + FILE_NAME + "\" ]; then"
                + " if rm -f " + RootShell.quote(cacheDir)
                + "/ssaid_$u.raw"
                + " && cp \"${d}" + FILE_NAME + "\" "
                + RootShell.quote(cacheDir) + "/ssaid_$u.raw"
                + chown
                + " && chmod 600 " + RootShell.quote(cacheDir)
                + "/ssaid_$u.raw; then"
                + " echo \"file:$u\"; else echo \"error:$u\"; fi;"
                + " fi; done; true";
    }

    public String loadCommand() {
        STORE_LOCK.lock();
        try {
            return userFilesCommand(USERS_DIR,
                    cacheDir.getAbsolutePath(), appUid + ":" + appUid);
        } finally {
            STORE_LOCK.unlock();
        }
    }

    public void load() throws Exception {
        STORE_LOCK.lock();
        try {
            RootShell.Result ls = RootShell.exec(loadCommand());
            loadFromCopyResult(ls.out, ls.ok(), ls.err);
        } finally {
            STORE_LOCK.unlock();
        }
    }

    public void loadFromCopyResult(String output, boolean ok,
                                   String error) throws Exception {
        STORE_LOCK.lock();
        try {
            loadFromCopyResultLocked(output, ok, error);
        } finally {
            STORE_LOCK.unlock();
        }
    }

    private void loadFromCopyResultLocked(String output, boolean ok,
                                          String error)
            throws Exception {
        long loadStart = System.currentTimeMillis();
        files.clear();
        loadWarnings.clear();
        RootShell.Result ls = new RootShell.Result(ok ? 0 : 9,
                output == null ? "" : output,
                error == null ? "" : error);
        if (!ls.ok()) {
            throw new Exception("Could not read " + USERS_DIR + ": " + ls.err.trim());
        }
        long listCopyMs = System.currentTimeMillis() - loadStart;
        List<Integer> users = parseUserFiles(ls.out);
        List<String> errors = new ArrayList<>();
        for (int user : parseUserFileErrors(ls.out)) {
            errors.add("Could not copy " + USERS_DIR + "/" + user
                    + "/" + FILE_NAME);
        }
        List<String> details = new ArrayList<>();
        if (users.size() <= 1) {
            for (int user : users) {
                String path = USERS_DIR + "/" + user + "/" + FILE_NAME;
                try {
                    ReadResult result = readUserFile(user, path, true);
                    files.add(result.file);
                    details.add(user + ":" + result.mode + " "
                            + result.ms + " ms");
                } catch (Exception e) {
                    errors.add(String.valueOf(e.getMessage()));
                }
            }
        } else {
            ExecutorService pool = Executors.newFixedThreadPool(
                    Math.min(4, users.size()), runnable -> {
                        Thread thread = new Thread(runnable,
                                "ssaid-store-load");
                        thread.setDaemon(true);
                        return thread;
                    });
            try {
                List<Future<ReadResult>> pending = new ArrayList<>();
                for (int user : users) {
                    String path = USERS_DIR + "/" + user + "/"
                            + FILE_NAME;
                    pending.add(pool.submit(
                            () -> readUserFile(user, path, true)));
                }
                for (int i = 0; i < users.size(); i++) {
                    try {
                        ReadResult result = pending.get(i).get();
                        files.add(result.file);
                        details.add(users.get(i) + ":" + result.mode
                                + " " + result.ms + " ms");
                    } catch (Exception e) {
                        Throwable cause = e.getCause() == null
                                ? e : e.getCause();
                        errors.add(String.valueOf(cause.getMessage()));
                    }
                }
            } finally {
                pool.shutdown();
            }
        }
        lastLoadDetail = "listCopy " + listCopyMs + " ms, users ["
                + String.join(", ", details) + "]";
        loadWarnings.addAll(errors);
        if (loadShouldFail(files.size(), errors.size())) {
            if (!errors.isEmpty()) {
                throw new Exception(String.join(" | ", errors));
            }
            throw new Exception("Not found: " + FILE_NAME
                    + " under " + USERS_DIR);
        }
    }

    public static List<Integer> parseUserFileErrors(String output) {
        List<Integer> users = new ArrayList<>();
        if (output != null) {
            for (String rawLine : output.split("\n")) {
                String line = rawLine.trim();
                if (!line.startsWith("error:")) {
                    continue;
                }
                try {
                    int user = Integer.parseInt(
                            line.substring("error:".length()).trim());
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

    public static List<Integer> parseUserFiles(String output) {
        List<Integer> users = new ArrayList<>();
        if (output != null) {
            for (String rawLine : output.split("\n")) {
                String line = rawLine.trim();
                if (!line.startsWith("file:")) {
                    continue;
                }
                try {
                    int user = Integer.parseInt(
                            line.substring("file:".length()).trim());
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

    public static final class Target {
        public final String packageName;
        public final int appId;
        public final int userId;

        public Target(String packageName, int appId) {
            this(packageName, appId, 0);
        }

        public Target(String packageName, int appId, int userId) {
            this.packageName = packageName;
            this.appId = appId;
            this.userId = userId;
        }
    }

    public List<Integer> loadedUserIds() {
        STORE_LOCK.lock();
        try {
            List<Integer> users = new ArrayList<>();
            for (UserFile file : files) {
                users.add(file.userId);
            }
            return users;
        } finally {
            STORE_LOCK.unlock();
        }
    }

    public boolean hasFileForUser(int userId) {
        STORE_LOCK.lock();
        try {
            return fileForUser(userId) != null;
        } finally {
            STORE_LOCK.unlock();
        }
    }

    public List<Entry> entriesForUser(int userId) {
        STORE_LOCK.lock();
        try {
            UserFile file = fileForUser(userId);
            return file == null ? new ArrayList<>()
                    : new ArrayList<>(file.entries);
        } finally {
            STORE_LOCK.unlock();
        }
    }

    public Entry findInUser(String packageName, int appId, int userId) {
        STORE_LOCK.lock();
        try {
            UserFile file = fileForUser(userId);
            return file == null ? null
                    : matchEntry(file.entries, packageName, appId, userId);
        } finally {
            STORE_LOCK.unlock();
        }
    }

    private UserFile fileForUser(int userId) {
        for (UserFile file : files) {
            if (file.userId == userId) {
                return file;
            }
        }
        return null;
    }

    public List<Entry> allEntries() {
        STORE_LOCK.lock();
        try {
            List<Entry> entries = new ArrayList<>();
            for (UserFile file : files) {
                entries.addAll(file.entries);
            }
            return entries;
        } finally {
            STORE_LOCK.unlock();
        }
    }

    public static Entry resolveBySignature(List<Entry> entries,
                                           Map<String, String> digestByPackage,
                                           String signingDigest) {
        if (signingDigest == null) {
            return null;
        }
        for (Entry entry : entries) {
            if (entry.packageName != null
                    && signingDigest.equals(
                            digestByPackage.get(entry.packageName))
                    && entry.value != null) {
                return entry;
            }
        }
        return null;
    }

    public Entry find(String packageName, int appId) {
        STORE_LOCK.lock();
        try {
            for (int phase = 0; phase < 3; phase++) {
                for (UserFile file : files) {
                    Entry entry = matchEntry(file.entries, packageName,
                            appId, file.userId, phase);
                    if (entry != null) {
                        return entry;
                    }
                }
            }
            return null;
        } finally {
            STORE_LOCK.unlock();
        }
    }

    public static List<Entry> entriesFromDocument(int userId, Document doc) {
        List<Entry> entries = new ArrayList<>();
        NodeList nodes = doc.getElementsByTagName("setting");
        for (int i = 0; i < nodes.getLength(); i++) {
            Element element = (Element) nodes.item(i);
            String name = element.getAttribute("name");
            if (USER_KEY_NAME.equals(name)) {
                continue;
            }
            entries.add(new Entry(userId, name,
                    element.getAttribute("package"),
                    element.getAttribute("value"),
                    element.getAttribute("defaultValue")));
        }
        return entries;
    }

    public static String canonicalName(int userId, int appId) {
        return String.valueOf(userId * PER_USER_RANGE + appId);
    }

    public static Entry matchEntry(List<Entry> entries, String packageName,
                                   int appId, int userId) {
        for (int phase = 0; phase < 3; phase++) {
            Entry entry = matchEntry(entries, packageName, appId, userId,
                    phase);
            if (entry != null) {
                return entry;
            }
        }
        return null;
    }

    private static Entry matchEntry(List<Entry> entries, String packageName,
                                    int appId, int userId, int phase) {
        for (Entry entry : entries) {
            boolean matches;
            if (phase == 0) {
                matches = appId >= 0
                        && canonicalName(userId, appId).equals(entry.name);
            } else if (phase == 1) {
                matches = appId >= 0
                        && String.valueOf(appId).equals(entry.name)
                        && userId != 0;
            } else {
                matches = packageName != null
                        && packageName.equals(entry.packageName);
            }
            if (matches) {
                return entry;
            }
        }
        return null;
    }

    public static Element ensureEntry(Document doc, String packageName,
                                      int appId, int userId, String newId) {
        if (appId <= 0) {
            throw new IllegalArgumentException(
                    "Refusing to create an SSAID entry without a known app id for "
                            + packageName);
        }
        if (packageName == null || packageName.isEmpty()) {
            throw new IllegalArgumentException(
                    "Refusing to create an SSAID entry without a package name");
        }
        Element canonical = null;
        Element legacy = null;
        Element byPackage = null;
        List<Element> canonicalDuplicates = new ArrayList<>();
        List<Element> legacyEntries = new ArrayList<>();
        int maxId = -1;
        NodeList nodes = doc.getElementsByTagName("setting");
        for (int i = 0; i < nodes.getLength(); i++) {
            Element element = (Element) nodes.item(i);
            try {
                maxId = Math.max(maxId,
                        Integer.parseInt(element.getAttribute("id")));
            } catch (NumberFormatException ignored) {

            }
            String name = element.getAttribute("name");
            if (USER_KEY_NAME.equals(name)) {
                continue;
            }
            if (canonicalName(userId, appId).equals(name)) {
                if (canonical == null) {
                    canonical = element;
                } else {
                    canonicalDuplicates.add(element);
                }
            } else if (userId != 0
                    && String.valueOf(appId).equals(name)) {
                legacyEntries.add(element);
                if (legacy == null) {
                    legacy = element;
                }
            }
            if (byPackage == null
                    && packageName.equals(
                            element.getAttribute("package"))) {
                byPackage = element;
            }
        }
        Element target = canonical != null ? canonical
                : legacy != null ? legacy : byPackage;
        if (target == null) {
            target = doc.createElement("setting");
            target.setAttribute("id", String.valueOf(maxId + 1));
            target.setAttribute("name", canonicalName(userId, appId));
            target.setAttribute("value", newId);
            target.setAttribute("package", packageName);
            target.setAttribute("defaultValue", newId);
            target.setAttribute("defaultSysSet", "false");
            if (settingsVersion(doc) < 121) {
                target.setAttribute("tag", "null");
            }
            doc.getDocumentElement().appendChild(target);
            return target;
        }
        List<Element> stale = new ArrayList<>(canonicalDuplicates);
        if (canonical != null) {
            stale.addAll(legacyEntries);
        } else if (legacy != null) {
            for (Element element : legacyEntries) {
                if (element != target) {
                    stale.add(element);
                }
            }
        }
        String targetName = target.getAttribute("name");
        for (int i = 0; i < nodes.getLength(); i++) {
            Element element = (Element) nodes.item(i);
            if (element != target
                    && !USER_KEY_NAME.equals(
                            element.getAttribute("name"))
                    && targetName.equals(element.getAttribute("name"))
                    && !stale.contains(element)) {
                stale.add(element);
            }
        }
        for (Element element : stale) {
            if (element.getParentNode() != null) {
                element.getParentNode().removeChild(element);
            }
        }
        target.setAttribute("name", canonicalName(userId, appId));
        String existingPackage = target.getAttribute("package");
        if (existingPackage == null || existingPackage.isEmpty()) {
            target.setAttribute("package", packageName);
        }
        target.setAttribute("value", newId);
        return target;
    }

    private static int settingsVersion(Document doc) {
        try {
            return Integer.parseInt(
                    doc.getDocumentElement().getAttribute("version"));
        } catch (Exception ignored) {
            return -1;
        }
    }

    public static final class ConcurrentChangeException
            extends Exception {
        public ConcurrentChangeException(String message) {
            super(message);
        }
    }

    public static final class CommitResult {
        public final boolean committed;
        public final String backupPath;
        public final String backupName;
        public final String warning;
        public final Map<String, String> previousValues;

        CommitResult(String backupPath, String warning,
                     Map<String, String> previousValues) {
            this.committed = true;
            this.backupPath = backupPath;
            this.backupName = backupPath == null ? null
                    : new File(backupPath).getName();
            this.warning = warning;
            this.previousValues = previousValues == null
                    ? new HashMap<>() : new HashMap<>(previousValues);
        }
    }

    public CommitResult setId(String packageName, int appId, String newId)
            throws Exception {
        STORE_LOCK.lock();
        try {
            List<Target> targets = new ArrayList<>();
            targets.add(new Target(packageName, appId));
            return setIds(targets, newId);
        } finally {
            STORE_LOCK.unlock();
        }
    }

    public static final class Assignment {
        public final Target target;
        public final String newId;

        public Assignment(Target target, String newId) {
            this.target = target;
            this.newId = newId;
        }
    }

    public CommitResult setIds(List<Target> targets, String newId)
            throws Exception {
        STORE_LOCK.lock();
        try {
            List<Assignment> assignments = new ArrayList<>();
            if (targets != null) {
                for (Target target : targets) {
                    assignments.add(new Assignment(target, newId));
                }
            }
            return setAssignments(assignments);
        } finally {
            STORE_LOCK.unlock();
        }
    }

    public CommitResult setAssignments(List<Assignment> assignments)
            throws Exception {
        STORE_LOCK.lock();
        try {
            return setAssignmentsLocked(assignments);
        } finally {
            STORE_LOCK.unlock();
        }
    }

    private CommitResult setAssignmentsLocked(
            List<Assignment> assignments)
            throws Exception {
        if (assignments == null || assignments.isEmpty()) {
            throw new Exception("No target app");
        }
        List<Target> targets = new ArrayList<>();
        Map<String, String> byPackage = new HashMap<>();
        Map<Integer, String> byAppId = new HashMap<>();
        for (Assignment assignment : assignments) {
            Target target = assignment.target;
            RootShell.requirePackage(target.packageName);
            if (target.appId <= 0) {
                throw new Exception("Cannot save " + target.packageName
                        + ": its app id could not be determined, so no SSAID"
                        + " entry was written. Refresh and try again.");
            }
            if (target.userId != assignments.get(0).target.userId) {
                throw new Exception(
                        "All target apps must belong to the same user");
            }
            if (assignment.newId != null
                    && !SsaidIds.isValid(assignment.newId)) {
                throw new Exception("Invalid SSAID: must be 16 lowercase hex characters");
            }
            boolean seenPackage =
                    byPackage.containsKey(target.packageName);
            String previousForPackage =
                    byPackage.put(target.packageName, assignment.newId);
            if (seenPackage && (previousForPackage == null
                    ? assignment.newId != null
                    : !previousForPackage.equals(assignment.newId))) {
                throw new Exception("Conflicting Android IDs for "
                        + target.packageName);
            }
            boolean seenAppId = byAppId.containsKey(target.appId);
            String previousForAppId =
                    byAppId.put(target.appId, assignment.newId);
            if (seenAppId && (previousForAppId == null
                    ? assignment.newId != null
                    : !previousForAppId.equals(assignment.newId))) {
                throw new Exception("Conflicting Android IDs for app id "
                        + target.appId);
            }
            if (!seenPackage) {
                targets.add(target);
            }
        }
        Target first = targets.get(0);
        UserFile loaded = fileForUser(first.userId);
        if (loaded == null) {
            throw new Exception("The SSAID file for user " + first.userId
                    + " is not loaded, so nothing was written");
        }
        UserFile file = refreshFile(loaded);
        Map<String, String> previousValues =
                previousValues(file.entries, assignments, targets);
        Document working = cloneDocument(file.doc);
        for (Target target : targets) {
            String assigned = byPackage.get(target.packageName);
            if (assigned == null) {
                removeEntry(working, target.packageName, target.appId,
                        file.userId);
            } else {
                ensureEntry(working, target.packageName, target.appId,
                        file.userId, assigned);
            }
        }

        requireSingleUserKey(working);
        for (Target target : targets) {
            String assigned = byPackage.get(target.packageName);
            String current = valueOf(working, target.packageName,
                    target.appId, file.userId);
            if (assigned == null ? current != null
                    : !assigned.equals(current)) {
                throw new Exception(
                        "Pre-write verification failed, nothing changed");
            }
        }
        File backup = backupCurrent(file);
        List<String> warnings = new ArrayList<>();
        String postWarning = writeDocument(file, working, backup);
        if (postWarning != null) {
            warnings.add(postWarning);
        }
        try {
            UserFile verify = verifyWritten(file);
            for (Target target : targets) {
                Entry verified = matchEntry(verify.entries,
                        target.packageName, target.appId, file.userId);
                String assigned = byPackage.get(target.packageName);
                if (assigned == null
                        ? verified != null && verified.value != null
                        : verified == null
                                || !assigned.equals(verified.value)) {
                    warnings.add("verification after writing did not"
                            + " confirm the new Android ID for "
                            + target.packageName);
                }
            }
        } catch (Exception e) {
            warnings.add("verification after writing could not"
                    + " re-read the file, so the loaded copy was"
                    + " discarded; refresh before trying again: "
                    + e.getMessage());
        }
        try {
            pruneBackups(file.userId, backup);
        } catch (Exception e) {
            warnings.add("old backups could not be pruned: "
                    + e.getMessage());
        }
        return new CommitResult(backup.getAbsolutePath(),
                joinWarnings(warnings), previousValues);
    }

    public static Map<String, String> previousValues(
            List<Entry> freshEntries, List<Assignment> assignments,
            List<Target> targets) {
        Map<String, String> previous = new HashMap<>();
        Map<String, String> assignedByPackage = new HashMap<>();
        if (assignments != null) {
            for (Assignment assignment : assignments) {
                assignedByPackage.put(
                        assignment.target.packageName,
                        assignment.newId);
            }
        }
        if (targets != null) {
            for (Target target : targets) {
                Entry entry = freshEntries == null ? null
                        : matchEntry(freshEntries, target.packageName,
                                target.appId, target.userId);
                previous.put(target.packageName,
                        entry == null ? null : entry.value);
            }
            Map<String, Set<String>> sharedByAssigned =
                    new HashMap<>();
            for (Target target : targets) {
                String assigned =
                        assignedByPackage.get(target.packageName);
                String value = previous.get(target.packageName);
                if (assigned != null && value != null) {
                    Set<String> values = sharedByAssigned.get(assigned);
                    if (values == null) {
                        values = new HashSet<>();
                        sharedByAssigned.put(assigned, values);
                    }
                    values.add(value);
                }
            }
            for (Target target : targets) {
                String assigned =
                        assignedByPackage.get(target.packageName);
                if (assigned != null
                        && previous.get(target.packageName) == null) {
                    Set<String> values =
                            sharedByAssigned.get(assigned);
                    if (values != null && values.size() == 1) {
                        previous.put(target.packageName,
                                values.iterator().next());
                    }
                }
            }
        }
        return previous;
    }

    public static String joinWarnings(List<String> warnings) {
        List<String> present = new ArrayList<>();
        if (warnings != null) {
            for (String warning : warnings) {
                if (warning != null && !warning.trim().isEmpty()) {
                    present.add(warning.trim());
                }
            }
        }
        return present.isEmpty() ? null
                : String.join("; ", present);
    }

    private UserFile refreshFile(UserFile file) throws Exception {
        UserFile fresh;
        try {
            fresh = readUserFile(file.userId, file.path, false).file;
        } catch (Exception e) {
            throw new Exception("The Android ID file for user "
                    + file.userId + " changed or became unreadable since "
                    + "it was loaded, so nothing was written. Refresh "
                    + "and try again: " + e.getMessage());
        }
        int index = files.indexOf(file);
        if (index >= 0) {
            files.set(index, fresh);
        } else {
            files.add(fresh);
        }
        return fresh;
    }

    private UserFile verifyWritten(UserFile file) throws Exception {
        try {
            UserFile verify = readUserFile(file.userId, file.path,
                    false).file;
            int index = files.indexOf(file);
            if (index >= 0) {
                files.set(index, verify);
            } else {
                files.add(verify);
            }
            return verify;
        } catch (Exception e) {
            files.remove(file);
            throw e;
        }
    }

    public static boolean documentsMatch(Document expected,
                                         Document actual) {
        try {
            return expected != null && actual != null
                    && validateDocument(expected).equals(
                            validateDocument(actual))
                    && entryAttributes(expected).equals(
                            entryAttributes(actual))
                    && rootAttributes(expected).equals(
                            rootAttributes(actual))
                    && otherElementSignatures(expected).equals(
                            otherElementSignatures(actual));
        } catch (Exception e) {
            return false;
        }
    }


    public static int removeEntry(Document doc, String packageName,
                                  int appId, int userId) {
        int removed = 0;
        NodeList nodes = doc.getElementsByTagName("setting");
        List<Element> matches = new ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            Element element = (Element) nodes.item(i);
            String name = element.getAttribute("name");
            boolean match = appId >= 0
                    && (canonicalName(userId, appId).equals(name)
                            || (userId != 0
                                    && String.valueOf(appId)
                                            .equals(name)))
                    || (packageName != null && packageName.equals(
                            element.getAttribute("package")));
            if (match && !USER_KEY_NAME.equals(name)) {
                matches.add(element);
            }
        }
        for (Element element : matches) {
            if (element.getParentNode() != null) {
                element.getParentNode().removeChild(element);
                removed++;
            }
        }
        return removed;
    }

    private File backupCurrent(UserFile file) throws Exception {
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss-SSS",
                Locale.US).format(new Date());
        File backup = new File(backupDir,
                BackupLogic.fileName(file.userId, stamp));
        int suffix = 1;
        while (backup.exists()
                || java.nio.file.Files.isSymbolicLink(
                        backup.toPath())) {
            backup = new File(backupDir, BackupLogic.fileName(
                    file.userId, stamp + "-" + suffix));
            suffix++;
        }
        RootShell.Result backupResult = RootShell.exec(
                backupCopyCommand(file.path,
                        backup.getAbsolutePath(),
                        backupDir.getAbsolutePath(), appUid));
        if (!backupResult.ok() || !backup.exists()) {
            throw new Exception("Backup failed, nothing was written: "
                    + backupResult.err.trim());
        }
        logSyncWarnings(backupResult.err);
        return backup;
    }

    private void pruneBackups(int userId, File... protectedBackups) {
        try {
            File[] files = backupDir.listFiles();
            if (files == null) {
                return;
            }
            java.util.List<File> mine = new ArrayList<>();
            for (File candidate : files) {
                if (candidate.isFile()
                        && BackupLogic.userIdFromName(
                                candidate.getName()) == userId) {
                    mine.add(candidate);
                }
            }
            mine.sort((a, b) -> b.getName().compareTo(a.getName()));
            Set<File> protectedFiles = new HashSet<>();
            if (protectedBackups != null) {
                for (File protectedBackup : protectedBackups) {
                    if (protectedBackup != null) {
                        protectedFiles.add(protectedBackup);
                    }
                }
            }
            for (File excess : BackupLogic.pruneCandidates(mine,
                    BackupLogic.MAX_BACKUPS_PER_USER, protectedFiles)) {
                BackupLogic.deleteBackup(backupDir, excess);
            }
        } catch (Exception e) {
            AppLog.error("Backup", "Backup pruning failed for user "
                    + userId, e);
        }
    }

    static String syncCommand(String path) {
        return "(sync " + RootShell.quote(path)
                + " 2>/dev/null || echo "
                + RootShell.quote("sync failed: " + path)
                + " >&2)";
    }

    private static void logSyncWarnings(String error) {
        if (error != null && error.contains("sync failed:")) {
            System.err.println("SSAID Changer: "
                    + error.trim().replace("\n", "; "));
        }
    }

    public static String backupCopyCommand(String sourcePath,
                                           String backupPath,
                                           String backupDirPath,
                                           int appUid) {
        return "cp " + RootShell.quote(sourcePath) + " "
                + RootShell.quote(backupPath)
                + " && chown " + appUid + ":" + appUid + " "
                + RootShell.quote(backupPath)
                + " && chmod 600 " + RootShell.quote(backupPath)
                + " && (restorecon " + RootShell.quote(backupPath)
                + " 2>/dev/null || true)"
                + " && (restorecon " + RootShell.quote(backupDirPath)
                + " 2>/dev/null || true)"
                + " && " + syncCommand(backupPath)
                + " && " + syncCommand(backupDirPath);
    }

    public static final int CHANGED_EXIT_CODE = 42;
    public static final String CHANGED_MARKER =
            "SSAID_FILE_CHANGED";

    public static String hashHex(String algorithm, byte[] data) {
        try {
            byte[] digest = java.security.MessageDigest
                    .getInstance(algorithm).digest(data);
            StringBuilder out = new StringBuilder();
            for (byte value : digest) {
                out.append(String.format(Locale.US, "%02x",
                        value & 0xFF));
            }
            return out.toString();
        } catch (Exception ignored) {
            return null;
        }
    }

    public static String preCommitWriteCommand(String payloadPath,
                                               String tmpPath,
                                               String targetPath) {
        return preCommitWriteCommand(payloadPath, tmpPath,
                targetPath, null, null);
    }

    public static String preCommitWriteCommand(String payloadPath,
                                               String tmpPath,
                                               String targetPath,
                                               String expectedSha256,
                                               String expectedMd5) {
        int slash = targetPath.lastIndexOf('/');
        String targetDir = slash > 0
                ? targetPath.substring(0, slash) : "/";
        StringBuilder command = new StringBuilder();
        command.append("rm -f ").append(RootShell.quote(tmpPath))
                .append(" && cp ").append(RootShell.quote(payloadPath))
                .append(' ').append(RootShell.quote(tmpPath))
                .append(" && chmod 660 ")
                .append(RootShell.quote(tmpPath))
                .append(" && chown system:system ")
                .append(RootShell.quote(tmpPath))
                .append(" && (restorecon ")
                .append(RootShell.quote(tmpPath))
                .append(" 2>/dev/null || true)")
                .append(" && ").append(syncCommand(tmpPath));
        if (expectedSha256 != null || expectedMd5 != null) {
            command.append(" && if { h=$(sha256sum ")
                    .append(RootShell.quote(targetPath))
                    .append(" 2>/dev/null | cut -d' ' -f1);")
                    .append(" if [ -n \"$h\" ]; then")
                    .append(" [ \"$h\" = ")
                    .append(RootShell.quote(
                            expectedSha256 == null ? ""
                                    : expectedSha256))
                    .append(" ];")
                    .append(" else h=$(md5sum ")
                    .append(RootShell.quote(targetPath))
                    .append(" 2>/dev/null | cut -d' ' -f1);")
                    .append(" [ -n \"$h\" ] && [ \"$h\" = ")
                    .append(RootShell.quote(
                            expectedMd5 == null ? "" : expectedMd5))
                    .append(" ]; fi; }; then mv ")
                    .append(RootShell.quote(tmpPath))
                    .append(' ').append(RootShell.quote(targetPath))
                    .append(" && ").append(syncCommand(targetDir))
                    .append("; else echo ").append(CHANGED_MARKER)
                    .append(" >&2; rm -f ")
                    .append(RootShell.quote(tmpPath))
                    .append("; exit ").append(CHANGED_EXIT_CODE)
                    .append("; fi");
            return command.toString();
        }
        command.append(" && mv ").append(RootShell.quote(tmpPath))
                .append(' ').append(RootShell.quote(targetPath))
                .append(" && ").append(syncCommand(targetDir));
        return command.toString();
    }

    public static boolean isConcurrentChange(int code,
                                             String error) {
        return code == CHANGED_EXIT_CODE && error != null
                && error.contains(CHANGED_MARKER);
    }

    public static String postCommitWriteCommand(String targetPath) {
        return "chmod 660 " + RootShell.quote(targetPath)
                + " && chown system:system "
                + RootShell.quote(targetPath)
                + " && (restorecon " + RootShell.quote(targetPath)
                + " 2>/dev/null || true)";
    }

    private String writeDocument(UserFile file, Document working,
                                 File backup) throws Exception {
        File outXml = new File(cacheDir, "ssaid_out.xml");
        File outAbx = new File(cacheDir, "ssaid_out.abx");
        String tmp = file.path + ".tmp-ssaid";
        try {
            writeXml(working, outXml);
            restrictPrivate(outXml);
            parseDocument(readBounded(outXml, MAX_FILE_BYTES));
            File payload = outXml;
            if (file.abx) {
                payload = outAbx;
                List<String> tried = new ArrayList<>();
                try {
                    convert(outXml, payload, false, tried);
                } catch (Exception e) {
                    throw new Exception(e.getMessage()
                            + " Methods tried: "
                            + String.join("; ", tried));
                }
                try {
                    verifyAbxPayload(payload, working);
                } catch (Exception e) {
                    throw new Exception("ABX round-trip verification"
                            + " failed, nothing was written (backup"
                            + " kept as " + backup.getName()
                            + "): " + e.getMessage());
                }
            }
            RootShell.Result write = RootShell.exec(
                    preCommitWriteCommand(payload.getAbsolutePath(),
                            tmp, file.path, file.sourceSha256,
                            file.sourceMd5));
            logSyncWarnings(write.err);
            if (!write.ok()) {
                if (isConcurrentChange(write.code, write.err)) {
                    RootShell.exec("rm -f " + RootShell.quote(tmp));
                    throw new ConcurrentChangeException(
                            "The Android ID file changed while"
                                    + " saving, so nothing was"
                                    + " overwritten. Refresh and"
                                    + " try again.");
                }
                String detail = write.err.trim();
                if (detail.isEmpty()) {
                    detail = "exit " + write.code;
                }
                boolean committed = false;
                try {
                    UserFile reread = readUserFile(file.userId,
                            file.path, false).file;
                    committed = documentsMatch(working, reread.doc);
                } catch (Exception ignored) {

                }
                if (!committed) {
                    RootShell.exec("rm -f " + RootShell.quote(tmp));
                    throw new Exception("Write failed (backup kept as "
                            + backup.getName() + "): "
                            + detail);
                }
                List<String> warnings = new ArrayList<>();
                warnings.add("the write command reported a problem"
                        + " (" + detail + ") but re-reading the file"
                        + " confirms the intended Android ID data"
                        + " was written");
                RootShell.Result recoveredFixup = RootShell.exec(
                        postCommitWriteCommand(file.path));
                logSyncWarnings(recoveredFixup.err);
                if (!recoveredFixup.ok()) {
                    String fixupDetail =
                            recoveredFixup.err.trim();
                    warnings.add("post-write permission fixup"
                            + " failed: " + (fixupDetail.isEmpty()
                                    ? "exit " + recoveredFixup.code
                                    : fixupDetail));
                }
                return joinWarnings(warnings);
            }
            RootShell.Result fixup = RootShell.exec(
                    postCommitWriteCommand(file.path));
            logSyncWarnings(fixup.err);
            if (!fixup.ok()) {
                String detail = fixup.err.trim();
                return "post-write permission fixup failed: "
                        + (detail.isEmpty()
                                ? "exit " + fixup.code : detail);
            }
            return null;
        } finally {
            deleteQuietly(outXml);
            deleteQuietly(outAbx);
        }
    }

    public static Map<String, String> validateDocument(Document doc)
            throws Exception {
        if (doc == null || doc.getDocumentElement() == null
                || !"settings".equals(
                        doc.getDocumentElement().getTagName())) {
            throw new Exception(
                    "Android ID document has no settings root element");
        }
        requireSingleUserKey(doc);
        Map<String, String> values = new HashMap<>();
        Set<String> names = new HashSet<>();
        NodeList nodes = doc.getElementsByTagName("setting");
        for (int i = 0; i < nodes.getLength(); i++) {
            Element element = (Element) nodes.item(i);
            String name = element.getAttribute("name");
            if (name == null || name.isEmpty()) {
                throw new Exception("Android ID entry without a name");
            }
            if (!names.add(name)) {
                throw new Exception(
                        "Android ID document has a duplicate entry: "
                                + name);
            }
            String value = element.getAttribute("value");
            if (USER_KEY_NAME.equals(name)) {
                values.put(name, value);
                continue;
            }
            if (value != null && !value.isEmpty()
                    && !SsaidIds.isValid(value)) {
                throw new Exception(
                        "Android ID entry " + name
                                + " has an invalid Android ID value");
            }
            String defaultValue =
                    element.getAttribute("defaultValue");
            if (defaultValue != null && !defaultValue.isEmpty()
                    && !SsaidIds.isValid(defaultValue)) {
                throw new Exception(
                        "Android ID entry " + name
                                + " has an invalid default value");
            }
            values.put(name, value == null || value.isEmpty()
                    ? null : value);
        }
        return values;
    }

    private static void requireSingleUserKey(Document doc)
            throws Exception {
        int userKeys = 0;
        NodeList nodes = doc.getElementsByTagName("setting");
        for (int i = 0; i < nodes.getLength(); i++) {
            Element element = (Element) nodes.item(i);
            if (USER_KEY_NAME.equals(element.getAttribute("name"))) {
                userKeys++;
                String value = element.getAttribute("value");
                if (value == null || value.isEmpty()) {
                    throw new Exception(
                            "Android ID document has an empty userkey");
                }
            }
        }
        if (userKeys != 1) {
            throw new Exception("Android ID document must have exactly "
                    + "one userkey entry, found " + userKeys);
        }
    }

    public static Map<String, String> entryAttributes(Document doc) {
        Map<String, String> entries = new HashMap<>();
        if (doc == null) {
            return entries;
        }
        String[] known = {"id", "name", "value", "package",
                "defaultValue", "defaultSysSet", "tag"};
        NodeList nodes = doc.getElementsByTagName("setting");
        for (int i = 0; i < nodes.getLength(); i++) {
            Element element = (Element) nodes.item(i);
            Map<String, String> attributes =
                    new java.util.TreeMap<>();
            for (String attribute : known) {
                attributes.put(attribute,
                        element.getAttribute(attribute));
            }
            NamedNodeMap present = element.getAttributes();
            for (int j = 0; j < present.getLength(); j++) {
                Node attribute = present.item(j);
                String value = attribute.getNodeValue();
                if (value != null && !value.isEmpty()) {
                    attributes.put(attribute.getNodeName(), value);
                }
            }
            StringBuilder encoded = new StringBuilder();
            for (Map.Entry<String, String> attribute
                    : attributes.entrySet()) {
                String value = attribute.getValue() == null
                        ? "" : attribute.getValue();
                encoded.append(attribute.getKey().length())
                        .append(':').append(attribute.getKey())
                        .append('=').append(value.length())
                        .append(':').append(value).append(';');
            }
            entries.put(element.getAttribute("name"),
                    encoded.toString());
        }
        return entries;
    }

    public static void verifyAbxPayload(File payload, Document working)
            throws Exception {
        verifyAbxPayload(payload, working,
                MAX_CONVERTER_OUTPUT_BYTES);
    }

    public static void verifyAbxPayload(File payload, Document working,
                                        int maxBytes) throws Exception {
        verifyAbxPayload(readBounded(payload, maxBytes), working);
    }

    public static void verifyAbxPayload(byte[] payload, Document working)
            throws Exception {
        if (payload == null || payload.length == 0) {
            throw new Exception("Produced ABX payload is empty");
        }
        if (payload.length > MAX_CONVERTER_OUTPUT_BYTES) {
            throw new Exception("Produced ABX payload is too large: "
                    + payload.length + " bytes (limit "
                    + MAX_CONVERTER_OUTPUT_BYTES + ")");
        }
        if (!isAbx(payload)) {
            throw new Exception(
                    "Produced ABX payload is not ABX data");
        }
        Map<String, String> expectedValues;
        try {
            expectedValues = validateDocument(working);
        } catch (Exception e) {
            throw new Exception("Working document is invalid: "
                    + e.getMessage());
        }
        Document decoded;
        try {
            decoded = AbxDecoder.decode(payload);
        } catch (Exception e) {
            throw new Exception("Produced ABX payload could not be"
                    + " decoded: " + e.getMessage());
        }
        if (decoded.getDocumentElement() == null
                || !"settings".equals(
                        decoded.getDocumentElement().getTagName())) {
            throw new Exception("Produced ABX payload has no"
                    + " settings root element");
        }
        Map<String, String> actualValues;
        try {
            actualValues = validateDocument(decoded);
        } catch (Exception e) {
            throw new Exception("Produced ABX payload is invalid: "
                    + e.getMessage());
        }
        Map<String, String> expectedEntries =
                entryAttributes(working);
        Map<String, String> actualEntries = entryAttributes(decoded);
        if (!expectedValues.equals(actualValues)
                || !expectedEntries.equals(actualEntries)) {
            throw new Exception("Produced ABX payload does not match"
                    + " the document to write: "
                    + differingEntry(expectedEntries, actualEntries,
                            expectedValues, actualValues));
        }
        Map<String, String> expectedRoot = rootAttributes(working);
        Map<String, String> actualRoot = rootAttributes(decoded);
        if (!expectedRoot.equals(actualRoot)) {
            throw new Exception("Produced ABX payload does not match"
                    + " the document to write: settings attribute "
                    + differingKey(expectedRoot, actualRoot)
                    + " differs");
        }
        if (!otherElementSignatures(working)
                .equals(otherElementSignatures(decoded))) {
            throw new Exception("Produced ABX payload does not match"
                    + " the document to write: non-entry elements"
                    + " differ");
        }
    }

    private static String differingEntry(
            Map<String, String> expectedEntries,
            Map<String, String> actualEntries,
            Map<String, String> expectedValues,
            Map<String, String> actualValues) {
        String name = differingKey(expectedEntries, actualEntries);
        if (name == null) {
            name = differingKey(expectedValues, actualValues);
        }
        if (name == null) {
            return "entries differ";
        }
        if (!expectedEntries.containsKey(name)) {
            return "unexpected entry " + name;
        }
        if (!actualEntries.containsKey(name)) {
            return "entry " + name + " is missing";
        }
        return "entry " + name + " differs";
    }

    private static String differingKey(Map<String, String> expected,
                                       Map<String, String> actual) {
        Set<String> names = new java.util.TreeSet<>();
        names.addAll(expected.keySet());
        names.addAll(actual.keySet());
        for (String name : names) {
            String expectedValue = expected.get(name);
            String actualValue = actual.get(name);
            if (expected.containsKey(name)
                    != actual.containsKey(name)
                    || (expectedValue == null
                            ? actualValue != null
                            : !expectedValue.equals(actualValue))) {
                return name;
            }
        }
        return null;
    }

    private static Map<String, String> rootAttributes(Document doc) {
        Map<String, String> attributes = new java.util.TreeMap<>();
        Element root = doc.getDocumentElement();
        if (root == null) {
            return attributes;
        }
        NamedNodeMap present = root.getAttributes();
        for (int i = 0; i < present.getLength(); i++) {
            Node attribute = present.item(i);
            String name = attribute.getNodeName();
            String value = attribute.getNodeValue();
            if (value != null && !value.isEmpty()
                    && !"xmlns".equals(name)
                    && !name.startsWith("xmlns:")) {
                attributes.put(name, value);
            }
        }
        return attributes;
    }

    private static List<String> otherElementSignatures(Document doc) {
        List<String> signatures = new ArrayList<>();
        Element root = doc.getDocumentElement();
        if (root == null) {
            return signatures;
        }
        List<Element> pending = new ArrayList<>();
        pending.add(root);
        while (!pending.isEmpty()) {
            Element element = pending.remove(pending.size() - 1);
            NodeList children = element.getChildNodes();
            for (int i = 0; i < children.getLength(); i++) {
                Node child = children.item(i);
                if (child.getNodeType() == Node.ELEMENT_NODE) {
                    pending.add((Element) child);
                }
            }
            if (element == root
                    || "setting".equals(element.getTagName())) {
                continue;
            }
            Map<String, String> attributes =
                    new java.util.TreeMap<>();
            NamedNodeMap present = element.getAttributes();
            for (int i = 0; i < present.getLength(); i++) {
                Node attribute = present.item(i);
                String name = attribute.getNodeName();
                String value = attribute.getNodeValue();
                if (value != null && !value.isEmpty()
                        && !"xmlns".equals(name)
                        && !name.startsWith("xmlns:")) {
                    attributes.put(name, value);
                }
            }
            StringBuilder encoded = new StringBuilder();
            encoded.append(element.getTagName().length()).append(':')
                    .append(element.getTagName());
            for (Map.Entry<String, String> attribute
                    : attributes.entrySet()) {
                encoded.append(';')
                        .append(attribute.getKey().length())
                        .append(':').append(attribute.getKey())
                        .append('=')
                        .append(attribute.getValue().length())
                        .append(':').append(attribute.getValue());
            }
            signatures.add(encoded.toString());
        }
        signatures.sort(null);
        return signatures;
    }

    public CommitResult restoreBackup(File backup, int userId)
            throws Exception {
        STORE_LOCK.lock();
        try {
            return restoreBackupLocked(backup, userId);
        } finally {
            STORE_LOCK.unlock();
        }
    }

    private CommitResult restoreBackupLocked(File backup, int userId)
            throws Exception {
        if (backup == null || !BackupLogic.isBackupName(
                backup.getName())) {
            throw new Exception("Not an SSAID Changer backup file");
        }
        if (!BackupLogic.isInsideDir(backupDir, backup)
                && !BackupLogic.isInsideDir(legacyBackupDir,
                        backup)) {
            throw new Exception(
                    "Backup file is outside the backups folder");
        }
        int encodedUser = BackupLogic.userIdFromName(backup.getName());
        if (encodedUser >= 0 && encodedUser != userId) {
            throw new Exception("This backup belongs to user "
                    + encodedUser + ", not user " + userId);
        }
        UserFile loaded = fileForUser(userId);
        if (loaded == null) {
            throw new Exception("The Android ID file for user "
                    + userId + " is not loaded, so nothing was written");
        }
        Document restored = readBackupDocument(backup);
        Map<String, String> expected = validateDocument(restored);
        Map<String, String> expectedAttributes =
                entryAttributes(restored);
        UserFile file = refreshFile(loaded);
        File freshBackup = backupCurrent(file);
        List<String> warnings = new ArrayList<>();
        String postWarning = writeDocument(file, restored, freshBackup);
        if (postWarning != null) {
            warnings.add(postWarning);
        }
        try {
            UserFile verify = verifyWritten(file);
            Map<String, String> actual =
                    validateDocument(verify.doc);
            if (!expected.equals(actual)
                    || !expectedAttributes.equals(
                            entryAttributes(verify.doc))) {
                warnings.add("verification after restoring did not"
                        + " confirm the restored Android ID data");
            }
        } catch (Exception e) {
            warnings.add("verification after restoring could not"
                    + " confirm the restored file; refresh before"
                    + " trying again: " + e.getMessage());
        }
        try {
            pruneBackups(file.userId, freshBackup, backup);
        } catch (Exception e) {
            warnings.add("old backups could not be pruned: "
                    + e.getMessage());
        }
        return new CommitResult(freshBackup.getAbsolutePath(),
                joinWarnings(warnings), null);
    }

    private Document readBackupDocument(File backup) throws Exception {
        File raw = new File(cacheDir, "ssaid_restore.raw");
        File xml = new File(cacheDir, "ssaid_restore.xml");
        try {
            copyOut(backup.getAbsolutePath(), raw);
            if (!raw.exists() || raw.length() == 0
                    || raw.length() > MAX_BACKUP_BYTES) {
                throw new Exception(
                        "Backup file is empty or too large");
            }
            byte[] rawBytes = readBounded(raw, MAX_BACKUP_BYTES);
            if (isPlainXml(rawBytes)) {
                return parseDocument(rawBytes);
            }
            if (isAbx(rawBytes)) {
                Document decoded = decodeAbxDocument(rawBytes);
                if (decoded != null) {
                    return decoded;
                }
            }
            List<String> tried = new ArrayList<>();
            try {
                convert(raw, xml, true, tried);
                return parseDocument(readBounded(xml,
                        MAX_CONVERTER_OUTPUT_BYTES));
            } catch (Exception conversionError) {
                try {
                    return parseDocument(rawBytes);
                } catch (Exception parseError) {
                    throw new Exception("Could not read backup: "
                            + conversionError.getMessage()
                            + " Methods tried: "
                            + String.join("; ", tried));
                }
            }
        } finally {
            deleteQuietly(raw);
            deleteQuietly(xml);
        }
    }

    private static final class ReadResult {
        final UserFile file;
        final String mode;
        final long ms;

        ReadResult(UserFile file, String mode, long ms) {
            this.file = file;
            this.mode = mode;
            this.ms = ms;
        }
    }

    private ReadResult readUserFile(int user, String path,
                                    boolean preCopied)
            throws Exception {
        long start = System.currentTimeMillis();
        File raw = new File(cacheDir, "ssaid_" + user + ".raw");
        File xml = new File(cacheDir, "ssaid_" + user + ".xml");
        try {
            if (!preCopied) {
                copyOut(path, raw);
            }
            if (!raw.exists() || raw.length() == 0
                    || raw.length() > MAX_FILE_BYTES) {
                throw new Exception("Could not load " + path
                        + " (user " + user + "): copied file is "
                        + (raw.exists() ? raw.length() + " bytes"
                                : "missing"));
            }
            byte[] rawBytes = readBounded(raw, MAX_FILE_BYTES);
            boolean abx = isAbx(rawBytes);
            boolean plain = !abx && isPlainXml(rawBytes);
            String format = abx ? "ABX" : plain ? "plain XML"
                    : "unknown format";
            String mode = plain ? "plain" : "abx-converter";
            StringBuilder decodeReason = new StringBuilder();
            List<String> tried = new ArrayList<>();
            Document doc;
            try {
                if (plain) {
                    doc = parseDocument(rawBytes);
                } else if (abx && (doc = decodeAbxDocument(rawBytes,
                        decodeReason)) != null) {
                    mode = "abx-inprocess";
                } else {
                    if (abx && decodeReason.length() > 0) {
                        mode = "abx-converter(" + decodeReason + ")";
                    }
                    try {
                        convert(raw, xml, true, tried);
                        doc = parseDocument(readBounded(xml,
                                MAX_CONVERTER_OUTPUT_BYTES));
                    } catch (Exception conversionError) {
                        try {
                            doc = parseDocument(rawBytes);
                            plain = true;
                            format = "plain XML (recovered)";
                            mode = "plain-recovered";
                        } catch (Exception parseError) {
                            throw conversionError;
                        }
                    }
                }
            } catch (Exception e) {
                StringBuilder message = new StringBuilder();
                message.append("Could not load ").append(path)
                        .append(" (user ").append(user)
                        .append(", ").append(format)
                        .append(", ").append(rawBytes.length)
                        .append(" bytes): ")
                        .append(e.getMessage());
                if (!tried.isEmpty()) {
                    message.append(" Methods tried: ")
                            .append(String.join("; ", tried));
                }
                throw new Exception(message.toString());
            }
            return new ReadResult(
                    new UserFile(user, path, !plain, doc,
                            hashHex("SHA-256", rawBytes),
                            hashHex("MD5", rawBytes)), mode,
                    System.currentTimeMillis() - start);
        } finally {
            deleteQuietly(raw);
            deleteQuietly(xml);
        }
    }

    public static Document decodeAbxDocument(byte[] rawBytes) {
        return decodeAbxDocument(rawBytes, null);
    }

    static Document decodeAbxDocument(byte[] rawBytes,
                                      StringBuilder reason) {
        try {
            Document decoded = AbxDecoder.decode(rawBytes);
            Document settings = extractSettings(decoded);
            if (settings == null) {
                if (reason != null) {
                    reason.append("no single settings element");
                }
                return null;
            }
            validateDocument(settings);
            return settings;
        } catch (Exception e) {
            if (reason != null) {
                String message = String.valueOf(e.getMessage());
                reason.append(message.length() > 80
                        ? message.substring(0, 80) : message);
            }
            return null;
        }
    }

    private static Document extractSettings(Document decoded)
            throws Exception {
        if (decoded.getDocumentElement() == null) {
            return null;
        }
        if ("settings".equals(
                decoded.getDocumentElement().getTagName())) {
            return decoded;
        }
        NodeList found = decoded.getElementsByTagName("settings");
        if (found.getLength() != 1) {
            return null;
        }
        DocumentBuilderFactory factory =
                DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(false);
        Document settings = factory.newDocumentBuilder().newDocument();
        settings.appendChild(
                settings.importNode(found.item(0), true));
        return settings;
    }

    public static boolean isAbx(byte[] data) {
        return data.length >= 4
                && data[0] == 'A' && data[1] == 'B'
                && data[2] == 'X' && data[3] == 0;
    }

    public static boolean isPlainXml(byte[] data) {
        int i = 0;
        if (data.length >= 3
                && (data[0] & 0xFF) == 0xEF
                && (data[1] & 0xFF) == 0xBB
                && (data[2] & 0xFF) == 0xBF) {
            i = 3;
        }
        while (i < data.length
                && (data[i] == ' ' || data[i] == '\n'
                || data[i] == '\r' || data[i] == '\t')) {
            i++;
        }
        return i < data.length && data[i] == '<';
    }

    public static byte[] extractDocument(byte[] data) {
        String text = new String(data, StandardCharsets.UTF_8);
        int xmlStart = text.indexOf("<?xml");
        int settingsStart = text.indexOf("<settings");
        int start;
        if (xmlStart >= 0 && (settingsStart < 0 || xmlStart < settingsStart)) {
            start = xmlStart;
        } else {
            start = settingsStart;
        }
        if (start < 0) {
            return data;
        }
        String close = "</settings>";
        int end = text.indexOf(close, start);
        if (end >= 0) {
            return text.substring(start, end + close.length())
                    .getBytes(StandardCharsets.UTF_8);
        }
        int selfClose = text.indexOf("/>", start);
        int firstChild = text.indexOf("<setting", start + 9);
        if (selfClose >= 0 && (firstChild < 0 || selfClose < firstChild)) {
            return text.substring(start, selfClose + 2)
                    .getBytes(StandardCharsets.UTF_8);
        }
        return text.substring(start).getBytes(StandardCharsets.UTF_8);
    }

    public static Document parseDocument(byte[] data) throws Exception {
        if (data == null || data.length > MAX_FILE_BYTES) {
            throw new Exception("Android ID document is "
                    + (data == null ? "missing"
                            : "too large: " + data.length
                                    + " bytes (limit "
                                    + MAX_FILE_BYTES + ")"));
        }
        byte[] document = extractDocument(data);
        String text = new String(document, StandardCharsets.UTF_8);
        if (!text.contains("<settings")) {
            throw new Exception("No <settings> root element found in "
                    + data.length + " bytes of input");
        }
        return parse(document);
    }

    private static String valueOf(Document doc, String packageName,
                                  int appId, int userId) {
        Entry entry = matchEntry(entriesFromDocument(userId, doc),
                packageName, appId, userId);
        return entry == null ? null : entry.value;
    }

    private void copyOut(String source, File destination) throws Exception {
        RootShell.Result result = RootShell.exec(
                "rm -f " + RootShell.quote(destination.getAbsolutePath())
                        + " && cp " + RootShell.quote(source) + " "
                        + RootShell.quote(destination.getAbsolutePath())
                        + " && " + privateFileCommand(destination));
        if (!result.ok()) {
            throw new Exception("Could not copy " + source + ": " + result.err.trim());
        }
    }

    public static String converterProbeCommand(String tool,
                                               String... dirs) {
        if (!"abx2xml".equals(tool) && !"xml2abx".equals(tool)) {
            throw new IllegalArgumentException(
                    "Unknown ABX tool: " + tool);
        }
        StringBuilder command = new StringBuilder("for d in");
        for (String dir : dirs) {
            command.append(' ').append(RootShell.quote(dir));
        }
        command.append("; do if [ -x \"$d/").append(tool)
                .append("\" ]; then echo \"$d/").append(tool)
                .append("\"; fi; done; true");
        return command.toString();
    }

    private void convert(File in, File out, boolean abxToXml,
                         List<String> tried) throws Exception {
        String tool = abxToXml ? "abx2xml" : "xml2abx";
        String mode = abxToXml ? "--decode" : "--encode";
        String entryClass = abxToXml
                ? "com.android.commands.abx.Abx2Xml"
                : "com.android.commands.abx.Xml2Abx";
        String inPath = RootShell.quote(in.getAbsolutePath());
        String outPath = RootShell.quote(out.getAbsolutePath());
        File work = new File(cacheDir, out.getName() + ".work");
        String workPath = RootShell.quote(work.getAbsolutePath());
        List<String[]> attempts = new ArrayList<>();
        List<String> bins = PROBE_CACHE.get(tool);
        if (bins == null) {
            RootShell.Result probe = RootShell.exec(
                    converterProbeCommand(tool, "/system/bin",
                            "/system/xbin", "/vendor/bin"));
            bins = new ArrayList<>();
            for (String rawBin : probe.out.split("\n")) {
                String bin = rawBin.trim();
                if (bin.endsWith("/" + tool)
                        && !bins.contains(bin)) {
                    bins.add(bin);
                }
            }
            PROBE_CACHE.put(tool, bins);
        }
        for (String bin : bins) {
            attempts.add(new String[]{bin + " -i",
                    "cp " + inPath + " " + workPath
                            + " && " + privateFileCommand(work)
                            + " && " + bin + " -i " + workPath
                            + " && cp " + workPath + " " + outPath
                            + " && " + privateFileCommand(out)});
            attempts.add(new String[]{bin + " input output",
                    bin + " " + inPath + " " + outPath
                            + " && " + privateFileCommand(out)});
            attempts.add(new String[]{bin + " stdout",
                    bin + " " + inPath + " > " + outPath
                            + " && " + privateFileCommand(out)});
        }
        attempts.add(new String[]{"dalvikvm Abx " + mode,
                "dalvikvm -cp /system/framework/abx.jar"
                        + " com.android.commands.abx.Abx " + mode
                        + " " + inPath + " " + outPath
                        + " && " + privateFileCommand(out)});
        attempts.add(new String[]{"app_process Abx " + mode,
                "app_process -Djava.class.path=/system/framework/abx.jar"
                        + " /system/bin com.android.commands.abx.Abx " + mode
                        + " " + inPath + " " + outPath
                        + " && " + privateFileCommand(out)});
        attempts.add(new String[]{"dalvikvm " + entryClass,
                "dalvikvm -cp /system/framework/abx.jar " + entryClass
                        + " " + inPath + " " + outPath
                        + " && " + privateFileCommand(out)});
        attempts.add(new String[]{"app_process " + entryClass,
                "app_process -Djava.class.path=/system/framework/abx.jar"
                        + " /system/bin " + entryClass
                        + " " + inPath + " " + outPath
                        + " && " + privateFileCommand(out)});
        String preferred = PREFERRED_ATTEMPT.get(tool);
        if (preferred != null) {
            attempts.sort((a, b) -> Boolean.compare(
                    !preferred.equals(a[0]),
                    !preferred.equals(b[0])));
        }
        try {
            for (String[] attempt : attempts) {
                Files.deleteIfExists(out.toPath());
                Files.deleteIfExists(work.toPath());
                RootShell.Result result = RootShell.exec(attempt[1]);
                String failure = validateConverted(out, abxToXml);
                if (result.ok() && failure == null) {
                    tried.add(attempt[0] + " (ok)");
                    PREFERRED_ATTEMPT.put(tool, attempt[0]);
                    return;
                }
                String detail = !result.err.trim().isEmpty()
                        ? result.err.trim()
                        : failure != null ? failure : "exit " + result.code;
                if (detail.length() > 160) {
                    detail = detail.substring(0, 160);
                }
                tried.add(attempt[0] + " failed: " + detail);
            }
        } finally {
            deleteQuietly(work);
        }
        deleteQuietly(out);
        PROBE_CACHE.remove(tool);
        PREFERRED_ATTEMPT.remove(tool);
        throw new Exception("ABX conversion failed with " + tool
                + " (no working converter on this ROM)");
    }

    public static byte[] readBounded(File file, int maxBytes)
            throws IOException {
        if (file == null) {
            throw new IOException("No file to read");
        }
        if (maxBytes < 0) {
            throw new IllegalArgumentException(
                    "Negative read limit: " + maxBytes);
        }
        long length = file.length();
        if (length > maxBytes) {
            throw new IOException("File is too large: " + length
                    + " bytes (limit " + maxBytes + ")");
        }
        int initial = (int) Math.min(Math.max(length, 0L),
                Math.min((long) maxBytes, 1024L * 1024L));
        ByteArrayOutputStream bytes =
                new ByteArrayOutputStream(initial);
        byte[] buffer = new byte[8192];
        try (InputStream in = Files.newInputStream(file.toPath())) {
            long total = 0L;
            while (true) {
                long remaining = (long) maxBytes - total + 1L;
                int chunk = (int) Math.min(buffer.length, remaining);
                int read = in.read(buffer, 0, chunk);
                if (read < 0) {
                    break;
                }
                total += read;
                if (total > maxBytes) {
                    throw new IOException("File is too large: more"
                            + " than " + maxBytes + " bytes (limit "
                            + maxBytes + ")");
                }
                bytes.write(buffer, 0, read);
            }
        }
        return bytes.toByteArray();
    }

    public static String validateConverted(File out,
                                           boolean abxToXml) {
        return validateConverted(out, abxToXml,
                MAX_CONVERTER_OUTPUT_BYTES);
    }

    public static String validateConverted(File out, boolean abxToXml,
                                           int maxBytes) {
        try {
            if (out == null || !out.exists() || out.length() == 0) {
                return "no output produced";
            }
            if (out.length() > maxBytes) {
                return "output too large: " + out.length()
                        + " bytes (limit " + maxBytes + ")";
            }
            byte[] bytes = readBounded(out, maxBytes);
            if (abxToXml) {
                if (!new String(bytes, StandardCharsets.UTF_8)
                        .contains("<settings")) {
                    return "output has no <settings> element";
                }
                parseDocument(bytes);
                return null;
            }
            return isAbx(bytes) ? null : "output is not ABX data";
        } catch (Exception e) {
            return "invalid output: " + e.getMessage();
        }
    }

    private static Document parse(byte[] xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(false);
        factory.setExpandEntityReferences(false);
        String[] features = {
                "http://apache.org/xml/features/disallow-doctype-decl",
                "http://xml.org/sax/features/external-general-entities",
                "http://xml.org/sax/features/external-parameter-entities",
                "http://apache.org/xml/features/nonvalidating/load-external-dtd",
        };
        for (String feature : features) {
            try {
                factory.setFeature(feature, feature.endsWith("disallow-doctype-decl"));
            } catch (Exception ignored) {

            }
        }
        return factory.newDocumentBuilder()
                .parse(new ByteArrayInputStream(xml));
    }

    public static Document cloneDocument(Document doc) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        Transformer transformer =
                TransformerFactory.newInstance().newTransformer();
        transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
        transformer.setOutputProperty(OutputKeys.STANDALONE, "yes");
        transformer.transform(new DOMSource(doc),
                new StreamResult(bytes));
        return parseDocument(bytes.toByteArray());
    }

    private String privateFileCommand(File file) {
        String path = RootShell.quote(file.getAbsolutePath());
        return "chown " + appUid + ":" + appUid + " " + path
                + " && chmod 600 " + path;
    }

    private static void restrictPrivate(File file) {
        file.setReadable(false, false);
        file.setWritable(false, false);
        file.setReadable(true, true);
        file.setWritable(true, true);
    }

    private static void deleteQuietly(File file) {
        try {
            Files.deleteIfExists(file.toPath());
        } catch (Exception ignored) {

        }
    }

    private static void writeXml(Document doc, File out) throws Exception {
        Transformer transformer = TransformerFactory.newInstance().newTransformer();
        transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
        transformer.setOutputProperty(OutputKeys.STANDALONE, "yes");
        try (FileOutputStream stream = new FileOutputStream(out)) {
            transformer.transform(new DOMSource(doc), new StreamResult(stream));
        }
    }
}
