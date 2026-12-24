package com.ssaid.changer.core;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

public final class HookRestoreLogic {

    public static final class Decision {
        public final boolean write;
        public final String value;

        Decision(boolean write, String value) {
            this.write = write;
            this.value = value;
        }
    }

    private static final class Record {
        String original;
        String lastApplied;

        Record(String original, String lastApplied) {
            this.original = original;
            this.lastApplied = lastApplied;
        }
    }

    private final Map<Object, Record> records =
            Collections.synchronizedMap(new WeakHashMap<>());

    public Decision applyOverride(Object setting, String current,
                                  String override) {
        if (setting == null || override == null) {
            return new Decision(false, null);
        }
        synchronized (records) {
            Record record = records.get(setting);
            if (override.equals(current)) {
                if (record != null) {
                    record.lastApplied = override;
                }
                return new Decision(false, null);
            }
            if (record == null) {
                records.put(setting, new Record(current, override));
            } else {
                if (record.lastApplied == null
                        ? current != null
                        : !record.lastApplied.equals(current)) {
                    record.original = current;
                }
                record.lastApplied = override;
            }
            return new Decision(true, override);
        }
    }

    public Decision clearOverride(Object setting, String current) {
        if (setting == null) {
            return new Decision(false, null);
        }
        synchronized (records) {
            Record record = records.remove(setting);
            if (record == null) {
                return new Decision(false, null);
            }
            if (record.lastApplied == null
                    ? current != null
                    : !record.lastApplied.equals(current)) {
                return new Decision(false, null);
            }
            return new Decision(true, record.original);
        }
    }

    public boolean hasRecord(Object setting) {
        synchronized (records) {
            return records.containsKey(setting);
        }
    }
}
