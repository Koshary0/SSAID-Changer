package com.ssaid.changer.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public final class TransferLogic {
    public static final String FORMAT = "ssaid-changer-overrides";
    public static final int VERSION = 1;
    public static final int MAX_ENTRIES = 10000;
    public static final int MAX_USER_ID = 100000;
    public static final String SELF_PACKAGE = "com.ssaid.changer";
    private static final Pattern PACKAGE_NAME = Pattern.compile(
            "[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+");

    private TransferLogic() {}

    public static final class Entry {
        public final int userId;
        public final String packageName;
        public final String override;
        public final String original;

        public Entry(int userId, String packageName, String override,
                     String original) {
            this.userId = userId;
            this.packageName = packageName;
            this.override = override;
            this.original = original;
        }
    }

    public static boolean isValidPackage(String packageName) {
        return packageName != null
                && packageName.length() <= 255
                && PACKAGE_NAME.matcher(packageName).matches();
    }

    public static boolean isValidUserId(int userId) {
        return userId >= 0 && userId <= MAX_USER_ID;
    }

    public static String validateEntry(Entry entry) {
        if (entry == null) {
            return "missing entry";
        }
        if (!isValidUserId(entry.userId)) {
            return "invalid user id " + entry.userId;
        }
        if (!isValidPackage(entry.packageName)) {
            return "invalid package name " + entry.packageName;
        }
        if (SELF_PACKAGE.equals(entry.packageName)) {
            return "Android ID overrides for SSAID Changer itself"
                    + " are not allowed";
        }
        if (!SsaidIds.isValid(entry.override)) {
            return "invalid Android ID for " + entry.packageName;
        }
        if (entry.original != null
                && !SsaidIds.isValid(entry.original)) {
            return "invalid original Android ID for "
                    + entry.packageName;
        }
        return null;
    }

    public static List<Entry> entriesFromMaps(
            Map<String, String> overrides,
            Map<String, String> originals) {
        Map<String, Entry> byKey = new LinkedHashMap<>();
        if (overrides != null) {
            for (boolean userKeys : new boolean[]{true, false}) {
                for (Map.Entry<String, String> item
                        : overrides.entrySet()) {
                    if (OverrideKeys.isUserKey(item.getKey())
                            != userKeys) {
                        continue;
                    }
                    String[] parsed = parseKey(item.getKey());
                    if (parsed == null
                            || !SsaidIds.isValid(item.getValue())) {
                        continue;
                    }
                    int userId = Integer.parseInt(parsed[0]);
                    String pkg = parsed[1];
                    if (SELF_PACKAGE.equals(pkg)) {
                        continue;
                    }
                    String key = OverrideKeys.key(userId, pkg);
                    if (byKey.containsKey(key)) {
                        continue;
                    }
                    String original = originals == null ? null
                            : originals.get(key);
                    if (original == null && originals != null) {
                        original = originals.get(pkg);
                    }
                    if (!SsaidIds.isValid(original)) {
                        original = null;
                    }
                    byKey.put(key, new Entry(userId, pkg,
                            item.getValue(), original));
                }
            }
        }
        List<Entry> entries = new ArrayList<>(byKey.values());
        Collections.sort(entries, new Comparator<Entry>() {
            @Override
            public int compare(Entry a, Entry b) {
                int byUser = Integer.compare(a.userId, b.userId);
                return byUser != 0 ? byUser
                        : a.packageName.compareTo(b.packageName);
            }
        });
        return entries;
    }

    private static String[] parseKey(String key) {
        if (key == null) {
            return null;
        }
        if (OverrideKeys.isUserKey(key)) {
            int colon = key.indexOf(':');
            String pkg = key.substring(colon + 1);
            if (!isValidPackage(pkg)) {
                return null;
            }
            try {
                int userId = Integer.parseInt(
                        key.substring(1, colon));
                return isValidUserId(userId)
                        ? new String[]{String.valueOf(userId), pkg}
                        : null;
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return isValidPackage(key)
                ? new String[]{"0", key} : null;
    }

    public static String encode(List<Entry> entries) {
        StringBuilder out = new StringBuilder();
        out.append("{\n  \"format\": \"").append(FORMAT)
                .append("\",\n  \"version\": ").append(VERSION)
                .append(",\n  \"entries\": [");
        if (entries != null) {
            for (int i = 0; i < entries.size(); i++) {
                Entry entry = entries.get(i);
                String error = validateEntry(entry);
                if (error != null) {
                    throw new IllegalArgumentException(error);
                }
                out.append(i == 0 ? "\n" : ",\n");
                out.append("    {\"userId\": ").append(entry.userId)
                        .append(", \"package\": \"")
                        .append(escape(entry.packageName))
                        .append("\", \"override\": \"")
                        .append(entry.override).append("\"");
                if (entry.original != null) {
                    out.append(", \"original\": \"")
                            .append(entry.original).append("\"");
                }
                out.append("}");
            }
        }
        out.append(entries == null || entries.isEmpty()
                ? "]\n}\n" : "\n  ]\n}\n");
        return out.toString();
    }

    private static String escape(String value) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '"' || c == '\\') {
                out.append('\\').append(c);
            } else if (c < 0x20) {
                out.append(String.format("\\u%04x", (int) c));
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    public static List<Entry> decode(String text) {
        if (text != null && text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        if (text == null || text.trim().isEmpty()) {
            throw new IllegalArgumentException("empty file");
        }
        Object root = new Parser(text).parseDocument();
        Map<String, Object> object = asObject(root, "root");
        requireOnlyKeys(object, "format", "version", "entries");
        if (!FORMAT.equals(object.get("format"))) {
            throw new IllegalArgumentException(
                    "not an SSAID Changer overrides file");
        }
        Object version = object.get("version");
        if (!(version instanceof Long)
                || ((Long) version).longValue() != VERSION) {
            throw new IllegalArgumentException(
                    "unsupported file version");
        }
        Object rawEntries = object.get("entries");
        if (!(rawEntries instanceof List)) {
            throw new IllegalArgumentException("missing entries");
        }
        List<?> list = (List<?>) rawEntries;
        if (list.size() > MAX_ENTRIES) {
            throw new IllegalArgumentException("too many entries");
        }
        List<Entry> entries = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Object item : list) {
            Map<String, Object> entryObject =
                    asObject(item, "entry");
            requireOnlyKeys(entryObject, "userId", "package",
                    "override", "original");
            Object userId = entryObject.get("userId");
            Object pkg = entryObject.get("package");
            Object override = entryObject.get("override");
            Object original = entryObject.get("original");
            if (!(userId instanceof Long)
                    || ((Long) userId).longValue() < 0
                    || ((Long) userId).longValue() > MAX_USER_ID) {
                throw new IllegalArgumentException(
                        "invalid user id");
            }
            if (!(pkg instanceof String)
                    || !(override instanceof String)
                    || (original != null
                            && !(original instanceof String))) {
                throw new IllegalArgumentException(
                        "invalid entry fields");
            }
            Entry entry = new Entry(
                    ((Long) userId).intValue(), (String) pkg,
                    (String) override, (String) original);
            String error = validateEntry(entry);
            if (error != null) {
                throw new IllegalArgumentException(error);
            }
            String key = OverrideKeys.key(entry.userId,
                    entry.packageName);
            if (!seen.add(key)) {
                throw new IllegalArgumentException(
                        "duplicate entry for " + entry.packageName);
            }
            entries.add(entry);
        }
        return entries;
    }

    private static Map<String, Object> asObject(Object value,
                                                String what) {
        if (!(value instanceof Map)) {
            throw new IllegalArgumentException(
                    "invalid " + what);
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> map = (Map<String, Object>) value;
        return map;
    }

    private static void requireOnlyKeys(Map<String, Object> object,
                                        String... allowed) {
        Set<String> keys = new HashSet<>();
        Collections.addAll(keys, allowed);
        for (String key : object.keySet()) {
            if (!keys.contains(key)) {
                throw new IllegalArgumentException(
                        "unknown field " + key);
            }
        }
    }

    private static final class Parser {
        private final String text;
        private int pos;

        Parser(String text) {
            this.text = text;
        }

        Object parseDocument() {
            Object value = parseValue(0);
            skipWhitespace();
            if (pos != text.length()) {
                throw fail("trailing data");
            }
            return value;
        }

        private IllegalArgumentException fail(String message) {
            return new IllegalArgumentException(
                    message + " at position " + pos);
        }

        private void skipWhitespace() {
            while (pos < text.length()) {
                char c = text.charAt(pos);
                if (c == ' ' || c == '\n' || c == '\r'
                        || c == '\t') {
                    pos++;
                } else {
                    return;
                }
            }
        }

        private char peek() {
            skipWhitespace();
            if (pos >= text.length()) {
                throw fail("unexpected end of file");
            }
            return text.charAt(pos);
        }

        private void expect(char expected) {
            if (peek() != expected) {
                throw fail("expected " + expected);
            }
            pos++;
        }

        private Object parseValue(int depth) {
            if (depth > 8) {
                throw fail("nesting too deep");
            }
            char c = peek();
            if (c == '{') {
                return parseObject(depth);
            }
            if (c == '[') {
                return parseArray(depth);
            }
            if (c == '"') {
                return parseString();
            }
            if (c == 'n') {
                expectLiteral("null");
                return null;
            }
            if (c == 't') {
                expectLiteral("true");
                return Boolean.TRUE;
            }
            if (c == 'f') {
                expectLiteral("false");
                return Boolean.FALSE;
            }
            return parseNumber();
        }

        private void expectLiteral(String literal) {
            if (!text.startsWith(literal, pos)) {
                throw fail("invalid literal");
            }
            pos += literal.length();
        }

        private Map<String, Object> parseObject(int depth) {
            expect('{');
            Map<String, Object> object = new LinkedHashMap<>();
            if (peek() == '}') {
                pos++;
                return object;
            }
            while (true) {
                String key = parseString();
                expect(':');
                Object value = parseValue(depth + 1);
                if (object.containsKey(key)) {
                    throw fail("duplicate field " + key);
                }
                object.put(key, value);
                char next = peek();
                if (next == ',') {
                    pos++;
                } else if (next == '}') {
                    pos++;
                    return object;
                } else {
                    throw fail("expected , or }");
                }
            }
        }

        private List<Object> parseArray(int depth) {
            expect('[');
            List<Object> list = new ArrayList<>();
            if (peek() == ']') {
                pos++;
                return list;
            }
            while (true) {
                list.add(parseValue(depth + 1));
                if (list.size() > MAX_ENTRIES) {
                    throw fail("too many entries");
                }
                char next = peek();
                if (next == ',') {
                    pos++;
                } else if (next == ']') {
                    pos++;
                    return list;
                } else {
                    throw fail("expected , or ]");
                }
            }
        }

        private String parseString() {
            expect('"');
            StringBuilder out = new StringBuilder();
            while (pos < text.length()) {
                char c = text.charAt(pos++);
                if (c == '"') {
                    return out.toString();
                }
                if (c < 0x20) {
                    throw fail("control character in string");
                }
                if (c != '\\') {
                    out.append(c);
                    continue;
                }
                if (pos >= text.length()) {
                    throw fail("unterminated escape");
                }
                char esc = text.charAt(pos++);
                if (esc == '"' || esc == '\\' || esc == '/') {
                    out.append(esc);
                } else if (esc == 'b') {
                    out.append('\b');
                } else if (esc == 'f') {
                    out.append('\f');
                } else if (esc == 'n') {
                    out.append('\n');
                } else if (esc == 'r') {
                    out.append('\r');
                } else if (esc == 't') {
                    out.append('\t');
                } else if (esc == 'u') {
                    if (pos + 4 > text.length()) {
                        throw fail("invalid unicode escape");
                    }
                    try {
                        out.append((char) Integer.parseInt(
                                text.substring(pos, pos + 4), 16));
                    } catch (NumberFormatException e) {
                        throw fail("invalid unicode escape");
                    }
                    pos += 4;
                } else {
                    throw fail("invalid escape");
                }
            }
            throw fail("unterminated string");
        }

        private Long parseNumber() {
            int start = pos;
            if (pos < text.length() && text.charAt(pos) == '-') {
                pos++;
            }
            int digits = 0;
            while (pos < text.length()) {
                char c = text.charAt(pos);
                if (c < '0' || c > '9') {
                    break;
                }
                pos++;
                digits++;
            }
            if (digits == 0) {
                throw fail("invalid value");
            }
            if (pos < text.length()
                    && ".eE".indexOf(text.charAt(pos)) >= 0) {
                throw fail("non-integer number");
            }
            try {
                return Long.parseLong(text.substring(start, pos));
            } catch (NumberFormatException e) {
                throw fail("invalid number");
            }
        }
    }
}
