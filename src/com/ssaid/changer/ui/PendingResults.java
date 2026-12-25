package com.ssaid.changer.ui;

import android.content.Context;

import com.ssaid.changer.core.AppLog;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

final class PendingResults {
    interface Listener {
        void onPendingResult(String owner);
    }

    private static final Map<String, Listener> LISTENERS =
            new HashMap<>();

    private PendingResults() {}

    static void register(String owner, Listener listener) {
        synchronized (LISTENERS) {
            LISTENERS.put(owner, listener);
        }
    }

    static void unregister(String owner, Listener listener) {
        synchronized (LISTENERS) {
            if (LISTENERS.get(owner) == listener) {
                LISTENERS.remove(owner);
            }
        }
    }

    private static File file(Context context, String owner) {
        String safe = "settings".equals(owner) ? "settings" : "main";
        return new File(context.getFilesDir(),
                "pending-result-" + safe + ".txt");
    }

    static boolean save(Context context, String owner,
                        String encoded) {
        if (encoded == null) {
            return false;
        }
        boolean saved = false;
        try {
            File target = file(context, owner);
            File temp = new File(context.getFilesDir(),
                    target.getName() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(temp)) {
                out.write(encoded.getBytes(StandardCharsets.UTF_8));
                out.flush();
                out.getFD().sync();
            }
            if (!temp.renameTo(target)) {
                Files.copy(temp.toPath(), target.toPath(),
                        java.nio.file.StandardCopyOption
                                .REPLACE_EXISTING);
                temp.delete();
            }
            saved = true;
        } catch (Exception e) {
            AppLog.error("PendingResult",
                    "Persisting pending result failed", e);
        }
        Listener listener;
        synchronized (LISTENERS) {
            listener = LISTENERS.get(owner);
        }
        if (listener != null) {
            try {
                listener.onPendingResult(owner);
            } catch (Exception ignored) {

            }
        }
        return saved;
    }

    static String read(Context context, String owner) {
        try {
            File target = file(context, owner);
            if (!target.isFile()) {
                return null;
            }
            if (target.length() > 2000000) {
                target.delete();
                return null;
            }
            byte[] bytes = Files.readAllBytes(target.toPath());
            if (bytes.length > 2000000) {
                target.delete();
                return null;
            }
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (Exception e) {
            AppLog.error("PendingResult",
                    "Reading pending result failed", e);
            return null;
        }
    }

    static void clear(Context context, String owner) {
        try {
            file(context, owner).delete();
        } catch (Exception ignored) {

        }
    }

    static void clearIfMatches(Context context, String owner,
                               String encoded) {
        if (encoded != null
                && encoded.equals(read(context, owner))) {
            clear(context, owner);
        }
    }
}
