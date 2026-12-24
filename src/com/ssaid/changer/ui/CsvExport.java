package com.ssaid.changer.ui;

import android.app.Activity;

import com.ssaid.changer.R;
import com.ssaid.changer.core.AppCatalog;
import com.ssaid.changer.core.AppEntry;
import com.ssaid.changer.core.AppLibraryLogic;
import com.ssaid.changer.core.SsaidStore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;

final class CsvExport {
    private static volatile List<AppEntry> catalog;

    private CsvExport() {}

    static void rememberCatalog(List<AppEntry> apps) {
        catalog = apps == null ? null : new ArrayList<>(apps);
    }

    static List<AppEntry> catalogSnapshot() {
        List<AppEntry> snapshot = catalog;
        return snapshot == null ? null : new ArrayList<>(snapshot);
    }

    static List<AppEntry> refreshedApps(SsaidStore store,
                                        List<AppEntry> apps) {
        List<AppEntry> refreshed = new ArrayList<>();
        if (apps == null) {
            return refreshed;
        }
        Map<String, String> digestByPackage = new HashMap<>();
        for (AppEntry app : apps) {
            if (app.signingDigest != null) {
                digestByPackage.put(app.packageName,
                        app.signingDigest);
            }
        }
        for (AppEntry app : apps) {
            String ssaid = store == null ? app.ssaid
                    : freshSsaid(store, app, digestByPackage);
            int state = app.state;
            if (ssaid != null && app.ssaid == null) {
                state = AppCatalog.STATE_HAS_ENTRY;
            } else if (ssaid == null && app.ssaid != null) {
                state = AppCatalog.STATE_NO_ENTRY;
            }
            refreshed.add(new AppEntry(app.packageName, app.label,
                    app.appId, app.uid, app.userId, ssaid,
                    store != null || app.ssaidLoaded, app.hasOverride,
                    app.iconPath, app.iconFromArchive,
                    app.signingDigest, app.sharedWithPackage,
                    app.signatureGroupSize, state, app.note,
                    app.labelResolved));
        }
        return refreshed;
    }

    private static String freshSsaid(SsaidStore store, AppEntry app,
                                     Map<String, String> digests) {
        List<Integer> users = new ArrayList<>();
        users.add(app.userId);
        for (int user : store.loadedUserIds()) {
            if (user != app.userId) {
                users.add(user);
            }
        }
        for (int user : users) {
            if (!store.hasFileForUser(user)) {
                continue;
            }
            SsaidStore.Entry entry = store.findInUser(
                    app.packageName, app.appId, user);
            if (entry != null && entry.value != null) {
                return entry.value;
            }
        }
        for (int user : users) {
            if (!store.hasFileForUser(user)) {
                continue;
            }
            SsaidStore.Entry shared = SsaidStore.resolveBySignature(
                    store.entriesForUser(user), digests,
                    app.signingDigest);
            if (shared != null && shared.value != null) {
                return shared.value;
            }
        }
        return null;
    }

    static String buildCsv(List<AppEntry> apps) {
        StringBuilder out = new StringBuilder();
        out.append("package,app_name,user_id,uid,ssaid\n");
        for (AppEntry app : apps) {
            out.append(csv(app.packageName)).append(',')
                    .append(csv(app.label)).append(',')
                    .append(app.userId).append(',')
                    .append(app.uid).append(',')
                    .append(csv(app.ssaid == null ? "" : app.ssaid))
                    .append('\n');
        }
        return out.toString();
    }

    static void writeAndShare(Activity activity,
                              ExecutorService executor,
                              String csvText) {
        ShareFiles.export(activity, executor, null,
                "ssaid-export.csv", "text/csv", csvText,
                R.string.export_share_title);
    }

    private static String csv(String value) {
        return AppLibraryLogic.csvField(value);
    }
}
