package com.ssaid.changer.ui;

import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ssaid.changer.R;
import com.ssaid.changer.core.AppCatalog;
import com.ssaid.changer.core.AppEntry;
import com.ssaid.changer.core.AppLibraryLogic;
import com.ssaid.changer.core.AppLog;
import com.ssaid.changer.core.BackupLogic;
import com.ssaid.changer.core.ExportLogic;
import com.ssaid.changer.core.HookStatus;
import com.ssaid.changer.core.PendingResultLogic;
import com.ssaid.changer.core.LogLogic;
import com.ssaid.changer.core.Overrides;
import com.ssaid.changer.core.RootManager;
import com.ssaid.changer.core.RootShell;
import com.ssaid.changer.core.SettingsLogic;
import com.ssaid.changer.core.SsaidStore;
import com.ssaid.changer.core.TransferLogic;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.Collator;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

public final class SettingsActivity extends BaseActivity {
    static final String EXTRA_INSTANT_STATE = "instant_state";
    static final String EXTRA_MODULE_LOADED = "module_loaded";
    static final String EXTRA_HOOK_CONFIRMED = "hook_confirmed";
    static final String EXTRA_ROOT_OK = "root_ok";
    static final String EXTRA_APP_COUNT = "app_count";
    static final String EXTRA_FILE_COUNT = "file_count";
    static final String EXTRA_BACKUP_DIR = "backup_dir";
    static final String EXTRA_WITH_ID_COUNT = "with_id_count";
    static final String EXTRA_FAVORITES_COUNT = "favorites_count";
    static final String EXTRA_ROOT_MANAGER = "root_manager";
    static final String EXTRA_DATA_CHANGED = "data_changed";
    private static final int REQUEST_IMPORT = 42;
    private static final int MAX_IMPORT_BYTES = 1024 * 1024;

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();
    private static final String STATE_DATA_CHANGED = "data_changed";
    private static final String STATE_IMPORT = "import_state";
    private Overrides overrides;
    private TextView themeValue;
    private TextView languageValue;
    private LinearLayout backupsRow;
    private LinearLayout historyRow;
    private LinearLayout clearOverridesRow;
    private LinearLayout clearHistoryRow;
    private LinearLayout importRow;
    private boolean mutatingBusy;
    private LinearLayout instantPanelHolder;
    private LinearLayout overviewTotalRow;
    private LinearLayout overviewWithIdRow;
    private LinearLayout overviewNoIdRow;
    private LinearLayout overviewFavoritesRow;
    private LinearLayout overviewFilesRow;
    private volatile int currentTotal;
    private volatile int currentFileCount;
    private int instantState;
    private boolean moduleLoaded;
    private boolean hookConfirmed;
    private boolean hasInstantEvidence;
    private boolean dataChanged;
    private volatile boolean currentRootOk;
    private volatile String currentRootManager = RootManager.UNKNOWN;
    private LinearLayout overviewRootRow;
    private String importStateJson;
    private boolean importShowing;
    private boolean resumed;
    private final PendingResults.Listener pendingListener =
            owner -> runOnUiThread(this::showPendingResultIfAny);

    public boolean isInstantApplyModuleActive() {
        return false;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        overrides = new Overrides(this);
        if (ExportLogic.deletePendingOnFreshCreate(
                savedInstanceState != null)) {
            ShareFiles.cleanupOrphanPending(this);
        }
        PendingResults.register("settings", pendingListener);
        if (savedInstanceState != null
                && savedInstanceState.getBoolean(
                        STATE_DATA_CHANGED, false)) {
            markDataChanged();
        }
        if (savedInstanceState != null) {
            importStateJson =
                    savedInstanceState.getString(STATE_IMPORT);
        }
        setContentView(buildLayout());
        refreshSnapshot();
        refreshOverviewCounts(true);
        getWindow().getDecorView().post(
                this::showPendingResultIfAny);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        showPendingResultIfAny();
    }

