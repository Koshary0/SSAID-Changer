package com.ssaid.changer.ui;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import com.ssaid.changer.core.AppLog;
import com.ssaid.changer.core.RootManager;
import com.ssaid.changer.core.RootShell;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

final class RootManagerDetector {
    private RootManagerDetector() {}

    static String detect(Context context, boolean rootAvailable,
                         Collection<String> extraLabels) {
        Set<String> packages = new LinkedHashSet<>();
        Map<String, String> labelsByPackage = new LinkedHashMap<>();
        Set<String> labelNames = new LinkedHashSet<>();
        PackageManager pm = context.getPackageManager();
        for (String pkg : RootManager.MANAGER_PACKAGES) {
            try {
                PackageInfo info = pm.getPackageInfo(pkg, 0);
                packages.add(pkg);
                if (info.applicationInfo != null) {
                    CharSequence label =
                            info.applicationInfo.loadLabel(pm);
                    if (label != null && label.length() > 0) {
                        labelsByPackage.put(pkg, label.toString());
                        if (RootManager.labelMatch(
                                label.toString()) != null) {
                            labelNames.add(label.toString());
                        }
                    }
                }
            } catch (Exception ignored) {

            }
        }
        String probe = rootAvailable
                ? RootShell.probeRootManagerPaths().out : "";
        Set<String> paths = RootManager.parseProbeOutput(probe);
        packages.addAll(RootManager.parseProbePackages(probe));
        int managerUid = RootManager.parseManagerUid(probe);
        String managerPackage = null;
        if (managerUid >= 0) {
            String[] uidPackages = pm.getPackagesForUid(managerUid);
            if (uidPackages != null && uidPackages.length > 0) {
                managerPackage = uidPackages[0];
                packages.add(managerPackage);
                try {
                    PackageInfo info =
                            pm.getPackageInfo(managerPackage, 0);
                    if (info.applicationInfo != null) {
                        CharSequence label =
                                info.applicationInfo.loadLabel(pm);
                        if (label != null && label.length() > 0) {
                            labelsByPackage.put(managerPackage,
                                    label.toString());
                            labelNames.add(label.toString());
                        }
                    }
                } catch (Exception ignored) {

                }
            }
        }
        if (extraLabels != null) {
            for (String label : extraLabels) {
                if (label != null && label.length() > 0
                        && RootManager.labelMatch(label) != null) {
                    labelNames.add(label);
                }
            }
        }
        String detected = RootManager.classify(packages, paths,
                labelsByPackage, labelNames);
        String byManagerPackage =
                RootManager.nameForPackage(managerPackage);
        if (byManagerPackage != null) {
            detected = byManagerPackage;
        } else if (managerPackage != null
                && labelsByPackage.containsKey(managerPackage)) {
            String label = labelsByPackage.get(managerPackage);
            if (RootManager.labelMatch(label) != null) {
                detected = label.trim();
            }
        }
        AppLog.log("I", "Root", "Manager evidence: packages="
                + packages + " paths=" + paths + " labels="
                + labelNames + " managerUid=" + managerUid
                + " managerPackage=" + managerPackage
                + " detected=" + detected);
        return detected;
    }
}
