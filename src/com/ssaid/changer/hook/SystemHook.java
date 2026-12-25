package com.ssaid.changer.hook;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.SystemClock;

import com.ssaid.changer.core.HookRestoreLogic;
import com.ssaid.changer.core.HookSettingLogic;
import com.ssaid.changer.core.SettingsLogic;
import com.ssaid.changer.core.HookStatus;
import com.ssaid.changer.core.OverrideKeys;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

final class SystemHook {

    private static final int PER_USER_RANGE = 100000;
    private static final int FIRST_APPLICATION_UID = 10000;
    private final OverrideReader overrides = new OverrideReader();

    private final HookRestoreLogic mutations =
            new HookRestoreLogic();
    private static final int MAX_CACHED_UIDS = 256;
    private final Map<Integer, List<String>> packagesByUid =
            Collections.synchronizedMap(
                    new LinkedHashMap<Integer, List<String>>(
                            64, 0.75f, true) {
                        @Override
                        protected boolean removeEldestEntry(
                                Map.Entry<Integer, List<String>> eldest) {
                            return size() > MAX_CACHED_UIDS;
                        }
                    });
    private static final AtomicBoolean INSTALLED = new AtomicBoolean();
    private static final AtomicBoolean INSTALLING =
            new AtomicBoolean();
    private volatile int hookedCount;
    private volatile boolean cloneFailed;
    private static final long LOG_INTERVAL_MS = 60000L;
    private volatile PackageManager systemPm;
    private volatile long lastLogMs;
    private volatile int suppressedErrors;
    private static final class FieldCache {
        final Class<?> owner;
        final Field field;

        FieldCache(Class<?> owner, Field field) {
            this.owner = owner;
            this.field = field;
        }
    }

    private volatile FieldCache valueFieldCache;

    private SystemHook() {}

    static boolean install(XC_LoadPackage.LoadPackageParam lp) {
        if (INSTALLED.get()) {
            return true;
        }
        if (!INSTALLING.compareAndSet(false, true)) {
            return INSTALLED.get();
        }
        try {
            boolean installed = new SystemHook().installHooks(lp);
            if (installed) {
                INSTALLED.set(true);
            }
            return installed;
        } finally {
            INSTALLING.set(false);
        }
    }

    private boolean installHooks(XC_LoadPackage.LoadPackageParam lp) {
        try {
            Class<?> provider = findProviderClass(lp);
            java.util.List<Class<?>> classes =
                    new ArrayList<>();
            classes.add(provider);
            try {
                for (Class<?> inner :
                        provider.getDeclaredClasses()) {
                    classes.add(inner);
                }
            } catch (Throwable ignored) {

            }
            int hooked = 0;
            StringBuilder candidates = new StringBuilder();
            for (Class<?> owner : classes) {
                Method[] methods;
                try {
                    methods = owner.getDeclaredMethods();
                } catch (Throwable t) {
                    continue;
                }
                java.util.List<Method> exact =
                        new ArrayList<>();
                java.util.List<Method> broad =
                        new ArrayList<>();
                for (Method method : methods) {
                    if (!isCandidateMethod(method)) {
                        continue;
                    }
                    if ("getSsaidSettingLocked".equals(
                            method.getName())) {
                        exact.add(method);
                    } else {
                        broad.add(method);
                    }
                }
                for (Method method : exact.isEmpty()
                        ? broad : exact) {
                    candidates.append(owner.getSimpleName())
                            .append('.').append(method.getName())
                            .append('(');
                    Class<?>[] types =
                            method.getParameterTypes();
                    for (int i = 0; i < types.length; i++) {
                        if (i > 0) {
                            candidates.append(',');
                        }
                        candidates.append(
                                types[i].getSimpleName());
                    }
                    candidates.append(") ");
                    try {
                        XposedBridge.hookMethod(method,
                                hookFor(method.getName()));
                        hooked++;
                    } catch (Throwable t) {
                        logErrorOnce(t);
                    }
                }
            }
            hookedCount = hooked;
            signalHookState();
            XposedBridge.log(HookEntry.TAG
                    + ": Instant Apply candidates ["
                    + candidates + "] hooked=" + hooked
                    + " package=" + lp.packageName
                    + " process=" + lp.processName);
            return hooked > 0;
        } catch (Throwable t) {
            hookedCount = 0;
            signalHookState();
            try {
                XposedBridge.log(HookEntry.TAG
                        + ": system hook setup failed: " + t);
            } catch (Throwable ignored) {

            }
            return false;
        }
    }

