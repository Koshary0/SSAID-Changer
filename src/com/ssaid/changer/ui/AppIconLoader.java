package com.ssaid.changer.ui;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.util.LruCache;
import android.widget.ImageView;

import com.ssaid.changer.R;
import com.ssaid.changer.core.AppEntry;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

final class AppIconLoader {
    private static final LruCache<String, Drawable> CACHE =
            new LruCache<>(160);
    private static final Map<String, List<WeakReference<ImageView>>>
            IN_FLIGHT = new HashMap<>();
    private static final ExecutorService EXECUTOR =
            Executors.newFixedThreadPool(3, runnable -> {
                Thread thread = new Thread(runnable, "app-icon-loader");
                thread.setDaemon(true);
                return thread;
            });

    private AppIconLoader() {}

    static void loadInto(ImageView view, AppEntry app) {
        Context context = view.getContext();
        String key = key(app);
        view.setTag(R.id.app_icon_tag, key);
        Drawable cached = CACHE.get(key);
        if (cached != null) {
            view.setImageDrawable(clone(cached));
            return;
        }
        view.setImageDrawable(placeholder(context));
        synchronized (IN_FLIGHT) {
            List<WeakReference<ImageView>> waiters = IN_FLIGHT.get(key);
            if (waiters != null) {
                waiters.add(new WeakReference<>(view));
                return;
            }
            Drawable rechecked = CACHE.get(key);
            if (rechecked != null) {
                view.setImageDrawable(clone(rechecked));
                return;
            }
            waiters = new ArrayList<>();
            waiters.add(new WeakReference<>(view));
            IN_FLIGHT.put(key, waiters);
        }
        Context appContext = context.getApplicationContext();
        try {
            EXECUTOR.execute(() -> {
            Drawable loaded;
            try {
                loaded = load(appContext, app);
            } catch (Exception ignored) {
                loaded = null;
            }
            Drawable result = loaded == null
                    ? placeholder(appContext) : loaded;
            if (loaded != null) {
                CACHE.put(key, loaded);
            }
            List<WeakReference<ImageView>> waiters;
            synchronized (IN_FLIGHT) {
                waiters = IN_FLIGHT.remove(key);
            }
            if (waiters == null) {
                return;
            }
            for (WeakReference<ImageView> waiter : waiters) {
                ImageView target = waiter.get();
                if (target == null) {
                    continue;
                }
                target.post(() -> {
                    if (key.equals(target.getTag(R.id.app_icon_tag))) {
                        target.setImageDrawable(clone(result));
                    }
                });
            }
            });
        } catch (RejectedExecutionException rejected) {
            synchronized (IN_FLIGHT) {
                IN_FLIGHT.remove(key);
            }
        }
    }

    private static String key(AppEntry app) {
        return app.packageName + "|" + (app.iconPath == null
                ? "" : app.iconPath) + "|" + app.iconFromArchive;
    }

    private static Drawable load(Context context, AppEntry app) {
        PackageManager pm = context.getPackageManager();
        if (app.iconFromArchive) {
            Drawable archive = archiveIcon(pm, app.iconPath);
            if (archive != null) {
                return archive;
            }
        }
        try {
            return pm.getApplicationIcon(app.packageName);
        } catch (Exception ignored) {

        }
        return app.iconFromArchive ? null
                : archiveIcon(pm, app.iconPath);
    }

    private static Drawable archiveIcon(PackageManager pm, String path) {
        if (path == null || path.isEmpty()) {
            return null;
        }
        try {
            PackageInfo info = pm.getPackageArchiveInfo(path, 0);
            if (info != null && info.applicationInfo != null) {
                info.applicationInfo.sourceDir = path;
                info.applicationInfo.publicSourceDir = path;
                return info.applicationInfo.loadIcon(pm);
            }
        } catch (Exception ignored) {

        }
        return null;
    }

    private static Drawable placeholder(Context context) {
        Drawable drawable = context.getDrawable(R.drawable.ic_shield);
        return drawable == null ? null : clone(drawable);
    }

    private static Drawable clone(Drawable drawable) {
        if (drawable == null || drawable.getConstantState() == null) {
            return drawable;
        }
        return drawable.getConstantState().newDrawable().mutate();
    }
}
