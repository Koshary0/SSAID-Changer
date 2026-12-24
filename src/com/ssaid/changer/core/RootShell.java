package com.ssaid.changer.core;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

public final class RootShell {

    public static final class Result {
        public final int code;
        public final String out;
        public final String err;
        public final boolean truncated;

        Result(int code, String out, String err) {
            this(code, out, err, false);
        }

        Result(int code, String out, String err, boolean truncated) {
            this.code = code;
            this.out = out;
            this.err = err;
            this.truncated = truncated;
        }

        public boolean ok() {
            return code == 0;
        }
    }

    private static final Pattern PACKAGE_NAME =
            Pattern.compile("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+");
    private static final int TIMEOUT_SECONDS = 30;
    private static final int MAX_OUTPUT_CHARS = 1 << 20;

    private RootShell() {}

    public static boolean hasRoot() {
        Result r = exec("id -u");
        return r.ok() && "0".equals(r.out.trim());
    }

    public static String allPackagesCommand(String usersDir,
                                            String pm) {
        return "ls " + quote(usersDir) + ";"
                + " for d in " + quote(usersDir) + "/*/; do"
                + " u=${d%/}; u=${u##*/};"
                + " case \"$u\" in ''|*[!0-9]*) continue;; esac;"
                + " echo \"@user $u 0\";"
                + " " + pm + " list packages -3 -f -U"
                + " --user \"$u\" 2>/dev/null;"
                + " echo \"@user $u 1\";"
                + " " + pm + " list packages -3 -f -U -u"
                + " --user \"$u\" 2>/dev/null;"
                + " done; true";
    }

    public static Result listAllPackagesWithUid() {
        return exec(allPackagesCommand("/data/system/users", "pm"));
    }

    public static Result packagePath(String packageName) {
        requirePackage(packageName);
        return exec("pm path " + quote(packageName));
    }

    public static Result forceStop(String packageName) {
        return forceStop(packageName, 0);
    }

    public static Result forceStop(String packageName, int userId) {
        requirePackage(packageName);
        requireUser(userId);
        return exec("am force-stop --user " + userId + " "
                + quote(packageName));
    }

    public static Result clearData(String packageName) {
        return clearData(packageName, 0);
    }

    public static Result clearData(String packageName, int userId) {
        requirePackage(packageName);
        requireUser(userId);
        return exec("pm clear --user " + userId + " " + quote(packageName));
    }

    static void requireUser(int userId) {
        if (userId < 0 || userId > 100000) {
            throw new IllegalArgumentException("Invalid user id: " + userId);
        }
    }

    public static Result probeRootManagerPaths() {
        return exec(RootManager.probeCommand());
    }

    public static String forceStopCommand(
            java.util.List<String[]> packageUsers) {
        StringBuilder command = new StringBuilder();
        java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        for (String[] pair : packageUsers) {
            if (!seen.add(pair[1] + "|" + pair[0])) {
                continue;
            }
            requirePackage(pair[0]);
            int userId = Integer.parseInt(pair[1]);
            requireUser(userId);
            if (command.length() > 0) {
                command.append(' ');
            }
            command.append("am force-stop --user ").append(userId)
                    .append(' ').append(quote(pair[0]))
                    .append(" 2>/dev/null; echo \"stopped:")
                    .append(userId).append(':')
                    .append(pair[0]).append(":$?\";");
        }
        command.append(" true");
        return command.toString();
    }

    public static Result forceStopAll(
            java.util.List<String[]> packageUsers) {
        if (packageUsers == null || packageUsers.isEmpty()) {
            return new Result(0, "", "");
        }
        return exec(forceStopCommand(packageUsers));
    }

    public static java.util.Set<String> parseForceStopped(
            String output) {
        java.util.Set<String> stopped =
                new java.util.LinkedHashSet<>();
        if (output == null) {
            return stopped;
        }
        for (String rawLine : output.split("\n")) {
            String line = rawLine.trim();
            if (!line.startsWith("stopped:")) {
                continue;
            }
            int cut = line.lastIndexOf(':');
            if (cut > "stopped:".length()
                    && "0".equals(line.substring(cut + 1))) {
                String marker = line.substring(
                        "stopped:".length(), cut);
                int userCut = marker.indexOf(':');
                if (userCut > 0) {
                    stopped.add(marker.substring(0, userCut)
                            + "|" + marker.substring(userCut + 1));
                } else {
                    stopped.add(marker);
                }
            }
        }
        return stopped;
    }

    public static Result systemLogsDump() {
        return exec("logcat -d -v time -t 3000"
                + " SSAID-Changer:V '*:S' 2>/dev/null;"
                + " logcat -b crash -d -v time -t 500 2>/dev/null"
                + " | grep -A 40 'Process: com.ssaid.changer'"
                + " | head -n 200; true");
    }

    public static Result reboot() {
        return exec(SettingsLogic.rebootCommand(false));
    }

    public static Result softReboot() {
        return exec(SettingsLogic.rebootCommand(true));
    }


    static void requirePackage(String packageName) {
        if (packageName == null || !PACKAGE_NAME.matcher(packageName).matches()) {
            throw new IllegalArgumentException("Invalid package name: " + packageName);
        }
    }

    static String quote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }

    static Result exec(String command) {
        Process process = null;
        try {
            process = new ProcessBuilder("su", "-c", command).start();
            try {
                process.getOutputStream().close();
            } catch (Exception ignored) {

            }
            StringBuilder out = new StringBuilder();
            StringBuilder err = new StringBuilder();
            boolean[] truncated = new boolean[1];
            Thread outThread = drain(process.getInputStream(), out,
                    truncated);
            Thread errThread = drain(process.getErrorStream(), err,
                    truncated);
            boolean finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
            }
            outThread.join(2000);
            errThread.join(2000);
            int code = finished ? process.exitValue() : -2;
            String error = snapshot(err);
            if (!finished) {
                error = ("timed out after " + TIMEOUT_SECONDS + "s " + error).trim();
            }
            boolean wasTruncated;
            synchronized (truncated) {
                wasTruncated = truncated[0];
            }
            if (wasTruncated) {
                error = (error + " [output truncated at "
                        + MAX_OUTPUT_CHARS + " chars]").trim();
            }
            return new Result(code, snapshot(out), error, wasTruncated);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (process != null) {
                process.destroyForcibly();
            }
            return new Result(-1, "", "interrupted");
        } catch (Exception e) {
            if (process != null) {
                process.destroyForcibly();
            }
            return new Result(-1, "", String.valueOf(e));
        }
    }

    private static String snapshot(StringBuilder sink) {
        synchronized (sink) {
            return sink.toString();
        }
    }

    private static Thread drain(InputStream stream, StringBuilder sink,
                                boolean[] truncated) {
        Thread thread = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                char[] buffer = new char[4096];
                int n;
                while ((n = reader.read(buffer)) > 0) {
                    synchronized (sink) {
                        int room = MAX_OUTPUT_CHARS - sink.length();
                        if (room > 0) {
                            sink.append(buffer, 0, Math.min(n, room));
                        }
                        if (n > room) {
                            synchronized (truncated) {
                                truncated[0] = true;
                            }
                        }
                    }
                }
            } catch (Exception ignored) {

            }
        });
        thread.setDaemon(true);
        thread.start();
        return thread;
    }
}
