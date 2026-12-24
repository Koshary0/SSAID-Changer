package com.ssaid.changer.core;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class PendingResultLogic {
    public static final String KIND_SINGLE = "single";
    public static final String KIND_BATCH = "batch";
    public static final String KIND_MESSAGE = "message";
    public static final String KIND_IMPORT = "import";
    private static final int MAX_ENCODED_CHARS = 2000000;
    private static final int MAX_OUTCOMES = 10000;
    private static final int MAX_MEMBERS = 10000;

    private PendingResultLogic() {}

    public static final class Member {
        public int userId;
        public String packageName;
        public String label;
        public boolean canSave;

        public Member() {}

        public Member(int userId, String packageName, String label,
                      boolean canSave) {
            this.userId = userId;
            this.packageName = packageName;
            this.label = label;
            this.canSave = canSave;
        }
    }

    public static final class Outcome {
        public boolean success;
        public String error;
        public String backup;
        public String warning;
        public int groupUserId;
        public String previousId;
        public String newId;
        public final List<Member> members = new ArrayList<>();
        public final List<String> selectedKeys = new ArrayList<>();
    }

    public static final class Result {
        public String kind;
        public String packageName;
        public int userId;
        public String newId;
        public String previousId;
        public boolean restore;
        public String instantKind;
        public boolean cleared;
        public String backup;
        public String warning;
        public boolean overridesOk = true;
        public String message;
        public boolean dataChanged;
        public String importJson;
        public final List<Outcome> outcomes = new ArrayList<>();
    }

    public static final class EditorState {
        public int userId;
        public String packageName;
        public String typedId;
        public boolean clearData;
        public boolean forceStop;
    }

    public static final class BatchState {
        public boolean preview;
        public final List<String> selectedKeys = new ArrayList<>();
        public final Map<String, String> previewIds =
                new LinkedHashMap<>();
    }

    public static String encode(Result result) {
        if (result == null || result.kind == null) {
            return null;
        }
        StringBuilder out = new StringBuilder();
        out.append("v1\n");
        if (KIND_SINGLE.equals(result.kind)) {
            out.append("single\t")
                    .append(result.userId).append('\t')
                    .append(field(result.packageName)).append('\t')
                    .append(field(result.newId)).append('\t')
                    .append(field(result.previousId)).append('\t')
                    .append(result.restore ? '1' : '0').append('\t')
                    .append(field(result.instantKind)).append('\t')
                    .append(result.cleared ? '1' : '0').append('\t')
                    .append(field(result.backup)).append('\t')
                    .append(field(result.warning)).append('\n');
        } else if (KIND_BATCH.equals(result.kind)) {
            out.append("batch\t")
                    .append(result.restore ? '1' : '0').append('\t')
                    .append(result.overridesOk ? '1' : '0')
                    .append('\n');
            for (Outcome outcome : result.outcomes) {
                out.append("outcome\t")
                        .append(outcome.success ? '1' : '0')
                        .append('\t')
                        .append(field(outcome.error)).append('\t')
                        .append(field(outcome.backup)).append('\t')
                        .append(field(outcome.warning)).append('\t')
                        .append(outcome.groupUserId).append('\t')
                        .append(field(outcome.previousId)).append('\t')
                        .append(field(outcome.newId)).append('\n');
                for (Member member : outcome.members) {
                    out.append("member\t")
                            .append(member.userId).append('\t')
                            .append(field(member.packageName))
                            .append('\t')
                            .append(field(member.label)).append('\t')
                            .append(member.canSave ? '1' : '0')
                            .append('\n');
                }
                for (String key : outcome.selectedKeys) {
                    out.append("selected\t").append(field(key))
                            .append('\n');
                }
            }
        } else if (KIND_MESSAGE.equals(result.kind)) {
            out.append("message\t")
                    .append(result.dataChanged ? '1' : '0')
                    .append('\t')
                    .append(field(result.message)).append('\n');
        } else if (KIND_IMPORT.equals(result.kind)) {
            out.append("import\t").append(field(result.importJson))
                    .append('\n');
        } else {
            return null;
        }
        return out.toString();
    }

    public static Result decode(String encoded) {
        if (encoded == null || encoded.isEmpty()
                || encoded.length() > MAX_ENCODED_CHARS) {
            return null;
        }
        try {
            String[] lines = encoded.split("\n", -1);
            if (lines.length < 2 || !"v1".equals(lines[0])) {
                return null;
            }
            String[] head = lines[1].split("\t", -1);
            Result result = new Result();
            result.kind = head[0];
            if (KIND_SINGLE.equals(result.kind)) {
                if (head.length != 10) {
                    return null;
                }
                result.userId = parseUser(head[1]);
                result.packageName = unfield(head[2]);
                result.newId = unfield(head[3]);
                result.previousId = unfield(head[4]);
                result.restore = parseFlag(head[5]);
                result.instantKind = unfield(head[6]);
                result.cleared = parseFlag(head[7]);
                result.backup = unfield(head[8]);
                result.warning = unfield(head[9]);
                if (!TransferLogic.isValidPackage(
                        result.packageName)
                        || !SsaidIds.isValid(result.newId)
                        || (result.previousId != null
                                && !SsaidIds.isValid(
                                        result.previousId))) {
                    return null;
                }
                return result;
            }
            if (KIND_BATCH.equals(result.kind)) {
                if (head.length != 3) {
                    return null;
                }
                result.restore = parseFlag(head[1]);
                result.overridesOk = parseFlag(head[2]);
                Outcome current = null;
                int memberCount = 0;
                for (int i = 2; i < lines.length; i++) {
                    if (lines[i].isEmpty()) {
                        continue;
                    }
                    String[] parts = lines[i].split("\t", -1);
                    if ("outcome".equals(parts[0])) {
                        if (parts.length != 8
                                || result.outcomes.size()
                                        >= MAX_OUTCOMES) {
                            return null;
                        }
                        current = new Outcome();
                        current.success = parseFlag(parts[1]);
                        current.error = unfield(parts[2]);
                        current.backup = unfield(parts[3]);
                        current.warning = unfield(parts[4]);
                        current.groupUserId = parseUser(parts[5]);
                        current.previousId = unfield(parts[6]);
                        current.newId = unfield(parts[7]);
                        if ((current.previousId != null
                                        && !SsaidIds.isValid(
                                                current.previousId))
                                || (current.newId != null
                                        && !SsaidIds.isValid(
                                                current.newId))) {
                            return null;
                        }
                        result.outcomes.add(current);
                    } else if ("member".equals(parts[0])) {
                        if (current == null || parts.length != 5
                                || ++memberCount > MAX_MEMBERS) {
                            return null;
                        }
                        Member member = new Member(
                                parseUser(parts[1]),
                                unfield(parts[2]),
                                unfield(parts[3]),
                                parseFlag(parts[4]));
                        if (!TransferLogic.isValidPackage(
                                member.packageName)) {
                            return null;
                        }
                        current.members.add(member);
                    } else if ("selected".equals(parts[0])) {
                        if (current == null || parts.length != 2) {
                            return null;
                        }
                        String key = unfield(parts[1]);
                        if (key == null) {
                            return null;
                        }
                        current.selectedKeys.add(key);
                    } else {
                        return null;
                    }
                }
                return result.outcomes.isEmpty() ? null : result;
            }
            if (KIND_MESSAGE.equals(result.kind)) {
                if (head.length != 3) {
                    return null;
                }
                result.dataChanged = parseFlag(head[1]);
                result.message = unfield(head[2]);
                return result.message == null
                        || result.message.isEmpty() ? null : result;
            }
            if (KIND_IMPORT.equals(result.kind)) {
                if (head.length != 2) {
                    return null;
                }
                result.importJson = unfield(head[1]);
                return result.importJson == null
                        || result.importJson.isEmpty() ? null : result;
            }
            return null;
        } catch (Exception ignored) {
            return null;
        }
    }

    public static String encodeEditor(EditorState state) {
        if (state == null
                || !TransferLogic.isValidPackage(state.packageName)) {
            return null;
        }
        return "editor\t" + state.userId + '\t'
                + field(state.packageName) + '\t'
                + field(state.typedId == null ? "" : state.typedId)
                + '\t' + (state.clearData ? '1' : '0')
                + '\t' + (state.forceStop ? '1' : '0');
    }

    public static EditorState decodeEditor(String encoded) {
        if (encoded == null || encoded.length() > 4096) {
            return null;
        }
        try {
            String[] parts = encoded.split("\t", -1);
            if (parts.length != 6 || !"editor".equals(parts[0])) {
                return null;
            }
            EditorState state = new EditorState();
            state.userId = parseUser(parts[1]);
            state.packageName = unfield(parts[2]);
            state.typedId = unfield(parts[3]);
            state.clearData = parseFlag(parts[4]);
            state.forceStop = parseFlag(parts[5]);
            if (!TransferLogic.isValidPackage(state.packageName)
                    || state.typedId == null
                    || state.typedId.length() > 64) {
                return null;
            }
            return state;
        } catch (Exception ignored) {
            return null;
        }
    }

    public static String encodeBatch(BatchState state) {
        if (state == null) {
            return null;
        }
        StringBuilder out = new StringBuilder();
        out.append("batchstate\t")
                .append(state.preview ? '1' : '0').append('\n');
        for (String key : state.selectedKeys) {
            out.append("key\t").append(field(key)).append('\n');
        }
        for (Map.Entry<String, String> entry
                : state.previewIds.entrySet()) {
            out.append("preview\t").append(field(entry.getKey()))
                    .append('\t').append(field(entry.getValue()))
                    .append('\n');
        }
        return out.toString();
    }

    public static BatchState decodeBatch(String encoded) {
        if (encoded == null || encoded.isEmpty()
                || encoded.length() > MAX_ENCODED_CHARS) {
            return null;
        }
        try {
            String[] lines = encoded.split("\n", -1);
            String[] head = lines[0].split("\t", -1);
            if (head.length != 2
                    || !"batchstate".equals(head[0])) {
                return null;
            }
            BatchState state = new BatchState();
            state.preview = parseFlag(head[1]);
            for (int i = 1; i < lines.length; i++) {
                if (lines[i].isEmpty()) {
                    continue;
                }
                String[] parts = lines[i].split("\t", -1);
                if ("key".equals(parts[0]) && parts.length == 2) {
                    String key = unfield(parts[1]);
                    if (key == null
                            || state.selectedKeys.size()
                                    >= MAX_MEMBERS) {
                        return null;
                    }
                    state.selectedKeys.add(key);
                } else if ("preview".equals(parts[0])
                        && parts.length == 3) {
                    String key = unfield(parts[1]);
                    String value = unfield(parts[2]);
                    if (key == null || !SsaidIds.isValid(value)
                            || state.previewIds.size()
                                    >= MAX_OUTCOMES) {
                        return null;
                    }
                    state.previewIds.put(key, value);
                } else {
                    return null;
                }
            }
            return state;
        } catch (Exception ignored) {
            return null;
        }
    }

    public static String memberKey(int userId, String packageName) {
        return userId + "|" + packageName;
    }

    private static int parseUser(String value) {
        int userId = Integer.parseInt(value);
        if (!TransferLogic.isValidUserId(userId)) {
            throw new IllegalArgumentException("user");
        }
        return userId;
    }

    private static boolean parseFlag(String value) {
        if ("1".equals(value)) {
            return true;
        }
        if ("0".equals(value)) {
            return false;
        }
        throw new IllegalArgumentException("flag");
    }

    private static String field(String value) {
        if (value == null) {
            return "-";
        }
        return Base64.getEncoder().encodeToString(
                value.getBytes(StandardCharsets.UTF_8));
    }

    private static String unfield(String value) {
        if ("-".equals(value)) {
            return null;
        }
        return new String(Base64.getDecoder().decode(value),
                StandardCharsets.UTF_8);
    }
}
