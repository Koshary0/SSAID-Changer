package com.ssaid.changer.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

public final class HookCandidateLogic {
    private HookCandidateLogic() {}

    public static List<String> order(
            Collection<String> identified,
            Collection<String> candidates) {
        LinkedHashSet<String> all = new LinkedHashSet<>();
        if (candidates != null) {
            for (String candidate : candidates) {
                if (candidate != null && !candidate.isEmpty()) {
                    all.add(candidate);
                }
            }
        }
        List<String> first = new ArrayList<>();
        if (identified != null) {
            for (String pkg : identified) {
                if (pkg != null && all.contains(pkg)
                        && !first.contains(pkg)) {
                    first.add(pkg);
                }
            }
        }
        Collections.sort(first);
        List<String> rest = new ArrayList<>(all);
        rest.removeAll(first);
        Collections.sort(rest);
        List<String> ordered = new ArrayList<>(first);
        ordered.addAll(rest);
        return ordered;
    }

    public static LinkedHashSet<String> candidateSet(
            String identified, Collection<String> uidPackages) {
        LinkedHashSet<String> candidates = new LinkedHashSet<>();
        if (identified != null && !identified.isEmpty()) {
            candidates.add(identified);
        }
        List<String> rest = new ArrayList<>();
        if (uidPackages != null) {
            for (String pkg : uidPackages) {
                if (pkg != null && !pkg.isEmpty()
                        && !pkg.equals(identified)
                        && !rest.contains(pkg)) {
                    rest.add(pkg);
                }
            }
        }
        Collections.sort(rest);
        candidates.addAll(rest);
        return candidates;
    }
}
