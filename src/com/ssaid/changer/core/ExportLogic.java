package com.ssaid.changer.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public final class ExportLogic {
    private ExportLogic() {}

    public static boolean deletePendingOnDestroy(
            boolean finishing, boolean changingConfigurations) {
        return finishing && !changingConfigurations;
    }

    public static boolean deletePendingOnFreshCreate(
            boolean hasSavedState) {
        return !hasSavedState;
    }

    public static String safeFileName(String fileName) {
        if (fileName == null) {
            return "export.bin";
        }
        String name = fileName.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        name = name.trim();
        return name.isEmpty() || ".".equals(name)
                || "..".equals(name) ? "export.bin" : name;
    }

    public static List<String> staleShareNames(
            Collection<String> existingNames, String keepName) {
        List<String> stale = new ArrayList<>();
        if (existingNames == null) {
            return stale;
        }
        for (String name : existingNames) {
            if (name != null && !name.equals(keepName)
                    && !stale.contains(name)) {
                stale.add(name);
            }
        }
        return stale;
    }
}
