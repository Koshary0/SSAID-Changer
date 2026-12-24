package com.ssaid.changer.core;

public final class AppLog {
    private AppLog() {}

    public static void log(String level, String tag, String message) {
        System.err.println(level + "/" + tag + ": " + message);
    }

    public static void error(String tag, String message,
                             Throwable error) {
        System.err.println("E/" + tag + ": " + message
                + (error == null ? "" : ": " + error));
    }
}