    private XC_MethodHook hookFor(final String methodName) {
        return new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(
                    MethodHookParam param) {
                try {
                    if (param.hasThrowable()) {
                        return;
                    }
                    if ("getSecureSetting".equals(methodName)
                            && (param.args.length == 0
                            || !"android_id".equals(
                            param.args[0]))) {
                        return;
                    }
                    applyOverride(param);
                } catch (Throwable t) {
                    logErrorOnce(t);
                }
            }
        };
    }

    private static boolean isCandidateMethod(Method method) {
        String name = method.getName();
        String lower = name.toLowerCase(java.util.Locale.US);
        boolean ssaidName = lower.contains("ssaid")
                || lower.contains("androidid");
        boolean secureName = "getSecureSetting".equals(name);
        if (!ssaidName && !secureName) {
            return false;
        }
        if (lower.startsWith("generate")
                || lower.startsWith("sync")
                || lower.startsWith("masquerade")
                || lower.startsWith("insert")
                || lower.startsWith("delete")
                || lower.startsWith("reset")) {
            return false;
        }
        String returnName = method.getReturnType().getName();
        if (!returnName.endsWith("Setting")
                && !"java.lang.String".equals(returnName)) {
            return false;
        }
        for (Class<?> type : method.getParameterTypes()) {
            if (type != int.class && type != Integer.class
                    && type != long.class && type != Long.class
                    && type != String.class
                    && !type.isAssignableFrom(PackageInfo.class)
                    && !returnName.equals(type.getName())
                    && !"android.content.Context".equals(
                    type.getName())) {
                return false;
            }
        }
        return true;
    }

    private static Class<?> findProviderClass(
            XC_LoadPackage.LoadPackageParam lp) {
        String name =
                "com.android.providers.settings.SettingsProvider";
        ClassLoader[] loaders = new ClassLoader[]{
                lp.classLoader,
                Thread.currentThread().getContextClassLoader(),
                ClassLoader.getSystemClassLoader(),
                SystemHook.class.getClassLoader()};
        java.util.List<ClassLoader> all =
                new ArrayList<>();
        for (ClassLoader loader : loaders) {
            if (loader != null) {
                all.add(loader);
            }
        }
        all.addAll(loadedApkClassLoaders());
        Throwable last = null;
        for (ClassLoader loader : all) {
            if (loader == null) {
                continue;
            }
            try {
                return XposedHelpers.findClass(name, loader);
            } catch (Throwable t) {
                last = t;
            }
        }
        throw new IllegalStateException(
                "SettingsProvider not found for package "
                        + lp.packageName + " process "
                        + lp.processName, last);
    }

    private static java.util.List<ClassLoader>
            loadedApkClassLoaders() {
        java.util.List<ClassLoader> out = new ArrayList<>();
        try {
            Class<?> threadClass =
                    Class.forName("android.app.ActivityThread");
            Method current = threadClass.getDeclaredMethod(
                    "currentActivityThread");
            current.setAccessible(true);
            Object thread = current.invoke(null);
            if (thread == null) {
                return out;
            }
            for (String fieldName : new String[]{
                    "mPackages", "mResourcePackages"}) {
                try {
                    Field field = threadClass
                            .getDeclaredField(fieldName);
                    field.setAccessible(true);
                    Object map = field.get(thread);
                    if (!(map instanceof Map)) {
                        continue;
                    }
                    Map<?, ?> packages = (Map<?, ?>) map;
                    Object settingsRef = packages.get(
                            "com.android.providers.settings");
                    addLoadedApkLoader(out, settingsRef);
                    for (Object ref : packages.values()) {
                        addLoadedApkLoader(out, ref);
                    }
                } catch (Throwable ignored) {

                }
            }
        } catch (Throwable ignored) {

        }
        return out;
    }

    private static void addLoadedApkLoader(
            java.util.List<ClassLoader> out, Object ref) {
        try {
            Object loadedApk = ref;
            if (ref instanceof java.lang.ref.Reference) {
                loadedApk = ((java.lang.ref.Reference<?>) ref)
                        .get();
            }
            if (loadedApk == null) {
                return;
            }
            Method getClassLoader = loadedApk.getClass()
                    .getDeclaredMethod("getClassLoader");
            getClassLoader.setAccessible(true);
            Object loader = getClassLoader.invoke(loadedApk);
            if (loader instanceof ClassLoader
                    && !out.contains(loader)) {
                out.add((ClassLoader) loader);
            }
        } catch (Throwable ignored) {

        }
    }

    private void signalHookState() {
        String process = currentProcessName();
        if (!"system".equals(process)
                && !"system_server".equals(process)) {
            return;
        }
        try {
            Class<?> properties =
                    Class.forName("android.os.SystemProperties");
            Method set = properties.getDeclaredMethod(
                    "set", String.class, String.class);
            set.setAccessible(true);
            String signal = SettingsLogic.formatHookSignal(
                    hookedCount, android.os.Process.myPid(),
                    ownStartTicks(), cloneFailed);
            set.invoke(null, HookStatus.PROPERTY, signal);
            XposedBridge.log(HookEntry.TAG
                    + ": hook signal published " + signal);
        } catch (Throwable t) {
            try {
                XposedBridge.log(HookEntry.TAG
                        + ": hook signal publish failed: " + t);
            } catch (Throwable ignored) {

            }
            logErrorOnce(t);
        }
    }

    private static String currentProcessName() {
        try {
            byte[] bytes = java.nio.file.Files.readAllBytes(
                    java.nio.file.Paths.get("/proc/self/cmdline"));
            String name = new String(bytes,
                    java.nio.charset.StandardCharsets.UTF_8);
            int end = name.indexOf(0);
            return (end >= 0 ? name.substring(0, end) : name).trim();
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static long ownStartTicks() {
        try {
            byte[] bytes = java.nio.file.Files.readAllBytes(
                    java.nio.file.Paths.get("/proc/self/stat"));
            return SettingsLogic.procStatStartTicks(
                    new String(bytes,
                            java.nio.charset.StandardCharsets.UTF_8));
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private void reportCloneFailed(Throwable failure) {
        if (!cloneFailed) {
            cloneFailed = true;
            signalHookState();
        }
        logErrorOnce(failure);
    }

    private void reportCloneRecovered() {
        if (cloneFailed) {
            cloneFailed = false;
            signalHookState();
        }
    }

    private void applyOverride(XC_MethodHook.MethodHookParam param) {
        Object setting = param.getResult();
        if (setting == null) {
            return;
        }
        List<String[]> candidates = callingPackages(param);
        if (candidates.isEmpty()) {
            return;
        }

        String override = null;
        for (String[] candidate : candidates) {
            String pkg = candidate[1];
            if (pkg == null || "android".equals(pkg)) {
                continue;
            }
            override = overrides.overrideFor(
                    Integer.parseInt(candidate[0]), pkg);
            if (override != null) {
                break;
            }
        }

        if (setting instanceof String) {
            if (override != null && !override.equals(setting)) {
                param.setResult(override);
            }
            return;
        }
        String current = readSettingValue(setting);
        int classification = HookSettingLogic.classifyClassName(
                setting.getClass().getName(),
                readSettingName(setting), readSettingIsNull(setting));
        if (HookSettingLogic.shouldClone(classification,
                override != null)) {
            try {
                Object clone = cloneSetting(setting, override);
                param.setResult(clone);
                reportCloneRecovered();
            } catch (Throwable t) {
                reportCloneFailed(t);
            }
            return;
        }
        if (!HookSettingLogic.shouldMutateInPlace(classification,
                override != null)) {
            return;
        }
        HookRestoreLogic.Decision decision = override != null
                ? mutations.applyOverride(setting, current, override)
                : mutations.clearOverride(setting, current);
        if (decision.write) {
            writeSettingValue(setting, decision.value);
        }
    }

    private String readSettingName(Object setting) {
        Throwable failure = null;
        try {
            Method method = setting.getClass().getMethod("getName");
            Object value = method.invoke(setting);
            if (value instanceof String) {
                return (String) value;
            }
            if (value == null) {
                return null;
            }
        } catch (Throwable t) {
            failure = t;
        }
        for (String fieldName : new String[] {"name", "mName"}) {
            try {
                Field field = findField(setting.getClass(),
                        fieldName);
                if (field != null) {
                    Object value = field.get(setting);
                    return value instanceof String
                            ? (String) value : null;
                }
            } catch (Throwable t) {
                if (failure == null) {
                    failure = t;
                }
            }
        }
        if (failure != null) {
            logErrorOnce(failure);
        }
        return null;
    }

    private Boolean readSettingIsNull(Object setting) {
        try {
            Method method = setting.getClass().getMethod("isNull");
            Object value = method.invoke(setting);
            if (value instanceof Boolean) {
                return (Boolean) value;
            }
        } catch (Throwable t) {
            logErrorOnce(t);
        }
        return null;
    }

    private Object cloneSetting(Object setting, String override)
            throws Exception {
        Field outerField = findField(setting.getClass(), "this$0");
        if (outerField == null) {
            throw new NoSuchFieldException("this$0");
        }
        Object outer = outerField.get(setting);
        if (outer == null) {
            throw new IllegalStateException(
                    "Setting has no outer SettingsState");
        }
        Class<?> settingClass = Class.forName(
                HookSettingLogic.SETTING_CLASS, false,
                setting.getClass().getClassLoader());
        Constructor<?> copy = null;
        for (Constructor<?> candidate
                : settingClass.getDeclaredConstructors()) {
            Class<?>[] types = candidate.getParameterTypes();
            if (types.length == 2
                    && types[0].isAssignableFrom(outer.getClass())
                    && types[1].isAssignableFrom(
                            setting.getClass())) {
                copy = candidate;
                break;
            }
        }
        if (copy == null) {
            throw new NoSuchMethodException("Setting copy");
        }
        copy.setAccessible(true);
        Object clone = copy.newInstance(outer, setting);
        if (!writeSettingField(clone, override,
                new String[] {"value", "mValue"})) {
            throw new NoSuchFieldException("value");
        }
        if (!writeSettingField(clone,
                HookSettingLogic.ANDROID_ID_NAME,
                new String[] {"name", "mName"})) {
            throw new NoSuchFieldException("name");
        }
        return clone;
    }

    private static Field findField(Class<?> type, String name) {
        Class<?> cls = type;
        while (cls != null && cls != Object.class) {
            try {
                Field field = cls.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (Throwable t) {
                cls = cls.getSuperclass();
            }
        }
        return null;
    }

    private boolean writeSettingField(Object setting, String value,
                                      String[] names) {
        for (String name : names) {
            Field field = findField(setting.getClass(), name);
            if (field != null && field.getType() == String.class) {
                try {
                    field.set(setting, value);
                    return true;
                } catch (Throwable t) {
                    logErrorOnce(t);
                    return false;
                }
            }
        }
        return false;
    }

    private List<String[]> callingPackages(
            XC_MethodHook.MethodHookParam param) {
        LinkedHashSet<String> packages = new LinkedHashSet<>();
        List<String[]> out = new ArrayList<>();
        try {
            int uid = Binder.getCallingUid();
            String identifiedPackage = null;
            if (param.args != null) {
                for (Object arg : param.args) {
                    if (arg instanceof PackageInfo) {
                        PackageInfo info = (PackageInfo) arg;
                        identifiedPackage = info.packageName;
                        if (identifiedPackage != null) {
                            packages.add(identifiedPackage);
                        }
                        if (info.applicationInfo != null) {
                            uid = info.applicationInfo.uid;
                        }
                        break;
                    }
                }
            }
            if (uid % PER_USER_RANGE >= FIRST_APPLICATION_UID) {
                List<String> cached = packagesByUid.get(uid);
                if (cached != null) {
                    packages.addAll(cached);
                } else if (identifiedPackage == null) {
                    PackageManager pm = systemPackageManager();
                    if (pm != null) {
                        String[] pkgs = pm.getPackagesForUid(uid);
                        if (pkgs != null) {
                            List<String> resolved = new ArrayList<>();
                            for (String pkg : pkgs) {
                                if (pkg != null) {
                                    packages.add(pkg);
                                    resolved.add(pkg);
                                }
                            }
                            if (!resolved.isEmpty()) {
                                packagesByUid.put(uid,
                                        Collections.unmodifiableList(
                                                resolved));
                            }
                        }
                    }
                }
            }
            int userId = OverrideKeys.userIdFromUid(uid);
            for (String pkg : packages) {
                out.add(new String[]{String.valueOf(userId), pkg});
            }
        } catch (Throwable t) {
            logErrorOnce(t);
        }
        return out;
    }

    private PackageManager systemPackageManager() {
        PackageManager pm = systemPm;
        if (pm != null) {
            return pm;
        }
        String[][] attempts = {
                {"android.app.ActivityThread", "currentApplication"},
                {"android.app.ActivityThread", "currentSystemContext"},
                {"android.app.AppGlobals", "getInitialApplication"},
        };
        for (String[] attempt : attempts) {
            try {
                Class<?> cls = Class.forName(attempt[0]);
                Method method = cls.getDeclaredMethod(attempt[1]);
                method.setAccessible(true);
                Object context = method.invoke(null);
                if (context instanceof Context) {
                    pm = ((Context) context).getPackageManager();
                    if (pm != null) {
                        systemPm = pm;
                        return pm;
                    }
                }
            } catch (Throwable ignored) {

            }
        }
        return null;
    }

    private Field settingValueField(Object setting) {
        FieldCache cached = valueFieldCache;
        Class<?> type = setting.getClass();
        if (cached != null && cached.owner == type) {
            return cached.field;
        }
        Field found = findSettingValueField(setting);
        if (found != null) {
            valueFieldCache = new FieldCache(type, found);
        }
        return found;
    }

    private static Field findSettingValueField(Object setting) {
        for (String name : new String[] {"value", "mValue"}) {
            Class<?> cls = setting.getClass();
            while (cls != null && cls != Object.class) {
                try {
                    Field field = cls.getDeclaredField(name);
                    if (field.getType() == String.class) {
                        field.setAccessible(true);
                        return field;
                    }
                    break;
                } catch (Throwable t) {
                    cls = cls.getSuperclass();
                }
            }
        }
        return null;
    }

    private String readSettingValue(Object setting) {
        try {
            Field field = settingValueField(setting);
            if (field != null) {
                Object value = field.get(setting);
                if (value instanceof String) {
                    return (String) value;
                }
            }
        } catch (Throwable t) {
            logErrorOnce(t);
        }
        try {
            Method method = setting.getClass().getMethod("getValue");
            Object value = method.invoke(setting);
            if (value instanceof String) {
                return (String) value;
            }
        } catch (Throwable t) {
            logErrorOnce(t);
        }
        return null;
    }

    private void writeSettingValue(Object setting, String value) {
        try {
            Field field = settingValueField(setting);
            if (field != null) {
                field.set(setting, value);
            }
        } catch (Throwable t) {
            logErrorOnce(t);
        }
    }

    private void logErrorOnce(Throwable t) {
        long now = SystemClock.elapsedRealtime();
        synchronized (this) {
            if (lastLogMs != 0 && now - lastLogMs < LOG_INTERVAL_MS) {
                suppressedErrors++;
                return;
            }
            int suppressed = suppressedErrors;
            suppressedErrors = 0;
            lastLogMs = now;
            try {
                XposedBridge.log(HookEntry.TAG + ": system hook error"
                        + (suppressed > 0
                                ? " (" + suppressed
                                        + " similar suppressed)"
                                : "")
                        + ": " + t);
            } catch (Throwable ignored) {

            }
        }
    }
}
