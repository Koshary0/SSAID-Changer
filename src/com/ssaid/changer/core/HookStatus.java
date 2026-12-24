package com.ssaid.changer.core;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public final class HookStatus {
    public static final String PROPERTY =
            "debug.ssaid_changer.instant_apply";

    private HookStatus() {}

    public static boolean hookConfirmed() {
        return "confirmed".equals(hookSignalState());
    }

    public static String hookSignalState() {
        String value = readProperty(false);
        SettingsLogic.HookSignal signal =
                SettingsLogic.parseHookSignal(value);
        if (!signal.candidate() && !signal.cloneFailed) {
            value = readProperty(true);
            signal = SettingsLogic.parseHookSignal(value);
        }
        if (signal.cloneFailed) {
            return "clone-failed";
        }
        if (!signal.candidate()) {
            return "unconfirmed";
        }
        if (signal.legacy) {
            return "confirmed";
        }
        if (!signal.hasSessionToken()) {
            return "stale";
        }
        String stat = readRootFile("/proc/" + signal.pid + "/stat");
        return SettingsLogic.hookSessionMatches(signal, stat)
                ? "confirmed" : "stale";
    }

    private static String readProperty(boolean asRoot) {
        return runCommand(asRoot
                ? new String[]{"su", "-c", "getprop " + PROPERTY}
                : new String[]{"getprop", PROPERTY});
    }

    private static String readRootFile(String path) {
        return runCommand(new String[]{"su", "-c",
                "cat " + RootShell.quote(path)});
    }

    private static String runCommand(String[] command) {
        Process process = null;
        try {
            process = new ProcessBuilder(command)
                    .redirectErrorStream(true).start();
            StringBuilder out = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(),
                            StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    out.append(line).append('\n');
                }
            }
            if (!process.waitFor(5,
                    java.util.concurrent.TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return "";
            }
            return out.toString();
        } catch (Exception ignored) {
            return "";
        } finally {
            if (process != null) {
                process.destroy();
            }
        }
    }
}
