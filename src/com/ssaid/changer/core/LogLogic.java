package com.ssaid.changer.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public final class LogLogic {
    public static final int MAX_EVENTS = 2000;

    private static final Pattern SECRET_ASSIGNMENT = Pattern.compile(
            "(?i)[\"']?\\b(password|passwd|pwd|token|secret"
                    + "|api[_-]?key|authorization|cookie"
                    + "|session(?:id)?|access[_-]?token"
                    + "|refresh[_-]?token)\\b[\"']?"
                    + "\\s*[:=]\\s*(?:\"[^\"]*\"|'[^']*'|\\S+)");
    private static final Pattern BEARER = Pattern.compile(
            "(?i)\\bBearer\\s+[A-Za-z0-9._~+/=-]+");
    private static final Pattern PRIVATE_KEY = Pattern.compile(
            "-----BEGIN [A-Z ]*PRIVATE KEY-----.*?"
                    + "-----END [A-Z ]*PRIVATE KEY-----",
            Pattern.DOTALL);
    private static final Pattern KNOWN_TOKEN = Pattern.compile(
            "\\b(?:gh[pousr]_[A-Za-z0-9_]{20,}"
                    + "|github_pat_[A-Za-z0-9_]{20,}"
                    + "|AKIA[0-9A-Z]{16})\\b");
    private static final Pattern URL_CREDENTIALS = Pattern.compile(
            "(://)[^/@\\s:]+:[^/@\\s]+@");

    private LogLogic() {}

    public static final class RingBuffer {
        private final int capacity;
        private final ArrayDeque<String> events = new ArrayDeque<>();

        public RingBuffer(int capacity) {
            this.capacity = capacity > 0 ? capacity : MAX_EVENTS;
        }

        public synchronized void add(String event) {
            if (event == null) {
                return;
            }
            events.addLast(event);
            while (events.size() > capacity) {
                events.removeFirst();
            }
        }

        public synchronized List<String> snapshot() {
            return new ArrayList<>(events);
        }

        public synchronized int size() {
            return events.size();
        }
    }

    public static String formatEvent(String timestamp, String level,
                                     String tag, String message) {
        String safeLevel = level == null || level.isEmpty()
                ? "I" : level;
        String safeTag = tag == null || tag.isEmpty()
                ? "SSAID-Changer" : tag;
        String safeMessage = message == null ? "" : message;
        return timestamp + " " + safeLevel + "/" + safeTag + ": "
                + sanitize(safeMessage);
    }

    public static String sanitize(String text) {
        if (text == null) {
            return "";
        }
        String out = PRIVATE_KEY.matcher(text)
                .replaceAll("[redacted private key]");
        out = BEARER.matcher(out).replaceAll("Bearer [redacted]");
        out = SECRET_ASSIGNMENT.matcher(out)
                .replaceAll("$1=[redacted]");
        out = KNOWN_TOKEN.matcher(out).replaceAll("[redacted]");
        out = URL_CREDENTIALS.matcher(out)
                .replaceAll("$1[redacted]@");
        return out;
    }

    public static String logFileName(String timestamp) {
        String safe = timestamp == null ? "export"
                : timestamp.replaceAll("[^A-Za-z0-9._-]", "-");
        return "ssaid-changer-logs-" + safe + ".txt";
    }

    public static String section(String title, String body) {
        StringBuilder out = new StringBuilder();
        out.append("\n===== ").append(title).append(" =====\n");
        out.append(body == null || body.isEmpty()
                ? "(none)\n" : body);
        if (out.charAt(out.length() - 1) != '\n') {
            out.append('\n');
        }
        return out.toString();
    }
}
