package com.ssaid.changer.core;

import android.content.Context;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class AppLog {
    private static final LogLogic.RingBuffer BUFFER =
            new LogLogic.RingBuffer(LogLogic.MAX_EVENTS);
    private static boolean initialized;
    private static File logFile;
    private static File crashFile;

    private AppLog() {}

    public static synchronized void init(Context context) {
        if (initialized || context == null) {
            return;
        }
        initialized = true;
        Context app = context.getApplicationContext();
        logFile = new File(app.getFilesDir(), "app-events.log");
        crashFile = new File(app.getFilesDir(), "last-crash.log");
        loadPersisted();
        Thread.UncaughtExceptionHandler previous =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                String report = "Crash at " + timestamp()
                        + " on thread " + thread.getName() + "\n"
                        + stackTrace(error);
                writeFile(crashFile, report);
                log("E", "Crash", report);
            } catch (Exception ignored) {

            }
            if (previous != null) {
                previous.uncaughtException(thread, error);
            }
        });
        log("I", "App", "App process started, Android "
                + Build.VERSION.RELEASE + " (API "
                + Build.VERSION.SDK_INT + "), device "
                + Build.MANUFACTURER + " " + Build.MODEL);
    }

    public static void log(String level, String tag, String message) {
        String event = LogLogic.formatEvent(timestamp(), level, tag,
                message);
        BUFFER.add(event);
        appendPersisted(event);
    }

    public static void error(String tag, String message,
                             Throwable error) {
        log("E", tag, message + (error == null ? ""
                : "\n" + stackTrace(error)));
    }

    public static String eventsText() {
        return String.join("\n", BUFFER.snapshot());
    }

    public static String crashReport() {
        return readFile(crashFile);
    }

    public static String timestamp() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS",
                Locale.US).format(new Date());
    }

    public static String fileTimestamp() {
        return new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
                .format(new Date());
    }

    public static String stackTrace(Throwable error) {
        if (error == null) {
            return "";
        }
        StringWriter writer = new StringWriter();
        error.printStackTrace(new PrintWriter(writer));
        return LogLogic.sanitize(writer.toString());
    }

    private static synchronized void loadPersisted() {
        String text = readFile(logFile);
        if (text.isEmpty()) {
            return;
        }
        String[] lines = text.split("\n");
        int start = Math.max(0, lines.length - LogLogic.MAX_EVENTS);
        for (int i = start; i < lines.length; i++) {
            if (!lines[i].isEmpty()) {
                BUFFER.add(lines[i]);
            }
        }
    }

    private static synchronized void appendPersisted(String event) {
        if (logFile == null) {
            return;
        }
        try (Writer writer = new OutputStreamWriter(
                new FileOutputStream(logFile, true),
                StandardCharsets.UTF_8)) {
            writer.write(event);
            writer.write('\n');
        } catch (Exception ignored) {

        }
        if (logFile.length() > 1024 * 1024) {
            writeFile(logFile, eventsText() + "\n");
        }
    }

    private static String readFile(File file) {
        if (file == null || !file.isFile()
                || file.length() > 2 * 1024 * 1024) {
            return "";
        }
        try {
            return new String(Files.readAllBytes(file.toPath()),
                    StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            return "";
        }
    }

    private static void writeFile(File file, String text) {
        if (file == null) {
            return;
        }
        try (Writer writer = new OutputStreamWriter(
                new FileOutputStream(file),
                StandardCharsets.UTF_8)) {
            writer.write(text);
        } catch (Exception ignored) {

        }
    }
}
