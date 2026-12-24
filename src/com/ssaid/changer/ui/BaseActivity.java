package com.ssaid.changer.ui;

import android.app.Activity;
import android.app.LocaleManager;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;
import android.os.LocaleList;
import android.view.View;
import android.widget.ScrollView;
import android.view.Window;

import com.ssaid.changer.core.AppLog;
import com.ssaid.changer.core.AppSettings;
import com.ssaid.changer.core.SettingsLogic;

import java.util.Locale;

abstract class BaseActivity extends Activity {
    AppSettings appSettings;
    private String appliedAppearance;
    private ScrollView trackedScroll;
    private int pendingScrollY = -1;
    private static final String STATE_SCROLL_Y = "scroll_y";

    @Override
    protected void attachBaseContext(Context base) {
        AppSettings settings = new AppSettings(base);
        Configuration config =
                new Configuration(base.getResources().getConfiguration());
        String tag = SettingsLogic.localeTag(settings.language());
        if (tag != null) {
            Locale locale = Locale.forLanguageTag(tag);
            Locale.setDefault(locale);
            LocaleList.setDefault(new LocaleList(locale));
            config.setLocale(locale);
            config.setLocales(new LocaleList(locale));
            config.setLayoutDirection(locale);
        } else {
            LocaleList systemLocales = config.getLocales();
            Locale systemLocale = systemLocales.isEmpty()
                    ? null : systemLocales.get(0);
            if (systemLocale != null) {
                Locale.setDefault(systemLocale);
                LocaleList.setDefault(systemLocales);
            }
        }
        boolean systemNight = (config.uiMode
                & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        boolean night = SettingsLogic.useNightMode(settings.theme(),
                systemNight);
        config.uiMode = (config.uiMode
                & ~Configuration.UI_MODE_NIGHT_MASK)
                | (night ? Configuration.UI_MODE_NIGHT_YES
                        : Configuration.UI_MODE_NIGHT_NO);
        super.attachBaseContext(base.createConfigurationContext(config));
    }

    @Override
    protected void onCreate(android.os.Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            pendingScrollY = savedInstanceState.getInt(
                    STATE_SCROLL_Y, -1);
        }
        AppLog.init(this);
        appSettings = new AppSettings(this);
        appliedAppearance = SettingsLogic.appearanceSignature(
                appSettings.theme(), appSettings.language());
        Window window = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
            window.setStatusBarColor(Color.TRANSPARENT);
            window.setNavigationBarColor(Color.TRANSPARENT);
        }
    }

    @Override
    protected void onSaveInstanceState(android.os.Bundle outState) {
        super.onSaveInstanceState(outState);
        if (trackedScroll != null) {
            outState.putInt(STATE_SCROLL_Y,
                    trackedScroll.getScrollY());
        } else if (pendingScrollY >= 0) {
            outState.putInt(STATE_SCROLL_Y, pendingScrollY);
        }
    }

    void trackScroll(final ScrollView scroll) {
        trackedScroll = scroll;
        if (pendingScrollY < 0) {
            return;
        }
        final int target = pendingScrollY;
        pendingScrollY = -1;
        scroll.addOnLayoutChangeListener(
                new android.view.View.OnLayoutChangeListener() {
                    @Override
                    public void onLayoutChange(
                            android.view.View view, int left, int top,
                            int right, int bottom, int oldLeft,
                            int oldTop, int oldRight, int oldBottom) {
                        int content = scroll.getChildCount() > 0
                                ? scroll.getChildAt(0).getHeight() : 0;
                        if (content <= 0 || scroll.getHeight() <= 0) {
                            return;
                        }
                        scroll.removeOnLayoutChangeListener(this);
                        scroll.scrollTo(0, SettingsLogic.clampScroll(
                                target, content, scroll.getHeight()));
                    }
                });
    }

    @Override
    protected void onResume() {
        super.onResume();
        Ui.applyHapticPolicy(getWindow().getDecorView());
        DynamicTheme.apply(this);
        if (appSettings != null && !isFinishing()
                && SettingsLogic.appearanceChanged(appliedAppearance,
                        appSettings.theme(), appSettings.language())) {
            recreate();
        }
    }

    static void syncSystemLocales(Context context, String language) {
        if (Build.VERSION.SDK_INT < 33) {
            return;
        }
        try {
            LocaleManager manager = context.getSystemService(
                    LocaleManager.class);
            if (manager == null) {
                return;
            }
            String tag = SettingsLogic.localeTag(language);
            manager.setApplicationLocales(tag == null
                    ? LocaleList.getEmptyLocaleList()
                    : LocaleList.forLanguageTags(tag));
        } catch (Exception ignored) {

        }
    }

    void applySystemBarInsets(final View root) {
        if (Build.VERSION.SDK_INT < 30) {
            return;
        }
        final int start = root.getPaddingLeft();
        final int top = root.getPaddingTop();
        final int end = root.getPaddingRight();
        final int bottom = root.getPaddingBottom();
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets bars = insets.getInsets(
                    android.view.WindowInsets.Type.systemBars()
                            | android.view.WindowInsets.Type.displayCutout());
            view.setPadding(start + bars.left, top + bars.top,
                    end + bars.right, bottom + bars.bottom);
            return insets;
        });
        root.requestApplyInsets();
    }
}
