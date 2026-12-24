package com.ssaid.changer.core;

public final class HookSettingLogic {
    public static final int MASCARADE = 0;
    public static final int CANONICAL = 1;
    public static final String SETTING_CLASS =
            "com.android.providers.settings.SettingsState$Setting";
    public static final String ANDROID_ID_NAME = "android_id";

    private HookSettingLogic() {}

    public static int classify(boolean exactSettingClass,
                               String name, Boolean isNull) {
        if (Boolean.TRUE.equals(isNull) || exactSettingClass
                || !ANDROID_ID_NAME.equals(name)) {
            return CANONICAL;
        }
        return MASCARADE;
    }

    public static int classifyClassName(String className,
                                        String name, Boolean isNull) {
        return classify(SETTING_CLASS.equals(className), name, isNull);
    }

    public static boolean shouldClone(int classification,
                                      boolean overridePresent) {
        return classification == CANONICAL && overridePresent;
    }

    public static boolean shouldMutateInPlace(int classification,
                                              boolean overridePresent) {
        return classification == MASCARADE;
    }
}
