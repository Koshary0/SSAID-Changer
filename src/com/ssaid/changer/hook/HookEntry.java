package com.ssaid.changer.hook;

import java.util.concurrent.atomic.AtomicBoolean;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public final class HookEntry implements IXposedHookLoadPackage {
    static final String TAG = "SSAID-Changer";
    private static final String MAIN_ACTIVITY =
            "com.ssaid.changer.ui.MainActivity";
    private static final String SETTINGS_ACTIVITY =
            "com.ssaid.changer.ui.SettingsActivity";
    private static final String SYSTEM_UI = "com.android.systemui";
    private static final AtomicBoolean SELF_HOOKED = new AtomicBoolean();
    private static final AtomicBoolean SYSTEM_HOOKED = new AtomicBoolean();
    private static final AtomicBoolean SYSTEM_RETRY_STARTED =
            new AtomicBoolean();
    private static final java.util.Set<String> APP_HOOKED =
            java.util.Collections.newSetFromMap(
                    new java.util.concurrent.ConcurrentHashMap<>());

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) {
        try {
            if (lp == null || lp.packageName == null) {
                return;
            }
            String pkg = lp.packageName;
            if (isSystemProcess(lp)) {
                XposedBridge.log(TAG + ": system process package "
                        + pkg + " process=" + lp.processName);
                if (!SYSTEM_HOOKED.get()
                        && SystemHook.install(lp)) {
                    SYSTEM_HOOKED.set(true);
                } else if (!SYSTEM_HOOKED.get()) {
                    hookProviderInstall(lp);
                    startSystemRetry(lp);
                }
            } else if (OverrideReader.SELF_PACKAGE.equals(pkg)) {
                if (!SELF_HOOKED.get() && hookSelfDetection(lp)) {
                    SELF_HOOKED.set(true);
                }
            } else if (!SYSTEM_UI.equals(pkg)) {
                if (!APP_HOOKED.contains(pkg)
                        && AppHook.install(pkg)) {
                    APP_HOOKED.add(pkg);
                }
            }
        } catch (Throwable t) {
            try {
                XposedBridge.log(TAG + ": handleLoadPackage failed: " + t);
            } catch (Throwable ignored) {

            }
        }
    }

    private static boolean isSystemProcess(
            XC_LoadPackage.LoadPackageParam lp) {
        String process = lp.processName;
        if (process != null && process.contains(":")) {
            return false;
        }
        return "system".equals(process)
                || "system_server".equals(process)
                || "android".equals(process)
                || "android".equals(lp.packageName)
                || "system".equals(lp.packageName)
                || "com.android.providers.settings"
                        .equals(lp.packageName);
    }

    private void hookProviderInstall(
            final XC_LoadPackage.LoadPackageParam lp) {
        try {
            XposedHelpers.findAndHookMethod(
                    "android.app.ActivityThread", lp.classLoader,
                    "installContentProviders",
                    android.content.Context.class,
                    java.util.List.class, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(
                                MethodHookParam param) {
                            try {
                                if (!SYSTEM_HOOKED.get()
                                        && SystemHook.install(lp)) {
                                    SYSTEM_HOOKED.set(true);
                                }
                            } catch (Throwable ignored) {

                            }
                        }
                    });
        } catch (Throwable t) {
            XposedBridge.log(TAG
                    + ": provider install hook failed: " + t);
        }
    }

    private void startSystemRetry(
            final XC_LoadPackage.LoadPackageParam lp) {
        if (!SYSTEM_RETRY_STARTED.compareAndSet(false, true)) {
            return;
        }
        Thread retry = new Thread(new Runnable() {
            @Override
            public void run() {
                for (int i = 0; i < 90
                        && !SYSTEM_HOOKED.get(); i++) {
                    try {
                        Thread.sleep(2000L);
                    } catch (InterruptedException ignored) {
                        return;
                    }
                    try {
                        if (SystemHook.install(lp)) {
                            SYSTEM_HOOKED.set(true);
                            XposedBridge.log(TAG
                                    + ": system hook installed"
                                    + " on retry " + (i + 1));
                        }
                    } catch (Throwable ignored) {

                    }
                }
            }
        }, "ssaid-system-hook-retry");
        retry.setDaemon(true);
        retry.start();
    }

    private boolean hookSelfDetection(
            XC_LoadPackage.LoadPackageParam lp) {
        boolean hooked = false;
        for (String activity : new String[]{MAIN_ACTIVITY,
                SETTINGS_ACTIVITY}) {
            try {
                XposedHelpers.findAndHookMethod(activity,
                        lp.classLoader, "isInstantApplyModuleActive",
                        new XC_MethodHook() {
                            @Override
                            protected void afterHookedMethod(
                                    MethodHookParam param) {
                                try {
                                    param.setResult(Boolean.TRUE);
                                } catch (Throwable ignored) {

                                }
                            }
                        });
                hooked = true;
            } catch (Throwable t) {
                XposedBridge.log(TAG
                        + ": self-detection hook failed for "
                        + activity + ": " + t);
            }
        }
        return hooked;
    }
}
