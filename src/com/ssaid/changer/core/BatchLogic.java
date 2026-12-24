package com.ssaid.changer.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

public final class BatchLogic {

    public static final class Group {
        public final int userId;
        public final List<AppEntry> members = new ArrayList<>();
        public final List<AppEntry> selected = new ArrayList<>();
        public String previousId;
        public String newId;

        public Group(int userId) {
            this.userId = userId;
        }

        public boolean expanded() {
            return members.size() > selected.size();
        }

        public boolean shared() {
            return members.size() > 1;
        }

        public boolean undoable() {
            return newId != null && !newId.equals(previousId);
        }
    }

    public static final class Plan {
        public final List<Group> groups = new ArrayList<>();
        public final List<AppEntry> skipped = new ArrayList<>();

        public int memberCount() {
            int count = 0;
            for (Group group : groups) {
                count += group.members.size();
            }
            return count;
        }

        public boolean anyShared() {
            for (Group group : groups) {
                if (group.shared()) {
                    return true;
                }
            }
            return false;
        }
    }

    private BatchLogic() {}

    public static String groupKey(AppEntry app) {
        if (app.signingDigest != null && !app.signingDigest.isEmpty()) {
            return app.userId + "|digest|" + app.signingDigest;
        }
        return app.userId + "|package|" + app.packageName;
    }

    public static Plan plan(List<AppEntry> allApps,
                            List<AppEntry> selectedApps,
                            Map<Integer, Set<String>> takenByUser) {
        return plan(allApps, selectedApps, takenByUser,
                SsaidIds::random);
    }

    public static Plan plan(List<AppEntry> allApps,
                            List<AppEntry> selectedApps,
                            Map<Integer, Set<String>> takenByUser,
                            Supplier<String> supplier) {
        Plan plan = new Plan();
        Map<String, Group> byKey = new LinkedHashMap<>();
        Set<String> seenSelected = new LinkedHashSet<>();
        for (AppEntry selected : selectedApps) {
            String identity = selected.userId + "|"
                    + selected.packageName;
            if (!seenSelected.add(identity)) {
                continue;
            }
            if (!selected.canSave()) {
                plan.skipped.add(selected);
                continue;
            }
            String key = groupKey(selected);
            Group group = byKey.get(key);
            if (group == null) {
                group = new Group(selected.userId);
                byKey.put(key, group);
                plan.groups.add(group);
                for (AppEntry candidate : allApps) {
                    if (candidate.userId == selected.userId
                            && key.equals(groupKey(candidate))) {
                        group.members.add(candidate);
                    }
                }
                if (group.members.isEmpty()) {
                    group.members.add(selected);
                }
            }
            group.selected.add(selected);
        }
        Map<Integer, Set<String>> taken = new LinkedHashMap<>();
        if (takenByUser != null) {
            for (Map.Entry<Integer, Set<String>> entry
                    : takenByUser.entrySet()) {
                taken.put(entry.getKey(), entry.getValue() == null
                        ? new LinkedHashSet<>()
                        : new LinkedHashSet<>(entry.getValue()));
            }
        }
        for (Group group : plan.groups) {
            for (AppEntry member : group.selected) {
                if (member.ssaid != null) {
                    group.previousId = member.ssaid;
                    break;
                }
            }
            if (group.previousId == null) {
                for (AppEntry member : group.members) {
                    if (member.ssaid != null) {
                        group.previousId = member.ssaid;
                        break;
                    }
                }
            }
            Set<String> userTaken = taken.get(group.userId);
            if (userTaken == null) {
                userTaken = new LinkedHashSet<>();
                taken.put(group.userId, userTaken);
            }
            if (group.previousId != null) {
                userTaken.add(group.previousId);
            }
            group.newId = SsaidIds.randomAvoiding(userTaken, supplier);
            userTaken.add(group.newId);
        }
        return plan;
    }

    public static Plan planWithPreviewIds(
            List<AppEntry> allApps, List<AppEntry> selectedApps,
            Map<Integer, Set<String>> takenByUser,
            Map<String, String> previewIdsByGroupKey) {
        Plan plan = plan(allApps, selectedApps, takenByUser);
        if (previewIdsByGroupKey == null
                || previewIdsByGroupKey.isEmpty()) {
            return plan;
        }
        Map<Integer, Set<String>> usedByUser = new LinkedHashMap<>();
        for (Group group : plan.groups) {
            AppEntry representative = group.selected.isEmpty()
                    ? group.members.isEmpty() ? null
                            : group.members.get(0)
                    : group.selected.get(0);
            if (representative == null) {
                continue;
            }
            String previewId = previewIdsByGroupKey.get(
                    groupKey(representative));
            Set<String> used = usedByUser.get(group.userId);
            if (used == null) {
                used = new LinkedHashSet<>();
                usedByUser.put(group.userId, used);
            }
            if (SsaidIds.isValid(previewId)
                    && !previewId.equals(group.previousId)
                    && !used.contains(previewId)) {
                group.newId = previewId;
            }
            used.add(group.newId);
        }
        return plan;
    }

    public static Map<Integer, List<Group>> groupsByUser(Plan plan) {
        Map<Integer, List<Group>> byUser = new LinkedHashMap<>();
        for (Group group : plan.groups) {
            List<Group> groups = byUser.get(group.userId);
            if (groups == null) {
                groups = new ArrayList<>();
                byUser.put(group.userId, groups);
            }
            groups.add(group);
        }
        return byUser;
    }
}
