package com.ssaid.changer.ui;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import com.ssaid.changer.R;
import com.ssaid.changer.core.ExportLogic;
import com.ssaid.changer.core.ExportProvider;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;

final class ShareFiles {
    static final int REQUEST_CREATE = 4301;
    private static final String PENDING_NAME = "pending-export.bin";

    private ShareFiles() {}

    private static boolean execute(Activity activity,
                                   ExecutorService executor,
                                   Runnable task) {
        try {
            executor.execute(task);
            return true;
        } catch (RejectedExecutionException rejected) {
            toast(activity, activity.getString(
                    R.string.error_busy));
            return false;
        }
    }

    static File stagingDir(Activity activity, String subDir) {
        File base = new File(activity.getCacheDir(), "share");
        File target = subDir == null ? base
                : new File(base, ExportLogic.safeFileName(subDir));
        if (!target.exists()) {
            target.mkdirs();
        }
        return target;
    }

    static void cleanupOrphanPending(Activity activity) {
        deletePending(activity);
    }

    private static void pruneStaleShares(Activity activity,
                                         File keep) {
        File base = new File(activity.getCacheDir(), "share");
        pruneDir(base, keep);
        pruneDir(new File(base, "logs"), keep);
    }

    private static void pruneDir(File dir, File keep) {
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        java.util.List<String> names = new java.util.ArrayList<>();
        for (File file : files) {
            if (file.isFile()) {
                names.add(file.getName());
            }
        }
        String keepName = keep != null
                && dir.equals(keep.getParentFile())
                ? keep.getName() : null;
        for (String stale : ExportLogic.staleShareNames(
                names, keepName)) {
            new File(dir, stale).delete();
        }
    }

    static void export(Activity activity, ExecutorService executor,
                       String subDir, String fileName, String mimeType,
                       String content, int shareTitleRes) {
        exportBytes(activity, executor, subDir, fileName, mimeType,
                content.getBytes(StandardCharsets.UTF_8), shareTitleRes);
    }

    static void exportBytes(Activity activity,
                            ExecutorService executor, String subDir,
                            String fileName, String mimeType,
                            byte[] content, int shareTitleRes) {
        Sheet.showActions(activity, R.string.export_title,
                Arrays.asList(
                        new Sheet.Option(R.drawable.ic_export,
                                activity.getString(
                                        R.string.export_save_to),
                                activity.getString(
                                        R.string.export_save_to_sub)),
                        new Sheet.Option(R.drawable.ic_link,
                                activity.getString(
                                        R.string.export_share),
                                activity.getString(
                                        R.string.export_share_sub))),
                index -> {
                    if (index == 0) {
                        createDocument(activity, executor, fileName,
                                mimeType, content);
                    } else {
                        writeAndShare(activity, executor, subDir,
                                fileName, mimeType, content,
                                shareTitleRes);
                    }
                });
    }

    private static void createDocument(Activity activity,
                                       ExecutorService executor,
                                       String fileName, String mimeType,
                                       byte[] content) {
        execute(activity, executor, () -> {
            try {
                File pending = new File(activity.getFilesDir(),
                        PENDING_NAME);
                try (FileOutputStream out =
                             new FileOutputStream(pending)) {
                    out.write(content);
                }
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing()
                            || activity.isDestroyed()) {
                        deletePending(activity);
                        return;
                    }
                    Intent intent = new Intent(
                            Intent.ACTION_CREATE_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType(mimeType);
                    intent.putExtra(Intent.EXTRA_TITLE, fileName);
                    try {
                        activity.startActivityForResult(intent,
                                REQUEST_CREATE);
                    } catch (Exception e) {
                        deletePending(activity);
                        toast(activity, activity.getString(
                                R.string.export_failed,
                                e.getMessage()));
                    }
                });
            } catch (Exception e) {
                activity.runOnUiThread(() -> toast(activity,
                        activity.getString(R.string.export_failed,
                                e.getMessage())));
            }
        });
    }

    static boolean handleResult(Activity activity,
                                ExecutorService executor,
                                int requestCode, int resultCode,
                                Intent data) {
        if (requestCode != REQUEST_CREATE) {
            return false;
        }
        Uri uri = data == null ? null : data.getData();
        if (resultCode != Activity.RESULT_OK || uri == null) {
            deletePending(activity);
            toast(activity,
                    activity.getString(R.string.export_canceled));
            return true;
        }
        boolean queued = execute(activity, executor, () -> {
            try {
                File pending = new File(activity.getFilesDir(),
                        PENDING_NAME);
                try (FileInputStream in = new FileInputStream(pending);
                     OutputStream out = activity.getContentResolver()
                             .openOutputStream(uri, "wt")) {
                    if (out == null) {
                        throw new Exception(
                                "could not open the chosen file");
                    }
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = in.read(buffer)) > 0) {
                        out.write(buffer, 0, read);
                    }
                }
                deletePending(activity);
                activity.runOnUiThread(() -> toast(activity,
                        activity.getString(R.string.export_saved)));
            } catch (Exception e) {
                deletePending(activity);
                activity.runOnUiThread(() -> toast(activity,
                        activity.getString(R.string.export_failed,
                                e.getMessage())));
            }
        });
        if (!queued) {
            deletePending(activity);
        }
        return true;
    }

    private static void deletePending(Activity activity) {
        try {
            new File(activity.getFilesDir(), PENDING_NAME).delete();
        } catch (Exception ignored) {
        }
    }

    private static void toast(Activity activity, String message) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
    }

    static void writeAndShare(Activity activity,
                              ExecutorService executor,
                              String subDir, String fileName,
                              String mimeType, byte[] content,
                              int shareTitleRes) {
        execute(activity, executor, () -> {
            try {
                File file = new File(stagingDir(activity, subDir),
                        ExportLogic.safeFileName(fileName));
                pruneStaleShares(activity, file);
                try (FileOutputStream out =
                             new FileOutputStream(file)) {
                    out.write(content);
                }
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing()
                            || activity.isDestroyed()) {
                        return;
                    }
                    Toast.makeText(activity, activity.getString(
                            R.string.export_done),
                            Toast.LENGTH_LONG).show();
                    share(activity, file, mimeType, shareTitleRes);
                });
            } catch (Exception e) {
                activity.runOnUiThread(() -> toast(activity,
                        activity.getString(R.string.export_failed,
                                e.getMessage())));
            }
        });
    }

    static void share(Activity activity, File file, String mimeType,
                      int shareTitleRes) {
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType(mimeType);
        intent.putExtra(Intent.EXTRA_STREAM,
                ExportProvider.uriFor(file));
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            activity.startActivity(Intent.createChooser(intent,
                    activity.getString(shareTitleRes)));
        } catch (Exception ignored) {
        }
    }
}