    @Override
    protected void onPause() {
        resumed = false;
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_DATA_CHANGED, dataChanged);
        if (importStateJson != null) {
            outState.putString(STATE_IMPORT, importStateJson);
        }
    }

    @Override
    protected void onDestroy() {
        PendingResults.unregister("settings", pendingListener);
        if (ExportLogic.deletePendingOnDestroy(isFinishing(),
                isChangingConfigurations())) {
            ShareFiles.cleanupOrphanPending(this);
        }
        executor.shutdown();
        super.onDestroy();
    }

    private boolean execute(Runnable task) {
        try {
            executor.execute(task);
            return true;
        } catch (RejectedExecutionException rejected) {
            AppLog.error("Executor", "Task rejected", rejected);
            if (!isFinishing() && !isDestroyed()) {
                toastLong(getString(R.string.error_busy));
            }
            return false;
        }
    }

    private void deliverSettingsResult(
            PendingResultLogic.Result result, Runnable uiRefresh) {
        String encoded = PendingResultLogic.encode(result);
        if (encoded != null) {
            PendingResults.save(this, "settings", encoded);
        }
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            if (uiRefresh != null) {
                uiRefresh.run();
            }
            showPendingResultIfAny();
        });
    }

    private void deliverSettingsMessage(String message,
                                        boolean changed,
                                        Runnable uiRefresh) {
        PendingResultLogic.Result result =
                new PendingResultLogic.Result();
        result.kind = PendingResultLogic.KIND_MESSAGE;
        result.message = message;
        result.dataChanged = changed;
        deliverSettingsResult(result, uiRefresh);
    }

    private void showPendingResultIfAny() {
        if (!resumed || importShowing || isFinishing()
                || isDestroyed()) {
            return;
        }
        String encoded = PendingResults.read(this, "settings");
        if (encoded == null) {
            maybeRestoreImport();
            return;
        }
        PendingResultLogic.Result result =
                PendingResultLogic.decode(encoded);
        if (result == null) {
            PendingResults.clearIfMatches(this, "settings", encoded);
            maybeRestoreImport();
            return;
        }
        PendingResults.clearIfMatches(this, "settings", encoded);
        if (PendingResultLogic.KIND_IMPORT.equals(result.kind)) {
            importStateJson = result.importJson;
            maybeRestoreImport();
            return;
        }
        if (PendingResultLogic.KIND_MESSAGE.equals(result.kind)) {
            if (result.dataChanged) {
                markDataChanged();
                refreshClearOverridesRow();
                if (backupsRow != null) {
                    Ui.setSettingRowSubtitle(backupsRow, getString(
                            R.string.settings_backups_sub_count,
                            backupFiles().size()));
                }
                refreshOverviewCounts(false);
            }
            toastLong(result.message);
            maybeRestoreImport();
        }
    }

    private void maybeRestoreImport() {
        if (!resumed || importShowing || importStateJson == null
                || isFinishing() || isDestroyed()) {
            return;
        }
        try {
            List<TransferLogic.Entry> entries =
                    TransferLogic.decode(importStateJson);
            previewImport(entries);
        } catch (Exception e) {
            importStateJson = null;
            toastLong(getString(R.string.overrides_import_failed,
                    e.getMessage()));
        }
    }

    private String rootValueLabel() {
        String state = getString(currentRootOk
                ? R.string.overview_root_granted
                : R.string.overview_root_denied);
        if (currentRootManager == null
                || RootManager.UNKNOWN.equals(currentRootManager)) {
            return state;
        }
        return state + " (" + currentRootManager + ")";
    }

    private void refreshSnapshot() {
        execute(() -> {
            boolean root = RootShell.hasRoot();
            List<String> labels = new ArrayList<>();
            List<AppEntry> catalog = CsvExport.catalogSnapshot();
            if (catalog != null) {
                for (AppEntry app : catalog) {
                    labels.add(app.label);
                }
            }
            String manager = RootManagerDetector.detect(this, root,
                    labels);
            boolean module = isInstantApplyModuleActive();
            boolean confirmed = module
                    && HookStatus.hookConfirmed();
            currentRootOk = root;
            currentRootManager = manager;
            moduleLoaded = module;
            hookConfirmed = confirmed;
            hasInstantEvidence = true;
            instantState = SettingsLogic.classifyInstantApply(
                    module, confirmed);
            AppLog.log("I", "Settings",
                    "Snapshot refreshed: root=" + root
                            + " manager=" + manager
                            + " moduleLoaded=" + module
                            + " hookConfirmed=" + confirmed);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                setOverviewValue(overviewRootRow, rootValueLabel());
                refreshInstantPanel();
            });
        });
    }

    private boolean beginMutating() {
        if (mutatingBusy) {
            toastLong(getString(R.string.error_busy));
            return false;
        }
        mutatingBusy = true;
        updateMutatingEntryPoints();
        return true;
    }

    private void endMutating() {
        mutatingBusy = false;
        updateMutatingEntryPoints();
    }

    private void updateMutatingEntryPoints() {
        boolean enabled = !mutatingBusy;
        if (backupsRow != null) {
            backupsRow.setEnabled(enabled);
        }
        if (clearOverridesRow != null) {
            clearOverridesRow.setEnabled(enabled);
        }
        if (importRow != null) {
            importRow.setEnabled(enabled);
        }
    }

    private View buildLayout() {
        int pad = Ui.dp(this, R.dimen.screen_padding);
        ScrollView scroll = new ScrollView(this);
        trackScroll(scroll);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, Ui.dp(this, R.dimen.space_m), pad,
                Ui.dp(this, R.dimen.space_l));
        scroll.addView(root);
        applySystemBarInsets(root);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(Ui.iconButton(this, R.drawable.ic_back,
                R.string.action_back, R.color.on_surface,
                view -> finish()));
        TextView title = Ui.text(this, R.style.Text_TitleLarge,
                getString(R.string.settings_title));
        Ui.heading(title);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.setMarginStart(Ui.dp(this, R.dimen.space_s));
        title.setLayoutParams(titleParams);
        header.addView(title);
        root.addView(header);

        currentRootOk = getIntent().getBooleanExtra(
                EXTRA_ROOT_OK, false);
        String intentManager = getIntent().getStringExtra(
                EXTRA_ROOT_MANAGER);
        currentRootManager = intentManager == null
                ? RootManager.UNKNOWN : intentManager;
        instantState = getIntent().getIntExtra(
                EXTRA_INSTANT_STATE, SettingsLogic.INSTANT_INACTIVE);
        hasInstantEvidence = getIntent().hasExtra(EXTRA_MODULE_LOADED)
                && getIntent().hasExtra(EXTRA_HOOK_CONFIRMED);
        moduleLoaded = getIntent().getBooleanExtra(
                EXTRA_MODULE_LOADED, false);
        hookConfirmed = getIntent().getBooleanExtra(
                EXTRA_HOOK_CONFIRMED, false);
        root.addView(Ui.sectionHeader(this,
                R.string.overview_title));
        root.addView(buildOverviewCard());
        root.addView(Ui.sectionHeader(this,
                R.string.settings_section_instant));
        LinearLayout instantCard = Ui.groupCard(this);
        instantPanelHolder = new LinearLayout(this);
        instantPanelHolder.setOrientation(LinearLayout.VERTICAL);
        instantCard.addView(instantPanelHolder);
        refreshInstantPanel();
        instantCard.addView(Ui.divider(this));
        Ui.switchRow(this, instantCard, R.drawable.ic_bolt,
                R.string.instant_toggle, 0,
                appSettings.instantApplyEnabled(), enabled -> {
                    appSettings.setInstantApplyEnabled(enabled);
                    refreshInstantPanel();
                });
        instantCard.addView(Ui.divider(this));
        instantCard.addView(Ui.settingRow(this, R.drawable.ic_help,
                getString(R.string.settings_setup_guide), null,
                Ui.icon(this, R.drawable.ic_chevron_right, 20,
                        R.color.on_surface_variant),
                view -> openHelp(HelpActivity.TOPIC_INSTANT)));
        root.addView(instantCard);

        root.addView(Ui.sectionHeader(this,
                R.string.settings_section_appearance));
        LinearLayout appearanceCard = Ui.groupCard(this);
        themeValue = Ui.valueText(this, themeLabel(appSettings.theme()));
        appearanceCard.addView(Ui.settingRow(this, R.drawable.ic_theme,
                getString(R.string.settings_theme), null, themeValue,
                view -> pickTheme()));
        appearanceCard.addView(Ui.divider(this));
        languageValue = Ui.valueText(this,
                languageLabel(appSettings.language()));
        appearanceCard.addView(Ui.settingRow(this,
                R.drawable.ic_language,
                getString(R.string.settings_language), null,
                languageValue, view -> pickLanguage()));
        root.addView(appearanceCard);

        root.addView(Ui.sectionHeader(this,
                R.string.settings_section_behavior));
        LinearLayout behaviorCard = Ui.groupCard(this);
        Ui.switchRow(this, behaviorCard, R.drawable.ic_restore,
                R.string.settings_clear_default,
                0,
                appSettings.clearDataDefault(),
                appSettings::setClearDataDefault);
        behaviorCard.addView(Ui.divider(this));
        Ui.switchRow(this, behaviorCard, R.drawable.ic_power,
                R.string.settings_force_default,
                0,
                appSettings.forceStopDefault(),
                appSettings::setForceStopDefault);
        behaviorCard.addView(Ui.divider(this));
        Ui.switchRow(this, behaviorCard, R.drawable.ic_vibrate,
                R.string.settings_haptics,
                0,
                appSettings.hapticsEnabled(),
                appSettings::setHapticsEnabled);
        root.addView(behaviorCard);

        root.addView(Ui.sectionHeader(this,
                R.string.settings_section_data));
        LinearLayout dataCard = Ui.groupCard(this);
        dataCard.addView(Ui.settingRow(this, R.drawable.ic_export,
                getString(R.string.action_export_csv), null,
                Ui.icon(this, R.drawable.ic_chevron_right, 20,
                        R.color.on_surface_variant),
                view -> exportCsv()));
        dataCard.addView(Ui.divider(this));
        String backupDir = getIntent().getStringExtra(EXTRA_BACKUP_DIR);
        backupsRow = Ui.settingRow(this, R.drawable.ic_database,
                getString(R.string.settings_backups),
                getString(R.string.settings_backups_sub_count,
                        backupCount(backupDir)),
                Ui.icon(this, R.drawable.ic_chevron_right, 20,
                        R.color.on_surface_variant),
                view -> showBackups());
        dataCard.addView(backupsRow);
        dataCard.addView(Ui.divider(this));
        dataCard.addView(Ui.settingRow(this, R.drawable.ic_export,
                getString(R.string.settings_export_overrides),
                getString(R.string.settings_export_overrides_sub),
                Ui.icon(this, R.drawable.ic_chevron_right, 20,
                        R.color.on_surface_variant),
                view -> confirmExportOverrides()));
        dataCard.addView(Ui.divider(this));
        importRow = Ui.settingRow(this, R.drawable.ic_restore,
                getString(R.string.settings_import_overrides),
                getString(R.string.settings_import_overrides_sub),
                Ui.icon(this, R.drawable.ic_chevron_right, 20,
                        R.color.on_surface_variant),
                view -> startImportOverrides());
        dataCard.addView(importRow);
        dataCard.addView(Ui.divider(this));
        dataCard.addView(Ui.settingRow(this, R.drawable.ic_restore,
                getString(R.string.settings_restore), null,
                Ui.icon(this, R.drawable.ic_chevron_right, 20,
                        R.color.on_surface_variant),
                view -> openHelp(HelpActivity.TOPIC_BACKUP)));
        dataCard.addView(Ui.divider(this));
        historyRow = Ui.settingRow(this, R.drawable.ic_history,
                getString(R.string.settings_history),
                getString(R.string.settings_history_sub,
                        appSettings.history().size()),
                Ui.icon(this, R.drawable.ic_chevron_right, 20,
                        R.color.on_surface_variant),
                view -> showHistory());
        dataCard.addView(historyRow);
        dataCard.addView(Ui.divider(this));
        clearOverridesRow = Ui.settingRow(this, R.drawable.ic_close,
                getString(R.string.settings_clear_overrides),
                getString(R.string.settings_clear_overrides_sub,
                        overrides.overrideCount()),
                Ui.icon(this, R.drawable.ic_chevron_right, 20,
                        R.color.on_surface_variant),
                view -> confirmClearOverrides());
        dataCard.addView(clearOverridesRow);
        dataCard.addView(Ui.divider(this));
        clearHistoryRow = Ui.settingRow(this, R.drawable.ic_close,
                getString(R.string.settings_clear_history),
                getString(R.string.settings_clear_history_sub,
                        appSettings.history().size()),
                Ui.icon(this, R.drawable.ic_chevron_right, 20,
                        R.color.on_surface_variant),
                view -> confirmClearHistory());
        dataCard.addView(clearHistoryRow);
        dataCard.addView(Ui.divider(this));
        dataCard.addView(Ui.settingRow(this, R.drawable.ic_diagnostics,
                getString(R.string.settings_diagnostics),
                getString(R.string.settings_diagnostics_sub),
                Ui.icon(this, R.drawable.ic_chevron_right, 20,
                        R.color.on_surface_variant),
                view -> shareDiagnostics(instantState)));
        dataCard.addView(Ui.divider(this));
        dataCard.addView(Ui.settingRow(this, R.drawable.ic_export,
                getString(R.string.settings_export_logs),
                getString(R.string.settings_export_logs_sub),
                Ui.icon(this, R.drawable.ic_chevron_right, 20,
                        R.color.on_surface_variant),
                view -> confirmExportLogs(instantState)));
        root.addView(dataCard);

        root.addView(Ui.sectionHeader(this,
                R.string.settings_section_power));
        LinearLayout powerCard = Ui.groupCard(this);
        powerCard.addView(Ui.settingRow(this, R.drawable.ic_power,
                getString(R.string.action_power), null,
                Ui.icon(this, R.drawable.ic_chevron_right, 20,
                        R.color.on_surface_variant),
                view -> PowerActions.showPowerMenu(
                        this, executor, appSettings)));
        root.addView(powerCard);

        root.addView(Ui.sectionHeader(this,
                R.string.settings_section_about));
        LinearLayout aboutCard = Ui.groupCard(this);
        LinearLayout aboutText = new LinearLayout(this);
        aboutText.setOrientation(LinearLayout.VERTICAL);
        int aboutPad = Ui.dp(this, R.dimen.space_s);
        aboutText.setPaddingRelative(aboutPad, aboutPad, aboutPad,
                aboutPad);
        aboutText.addView(Ui.text(this, R.style.Text_BodyMedium,
                getString(R.string.settings_about_text)));
        aboutCard.addView(aboutText);
        aboutCard.addView(Ui.divider(this));
        aboutCard.addView(Ui.settingRow(this, R.drawable.ic_info,
                getString(R.string.settings_version), null,
                Ui.valueText(this, versionName()), null));
        aboutCard.addView(Ui.divider(this));
        aboutCard.addView(developerRow());
        aboutCard.addView(Ui.divider(this));
        aboutCard.addView(Ui.settingRow(this, R.drawable.ic_link,
                getString(R.string.settings_project),
                getString(R.string.settings_project_sub),
                Ui.icon(this, R.drawable.ic_chevron_right, 20,
                        R.color.on_surface_variant),
                view -> openProjectPage()));
        aboutCard.addView(Ui.divider(this));
        aboutCard.addView(Ui.settingRow(this, R.drawable.ic_help,
                getString(R.string.help_title), null,
                Ui.icon(this, R.drawable.ic_chevron_right, 20,
                        R.color.on_surface_variant),
                view -> openHelp(-1)));
        root.addView(aboutCard);
        return scroll;
    }

    private LinearLayout buildOverviewCard() {
        LinearLayout card = Ui.groupCard(this);
        int total = getIntent().getIntExtra(EXTRA_APP_COUNT, 0);
        int withId = getIntent().getIntExtra(EXTRA_WITH_ID_COUNT, 0);
        String rootValue = rootValueLabel();
        currentTotal = total;
        overviewTotalRow = addOverviewRow(card, R.drawable.ic_info,
                R.string.overview_total_apps, String.valueOf(total),
                true);
        overviewWithIdRow = addOverviewRow(card, R.drawable.ic_key,
                R.string.overview_with_id, String.valueOf(withId),
                false);
        overviewNoIdRow = addOverviewRow(card, R.drawable.ic_key,
                R.string.overview_no_id,
                String.valueOf(Math.max(0, total - withId)), false);
        overviewFavoritesRow = addOverviewRow(card, R.drawable.ic_star,
                R.string.filter_favorites, String.valueOf(
                        getIntent().getIntExtra(
                                EXTRA_FAVORITES_COUNT, 0)), false);
        overviewRootRow = addOverviewRow(card, R.drawable.ic_shield,
                R.string.overview_root, rootValue, false);
        addOverviewRow(card, R.drawable.ic_info,
                R.string.overview_android, getString(
                        R.string.overview_android_value,
                        Build.VERSION.RELEASE, Build.VERSION.SDK_INT),
                false);
        int files = getIntent().getIntExtra(EXTRA_FILE_COUNT, 0);
        currentFileCount = files;
        overviewFilesRow = addOverviewRow(card, R.drawable.ic_database,
                R.string.overview_data, getResources()
                        .getQuantityString(R.plurals.overview_profiles,
                                files, files), false);
        return card;
    }

    private LinearLayout addOverviewRow(LinearLayout card, int iconRes,
                                        int labelRes, String value,
                                        boolean first) {
        if (!first) {
            card.addView(Ui.divider(this));
        }
        TextView valueView = Ui.valueText(this, value);
        LinearLayout row = Ui.settingRow(this, iconRes,
                getString(labelRes), null, valueView, null);
        card.addView(row);
        return row;
    }

    private static final class OverviewCounts {
        final int total;
        final int withId;
        final int favorites;
        final int files;

        OverviewCounts(int total, int withId, int favorites,
                       int files) {
            this.total = total;
            this.withId = withId;
            this.favorites = favorites;
            this.files = files;
        }
    }

    private OverviewCounts countsFor(List<AppEntry> catalog,
                                     int files) {
        Set<String> favorites = appSettings.favorites();
        int withId = 0;
        int favoriteCount = 0;
        for (AppEntry app : catalog) {
            if (app.hasEntry()) {
                withId++;
            }
            if (AppLibraryLogic.isFavorite(favorites, app.userId, app.packageName)) {
                favoriteCount++;
            }
        }
        return new OverviewCounts(catalog.size(), withId,
                favoriteCount, files);
    }

    private List<AppEntry> loadCurrentCatalog(SsaidStore store) {
        List<AppEntry> catalog = CsvExport.catalogSnapshot();
        if (catalog == null) {
            catalog = rebuildCatalog();
        }
        List<AppEntry> refreshed =
                CsvExport.refreshedApps(store, catalog);
        CsvExport.rememberCatalog(refreshed);
        return refreshed;
    }

    private List<AppEntry> rebuildCatalog() {
        PackageManager pm = getPackageManager();
        List<ApplicationInfo> installed;
        try {
            installed = pm.getInstalledApplications(
                    PackageManager.MATCH_DISABLED_COMPONENTS
                            | PackageManager.MATCH_UNINSTALLED_PACKAGES
                            | PackageManager.MATCH_ALL);
        } catch (Exception ignored) {
            installed = pm.getInstalledApplications(0);
        }
        List<AppEntry> catalog = new ArrayList<>();
        for (ApplicationInfo info : installed) {
            boolean system =
                    (info.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            boolean updatedSystem = (info.flags
                    & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
            if ((system && !updatedSystem)
                    || getPackageName().equals(info.packageName)) {
                continue;
            }
            CharSequence label = info.loadLabel(pm);
            int userId = info.uid / 100000;
            catalog.add(new AppEntry(info.packageName,
                    label == null ? info.packageName
                            : label.toString(),
                    AppCatalog.appIdOf(info.uid), info.uid, userId,
                    null, false,
                    overrides.hasOverride(userId, info.packageName),
                    info.sourceDir, false, null, null, 1,
                    AppCatalog.STATE_NO_ENTRY, null, true));
        }
        Collator collator = Collator.getInstance(
                java.util.Locale.getDefault());
        catalog.sort((a, b) -> collator.compare(a.label, b.label));
        return catalog;
    }

    private void setOverviewValue(LinearLayout row, String value) {
        if (row == null || row.getChildCount() < 3
                || !(row.getChildAt(1) instanceof LinearLayout)
                || !(row.getChildAt(2) instanceof TextView)) {
            return;
        }
        LinearLayout texts = (LinearLayout) row.getChildAt(1);
        ((TextView) row.getChildAt(2)).setText(value);
        if (texts.getChildCount() > 0
                && texts.getChildAt(0) instanceof TextView) {
            row.setContentDescription(
                    ((TextView) texts.getChildAt(0)).getText()
                            + ", " + value);
        }
    }

    private void applyOverviewCounts(OverviewCounts counts) {
        currentTotal = counts.total;
        currentFileCount = counts.files;
        setOverviewValue(overviewTotalRow,
                String.valueOf(counts.total));
        setOverviewValue(overviewWithIdRow,
                String.valueOf(counts.withId));
        setOverviewValue(overviewNoIdRow, String.valueOf(
                Math.max(0, counts.total - counts.withId)));
        setOverviewValue(overviewFavoritesRow,
                String.valueOf(counts.favorites));
        setOverviewValue(overviewFilesRow, getResources()
                .getQuantityString(R.plurals.overview_profiles,
                        counts.files, counts.files));
    }

    private void refreshOverviewCounts(boolean reloadStore) {
        execute(() -> {
            try {
                SsaidStore store = null;
                if (reloadStore && currentRootOk
                        && RootShell.hasRoot()) {
                    store = new SsaidStore(getCacheDir(),
                            backupDirFile(),
                            legacyBackupDirFile(), Process.myUid());
                    store.load();
                }
                List<AppEntry> catalog = loadCurrentCatalog(store);
                OverviewCounts counts = countsFor(catalog,
                        store == null ? currentFileCount
                                : store.fileCount());
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        applyOverviewCounts(counts);
                    }
                });
            } catch (Exception e) {
                AppLog.error("Settings",
                        "Overview refresh failed", e);
            }
        });
    }

    private void refreshClearOverridesRow() {
        Ui.setSettingRowSubtitle(clearOverridesRow, getString(
                R.string.settings_clear_overrides_sub,
                overrides.overrideCount()));
    }

    private void exportCsv() {
        execute(() -> {
            try {
                SsaidStore store = null;
                if (currentRootOk) {
                    if (!RootShell.hasRoot()) {
                        throw new Exception(getString(
                                R.string.error_root_unavailable));
                    }
                    store = new SsaidStore(getCacheDir(),
                            backupDirFile(),
                            legacyBackupDirFile(), Process.myUid());
                    store.load();
                }
                List<AppEntry> catalog = loadCurrentCatalog(store);
                OverviewCounts counts = countsFor(catalog,
                        store == null ? currentFileCount
                                : store.fileCount());
                String csv = CsvExport.buildCsv(catalog);
                AppLog.log("I", "Export",
                        "CSV export regenerated for "
                                + catalog.size() + " apps");
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    applyOverviewCounts(counts);
                    CsvExport.writeAndShare(this, executor, csv);
                });
            } catch (Exception e) {
                AppLog.error("Export", "CSV export failed", e);
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        toastLong(getString(R.string.export_failed,
                                e.getMessage()));
                    }
                });
            }
        });
    }

    private int effectiveInstantState() {
        return appSettings.instantApplyEnabled() ? instantState
                : SettingsLogic.INSTANT_INACTIVE;
    }

    private void refreshInstantPanel() {
        if (instantPanelHolder == null) {
            return;
        }
        int state = effectiveInstantState();
        instantPanelHolder.removeAllViews();
        instantPanelHolder.addView(Ui.statusPanel(this, state,
                getString(state == SettingsLogic.INSTANT_CONFIRMED
                        ? R.string.settings_instant_status_active
                        : state == SettingsLogic.INSTANT_UNCONFIRMED
                                ? R.string.settings_instant_status_unconfirmed
                                : R.string.settings_instant_status_inactive),
                getString(state == SettingsLogic.INSTANT_CONFIRMED
                        ? R.string.settings_instant_status_active_sub
                        : state == SettingsLogic.INSTANT_UNCONFIRMED
                                ? R.string.settings_instant_status_unconfirmed_sub
                                : R.string.settings_instant_status_inactive_sub)));
        if (hasInstantEvidence) {
            int kind = SettingsLogic.instantDiagnosticKind(
                    moduleLoaded, hookConfirmed,
                    appSettings.instantApplyEnabled());
            AppLog.log("I", "InstantApply",
                    "Diagnostic: moduleLoaded=" + moduleLoaded
                            + ", hookConfirmed=" + hookConfirmed
                            + ", enabled="
                            + appSettings.instantApplyEnabled()
                            + ", kind=" + kind);
            TextView diagnostic = Ui.text(this,
                    R.style.Text_BodySmall,
                    getString(kind
                            == SettingsLogic.DIAGNOSTIC_CONFIRMED
                            ? R.string.instant_diag_confirmed
                            : kind == SettingsLogic
                                    .DIAGNOSTIC_UNCONFIRMED
                                    ? R.string.instant_diag_unconfirmed
                                    : kind == SettingsLogic
                                            .DIAGNOSTIC_SWITCH_OFF
                                            ? R.string
                                                    .instant_diag_switch_off
                                            : R.string
                                                    .instant_diag_inactive));
            diagnostic.setTextColor(
                    getColor(R.color.on_surface_variant));
            int diagPad = Ui.dp(this, R.dimen.space_m);
            diagnostic.setPaddingRelative(diagPad, 0, diagPad,
                    Ui.dp(this, R.dimen.space_s));
            instantPanelHolder.addView(diagnostic);
        }
        DynamicTheme.applyToViewTree(this, instantPanelHolder);
    }

    private void confirmExportLogs(int instantState) {
        Sheet.showConfirm(this, R.drawable.ic_export,
                R.string.settings_export_logs,
                getString(R.string.logs_privacy_message),
                R.string.logs_export_action,
                () -> exportLogs(instantState));
    }

    private void exportLogs(int instantState) {
        AppLog.log("I", "Logs", "Log export requested");
        execute(() -> {
            try {
                StringBuilder out = new StringBuilder();
                out.append("SSAID Changer logs\n");
                out.append("Exported: ").append(AppLog.timestamp())
                        .append("\n");
                out.append(SettingsLogic.buildDiagnostics(
                        versionName(), Build.VERSION.RELEASE,
                        Build.VERSION.SDK_INT,
                        Build.MANUFACTURER + " " + Build.MODEL,
                        currentRootOk,
                        instantState, appSettings.instantApplyEnabled(),
                        currentTotal, currentFileCount,
                        appSettings.theme(), appSettings.language()));
                out.append("Root manager: ")
                        .append(currentRootManager == null
                                ? RootManager.UNKNOWN
                                : currentRootManager)
                        .append("\n");
                out.append(LogLogic.section("App events",
                        AppLog.eventsText()));
                out.append(LogLogic.section("Last crash report",
                        AppLog.crashReport()));
                String systemLogs = currentRootOk
                        ? RootShell.systemLogsDump().out : "";
                out.append(LogLogic.section(
                        "System logs (AndroidRuntime and SSAID-Changer)",
                        systemLogs));
                String fileName = LogLogic.logFileName(
                        AppLog.fileTimestamp());
                AppLog.log("I", "Logs", "Log file written: "
                        + fileName);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    ShareFiles.export(this, executor, "logs",
                            fileName, "text/plain",
                            LogLogic.sanitize(out.toString()),
                            R.string.logs_share_title);
                });
            } catch (Exception e) {
                AppLog.error("Logs", "Log export failed", e);
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        android.widget.Toast.makeText(this,
                                getString(R.string.export_failed,
                                        e.getMessage()),
                                android.widget.Toast.LENGTH_LONG)
                                .show();
                    }
                });
            }
        });
    }

    private String themeLabel(String theme) {
        if (SettingsLogic.THEME_LIGHT.equals(theme)) {
            return getString(R.string.settings_theme_light);
        }
        if (SettingsLogic.THEME_DARK.equals(theme)) {
            return getString(R.string.settings_theme_dark);
        }
        if (SettingsLogic.THEME_DYNAMIC.equals(theme)) {
            return getString(R.string.settings_theme_dynamic);
        }
        return getString(R.string.settings_theme_system);
    }

    private String languageLabel(String language) {
        if (SettingsLogic.LANGUAGE_ENGLISH.equals(language)) {
            return getString(R.string.settings_language_english);
        }
        if (SettingsLogic.LANGUAGE_ARABIC.equals(language)) {
            return getString(R.string.settings_language_arabic);
        }
        return getString(R.string.settings_language_system);
    }

    private void pickTheme() {
        Sheet.showOptions(this, R.string.settings_theme, Arrays.asList(
                new Sheet.Option(R.drawable.ic_settings,
                        getString(R.string.settings_theme_system),
                        getString(R.string.settings_theme_system_sub)),
                new Sheet.Option(R.drawable.ic_sun,
                        getString(R.string.settings_theme_light),
                        getString(R.string.settings_theme_light_sub)),
                new Sheet.Option(R.drawable.ic_theme,
                        getString(R.string.settings_theme_dark),
                        getString(R.string.settings_theme_dark_sub)),
                new Sheet.Option(R.drawable.ic_theme,
                        getString(R.string.settings_theme_dynamic),
                        getString(R.string.settings_theme_dynamic_sub))),
                SettingsLogic.indexOfTheme(appSettings.theme()),
                which -> {
                    String theme = SettingsLogic.themeAtIndex(which);
                    if (!theme.equals(appSettings.theme())) {
                        appSettings.setTheme(theme);
                        recreate();
                    }
                });
    }

    private void pickLanguage() {
        Sheet.showOptions(this, R.string.settings_language, Arrays.asList(
                new Sheet.Option(R.drawable.ic_language,
                        getString(R.string.settings_language_system),
                        getString(R.string.settings_language_system_sub)),
                new Sheet.Option(R.drawable.ic_language,
                        getString(R.string.settings_language_english), null),
                new Sheet.Option(R.drawable.ic_language,
                        getString(R.string.settings_language_arabic), null)),
                SettingsLogic.indexOfLanguage(appSettings.language()),
                which -> {
                    String language =
                            SettingsLogic.languageAtIndex(which);
                    if (!language.equals(appSettings.language())) {
                        appSettings.setLanguage(language);
                        syncSystemLocales(this, language);
                        recreate();
                    }
                });
    }

    private File backupDirFile() {
        return new File(getFilesDir(), "backups");
    }

    private File legacyBackupDirFile() {
        File external = getExternalFilesDir(null);
        return external == null ? null
                : new File(external, "backups");
    }

    private List<File> backupFiles() {
        BackupLogic.migrateBackups(legacyBackupDirFile(),
                backupDirFile());
        return BackupLogic.listBackups(backupDirFile(),
                legacyBackupDirFile());
    }

    private int backupCount(String backupDir) {
        return backupFiles().size();
    }

    private void markDataChanged() {
        dataChanged = true;
        appSettings.markDataChangedPending();
        Intent result = new Intent();
        result.putExtra(EXTRA_DATA_CHANGED, true);
        setResult(RESULT_OK, result);
    }

    private void toastLong(String message) {
        android.widget.Toast.makeText(this, message,
                android.widget.Toast.LENGTH_LONG).show();
    }

    private void showBackups() {
        if (mutatingBusy) {
            toastLong(getString(R.string.error_busy));
            return;
        }
        List<File> backups = backupFiles();
        if (backups.isEmpty()) {
            toastLong(getString(R.string.backups_empty));
            return;
        }
        DateFormat format = DateFormat.getDateTimeInstance();
        List<Sheet.Option> options = new ArrayList<>();
        for (File backup : backups) {
            int userId = BackupLogic.userIdFromName(backup.getName());
            String detail = userId >= 0
                    ? getString(R.string.backup_entry_detail,
                            format.format(new Date(
                                    backup.lastModified())),
                            BackupLogic.formatSize(backup.length()),
                            userId)
                    : getString(
                            R.string.backup_entry_detail_unknown_user,
                            format.format(new Date(
                                    backup.lastModified())),
                            BackupLogic.formatSize(backup.length()));
            options.add(new Sheet.Option(R.drawable.ic_database,
                    backup.getName(), detail));
        }
        Sheet.showOptions(this, R.string.backups_title, options, -1,
                index -> showBackupActions(backups.get(index)));
    }

    private void showBackupActions(File backup) {
        Sheet.showActions(this, R.string.backups_title,
                Arrays.asList(
                        new Sheet.Option(R.drawable.ic_restore,
                                getString(
                                        R.string.backup_action_restore),
                                backup.getName()),
                        new Sheet.Option(R.drawable.ic_export,
                                getString(
                                        R.string.backup_action_export),
                                backup.getName()),
                        new Sheet.Option(R.drawable.ic_close,
                                getString(
                                        R.string.backup_action_delete),
                                backup.getName())),
                index -> {
                    if (index == 0) {
                        pickBackup(backup);
                    } else if (index == 1) {
                        exportBackup(backup);
                    } else {
                        confirmDeleteBackup(backup);
                    }
                });
    }

    private void exportBackup(File backup) {
        execute(() -> {
            try {
                byte[] content = java.nio.file.Files.readAllBytes(
                        backup.toPath());
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        ShareFiles.exportBytes(this, executor, null,
                                backup.getName(),
                                "application/octet-stream", content,
                                R.string.backup_share_title);
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> toastLong(getString(
                        R.string.export_failed, e.getMessage())));
            }
        });
    }

    private void confirmDeleteBackup(File backup) {
        Sheet.showConfirm(this, R.drawable.ic_close,
                R.string.backup_delete_title,
                getString(R.string.backup_delete_message,
                        backup.getName()),
                R.string.backup_delete_action, true,
                () -> deleteBackup(backup));
    }

    private void deleteBackup(File backup) {
        if (!beginMutating()) {
            return;
        }
        boolean queued = execute(() -> {
            boolean deleted = BackupLogic.deleteBackup(
                    backup.getParentFile(), backup);
            AppLog.log("I", "Backup", "Delete backup "
                    + backup.getName() + ": " + deleted);
            deliverSettingsMessage(getString(deleted
                            ? R.string.backup_deleted
                            : R.string.backup_delete_failed),
                    false, () -> {
                        endMutating();
                        Ui.setSettingRowSubtitle(backupsRow,
                                getString(
                                        R.string
                                                .settings_backups_sub_count,
                                        backupFiles().size()));
                        refreshOverviewCounts(false);
                    });
        });
        if (!queued) {
            endMutating();
        }
    }

    private void pickBackup(File backup) {
        if (mutatingBusy) {
            toastLong(getString(R.string.error_busy));
            return;
        }
        int userId = BackupLogic.userIdFromName(backup.getName());
        if (userId >= 0) {
            confirmRestoreBackup(backup, userId);
            return;
        }
        execute(() -> {
            try {
                if (!RootShell.hasRoot()) {
                    throw new Exception(getString(
                            R.string.backup_root_required));
                }
                SsaidStore store = new SsaidStore(getCacheDir(),
                        backupDirFile(), legacyBackupDirFile(),
                        Process.myUid());
                store.load();
                List<Integer> users = store.loadedUserIds();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    List<Sheet.Option> options = new ArrayList<>();
                    for (int user : users) {
                        options.add(new Sheet.Option(
                                R.drawable.ic_person,
                                getString(R.string.backup_user_option,
                                        user), null));
                    }
                    Sheet.showOptions(this,
                            R.string.backup_user_unknown_title,
                            options, -1,
                            index -> confirmRestoreBackup(
                                    backup, users.get(index)));
                });
            } catch (Exception e) {
                AppLog.error("Backup", "Backup user lookup failed", e);
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        toastLong(getString(
                                R.string.backup_restore_failed,
                                e instanceof SsaidStore
                                        .ConcurrentChangeException
                                        ? getString(R.string
                                                .error_file_changed_retry)
                                        : e.getMessage()));
                    }
                });
            }
        });
    }

    private void confirmRestoreBackup(File backup, int userId) {
        Sheet.showConfirm(this, R.drawable.ic_restore,
                R.string.backup_restore_title,
                getString(R.string.backup_restore_message,
                        backup.getName(), userId),
                R.string.backup_restore_action, true,
                () -> restoreBackup(backup, userId));
    }

    private void restoreBackup(File backup, int userId) {
        if (!beginMutating()) {
            return;
        }
        AppLog.log("I", "Backup", "Restore requested: "
                + backup.getName() + " user=" + userId);
        boolean queued = execute(() -> {
            try {
                if (!RootShell.hasRoot()) {
                    throw new Exception(getString(
                            R.string.backup_root_required));
                }
                SsaidStore store = new SsaidStore(getCacheDir(),
                        backupDirFile(), legacyBackupDirFile(),
                        Process.myUid());
                store.load();
                SsaidStore.CommitResult result =
                        store.restoreBackup(backup, userId);
                String freshBackup = result.backupName;
                int cleared;
                try {
                    cleared = overrides.clearOverridesForUser(userId);
                } catch (Exception e) {
                    cleared = -1;
                    AppLog.error("Backup",
                            "Clearing overrides after restore failed",
                            e);
                }
                OverviewCounts counts = null;
                try {
                    store.load();
                    counts = countsFor(loadCurrentCatalog(store),
                            store.fileCount());
                } catch (Exception refreshError) {
                    AppLog.error("Backup",
                            "Overview refresh after restore failed",
                            refreshError);
                }
                final OverviewCounts restoredCounts = counts;
                final String warning = result.warning;
                final int clearedOverrides = cleared;
                appSettings.markDataChangedPending();
                AppLog.log("I", "Backup", "Restored user=" + userId
                        + " freshBackup=" + freshBackup
                        + " clearedOverrides=" + clearedOverrides
                        + (warning == null ? ""
                                : " warning=" + warning));
                StringBuilder message = new StringBuilder(
                        getString(R.string.backup_restore_done,
                                userId, freshBackup,
                                Math.max(0, clearedOverrides)));
                if (warning != null) {
                    message.append("\n").append(getString(
                            R.string.committed_warning, warning));
                }
                if (clearedOverrides < 0) {
                    message.append("\n").append(getString(
                            R.string
                                    .backup_overrides_clear_failed));
                }
                deliverSettingsMessage(message.toString(), true,
                        () -> {
                            endMutating();
                            markDataChanged();
                            Ui.setSettingRowSubtitle(backupsRow,
                                    getString(
                                            R.string
                                                    .settings_backups_sub_count,
                                            backupFiles().size()));
                            refreshClearOverridesRow();
                            if (restoredCounts != null) {
                                applyOverviewCounts(restoredCounts);
                            } else {
                                refreshOverviewCounts(true);
                            }
                        });
            } catch (Exception e) {
                AppLog.error("Backup", "Restore failed", e);
                deliverSettingsMessage(getString(
                                R.string.backup_restore_failed,
                                e instanceof SsaidStore
                                        .ConcurrentChangeException
                                        ? getString(R.string
                                                .error_file_changed_retry)
                                        : e.getMessage()),
                        false, this::endMutating);
            }
        });
        if (!queued) {
            endMutating();
        }
    }

    private void confirmExportOverrides() {
        List<TransferLogic.Entry> entries =
                TransferLogic.entriesFromMaps(
                        overrides.overridesSnapshot(),
                        overrides.originalsSnapshot());
        if (entries.isEmpty()) {
            toastLong(getString(R.string.overrides_export_empty));
            return;
        }
        Sheet.showConfirm(this, R.drawable.ic_export,
                R.string.overrides_export_title,
                getString(R.string.overrides_export_message,
                        entries.size()),
                R.string.overrides_export_action,
                () -> {
                    AppLog.log("I", "Transfer",
                            "Overrides export requested: "
                                    + entries.size());
                    ShareFiles.export(this, executor, null,
                            "ssaid-overrides.json",
                            "application/json",
                            TransferLogic.encode(entries),
                            R.string.overrides_share_title);
                });
    }

    private void startImportOverrides() {
        if (mutatingBusy) {
            toastLong(getString(R.string.error_busy));
            return;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/json", "text/plain",
                "application/octet-stream"});
        try {
            startActivityForResult(intent, REQUEST_IMPORT);
        } catch (Exception e) {
            toastLong(getString(R.string.overrides_import_failed,
                    e.getMessage()));
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode,
                                    Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (ShareFiles.handleResult(this, executor, requestCode,
                resultCode, data)) {
            return;
        }
        if (requestCode != REQUEST_IMPORT
                || resultCode != RESULT_OK || data == null
                || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        execute(() -> {
            try {
                String text = readImportText(uri);
                List<TransferLogic.Entry> entries =
                        TransferLogic.decode(text);
                PendingResultLogic.Result pending =
                        new PendingResultLogic.Result();
                pending.kind = PendingResultLogic.KIND_IMPORT;
                pending.importJson = TransferLogic.encode(entries);
                deliverSettingsResult(pending, null);
            } catch (Exception e) {
                AppLog.error("Transfer", "Import read failed", e);
                deliverSettingsMessage(getString(
                                R.string.overrides_import_failed,
                                e.getMessage()),
                        false, null);
            }
        });
    }

    private String readImportText(Uri uri) throws Exception {
        try (InputStream input =
                     getContentResolver().openInputStream(uri)) {
            if (input == null) {
                throw new Exception("could not open the file");
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                if (out.size() + read > MAX_IMPORT_BYTES) {
                    throw new Exception("file is too large");
                }
                out.write(buffer, 0, read);
            }
            return new String(out.toByteArray(),
                    StandardCharsets.UTF_8);
        }
    }

    private void previewImport(List<TransferLogic.Entry> entries) {
        if (mutatingBusy) {
            toastLong(getString(R.string.error_busy));
            return;
        }
        if (entries.isEmpty()) {
            importStateJson = null;
            toastLong(getString(R.string.overrides_import_empty));
            return;
        }
        Set<Integer> users = new HashSet<>();
        int withOriginal = 0;
        for (TransferLogic.Entry entry : entries) {
            users.add(entry.userId);
            if (entry.original != null) {
                withOriginal++;
            }
        }
        importStateJson = TransferLogic.encode(entries);
        android.app.Dialog dialog = Sheet.showConfirm(this,
                R.drawable.ic_restore,
                R.string.overrides_import_title,
                getString(R.string.overrides_import_message,
                        entries.size(), users.size(), withOriginal),
                R.string.overrides_import_action,
                () -> applyImport(entries));
        importShowing = true;
        dialog.setOnDismissListener(dismissed -> {
            importShowing = false;
            if (!isChangingConfigurations()) {
                importStateJson = null;
                showPendingResultIfAny();
            }
        });
    }

    private void applyImport(List<TransferLogic.Entry> entries) {
        if (!beginMutating()) {
            return;
        }
        boolean queued = execute(() -> {
            String failedPart = overrides.applyImported(entries);
            appSettings.markDataChangedPending();
            AppLog.log("I", "Transfer", "Import applied: "
                    + entries.size() + " failedPart=" + failedPart);
            deliverSettingsMessage(failedPart == null
                            ? getString(
                                    R.string.overrides_import_done,
                                    entries.size())
                            : getString(
                                    R.string
                                            .overrides_import_partial,
                                    failedPart),
                    true, () -> {
                        endMutating();
                        markDataChanged();
                        refreshClearOverridesRow();
                        refreshOverviewCounts(false);
                    });
        });
        if (!queued) {
            endMutating();
        }
    }

    private String versionName() {
        try {
            PackageInfo info = getPackageManager()
                    .getPackageInfo(getPackageName(), 0);
            return info.versionName == null ? "" : info.versionName;
        } catch (Exception ignored) {
            return "";
        }
    }

    private void shareDiagnostics(int instantState) {
        String text = SettingsLogic.buildDiagnostics(versionName(),
                Build.VERSION.RELEASE, Build.VERSION.SDK_INT,
                Build.MANUFACTURER + " " + Build.MODEL,
                currentRootOk,
                instantState, appSettings.instantApplyEnabled(),
                currentTotal, currentFileCount,
                appSettings.theme(), appSettings.language());
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TEXT, text);
        try {
            startActivity(Intent.createChooser(intent,
                    getString(R.string.diagnostics_share_title)));
        } catch (Exception ignored) {

        }
    }

    private LinearLayout developerRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dpValue(this, 64));
        int pad = Ui.dp(this, R.dimen.space_s);
        row.setPaddingRelative(pad, pad, pad, pad);
        row.setClickable(true);
        row.setFocusable(true);
        row.setBackgroundResource(R.drawable.bg_button_text);
        row.setContentDescription(
                getString(R.string.settings_developer) + ", "
                        + getString(R.string.developer_display_name)
                        + " " + getString(R.string.developer_username));
        row.addView(Ui.avatar(this, 44));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textsParams =
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textsParams.setMarginStart(Ui.dp(this, R.dimen.space_m));
        texts.setLayoutParams(textsParams);
        texts.addView(Ui.text(this, R.style.Text_BodyLarge,
                getString(R.string.settings_developer)));
        TextView sub = Ui.text(this, R.style.Text_BodySmall,
                getString(R.string.developer_display_name) + " ("
                        + getString(R.string.developer_username) + ")");
        sub.setTextDirection(View.TEXT_DIRECTION_LTR);
        sub.setLayoutParams(Ui.matchWrapTopMargin(this,
                R.dimen.space_xs));
        texts.addView(sub);
        row.addView(texts);
        row.addView(Ui.icon(this, R.drawable.ic_chevron_right, 20,
                R.color.on_surface_variant));
        row.setOnClickListener(view -> {
            Ui.haptic(view, Ui.HAPTIC_TAP);
            showDeveloper();
        });
        Ui.describeButton(row);
        for (int i = 0; i < row.getChildCount(); i++) {
            Ui.hideFromAccessibility(row.getChildAt(i));
        }
        return Ui.touchable(row);
    }

    private void showDeveloper() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        View avatar = Ui.avatar(this, 96);
        LinearLayout.LayoutParams avatarParams =
                new LinearLayout.LayoutParams(
                        Ui.dpValue(this, 96), Ui.dpValue(this, 96));
        avatarParams.gravity = Gravity.CENTER_HORIZONTAL;
        avatar.setLayoutParams(avatarParams);
        Ui.hideFromAccessibility(avatar);
        content.addView(avatar);
        TextView name = Ui.text(this, R.style.Text_TitleLarge,
                getString(R.string.developer_display_name));
        name.setGravity(Gravity.CENTER);
        name.setTextDirection(View.TEXT_DIRECTION_LTR);
        name.setLayoutParams(Ui.matchWrapTopMargin(this,
                R.dimen.space_m));
        Ui.heading(name);
        content.addView(name);
        TextView username = Ui.text(this, R.style.Text_BodyMedium,
                getString(R.string.developer_username));
        username.setGravity(Gravity.CENTER);
        username.setTextDirection(View.TEXT_DIRECTION_LTR);
        username.setTextColor(getColor(R.color.on_surface_variant));
        username.setLayoutParams(Ui.matchWrapTopMargin(this,
                R.dimen.space_xs));
        content.addView(username);
        TextView bio = Ui.text(this, R.style.Text_BodyMedium,
                getString(R.string.developer_bio));
        bio.setGravity(Gravity.CENTER);
        bio.setTextDirection(View.TEXT_DIRECTION_LTR);
        bio.setLayoutParams(Ui.matchWrapTopMargin(this,
                R.dimen.space_s));
        content.addView(bio);
        LinearLayout links = Ui.groupCard(this);
        links.addView(Ui.settingRow(this, R.drawable.ic_person,
                getString(R.string.developer_github_profile),
                getString(R.string.developer_github_profile_sub),
                Ui.icon(this, R.drawable.ic_chevron_right, 20,
                        R.color.on_surface_variant),
                view -> openUrl("https://github.com/Koshary0")));
        links.addView(Ui.divider(this));
        links.addView(Ui.settingRow(this, R.drawable.ic_link,
                getString(R.string.settings_project),
                getString(R.string.settings_project_sub),
                Ui.icon(this, R.drawable.ic_chevron_right, 20,
                        R.color.on_surface_variant),
                view -> openProjectPage()));
        links.addView(Ui.divider(this));
        links.addView(Ui.settingRow(this, R.drawable.ic_export,
                getString(R.string.developer_releases),
                getString(R.string.developer_releases_sub),
                Ui.icon(this, R.drawable.ic_chevron_right, 20,
                        R.color.on_surface_variant),
                view -> openUrl("https://github.com/Koshary0/"
                        + "SSAID-Changer/releases")));
        links.addView(Ui.divider(this));
        links.addView(Ui.settingRow(this, R.drawable.ic_warning,
                getString(R.string.developer_report_issue),
                getString(R.string.developer_report_issue_sub),
                Ui.icon(this, R.drawable.ic_chevron_right, 20,
                        R.color.on_surface_variant),
                view -> openUrl("https://github.com/Koshary0/"
                        + "SSAID-Changer/issues")));
        content.addView(links);
        Sheet.showCustom(this, R.string.settings_developer, content);
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            android.widget.Toast.makeText(this,
                    R.string.link_open_failed,
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private void openProjectPage() {
        openUrl("https://github.com/Koshary0/SSAID-Changer");
    }

    private void showHistory() {
        java.util.List<com.ssaid.changer.core.AppLibraryLogic.HistoryEntry>
                entries = appSettings.history();
        if (entries.isEmpty()) {
            android.widget.Toast.makeText(this,
                    R.string.history_empty,
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        java.text.DateFormat format =
                java.text.DateFormat.getDateTimeInstance();
        java.util.List<Sheet.Option> options = new java.util.ArrayList<>();
        for (com.ssaid.changer.core.AppLibraryLogic.HistoryEntry entry
                : entries) {
            String title = entry.label.isEmpty()
                    ? entry.packageName : entry.label;
            String detail = getString(R.string.history_entry,
                    entry.oldId, entry.newId)
                    + (entry.userId != 0
                            ? " - " + getString(R.string.note_other_user,
                                    entry.userId)
                            : "")
                    + " - "
                    + format.format(new java.util.Date(entry.timeMillis))
                    + (entry.restore
                            ? " - " + getString(R.string.history_restored)
                            : "");
            options.add(new Sheet.Option(R.drawable.ic_history, title,
                    detail));
        }
        options.add(new Sheet.Option(R.drawable.ic_export,
                getString(R.string.history_export), null));
        options.add(new Sheet.Option(R.drawable.ic_close,
                getString(R.string.history_clear), null));
        Sheet.showOptions(this, R.string.settings_history,
                options, -1, index -> {
                    if (index == entries.size()) {
                        confirmExportHistory(entries);
                        return;
                    }
                    if (index == entries.size() + 1) {
                        confirmClearHistory();
                        return;
                    }
                    com.ssaid.changer.core.AppLibraryLogic.HistoryEntry
                            entry = entries.get(index);
                    android.content.ClipboardManager clipboard =
                            (android.content.ClipboardManager)
                                    getSystemService(CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(
                                android.content.ClipData.newPlainText(
                                        "Android ID", entry.newId));
                    }
                    android.widget.Toast.makeText(this,
                            R.string.copied,
                            android.widget.Toast.LENGTH_SHORT).show();
                });
    }

    private void confirmExportHistory(
            java.util.List<com.ssaid.changer.core.AppLibraryLogic
                    .HistoryEntry> entries) {
        Sheet.showConfirm(this, R.drawable.ic_export,
                R.string.history_export_title,
                getString(R.string.history_export_message,
                        entries.size()),
                R.string.history_export_action,
                () -> {
                    AppLog.log("I", "History",
                            "History export requested: "
                                    + entries.size());
                    ShareFiles.export(this, executor, null,
                            "ssaid-history.csv", "text/csv",
                            com.ssaid.changer.core.AppLibraryLogic
                                    .buildHistoryExport(entries),
                            R.string.history_share_title);
                });
    }

    private void refreshHistoryRows() {
        int count = appSettings.history().size();
        Ui.setSettingRowSubtitle(historyRow, getString(
                R.string.settings_history_sub, count));
        Ui.setSettingRowSubtitle(clearHistoryRow, getString(
                R.string.settings_clear_history_sub, count));
    }

    private void confirmClearOverrides() {
        if (mutatingBusy) {
            toastLong(getString(R.string.error_busy));
            return;
        }
        int count = overrides.overrideCount();
        if (count == 0) {
            toastLong(getString(R.string.overrides_none));
            return;
        }
        Sheet.showConfirm(this, R.drawable.ic_close,
                R.string.clear_overrides_title,
                getString(R.string.clear_overrides_message, count),
                R.string.clear_overrides_action, true,
                this::clearOverrides);
    }

    private void clearOverrides() {
        if (!beginMutating()) {
            return;
        }
        boolean queued = execute(() -> {
            int cleared = overrides.clearAllOverrides();
            if (cleared >= 0) {
                appSettings.markDataChangedPending();
            }
            AppLog.log("I", "Overrides",
                    "Cleared all overrides: " + cleared);
            deliverSettingsMessage(cleared < 0
                            ? getString(
                                    R.string.overrides_clear_failed)
                            : getString(R.string.overrides_cleared,
                                    cleared),
                    cleared >= 0, () -> {
                        endMutating();
                        if (cleared >= 0) {
                            markDataChanged();
                            refreshClearOverridesRow();
                            refreshOverviewCounts(false);
                        }
                    });
        });
        if (!queued) {
            endMutating();
        }
    }

    private void confirmClearHistory() {
        int count = appSettings.history().size();
        if (count == 0) {
            toastLong(getString(R.string.history_empty));
            return;
        }
        Sheet.showConfirm(this, R.drawable.ic_close,
                R.string.clear_history_title,
                getString(R.string.clear_history_message, count),
                R.string.clear_history_action, true, () -> {
                    appSettings.clearHistory();
                    AppLog.log("I", "History",
                            "Change history cleared: " + count);
                    refreshHistoryRows();
                    refreshOverviewCounts(false);
                    toastLong(getString(R.string.history_cleared));
                });
    }

    private void openHelp(int topic) {
        Intent intent = new Intent(this, HelpActivity.class);
        intent.putExtra(HelpActivity.EXTRA_TOPIC, topic);
        startActivity(intent);
    }
}
