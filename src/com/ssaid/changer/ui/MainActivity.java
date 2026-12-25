package com.ssaid.changer.ui;

import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.ssaid.changer.R;
import com.ssaid.changer.core.AppCatalog;
import com.ssaid.changer.core.BatchLogic;
import com.ssaid.changer.core.ExportLogic;
import com.ssaid.changer.core.PendingResultLogic;
import com.ssaid.changer.core.OverrideKeys;
import com.ssaid.changer.core.AppLog;
import com.ssaid.changer.core.AppEntry;
import com.ssaid.changer.core.AppLibraryLogic;
import com.ssaid.changer.core.BackupLogic;
import com.ssaid.changer.core.HookStatus;
import com.ssaid.changer.core.SettingsLogic;
import com.ssaid.changer.core.Overrides;
import com.ssaid.changer.core.RootManager;
import com.ssaid.changer.core.RootShell;
import com.ssaid.changer.core.SsaidIds;
import com.ssaid.changer.core.SsaidStore;

import java.io.File;
import java.security.MessageDigest;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.TreeSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

public final class MainActivity extends BaseActivity {
    private static final String STATE_QUERY = "query";
    private static final String STATE_FILTER = "filter_v2";
    private static final String STATE_SORT = "sort";
    private static final String STATE_LIST = "list";
    private static final String STATE_PENDING_SETTINGS =
            "pending_settings";
    private static final String STATE_EDITOR = "editor_state";
    private static final String STATE_BATCH = "batch_state";
    private static final String STATE_RESULT = "result_state";
    static final String EXTRA_DESTINATION = "destination";
    static final String DESTINATION_SETTINGS = "settings";
    static final String DESTINATION_HELP = "help";
    private static final int REQUEST_SETTINGS = 41;

    private static final int PER_USER_RANGE = 100000;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final ExecutorService loadPool =
            Executors.newFixedThreadPool(4, runnable -> {
                Thread thread = new Thread(runnable, "app-load");
                thread.setDaemon(true);
                return thread;
            });
    private final ExecutorService labelPool =
            Executors.newFixedThreadPool(4, runnable -> {
                Thread thread = new Thread(runnable, "app-labels");
                thread.setDaemon(true);
                return thread;
            });
    private static final Map<String, ArchiveData> ARCHIVE_CACHE =
            new ConcurrentHashMap<>();
    private static final Map<String, String> LABEL_CACHE =
            new ConcurrentHashMap<>();
    private static final java.util.concurrent.atomic.AtomicBoolean
            METADATA_CACHE_DIRTY =
                    new java.util.concurrent.atomic.AtomicBoolean();
    private static boolean metadataCacheLoaded;
    private volatile long managerMs;
    private File metadataCacheFile;
    private final List<AppEntry> allApps = new ArrayList<>();
    private final List<AppEntry> shownApps = new ArrayList<>();

    private SsaidStore store;
    private Overrides overrides;
    private AppListAdapter adapter;
    private TextView overviewSummary;
    private LinearLayout overviewStrip;
    private volatile String rootManagerName = RootManager.UNKNOWN;
    private String loadWarning;
    private String loadError;
    private LinearLayout emptyView;
    private TextView emptyTitle;
    private TextView emptyBody;
    private LinearLayout skeletonView;
    private android.animation.ObjectAnimator skeletonAnimator;
    private ProgressBar progress;
    private EditText searchField;
    private ImageButton clearSearchButton;
    private final java.util.List<FrameLayout> filterChips =
            new ArrayList<>();
    private int filterMode;
    private volatile boolean hookConfirmed;
    private boolean sortByStatus;
    private volatile boolean rootOk;
    private boolean storeLoaded;
    private boolean hasLoadedOnce;
    private boolean pendingOpenSettings;
    private android.os.Parcelable pendingListState;
    private int withEntryCount;
    private int favoritesCount;
    private int loadGeneration;
    private File backupDir;
    private File legacyBackupDir;
    private TextView instantChipLabel;
    private LinearLayout instantChip;
    private View instantChipDot;
    private android.widget.ImageView instantChipIcon;
    private android.widget.ImageView instantChipChevron;
    private java.util.Set<String> favorites =
            new java.util.LinkedHashSet<>();
    private ListView listView;
    private ImageButton settingsButton;
    private ImageButton refreshButton;
    private ImageButton overflowButton;
    private boolean mutatingBusy;
    private PendingResultLogic.EditorState editorState;
    private PendingResultLogic.BatchState batchState;
    private String currentResultEncoded;
    private boolean editorShowing;
    private boolean batchShowing;
    private boolean resultShowing;
    private boolean loadInFlight;
    private boolean loadAgain;
    private boolean resumed;
    private final PendingResults.Listener pendingListener =
            owner -> runOnUiThread(this::showPendingResultIfAny);

    public boolean isInstantApplyModuleActive() {
        return false;
    }

    private int instantState() {
        return SettingsLogic.classifyInstantApply(
                isInstantApplyModuleActive(), hookConfirmed);
    }

    private boolean instantApplyEffective() {
        return appSettings.instantApplyEnabled()
                && instantState() == SettingsLogic.INSTANT_CONFIRMED;
    }

    private <T> Future<T> submitLoad(Callable<T> task) {
        try {
            return loadPool.submit(task);
        } catch (RejectedExecutionException rejected) {
            return null;
        }
    }

    private <T> Future<T> submitLabel(Callable<T> task) {
        try {
            return labelPool.submit(task);
        } catch (RejectedExecutionException rejected) {
            return null;
        }
    }

    private boolean execute(Runnable task) {
        try {
            executor.execute(task);
            return true;
        } catch (RejectedExecutionException rejected) {
            AppLog.error("Executor", "Task rejected", rejected);
            if (!isFinishing() && !isDestroyed()) {
                toast(getString(R.string.error_busy));
            }
            return false;
        }
    }

    private boolean beginMutating() {
        if (mutatingBusy) {
            toast(getString(R.string.error_busy));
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
        if (settingsButton != null) {
            settingsButton.setEnabled(enabled);
        }
        if (refreshButton != null) {
            refreshButton.setEnabled(enabled);
        }
        if (overflowButton != null) {
            overflowButton.setEnabled(enabled);
        }
        if (instantChip != null) {
            instantChip.setEnabled(enabled);
        }
        if (listView != null) {
            listView.setEnabled(enabled);
        }
    }

    private void refreshHookStatus() {
        boolean moduleLoaded = isInstantApplyModuleActive();
        if (!moduleLoaded) {
            hookConfirmed = false;
            AppLog.log("I", "InstantApply",
                    "Evidence: moduleLoaded=false"
                            + ", hookConfirmed=false"
                            + ", state=" + SettingsLogic.instantStatusName(
                                    instantState())
                            + ", enabled="
                            + appSettings.instantApplyEnabled());
            updateInstantChip();
            return;
        }
        submitLoad(() -> {
            String signalState = HookStatus.hookSignalState();
            boolean confirmed = "confirmed".equals(signalState);
            AppLog.log("I", "InstantApply",
                    "Evidence: moduleLoaded=true"
                            + ", hookConfirmed=" + confirmed
                            + ", signal=" + signalState
                            + ", state=" + SettingsLogic.instantStatusName(
                                    SettingsLogic.classifyInstantApply(
                                            true, confirmed))
                            + ", enabled="
                            + appSettings.instantApplyEnabled());
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                hookConfirmed = confirmed;
                updateInstantChip();
            });
            return null;
        });
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        backupDir = new File(getFilesDir(), "backups");
        File external = getExternalFilesDir(null);
        legacyBackupDir = external == null ? null
                : new File(external, "backups");
        BackupLogic.MigrationResult migration =
                BackupLogic.migrateBackups(legacyBackupDir, backupDir);
        if (migration.migrated > 0 || migration.retained > 0) {
            AppLog.log("I", "Backup", "Migration migrated="
                    + migration.migrated + " retained="
                    + migration.retainedNames);
        }
        store = new SsaidStore(getCacheDir(), backupDir,
                legacyBackupDir, Process.myUid());
        metadataCacheFile = new File(getFilesDir(),
                "metadata-cache.tsv");
        overrides = new Overrides(this);

        if (ExportLogic.deletePendingOnFreshCreate(
                savedInstanceState != null)) {
            ShareFiles.cleanupOrphanPending(this);
        }
        PendingResults.register("main", pendingListener);
        sortByStatus = appSettings.sortByStatus();
        View layout = buildLayout();
        setContentView(layout);
        applySystemBarInsets(layout);
        if (savedInstanceState != null) {
            filterMode = SettingsLogic.normalizeFilterMode(
                    savedInstanceState.getInt(STATE_FILTER, 0));
            sortByStatus = savedInstanceState.getBoolean(STATE_SORT,
                    sortByStatus);
            pendingOpenSettings = savedInstanceState.getBoolean(
                    STATE_PENDING_SETTINGS, false);
            searchField.setText(savedInstanceState.getString(STATE_QUERY, ""));
            pendingListState =
                    savedInstanceState.getParcelable(STATE_LIST);
            editorState = PendingResultLogic.decodeEditor(
                    savedInstanceState.getString(STATE_EDITOR));
            batchState = PendingResultLogic.decodeBatch(
                    savedInstanceState.getString(STATE_BATCH));
            currentResultEncoded =
                    savedInstanceState.getString(STATE_RESULT);
            updateChips();
        }
        load();
        if (savedInstanceState == null) {
            handleDestination(getIntent());
        } else if (getIntent() != null) {
            getIntent().removeExtra(EXTRA_DESTINATION);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleDestination(intent);
    }

    private void handleDestination(Intent intent) {
        if (intent == null) {
            return;
        }
        String destination =
                intent.getStringExtra(EXTRA_DESTINATION);
        intent.removeExtra(EXTRA_DESTINATION);
        if (DESTINATION_SETTINGS.equals(destination)) {
            openSettings();
        } else if (DESTINATION_HELP.equals(destination)) {
            showHelp();
        }
    }

    @Override
    protected void onActivityResult(int requestCode,
                                    int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (ShareFiles.handleResult(this, executor, requestCode,
                resultCode, data)) {
            return;
        }
        if (requestCode == REQUEST_SETTINGS
                && resultCode == RESULT_OK && data != null
                && data.getBooleanExtra(
                        SettingsActivity.EXTRA_DATA_CHANGED, false)) {
            appSettings.consumeDataChangedPending();
            load();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_QUERY, searchField.getText().toString());
        outState.putInt(STATE_FILTER, filterMode);
        outState.putBoolean(STATE_SORT, sortByStatus);
        outState.putBoolean(STATE_PENDING_SETTINGS,
                pendingOpenSettings);
        outState.putParcelable(STATE_LIST, listView.onSaveInstanceState());
        if (editorState != null) {
            outState.putString(STATE_EDITOR,
                    PendingResultLogic.encodeEditor(editorState));
        }
        if (batchState != null) {
            outState.putString(STATE_BATCH,
                    PendingResultLogic.encodeBatch(batchState));
        }
        if (currentResultEncoded != null) {
            outState.putString(STATE_RESULT, currentResultEncoded);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (hasLoadedOnce
                && appSettings.consumeDataChangedPending()) {
            load();
        }
        favorites = appSettings.favorites();
        recount();
        if (adapter != null) {
            adapter.setFavorites(favorites);
            adapter.notifyDataSetChanged();
        }
        refreshHookStatus();
        maybeRestoreSheet();
    }

    @Override
    protected void onPause() {
        resumed = false;
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        PendingResults.unregister("main", pendingListener);
        if (ExportLogic.deletePendingOnDestroy(isFinishing(),
                isChangingConfigurations())) {
            ShareFiles.cleanupOrphanPending(this);
        }
        if (skeletonAnimator != null) {
            skeletonAnimator.cancel();
            skeletonAnimator = null;
        }
        executor.shutdown();
        loadPool.shutdown();
        labelPool.shutdown();
        super.onDestroy();
    }

    private View buildLayout() {
        int pad = Ui.dp(this, R.dimen.screen_padding);
        int gap = Ui.dp(this, R.dimen.space_s);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, Ui.dp(this, R.dimen.space_m), pad, 0);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout mark = new FrameLayout(this);
        int markSize = Ui.dp(this, R.dimen.mark_size);
        mark.setLayoutParams(new LinearLayout.LayoutParams(markSize, markSize));
        mark.setBackgroundResource(R.drawable.bg_mark_container);
        ImageView markIcon = Ui.icon(this, R.drawable.ic_shield, 22,
                R.color.on_accent_solid);
        FrameLayout.LayoutParams markIconParams =
                new FrameLayout.LayoutParams(Ui.dpValue(this, 22),
                        Ui.dpValue(this, 22));
        markIconParams.gravity = Gravity.CENTER;
        mark.addView(markIcon, markIconParams);
        Ui.hideFromAccessibility(mark);
        header.addView(mark);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titlesParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titlesParams.setMarginStart(Ui.dp(this, R.dimen.space_m));
        titles.setLayoutParams(titlesParams);
        TextView title = Ui.text(this, R.style.Text_TitleLarge,
                getString(R.string.app_title));
        Ui.heading(title);
        titles.addView(title);
        header.addView(titles);
        settingsButton = Ui.iconButton(this, R.drawable.ic_settings,
                R.string.action_settings, R.color.on_surface_variant,
                view -> openSettings());
        header.addView(settingsButton);
        refreshButton = Ui.iconButton(this, R.drawable.ic_refresh,
                R.string.action_refresh, R.color.on_surface_variant,
                view -> load());
        header.addView(refreshButton);
        overflowButton = Ui.iconButton(this, R.drawable.ic_more,
                R.string.action_more, R.color.on_surface_variant, null);
        overflowButton.setOnClickListener(
                view -> showOverflowMenu(view));
        header.addView(overflowButton);
        root.addView(header);

        progress = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setContentDescription(
                getString(R.string.status_loading));
        progress.setAccessibilityLiveRegion(
                View.ACCESSIBILITY_LIVE_REGION_POLITE);
        progress.setVisibility(View.GONE);
        LinearLayout.LayoutParams progressParams = Ui.matchWrap();
        progressParams.topMargin = Ui.dp(this, R.dimen.space_xs);
        progress.setLayoutParams(progressParams);
        root.addView(progress);

        instantChip = new LinearLayout(this);
        instantChip.setOrientation(LinearLayout.HORIZONTAL);
        instantChip.setGravity(Gravity.CENTER_VERTICAL);
        instantChip.setClickable(true);
        instantChip.setFocusable(true);
        instantChip.setContentDescription(
                getString(R.string.instant_chip_description));
        instantChip.setMinimumHeight(
                Ui.dp(this, R.dimen.touch_target));
        int chipPad = Ui.dp(this, R.dimen.space_m);
        instantChip.setPaddingRelative(chipPad, 0, chipPad, 0);
        LinearLayout.LayoutParams chipParams = Ui.matchWrapTopMargin(
                this, R.dimen.space_m);
        instantChip.setLayoutParams(chipParams);
        instantChipDot = new View(this);
        int dotSize = Ui.dpValue(this, 10);
        LinearLayout.LayoutParams dotParams =
                new LinearLayout.LayoutParams(dotSize, dotSize);
        dotParams.setMarginEnd(Ui.dp(this, R.dimen.space_s));
        instantChipDot.setLayoutParams(dotParams);
        instantChip.addView(instantChipDot);
        instantChipIcon = Ui.icon(this, R.drawable.ic_bolt, 18,
                R.color.primary);
        instantChip.addView(instantChipIcon);
        instantChipLabel = Ui.text(this, R.style.Text_LabelLarge, "");
        LinearLayout.LayoutParams chipLabelParams =
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        chipLabelParams.setMarginStart(Ui.dp(this, R.dimen.space_s));
        instantChipLabel.setLayoutParams(chipLabelParams);
        instantChip.addView(instantChipLabel);
        instantChipChevron = Ui.icon(this,
                R.drawable.ic_chevron_right, 18,
                R.color.on_surface_variant);
        instantChip.addView(instantChipChevron);
        instantChip.setOnClickListener(view -> openSettings());
        Ui.describeButton(instantChip);
        Ui.hideFromAccessibility(instantChipDot);
        Ui.hideFromAccessibility(instantChipIcon);
        Ui.hideFromAccessibility(instantChipLabel);
        Ui.hideFromAccessibility(instantChipChevron);
        root.addView(instantChip);
        updateInstantChip();
        root.addView(buildOverviewStrip());

        LinearLayout searchBar = new LinearLayout(this);
        searchBar.setOrientation(LinearLayout.HORIZONTAL);
        searchBar.setGravity(Gravity.CENTER_VERTICAL);
        searchBar.setBackgroundResource(R.drawable.bg_search);
        searchBar.setPaddingRelative(Ui.dp(this, R.dimen.space_m), 0,
                Ui.dp(this, R.dimen.space_xs), 0);
        searchBar.setLayoutParams(
                Ui.matchWrapTopMargin(this, R.dimen.space_m));
        searchBar.addView(Ui.icon(this, R.drawable.ic_search, 22,
                R.color.on_surface_variant));
        searchField = new EditText(this);
        searchField.setHint(R.string.search_hint);
        searchField.setContentDescription(
                getString(R.string.search_description));
        searchField.setSingleLine(true);
        searchField.setTextAppearance(R.style.Text_BodyLarge);
        searchField.setTextColor(getColor(R.color.on_surface));
        searchField.setHintTextColor(getColor(R.color.on_surface_variant));
        searchField.setBackground(null);
        searchField.setMinHeight(Ui.dp(this, R.dimen.search_height));
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        searchParams.setMarginStart(gap);
        searchField.setLayoutParams(searchParams);
        searchBar.addView(searchField);
        clearSearchButton = Ui.iconButton(this, R.drawable.ic_close,
                R.string.action_clear_search, R.color.on_surface_variant,
                view -> searchField.setText(""));
        clearSearchButton.setVisibility(View.GONE);
        searchBar.addView(clearSearchButton);
        searchField.addTextChangedListener(new TextWatcher() {
            @Override
            public void afterTextChanged(Editable text) {
                clearSearchButton.setVisibility(text.length() > 0
                        ? View.VISIBLE : View.GONE);
                filter(text.toString());
            }

            @Override
            public void beforeTextChanged(CharSequence s, int a, int b,
                                          int c) {}

            @Override
            public void onTextChanged(CharSequence s, int a, int b,
                                      int c) {}
        });
        root.addView(searchBar);

        LinearLayout chipsRow = new LinearLayout(this);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        int[] chipLabels = {
                R.string.filter_all, R.string.filter_with_id,
                R.string.filter_no_id, R.string.filter_favorites,
        };
        for (int i = 0; i < chipLabels.length; i++) {
            final int mode = i;
            FrameLayout chip = Ui.chip(this, getString(chipLabels[i]),
                    mode == filterMode, view -> {
                        Ui.haptic(view, Ui.HAPTIC_TAP);
                        filterMode = mode;
                        AppLog.log("I", "Filter",
                                "Filter selected: " + mode);
                        updateChips();
                        filter(searchField.getText().toString());
                    });
            filterChips.add(chip);
            chipsRow.addView(chip);
        }
        chipsRow.setLayoutParams(Ui.matchWrap());
        root.addView(chipsRow);

        FrameLayout content = new FrameLayout(this);
        content.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        ListView list = new ListView(this);
        listView = list;
        list.setDivider(new android.graphics.drawable.ColorDrawable(
                getColor(R.color.outline_variant)));
        list.setDividerHeight(1);
        list.setCacheColorHint(0);
        list.setSelector(R.drawable.bg_list_row);
        adapter = new AppListAdapter(this, shownApps);
        favorites = appSettings.favorites();
        adapter.setFavorites(favorites);
        adapter.setFavoriteListener(app -> toggleFavorite(app, list));
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (mutatingBusy) {
                toast(getString(R.string.error_busy));
                return;
            }
            AppEntry app = shownApps.get(position);
            if (!rootOk) {
                toast(getString(R.string.error_root_unavailable));
                return;
            }
            if (!storeLoaded) {
                toast(getString(R.string.error_save_blocked));
                return;
            }
            if (!app.canSave()) {
                toast(getString(R.string.error_unknown_uid));
                return;
            }
            openEditor(app, null);
        });
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            if (mutatingBusy) {
                toast(getString(R.string.error_busy));
                return true;
            }
            toggleFavorite(shownApps.get(position), view);
            return true;
        });
        content.addView(list, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        skeletonView = buildSkeleton();
        Ui.hideFromAccessibility(skeletonView);
        content.addView(skeletonView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        emptyView = buildEmptyState();
        emptyView.setVisibility(View.GONE);
        content.addView(emptyView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(content);
        return root;
    }

    private View buildOverviewStrip() {
        LinearLayout strip = new LinearLayout(this);
        overviewStrip = strip;
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setBackgroundResource(R.drawable.bg_card);
        strip.setClickable(true);
        strip.setFocusable(true);
        strip.setContentDescription(
                getString(R.string.overview_title));
        strip.setMinimumHeight(Ui.dp(this, R.dimen.touch_target));
        int pad = Ui.dp(this, R.dimen.space_m);
        strip.setPaddingRelative(pad, Ui.dp(this, R.dimen.space_s),
                pad, Ui.dp(this, R.dimen.space_s));
        strip.setLayoutParams(Ui.matchWrapTopMargin(this,
                R.dimen.space_s));
        strip.addView(Ui.icon(this, R.drawable.ic_info, 20,
                R.color.primary));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textsParams =
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textsParams.setMarginStart(Ui.dp(this, R.dimen.space_s));
        texts.setLayoutParams(textsParams);
        texts.addView(Ui.text(this, R.style.Text_LabelLarge,
                getString(R.string.overview_title)));
        overviewSummary = Ui.text(this, R.style.Text_BodySmall,
                getString(R.string.status_loading));
        overviewSummary.setTextColor(
                getColor(R.color.on_surface_variant));
        texts.addView(overviewSummary);
        strip.addView(texts);
        strip.addView(Ui.icon(this, R.drawable.ic_chevron_right, 20,
                R.color.on_surface_variant));
        strip.setOnClickListener(view -> {
            Ui.haptic(view, Ui.HAPTIC_TAP);
            showOverview();
        });
        Ui.describeButton(strip);
        for (int i = 0; i < strip.getChildCount(); i++) {
            Ui.hideFromAccessibility(strip.getChildAt(i));
        }
        Ui.touchable(strip);
        return strip;
    }

    private String errorMessage(Exception error) {
        return error instanceof SsaidStore.ConcurrentChangeException
                ? getString(R.string.error_file_changed_retry)
                : String.valueOf(error.getMessage());
    }


    private AppEntry findApp(int userId, String packageName) {
        for (AppEntry app : allApps) {
            if (app.userId == userId
                    && app.packageName.equals(packageName)) {
                return app;
            }
        }
        return null;
    }

    private void openEditor(AppEntry app,
                            PendingResultLogic.EditorState restored) {
        editorState = new PendingResultLogic.EditorState();
        editorState.userId = app.userId;
        editorState.packageName = app.packageName;
        editorState.typedId = restored != null
                ? restored.typedId
                : app.ssaid == null ? "" : app.ssaid;
        editorState.clearData = restored != null
                ? restored.clearData : appSettings.clearDataDefault();
        editorState.forceStop = restored != null
                ? restored.forceStop : appSettings.forceStopDefault();
        editorShowing = true;
        EditorDialog.show(this, app,
                overrides.original(app.userId, app.packageName),
                instantApplyEffective(),
                appSettings.clearDataDefault(),
                appSettings.forceStopDefault(), takenIds(app),
                this::apply,
                restored == null ? null : restored.typedId,
                restored == null ? null : restored.clearData,
                restored == null ? null : restored.forceStop,
                new EditorDialog.StateListener() {
                    @Override
                    public void onState(String typedId,
                                        boolean clearData,
                                        boolean forceStop) {
                        if (editorState != null) {
                            editorState.typedId = typedId;
                            editorState.clearData = clearData;
                            editorState.forceStop = forceStop;
                        }
                    }

                    @Override
                    public void onDismissed() {
                        editorShowing = false;
                        if (!isChangingConfigurations()) {
                            editorState = null;
                            showPendingResultIfAny();
                        }
                    }
                });
    }

    private void maybeRestoreSheet() {
        if (!hasLoadedOnce || !resumed || resultShowing
                || editorShowing || batchShowing || isFinishing()
                || isDestroyed()) {
            return;
        }
        if (currentResultEncoded != null) {
            showPendingResultIfAny();
            return;
        }
        if (editorState != null) {
            PendingResultLogic.EditorState restored = editorState;
            AppEntry app = findApp(restored.userId,
                    restored.packageName);
            if (app != null && rootOk && storeLoaded
                    && app.canSave()) {
                openEditor(app, restored);
            } else {
                editorState = null;
                showPendingResultIfAny();
            }
            return;
        }
        if (batchState != null) {
            PendingResultLogic.BatchState restored = batchState;
            if (!rootOk || !storeLoaded) {
                batchState = null;
                showPendingResultIfAny();
                return;
            }
            if (restored.preview) {
                List<AppEntry> chosen = new ArrayList<>();
                for (String key : restored.selectedKeys) {
                    int cut = key.indexOf('|');
                    if (cut <= 0) {
                        continue;
                    }
                    try {
                        AppEntry app = findApp(Integer.parseInt(
                                key.substring(0, cut)),
                                key.substring(cut + 1));
                        if (app != null && app.canSave()
                                && !chosen.contains(app)) {
                            chosen.add(app);
                        }
                    } catch (NumberFormatException ignored) {

                    }
                }
                if (chosen.isEmpty()) {
                    batchState = null;
                    showPendingResultIfAny();
                } else {
                    showBatchPreview(chosen, restored.previewIds);
                }
            } else {
                showBatchSelection(restored);
            }
            return;
        }
        showPendingResultIfAny();
    }

    private void showPendingResultIfAny() {
        if (!resumed || resultShowing || editorShowing
                || batchShowing || isFinishing() || isDestroyed()) {
            return;
        }
        String encoded = currentResultEncoded != null
                ? currentResultEncoded
                : PendingResults.read(this, "main");
        if (encoded == null) {
            return;
        }
        PendingResultLogic.Result result =
                PendingResultLogic.decode(encoded);
        if (result == null) {
            currentResultEncoded = null;
            PendingResults.clearIfMatches(this, "main", encoded);
            return;
        }
        if (PendingResultLogic.KIND_MESSAGE.equals(result.kind)) {
            currentResultEncoded = null;
            PendingResults.clearIfMatches(this, "main", encoded);
            toast(result.message);
            maybeRestoreSheet();
            return;
        }
        if (!hasLoadedOnce) {
            currentResultEncoded = encoded;
            return;
        }
        showResultData(result, encoded);
    }

    private void showResultData(PendingResultLogic.Result result,
                                String encoded) {
        if (resultShowing) {
            return;
        }
        resultShowing = true;
        currentResultEncoded = encoded;
        List<String[]> rows;
        Runnable undo;
        int titleRes;
        if (PendingResultLogic.KIND_BATCH.equals(result.kind)) {
            titleRes = R.string.batch_result_title;
            rows = batchResultRows(result);
            undo = batchUndo(result);
        } else {
            titleRes = result.restore
                    ? R.string.result_restored_title
                    : R.string.result_saved_title;
            rows = new ArrayList<>(Arrays.asList(
                    new String[]{getString(
                            R.string.result_label_ssaid),
                            result.newId},
                    new String[]{getString(
                            R.string.result_label_instant),
                            getString("failed".equals(
                                            result.instantKind)
                                    ? R.string.result_instant_failed
                                    : "on".equals(result.instantKind)
                                            ? R.string
                                                    .result_instant_on
                                            : "unconfirmed".equals(
                                                    result.instantKind)
                                                    ? R.string
                                                            .result_instant_unconfirmed
                                                    : R.string
                                                            .result_instant_off)},
                    new String[]{getString(
                            R.string.result_label_cleared),
                            getString(result.cleared
                                    ? R.string.result_cleared_yes
                                    : R.string.result_cleared_no)},
                    new String[]{getString(
                            R.string.result_label_backup),
                            result.backup == null ? ""
                                    : result.backup}));
            if (result.warning != null) {
                rows.add(new String[]{getString(
                        R.string.result_label_warning),
                        getString(R.string.committed_warning,
                                result.warning)});
            }
            undo = result.previousId != null
                    && !result.previousId.equals(result.newId)
                    ? () -> {
                        AppEntry app = findApp(result.userId,
                                result.packageName);
                        if (app == null || !app.canSave()) {
                            toast(getString(
                                    R.string.error_save_blocked));
                            return;
                        }
                        apply(app, result.previousId, false, false,
                                !result.restore);
                    } : null;
        }
        Sheet.showResult(this, titleRes, rows, undo, () -> {
            resultShowing = false;
            currentResultEncoded = null;
            if (!isChangingConfigurations()) {
                PendingResults.clearIfMatches(this, "main", encoded);
                maybeRestoreSheet();
            }
        });
    }

    private List<String[]> batchResultRows(
            PendingResultLogic.Result result) {
        int total = 0;
        int done = 0;
        List<String[]> rows = new ArrayList<>();
        List<String[]> backups = new ArrayList<>();
        java.util.Set<String> seenBackups =
                new java.util.LinkedHashSet<>();
        for (PendingResultLogic.Outcome outcome : result.outcomes) {
            for (PendingResultLogic.Member member
                    : outcome.members) {
                total++;
                if (outcome.success) {
                    done++;
                }
                rows.add(new String[]{member.label == null
                                ? member.packageName : member.label,
                        outcome.success
                                ? outcome.newId == null
                                        ? getString(R.string
                                                .batch_status_removed)
                                        : getString(member.canSave
                                                ? R.string
                                                        .batch_status_done
                                                : R.string
                                                        .batch_status_shared,
                                                outcome.newId)
                                : getString(
                                        R.string.batch_status_failed,
                                        String.valueOf(
                                                outcome.error))});
            }
            if (outcome.backup != null
                    && seenBackups.add(outcome.backup)) {
                backups.add(new String[]{getString(
                        R.string.batch_backup_label,
                        outcome.groupUserId), outcome.backup});
            }
        }
        rows.add(0, new String[]{getString(
                R.string.batch_result_summary, done, total), ""});
        java.util.Set<String> seenWarnings =
                new java.util.LinkedHashSet<>();
        for (PendingResultLogic.Outcome outcome : result.outcomes) {
            if (outcome.warning != null
                    && seenWarnings.add(outcome.warning)) {
                rows.add(new String[]{getString(
                        R.string.result_label_warning),
                        getString(R.string.committed_warning,
                                outcome.warning)});
            }
        }
        if (!result.overridesOk) {
            rows.add(new String[]{
                    getString(R.string.batch_instant_failed), ""});
        }
        rows.addAll(backups);
        if (!result.restore && batchUndoable(result)) {
            rows.add(new String[]{
                    getString(R.string.batch_undo_note), ""});
        }
        return rows;
    }

    private boolean batchUndoable(
            PendingResultLogic.Result result) {
        if (result.restore) {
            return false;
        }
        for (PendingResultLogic.Outcome outcome : result.outcomes) {
            if (outcome.success && outcome.newId != null
                    && !outcome.newId.equals(outcome.previousId)) {
                return true;
            }
        }
        return false;
    }

    private Runnable batchUndo(PendingResultLogic.Result result) {
        if (!batchUndoable(result)) {
            return null;
        }
        return () -> {
            BatchLogic.Plan undoPlan = new BatchLogic.Plan();
            for (PendingResultLogic.Outcome outcome
                    : result.outcomes) {
                if (!outcome.success || outcome.newId == null
                        || outcome.newId.equals(
                                outcome.previousId)) {
                    continue;
                }
                BatchLogic.Group group = new BatchLogic.Group(
                        outcome.groupUserId);
                for (PendingResultLogic.Member member
                        : outcome.members) {
                    AppEntry app = findApp(member.userId,
                            member.packageName);
                    if (app != null && !group.members.contains(app)) {
                        group.members.add(app);
                    }
                }
                for (String key : outcome.selectedKeys) {
                    int cut = key.indexOf('|');
                    if (cut <= 0) {
                        continue;
                    }
                    try {
                        AppEntry app = findApp(Integer.parseInt(
                                key.substring(0, cut)),
                                key.substring(cut + 1));
                        if (app != null
                                && group.members.contains(app)
                                && !group.selected.contains(app)) {
                            group.selected.add(app);
                        }
                    } catch (NumberFormatException ignored) {

                    }
                }
                if (group.members.isEmpty()) {
                    continue;
                }
                group.previousId = outcome.newId;
                group.newId = outcome.previousId;
                undoPlan.groups.add(group);
            }
            if (undoPlan.groups.isEmpty()) {
                toast(getString(R.string.error_save_blocked));
                return;
            }
            executeBatch(undoPlan, true);
        };
    }

    private void deliverMainResult(
            PendingResultLogic.Result result) {
        String encoded = PendingResultLogic.encode(result);
        if (encoded != null) {
            PendingResults.save(this, "main", encoded);
        }
    }

    private void toggleFavorite(AppEntry app, View view) {
        boolean favorite = appSettings.toggleFavorite(app.userId, app.packageName);
        favorites = appSettings.favorites();
        recount();
        adapter.setFavorites(favorites);
        Ui.haptic(view, Ui.HAPTIC_TAP);
        AppLog.log("I", "Favorites", (favorite ? "Added "
                : "Removed ") + app.packageName);
        toast(getString(favorite
                ? R.string.favorite_added
                : R.string.favorite_removed));
        filter(searchField.getText().toString());
    }

    private void recount() {
        int withEntry = 0;
        int favoriteCount = 0;
        for (AppEntry app : allApps) {
            if (app.hasEntry()) {
                withEntry++;
            }
            if (AppLibraryLogic.isFavorite(favorites, app.userId, app.packageName)) {
                favoriteCount++;
            }
        }
        withEntryCount = withEntry;
        favoritesCount = favoriteCount;
    }

    private int countWithEntry() {
        return withEntryCount;
    }

    private int countFavorites() {
        return favoritesCount;
    }

    private java.util.Map<String, String> takenIds(AppEntry self) {
        java.util.List<SsaidIds.IdHolder> holders = new ArrayList<>();
        for (AppEntry app : allApps) {
            String effective = overrides.overrideValue(
                    app.userId, app.packageName);
            if (effective == null) {
                effective = app.ssaid;
            }
            holders.add(new SsaidIds.IdHolder(app.packageName,
                    app.label, app.userId, app.signingDigest,
                    effective));
        }
        java.util.Map<String, String> taken =
                new java.util.LinkedHashMap<>();
        for (SsaidIds.IdHolder holder : holders) {
            String label = SsaidIds.collisionLabel(holder.androidId,
                    self.packageName, self.userId, self.signingDigest,
                    holders);
            if (label != null && holder.androidId != null) {
                taken.put(holder.androidId, label);
            }
        }
        return taken;
    }

    private String rootValueLabel() {
        String state = getString(rootOk
                ? R.string.overview_root_granted
                : R.string.overview_root_denied);
        if (rootManagerName == null
                || RootManager.UNKNOWN.equals(rootManagerName)) {
            return state;
        }
        return state + " (" + rootManagerName + ")";
    }



    private void updateOverviewSummary() {
        if (overviewSummary == null) {
            return;
        }
        if (loadError != null && !rootOk) {
            overviewSummary.setText(R.string.error_root_unavailable);
        } else {
            overviewSummary.setText(getString(
                    R.string.overview_summary, allApps.size(),
                    countWithEntry(), rootValueLabel()));
        }
        if (overviewStrip != null) {
            overviewStrip.setContentDescription(
                    getString(R.string.overview_title) + ", "
                            + overviewSummary.getText());
        }
    }

    private void showOverview() {
        int withEntry = countWithEntry();
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{getString(R.string.overview_total_apps),
                String.valueOf(allApps.size())});
        rows.add(new String[]{getString(R.string.overview_with_id),
                String.valueOf(withEntry)});
        rows.add(new String[]{getString(R.string.overview_no_id),
                String.valueOf(allApps.size() - withEntry)});
        rows.add(new String[]{getString(R.string.filter_favorites),
                String.valueOf(countFavorites())});
        rows.add(new String[]{getString(R.string.overview_root),
                rootValueLabel()});
        rows.add(new String[]{getString(R.string.overview_android),
                getString(R.string.overview_android_value,
                        Build.VERSION.RELEASE, Build.VERSION.SDK_INT),
                "ltr"});
        rows.add(new String[]{getString(R.string.overview_data),
                getResources().getQuantityString(
                        R.plurals.overview_profiles, store.fileCount(),
                        store.fileCount())});
        if (loadWarning != null) {
            rows.add(new String[]{
                    getString(R.string.overview_warning), loadWarning});
        }
        if (loadError != null) {
            rows.add(new String[]{
                    getString(R.string.overview_error), loadError});
        }
        AppLog.log("I", "Overview", "Overview opened: apps="
                + allApps.size() + " withId=" + withEntry
                + " root=" + rootOk + " manager=" + rootManagerName);
        Sheet.showInfo(this, R.string.overview_title, rows,
                R.string.action_help,
                () -> showHelpTopic(HelpActivity.TOPIC_OVERVIEW));
    }

    private String detectRootManager(boolean rootAvailable,
                                     Future<PmSnapshot> snapshotFuture,
                                     String probeOutput) {
        long detectStart = System.currentTimeMillis();
        java.util.Collection<String> labels = null;
        if (snapshotFuture != null) {
            try {
                labels = snapshotFuture.get().labels.values();
            } catch (Exception ignored) {

            }
        }
        String detected = RootManagerDetector.detect(this,
                rootAvailable, labels);
        managerMs = System.currentTimeMillis() - detectStart;
        return detected;
    }

    private void showOverflowMenu(View anchor) {
        Sheet.showActions(this, R.string.action_more, Arrays.asList(
                new Sheet.Option(R.drawable.ic_settings,
                        getString(R.string.action_settings), null),
                new Sheet.Option(R.drawable.ic_random,
                        getString(R.string.action_randomize_favorites),
                        null),
                new Sheet.Option(R.drawable.ic_export,
                        getString(R.string.action_export_csv), null),
                new Sheet.Option(R.drawable.ic_sort,
                        getString(sortByStatus
                                ? R.string.action_sort_name
                                : R.string.action_sort_status), null),
                new Sheet.Option(R.drawable.ic_help,
                        getString(R.string.action_help), null),
                new Sheet.Option(R.drawable.ic_power,
                        getString(R.string.action_power), null)),
                which -> {
                    if (which == 0) {
                        openSettings();
                    } else if (which == 1) {
                        showBatchSelection();
                    } else if (which == 2) {
                        exportCsv();
                    } else if (which == 3) {
                        sortByStatus = !sortByStatus;
                        appSettings.setSortByStatus(sortByStatus);
                        filter(searchField.getText().toString());
                    } else if (which == 4) {
                        showHelp();
                    } else if (which == 5) {
                        PowerActions.showPowerMenu(this, executor,
                                appSettings);
                    }
                });
    }

    private LinearLayout buildSkeleton() {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < 6; i++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int pad = Ui.dp(this, R.dimen.space_s);
            row.setPadding(0, pad, 0, pad);
            View iconBox = new View(this);
            int box = Ui.dp(this, R.dimen.icon_container_size);
            iconBox.setLayoutParams(new LinearLayout.LayoutParams(box, box));
            iconBox.setBackgroundResource(R.drawable.bg_skeleton);
            row.addView(iconBox);
            LinearLayout bars = new LinearLayout(this);
            bars.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams barsParams =
                    new LinearLayout.LayoutParams(0,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            barsParams.setMarginStart(Ui.dp(this, R.dimen.space_m));
            bars.setLayoutParams(barsParams);
            bars.addView(skeletonBar(0.55f, 16));
            View second = skeletonBar(0.8f, 12);
            LinearLayout.LayoutParams secondParams =
                    (LinearLayout.LayoutParams) second.getLayoutParams();
            secondParams.topMargin = Ui.dp(this, R.dimen.space_s);
            bars.addView(second);
            row.addView(bars);
            column.addView(row);
        }
        return column;
    }

    private View skeletonBar(float widthFraction, int heightDp) {
        View bar = new View(this);
        bar.setBackgroundResource(R.drawable.bg_skeleton);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, Ui.dpValue(this, heightDp), widthFraction);
        bar.setLayoutParams(params);
        return bar;
    }

    private LinearLayout buildEmptyState() {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER);
        int pad = Ui.dp(this, R.dimen.space_l);
        column.setPadding(pad, pad, pad, pad);
        FrameLayout iconBox = new FrameLayout(this);
        int box = Ui.dpValue(this, 72);
        LinearLayout.LayoutParams boxParams =
                new LinearLayout.LayoutParams(box, box);
        boxParams.gravity = Gravity.CENTER_HORIZONTAL;
        iconBox.setLayoutParams(boxParams);
        iconBox.setBackgroundResource(R.drawable.bg_glyph_container);
        ImageView icon = Ui.icon(this, R.drawable.ic_search, 32,
                R.color.on_primary_container);
        FrameLayout.LayoutParams iconParams = new FrameLayout.LayoutParams(
                Ui.dpValue(this, 32), Ui.dpValue(this, 32));
        iconParams.gravity = Gravity.CENTER;
        iconBox.addView(icon, iconParams);
        column.addView(iconBox);
        emptyTitle = Ui.text(this, R.style.Text_TitleMedium,
                getString(R.string.empty_no_apps_title));
        emptyTitle.setGravity(Gravity.CENTER);
        emptyTitle.setLayoutParams(
                Ui.matchWrapTopMargin(this, R.dimen.space_m));
        column.addView(emptyTitle);
        emptyBody = Ui.text(this, R.style.Text_BodyMedium,
                getString(R.string.empty_no_apps));
        emptyBody.setGravity(Gravity.CENTER);
        emptyBody.setTextColor(getColor(R.color.on_surface_variant));
        emptyBody.setLayoutParams(
                Ui.matchWrapTopMargin(this, R.dimen.space_xs));
        column.addView(emptyBody);
        return column;
    }

    private void updateChips() {
        int[] labels = {
                R.string.filter_all, R.string.filter_with_id,
                R.string.filter_no_id, R.string.filter_favorites,
        };
        int withEntry = countWithEntry();
        int[] counts = {allApps.size(), withEntry,
                allApps.size() - withEntry, countFavorites()};
        for (int i = 0; i < filterChips.size(); i++) {
            Ui.setChipLabel(filterChips.get(i),
                    getString(labels[i]) + "  " + counts[i]);
            Ui.setChipSelected(this, filterChips.get(i), i == filterMode);
        }
    }

    private void filter(String query) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        shownApps.clear();
        for (AppEntry app : allApps) {
            boolean matchesMode = SettingsLogic.matchesFilter(
                    filterMode, app.hasEntry(),
                    AppLibraryLogic.isFavorite(favorites, app.userId, app.packageName));
            if (matchesMode && (q.isEmpty()
                    || app.searchText.contains(q))) {
                shownApps.add(app);
            }
        }
        if (sortByStatus) {
            Collator collator = Collator.getInstance(Locale.getDefault());
            shownApps.sort((a, b) -> {
                int byState = Integer.compare(a.state, b.state);
                return byState != 0 ? byState
                        : collator.compare(a.label, b.label);
            });
        }
        if (adapter != null) {
            adapter.setQuery(q);
            adapter.notifyDataSetChanged();
        }
        updateChips();
        boolean empty = shownApps.isEmpty()
                && skeletonView.getVisibility() != View.VISIBLE;
        emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
        if (empty) {
            boolean searching = !q.isEmpty() || filterMode != 0;
            emptyTitle.setText(searching
                    ? R.string.empty_no_results_title
                    : R.string.empty_no_apps_title);
            emptyBody.setText(searching
                    ? R.string.empty_no_results : R.string.empty_no_apps);
        }
    }

    private static final class PmSnapshot {
        final List<ApplicationInfo> installed = new ArrayList<>();
        final Map<String, String> labels = new HashMap<>();
        long enumMs;
        long labelMs;
    }

    private static final class StoreResult {
        String error;
        long ms;
    }

    private static final class RootListResult {
        AppCatalog.RootListing listing = new AppCatalog.RootListing();
        long ms;
    }

    private static String labelCacheKey(ApplicationInfo info) {
        if (info.sourceDir == null || info.sourceDir.isEmpty()) {
            return null;
        }
        File apk = new File(info.sourceDir);
        long modified = apk.lastModified();
        long length = apk.length();
        if (modified <= 0 || length <= 0) {
            return null;
        }
        return info.packageName + "|" + info.sourceDir + "|"
                + modified + "|" + length + "|"
                + Locale.getDefault().toLanguageTag();
    }

    private synchronized void loadMetadataCache() {
        if (metadataCacheLoaded || metadataCacheFile == null) {
            return;
        }
        metadataCacheLoaded = true;
        try {
            if (!metadataCacheFile.isFile()
                    || metadataCacheFile.length() > 4 * 1024 * 1024) {
                return;
            }
            List<String> lines = java.nio.file.Files.readAllLines(
                    metadataCacheFile.toPath(),
                    java.nio.charset.StandardCharsets.UTF_8);
            for (String line : lines) {
                String[] parts = line.split("\t", -1);
                try {
                    if (parts.length == 6 && "A".equals(parts[0])) {
                        ARCHIVE_CACHE.put(parts[1],
                                new ArchiveData(decodeCacheText(parts[4]),
                                        decodeCacheText(parts[5]),
                                        Integer.parseInt(parts[2]),
                                        "1".equals(parts[3])));
                    } else if (parts.length == 3
                            && "L".equals(parts[0])) {
                        String label = decodeCacheText(parts[2]);
                        if (label != null) {
                            LABEL_CACHE.put(parts[1], label);
                        }
                    }
                } catch (Exception ignored) {

                }
            }
        } catch (Exception ignored) {

        }
    }

    private void saveMetadataCache() {
        if (metadataCacheFile == null
                || !METADATA_CACHE_DIRTY.getAndSet(false)) {
            return;
        }
        try {
            StringBuilder out = new StringBuilder("v1\n");
            int count = 0;
            for (Map.Entry<String, ArchiveData> entry
                    : ARCHIVE_CACHE.entrySet()) {
                if (++count > 1024) {
                    break;
                }
                ArchiveData data = entry.getValue();
                out.append("A\t").append(entry.getKey()).append('\t')
                        .append(data.flags).append('\t')
                        .append(data.enabled ? '1' : '0').append('\t')
                        .append(encodeCacheText(data.label))
                        .append('\t')
                        .append(encodeCacheText(data.digest))
                        .append('\n');
            }
            count = 0;
            for (Map.Entry<String, String> entry
                    : LABEL_CACHE.entrySet()) {
                if (++count > 2048) {
                    break;
                }
                out.append("L\t").append(entry.getKey()).append('\t')
                        .append(encodeCacheText(entry.getValue()))
                        .append('\n');
            }
            File tmp = new File(metadataCacheFile.getParentFile(),
                    "metadata-cache.tsv.tmp");
            java.nio.file.Files.write(tmp.toPath(),
                    out.toString().getBytes(
                            java.nio.charset.StandardCharsets.UTF_8));
            if (!tmp.renameTo(metadataCacheFile)) {
                java.nio.file.Files.copy(tmp.toPath(),
                        metadataCacheFile.toPath(),
                        java.nio.file.StandardCopyOption
                                .REPLACE_EXISTING);
                tmp.delete();
            }
        } catch (Exception ignored) {

        }
    }

    private static String encodeCacheText(String value) {
        return value == null ? "" : java.util.Base64.getEncoder()
                .encodeToString(value.getBytes(
                        java.nio.charset.StandardCharsets.UTF_8));
    }

    private static String decodeCacheText(String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        return new String(java.util.Base64.getDecoder().decode(value),
                java.nio.charset.StandardCharsets.UTF_8);
    }

    private PmSnapshot takePmSnapshot() {
        PmSnapshot snapshot = new PmSnapshot();
        PackageManager pm = getPackageManager();
        int matchFlags = PackageManager.MATCH_DISABLED_COMPONENTS
                | PackageManager.MATCH_UNINSTALLED_PACKAGES
                | PackageManager.MATCH_ALL;
        long start = System.currentTimeMillis();
        try {
            snapshot.installed.addAll(
                    pm.getInstalledApplications(matchFlags));
        } catch (Exception ignored) {
            try {
                snapshot.installed.addAll(
                        pm.getInstalledApplications(0));
            } catch (Exception ignoredAgain) {

            }
        }
        snapshot.enumMs = System.currentTimeMillis() - start;
        start = System.currentTimeMillis();
        int chunks = Math.min(4, Math.max(1, snapshot.installed.size()));
        List<Future<Map<String, String>>> pending = new ArrayList<>();
        for (int chunk = 0; chunk < chunks; chunk++) {
            int from = snapshot.installed.size() * chunk / chunks;
            int to = snapshot.installed.size() * (chunk + 1) / chunks;
            List<ApplicationInfo> part = new ArrayList<>(
                    snapshot.installed.subList(from, to));
            Future<Map<String, String>> labelFuture =
                    submitLabel(() -> {
                        Map<String, String> labels = new HashMap<>();
                        for (ApplicationInfo info : part) {
                            String key = labelCacheKey(info);
                            String cached = key == null ? null
                                    : LABEL_CACHE.get(key);
                            if (cached != null) {
                                labels.put(info.packageName, cached);
                                continue;
                            }
                            try {
                                CharSequence label = info.loadLabel(pm);
                                if (label != null && label.length() > 0) {
                                    labels.put(info.packageName,
                                            label.toString());
                                    if (key != null) {
                                        LABEL_CACHE.put(key,
                                                label.toString());
                                        METADATA_CACHE_DIRTY.set(true);
                                    }
                                }
                            } catch (Exception ignored) {

                            }
                        }
                        return labels;
                    });
            if (labelFuture != null) {
                pending.add(labelFuture);
            }
        }
        for (Future<Map<String, String>> future : pending) {
            try {
                snapshot.labels.putAll(future.get());
            } catch (Exception ignored) {

            }
        }
        snapshot.labelMs = System.currentTimeMillis() - start;
        return snapshot;
    }

    private void load() {
        if (mutatingBusy) {
            return;
        }
        if (loadInFlight) {
            loadAgain = true;
            return;
        }
        loadInFlight = true;
        final int generation = ++loadGeneration;
        setLoading(true);
        if (overviewSummary != null && allApps.isEmpty()) {
            overviewSummary.setText(R.string.status_loading);
        }
        AppLog.log("I", "Load", "Loading app list");
        boolean queued = execute(() -> {
            long loadStart = System.currentTimeMillis();
            loadMetadataCache();
            Future<PmSnapshot> pmFuture =
                    submitLoad(this::takePmSnapshot);
            Future<Boolean> rootFuture = submitLoad(
                    RootShell::hasRoot);
            if (pmFuture == null || rootFuture == null) {
                finishLoadEarly();
                return;
            }
            boolean rootAvailable = false;
            try {
                rootAvailable = Boolean.TRUE.equals(rootFuture.get());
            } catch (Exception ignored) {

            }
            long rootMs = System.currentTimeMillis() - loadStart;
            rootOk = rootAvailable;
            final boolean root = rootAvailable;
            Future<StoreResult> storeFuture = submitLoad(() -> {
                StoreResult result = new StoreResult();
                long start = System.currentTimeMillis();
                if (!root) {
                    result.error = getString(R.string.error_root_denied);
                } else {
                    try {
                        store.load();
                    } catch (Exception e) {
                        result.error = errorMessage(e);
                        AppLog.error("Load",
                                "Android ID data failed to load", e);
                    }
                }
                result.ms = System.currentTimeMillis() - start;
                return result;
            });
            Future<RootListResult> rootListFuture =
                    submitLoad(() -> {
                        RootListResult result = new RootListResult();
                        long start = System.currentTimeMillis();
                        if (root) {
                            result.listing = AppCatalog
                                    .parseRootPackageListing(
                                            RootShell
                                                    .listAllPackagesWithUid()
                                                    .out);
                        }
                        result.ms = System.currentTimeMillis() - start;
                        return result;
                    });
            Future<String> managerFuture = submitLoad(
                    () -> detectRootManager(root, pmFuture, null));
            if (storeFuture == null || rootListFuture == null
                    || managerFuture == null) {
                finishLoadEarly();
                return;
            }
            PmSnapshot snapshot;
            try {
                snapshot = pmFuture.get();
            } catch (Exception e) {
                snapshot = new PmSnapshot();
                AppLog.error("Load",
                        "PackageManager snapshot failed", e);
            }
            final PmSnapshot pmSnapshot = snapshot;
            String manager = RootManager.UNKNOWN;
            try {
                manager = managerFuture.get();
            } catch (Exception ignored) {

            }
            rootManagerName = manager;
            AppLog.log("I", "Root", "Root available: " + root
                    + ", root manager: " + manager
                    + ", parallelRootLoad=true");
            StoreResult storeResult;
            try {
                storeResult = storeFuture.get();
            } catch (Exception e) {
                storeResult = new StoreResult();
                storeResult.error = errorMessage(e);
            }
            RootListResult rootList;
            try {
                rootList = rootListFuture.get();
            } catch (Exception e) {
                rootList = new RootListResult();
            }
            final String error = storeResult.error;
            final boolean loaded = root && error == null;
            final String warning = loaded && !store.loadWarnings().isEmpty()
                    ? String.join(" | ", store.loadWarnings()) : null;
            long mergeStart = System.currentTimeMillis();
            List<AppEntry> items = readApps(loaded, pmSnapshot,
                    rootList.listing);
            long mergeMs = System.currentTimeMillis() - mergeStart;
            saveMetadataCache();
            AppLog.log("I", "Load", "Load timing: total "
                    + (System.currentTimeMillis() - loadStart)
                    + " ms, root " + rootMs
                    + " ms, pmEnum " + pmSnapshot.enumMs
                    + " ms, pmLabels " + pmSnapshot.labelMs
                    + " ms, manager " + managerMs
                    + " ms, store " + storeResult.ms
                    + " ms, rootPackages " + rootList.ms
                    + " ms, merge " + mergeMs + " ms, storeDetail ["
                    + store.lastLoadDetail() + "]");
            runOnUiThread(() -> {
                loadInFlight = false;
                boolean again = loadAgain;
                loadAgain = false;
                if (generation != loadGeneration || isFinishing()
                        || isDestroyed()) {
                    return;
                }
                storeLoaded = loaded;
                loadError = error;
                loadWarning = warning;
                allApps.clear();
                allApps.addAll(items);
                CsvExport.rememberCatalog(allApps);
                hasLoadedOnce = true;
                appSettings.consumeDataChangedPending();
                recount();
                filter(searchField.getText().toString());
                if (pendingListState != null) {
                    listView.onRestoreInstanceState(pendingListState);
                    pendingListState = null;
                }
                setLoading(false);
                updateOverviewSummary();
                AppLog.log("I", "Load", "Loaded " + items.size()
                        + " apps, " + countWithEntry()
                        + " with Android ID, data files="
                        + store.fileCount()
                        + (warning == null ? ""
                                : ", warning: " + warning)
                        + (error == null ? "" : ", error: " + error));
                if (pendingOpenSettings) {
                    pendingOpenSettings = false;
                    openSettings();
                }
                if (again && !mutatingBusy) {
                    load();
                } else {
                    maybeRestoreSheet();
                }
            });
        });
        if (!queued) {
            loadInFlight = false;
            loadAgain = false;
            setLoading(false);
        }
    }

    private void finishLoadEarly() {
        runOnUiThread(() -> {
            loadInFlight = false;
            loadAgain = false;
            if (!isFinishing() && !isDestroyed()) {
                setLoading(false);
            }
        });
    }

    private void setLoading(boolean loading) {
        progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        boolean showSkeleton = loading && allApps.isEmpty();
        skeletonView.setVisibility(showSkeleton ? View.VISIBLE : View.GONE);
        if (showSkeleton) {
            if (skeletonAnimator == null) {
                skeletonAnimator = android.animation.ObjectAnimator
                        .ofFloat(skeletonView, "alpha", 0.45f, 1f);
                skeletonAnimator.setDuration(700);
                skeletonAnimator.setRepeatMode(
                        android.animation.ValueAnimator.REVERSE);
                skeletonAnimator.setRepeatCount(
                        android.animation.ValueAnimator.INFINITE);
            }
            if (!skeletonAnimator.isRunning()) {
                skeletonAnimator.start();
            }
            emptyView.setVisibility(View.GONE);
        } else if (skeletonAnimator != null) {
            skeletonAnimator.cancel();
            skeletonView.setAlpha(1f);
        }
    }

    private static final class Meta {
        final String packageName;
        String label;
        int uid = AppCatalog.UNKNOWN_UID;
        final TreeSet<Integer> users = new TreeSet<>();
        final Map<Integer, Integer> uidByUser = new HashMap<>();
        String digest;
        String apkPath;
        final Map<Integer, String> apkPathByUser = new HashMap<>();
        ArchiveData archiveData;
        boolean archiveTried;
        boolean pmVisible;
        boolean labelResolved;
        boolean disabled;
        boolean uninstalled;

        Meta(String packageName) {
            this.packageName = packageName;
            this.label = packageName;
        }
    }

    private static final class ArchiveData {
        final String label;
        final String digest;
        final int flags;
        final boolean enabled;

        ArchiveData(String label, String digest, int flags,
                    boolean enabled) {
            this.label = label;
            this.digest = digest;
            this.flags = flags;
            this.enabled = enabled;
        }
    }

    private static final class ArchiveStats {
        final AtomicInteger calls = new AtomicInteger();
        final AtomicInteger cacheHits = new AtomicInteger();
        final AtomicInteger pmPaths = new AtomicInteger();
    }

    private List<AppEntry> readApps(boolean ssaidLoaded,
                                    PmSnapshot snapshot,
                                    AppCatalog.RootListing rootListing) {
        long mergeStart = System.currentTimeMillis();
        PackageManager pm = getPackageManager();
        int currentUser = Process.myUid() / PER_USER_RANGE;
        Map<String, Meta> metas = new LinkedHashMap<>();
        for (ApplicationInfo info : snapshot.installed) {
            boolean system = (info.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            boolean updatedSystem =
                    (info.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
            if (system && !updatedSystem) {
                continue;
            }
            Meta meta = new Meta(info.packageName);
            meta.pmVisible = true;
            meta.uid = info.uid;
            meta.users.add(currentUser);
            meta.uidByUser.put(currentUser, info.uid);
            meta.disabled = !info.enabled;
            meta.uninstalled =
                    (info.flags & ApplicationInfo.FLAG_INSTALLED) == 0;
            meta.apkPath = info.sourceDir;
            if (info.sourceDir != null) {
                meta.apkPathByUser.put(currentUser, info.sourceDir);
            }
            String label = snapshot.labels.get(info.packageName);
            if (label != null && label.length() > 0
                    && !info.packageName.equals(label)) {
                meta.label = label;
                meta.labelResolved = true;
            }
            metas.put(meta.packageName, meta);
        }
        if (rootOk) {
            List<Integer> users = new ArrayList<>(rootListing.users);
            if (users.isEmpty()) {
                users.add(currentUser);
            }
            for (int user : users) {
                for (boolean uninstalled : new boolean[]{false, true}) {
                    for (Map.Entry<String, Integer> found
                            : rootListing.section(user, uninstalled)
                            .entrySet()) {
                        Meta meta = metas.get(found.getKey());
                        if (meta == null) {
                            meta = new Meta(found.getKey());
                            metas.put(found.getKey(), meta);
                        }
                        meta.users.add(user);
                        String userPath = rootListing.pathFor(user,
                                found.getKey());
                        if (userPath != null) {
                            meta.apkPathByUser.putIfAbsent(user,
                                    userPath);
                        }
                        if (meta.apkPath == null
                                || meta.apkPath.isEmpty()) {
                            meta.apkPath = userPath;
                        }
                        if (found.getValue() > 0) {
                            meta.uidByUser.put(user, found.getValue());
                        }
                        if (uninstalled && !meta.pmVisible) {
                            meta.uninstalled = true;
                        }
                    }
                }
            }
        }
        metas.remove(getPackageName());
        long metasMs = System.currentTimeMillis() - mergeStart;

        Map<String, String> digestByPackage = new HashMap<>();
        java.util.Set<String> missingDigests =
                new java.util.LinkedHashSet<>();
        for (Meta meta : metas.values()) {
            if (meta.pmVisible
                    && !digestByPackage.containsKey(meta.packageName)) {
                missingDigests.add(meta.packageName);
            }
        }
        Map<String, Integer> entryUserByPackage = new HashMap<>();
        if (ssaidLoaded) {
            for (int user : store.loadedUserIds()) {
                for (SsaidStore.Entry entry
                        : store.entriesForUser(user)) {
                    if (entry.packageName != null
                            && !entry.packageName.isEmpty()) {
                        entryUserByPackage.putIfAbsent(
                                entry.packageName, user);
                        if (!digestByPackage.containsKey(
                                entry.packageName)) {
                            missingDigests.add(entry.packageName);
                        }
                    }
                }
            }
        }
        ArchiveStats archiveStats = new ArchiveStats();
        long digestStart = System.currentTimeMillis();
        if (!missingDigests.isEmpty()) {
            Map<String, Future<String>> pending = new LinkedHashMap<>();
            for (String pkg : missingDigests) {
                pending.put(pkg, submitLoad(
                        () -> signingDigest(pm, pkg)));
            }
            for (Map.Entry<String, Future<String>> item
                    : pending.entrySet()) {
                String digest = null;
                try {
                    if (item.getValue() != null) {
                        digest = item.getValue().get();
                    }
                } catch (Exception ignored) {

                }
                if (digest == null && rootOk
                        && entryUserByPackage.containsKey(
                                item.getKey())
                        && !metas.containsKey(item.getKey())) {
                    Meta meta = new Meta(item.getKey());
                    int entryUser = entryUserByPackage.get(
                            item.getKey());
                    meta.apkPath = rootListing.pathFor(entryUser,
                            item.getKey());
                    if (meta.apkPath == null) {
                        meta.apkPath = rootListing.pathForAny(
                                item.getKey());
                    }
                    if (meta.apkPath != null) {
                        meta.apkPathByUser.put(entryUser,
                                meta.apkPath);
                    }
                    ArchiveData archive = resolveArchive(pm, meta,
                            archiveStats);
                    if (archive != null) {
                        digest = archive.digest;
                    }
                }
                digestByPackage.put(item.getKey(), digest);
            }
        }
        long digestFallbackMs = System.currentTimeMillis() - digestStart;
        long archiveStart = System.currentTimeMillis();
        for (Meta meta : metas.values()) {
            int chosenUser = meta.users.contains(currentUser)
                    ? currentUser
                    : meta.users.isEmpty() ? currentUser
                            : meta.users.first();
            String chosenPath = meta.apkPathByUser.get(chosenUser);
            if (chosenPath != null && !chosenPath.isEmpty()) {
                meta.apkPath = chosenPath;
            } else if (meta.apkPath == null
                    || meta.apkPath.isEmpty()) {
                meta.apkPath = rootListing.pathForAny(
                        meta.packageName);
            }
        }
        List<Future<?>> archivePending = new ArrayList<>();
        for (Meta meta : metas.values()) {
            if (!meta.pmVisible || !meta.labelResolved
                    || digestByPackage.get(meta.packageName) == null) {
                Future<?> archiveFuture = submitLoad(
                        () -> resolveArchive(pm, meta, archiveStats));
                if (archiveFuture != null) {
                    archivePending.add(archiveFuture);
                }
            }
        }
        for (Future<?> future : archivePending) {
            try {
                future.get();
            } catch (Exception ignored) {

            }
        }
        long archiveMs = System.currentTimeMillis() - archiveStart;

        List<AppEntry> draft = new ArrayList<>();
        for (Meta meta : metas.values()) {
            if (!meta.pmVisible) {
                ArchiveData archive = resolveArchive(pm, meta,
                        archiveStats);
                if (archive != null) {
                    int flags = archive.flags;
                    boolean system =
                            (flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                    boolean updatedSystem = (flags
                            & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
                    if (system && !updatedSystem) {
                        continue;
                    }
                }
            }
            int userId = meta.users.contains(currentUser)
                    ? currentUser
                    : meta.users.isEmpty() ? currentUser : meta.users.first();
            int uid = AppCatalog.UNKNOWN_UID;
            Integer uidForUser = meta.uidByUser.get(userId);
            if (uidForUser != null && uidForUser > 0) {
                uid = uidForUser;
            } else if (meta.uid > 0
                    && AppCatalog.userOf(meta.uid) == userId) {
                uid = meta.uid;
            } else {
                for (int knownUid : meta.uidByUser.values()) {
                    if (knownUid > 0) {
                        uid = userId * PER_USER_RANGE
                                + AppCatalog.appIdOf(knownUid);
                        break;
                    }
                }
            }
            int appId = AppCatalog.appIdOf(uid);
            if (!meta.labelResolved) {
                ArchiveData archive = resolveArchive(pm, meta,
                        archiveStats);
                if (archive != null) {
                    if (archive.label != null
                            && archive.label.length() > 0
                            && !meta.packageName.equals(
                                    archive.label)) {
                        meta.label = archive.label;
                        meta.labelResolved = true;
                    }
                    meta.disabled = meta.disabled || !archive.enabled;
                }
            }
            meta.digest = meta.pmVisible
                    ? digestByPackage.get(meta.packageName) : null;
            if (meta.digest == null) {
                ArchiveData archive = resolveArchive(pm, meta,
                        archiveStats);
                if (archive != null) {
                    meta.digest = archive.digest;
                }
                if (meta.digest != null) {
                    digestByPackage.put(meta.packageName, meta.digest);
                }
            }

            String ssaid = null;
            String sharedWith = null;
            boolean hasLoadedFile = false;
            if (ssaidLoaded) {
                List<Integer> orderedUsers = new ArrayList<>();
                orderedUsers.add(userId);
                for (int user : meta.users) {
                    if (user != userId) {
                        orderedUsers.add(user);
                    }
                }
                for (int user : orderedUsers) {
                    if (!store.hasFileForUser(user)) {
                        continue;
                    }
                    hasLoadedFile = true;
                    SsaidStore.Entry entry =
                            store.findInUser(meta.packageName, appId, user);
                    if (entry != null && entry.value != null) {
                        ssaid = entry.value;
                        break;
                    }
                }
                if (ssaid == null && hasLoadedFile) {
                    for (int user : orderedUsers) {
                        if (!store.hasFileForUser(user)) {
                            continue;
                        }
                        SsaidStore.Entry shared =
                                SsaidStore.resolveBySignature(
                                        store.entriesForUser(user),
                                        digestByPackage,
                                        meta.digest);
                        if (shared != null) {
                            ssaid = shared.value;
                            sharedWith = meta.packageName.equals(
                                    shared.packageName)
                                    ? null : shared.packageName;
                            break;
                        }
                    }
                }
            }
            boolean metadataResolved = meta.labelResolved || uid > 0;
            int state = AppCatalog.classify(ssaidLoaded, ssaid != null,
                    sharedWith != null, metadataResolved, hasLoadedFile);
            String note = buildNote(meta, userId, currentUser);
            draft.add(new AppEntry(meta.packageName, meta.label, appId, uid,
                    userId, ssaid, ssaidLoaded,
                    overrides.hasOverride(userId, meta.packageName),
                    meta.apkPath, !meta.pmVisible,
                    meta.digest, sharedWith, 1, state, note,
                    meta.labelResolved));
        }
        Map<String, Integer> groupSizes = new HashMap<>();
        for (AppEntry app : draft) {
            if (app.signingDigest != null) {
                String key = app.signingDigest + "|" + app.userId;
                Integer count = groupSizes.get(key);
                groupSizes.put(key, count == null ? 1 : count + 1);
            }
        }
        List<AppEntry> items = new ArrayList<>();
        for (AppEntry app : draft) {
            Integer groupSize = app.signingDigest == null ? null
                    : groupSizes.get(app.signingDigest + "|" + app.userId);
            items.add(new AppEntry(app.packageName, app.label, app.appId,
                    app.uid, app.userId, app.ssaid, app.ssaidLoaded,
                    app.hasOverride, app.iconPath, app.iconFromArchive,
                    app.signingDigest,
                    app.sharedWithPackage,
                    groupSize == null ? 1 : groupSize, app.state, app.note,
                    app.labelResolved));
        }
        Collator collator = Collator.getInstance(Locale.getDefault());
        items.sort((a, b) -> collator.compare(a.label, b.label));
        AppLog.log("I", "Load", "Catalog merge timing: metas "
                + metasMs + " ms, digestFallbacks "
                + missingDigests.size() + " in " + digestFallbackMs
                + " ms, archive " + archiveStats.calls.get()
                + " calls, " + archiveStats.cacheHits.get()
                + " cache hits, " + archiveStats.pmPaths.get()
                + " pm paths in " + archiveMs
                + " ms, resolve " + (System.currentTimeMillis()
                        - mergeStart - metasMs - digestFallbackMs
                        - archiveMs)
                + " ms, icons deferred");
        return items;
    }

    private String buildNote(Meta meta, int userId, int currentUser) {
        List<String> parts = new ArrayList<>();
        if (userId != currentUser) {
            parts.add(getString(R.string.note_other_user, userId));
        }
        if (meta.disabled) {
            parts.add(getString(R.string.note_disabled));
        }
        if (meta.uninstalled) {
            parts.add(getString(R.string.note_uninstalled));
        }
        if (!meta.pmVisible) {
            parts.add(getString(R.string.note_root_only));
        }
        if (!meta.labelResolved) {
            parts.add(getString(R.string.note_label_unresolved));
        }
        return parts.isEmpty() ? null : String.join(" • ", parts);
    }

    private ArchiveData resolveArchive(PackageManager pm, Meta meta,
                                       ArchiveStats stats) {
        if (meta.archiveTried) {
            return meta.archiveData;
        }
        meta.archiveTried = true;
        String path = meta.apkPath;
        if ((path == null || path.isEmpty()) && rootOk) {
            stats.pmPaths.incrementAndGet();
            try {
                path = AppCatalog.parsePmPath(
                        RootShell.packagePath(meta.packageName).out);
            } catch (Exception ignored) {

            }
        }
        if (path == null || path.isEmpty()) {
            return null;
        }
        meta.apkPath = path;
        File apk = new File(path);
        long modified = apk.lastModified();
        long length = apk.length();
        String cacheKey = modified > 0 && length > 0
                ? path + "|" + modified + "|" + length + "|"
                        + Locale.getDefault().toLanguageTag()
                : null;
        if (cacheKey != null) {
            ArchiveData cached = ARCHIVE_CACHE.get(cacheKey);
            if (cached != null) {
                stats.cacheHits.incrementAndGet();
                meta.archiveData = cached;
                return cached;
            }
        }
        stats.calls.incrementAndGet();
        int flags = Build.VERSION.SDK_INT >= 28
                ? PackageManager.GET_SIGNING_CERTIFICATES
                : PackageManager.GET_SIGNATURES;
        try {
            PackageInfo info = pm.getPackageArchiveInfo(path, flags);
            if (info == null || info.applicationInfo == null
                    || (info.packageName != null
                            && !meta.packageName.equals(
                                    info.packageName))) {
                meta.archiveData = null;
                return null;
            }
            info.applicationInfo.sourceDir = path;
            info.applicationInfo.publicSourceDir = path;
            String label = null;
            try {
                CharSequence loaded =
                        info.applicationInfo.loadLabel(pm);
                if (loaded != null && loaded.length() > 0) {
                    label = loaded.toString();
                }
            } catch (Exception ignored) {

            }
            ArchiveData data = new ArchiveData(label,
                    digestFromPackageInfo(info),
                    info.applicationInfo.flags,
                    info.applicationInfo.enabled);
            meta.archiveData = data;
            if (cacheKey != null) {
                if (ARCHIVE_CACHE.size() > 512) {
                    ARCHIVE_CACHE.clear();
                }
                ARCHIVE_CACHE.put(cacheKey, data);
                METADATA_CACHE_DIRTY.set(true);
            }
            return data;
        } catch (Exception ignored) {
            meta.archiveData = null;
            return null;
        }
    }

    private void apply(AppEntry app, String newId, boolean forceStop,
                       boolean clearData, boolean restore) {
        if (!storeLoaded) {
            toast(getString(R.string.error_save_blocked));
            return;
        }
        if (!app.canSave()) {
            toast(getString(R.string.error_unknown_uid));
            return;
        }
        if (!beginMutating()) {
            return;
        }
        final boolean instant = instantApplyEffective();
        final int instantStateAtSave = instantState();
        final String previousId = app.ssaid;
        final List<AppEntry> group = signatureGroup(app);
        setLoading(true);
        if (overviewSummary != null) {
            overviewSummary.setText(R.string.status_saving);
        }
        AppLog.log("I", "Save", (restore ? "Restore" : "Save")
                + " started for " + app.packageName + " user "
                + app.userId + ", new Android ID " + newId
                + ", instant=" + instant + ", forceStop=" + forceStop
                + ", clearData=" + clearData);
        boolean queued = execute(() -> {
            try {
                List<SsaidStore.Target> targets = new ArrayList<>();
                for (AppEntry member : group) {
                    targets.add(new SsaidStore.Target(member.packageName,
                            member.appId, member.userId));
                }
                SsaidStore.CommitResult result =
                        store.setIds(targets, newId);
                List<String> warnings = new ArrayList<>();
                if (result.warning != null) {
                    warnings.add(result.warning);
                }
                String freshPrevious = result.previousValues
                        .containsKey(app.packageName)
                        ? result.previousValues.get(app.packageName)
                        : previousId;
                final String effectivePrevious = freshPrevious;
                if (!restore) {
                    try {
                        Map<String, String> originals =
                                new HashMap<>();
                        for (AppEntry member : group) {
                            String fresh = result.previousValues
                                    .get(member.packageName);
                            if (fresh != null) {
                                originals.put(OverrideKeys.key(
                                        member.userId,
                                        member.packageName), fresh);
                            }
                        }
                        overrides.rememberOriginalsBatch(originals);
                    } catch (Exception e) {
                        warnings.add("original Android ID could not"
                                + " be recorded: " + e.getMessage());
                        AppLog.error("Save",
                                "Recording original failed", e);
                    }
                }
                boolean overrideWritten = true;
                try {
                    for (AppEntry member : group) {
                        if (!overrides.setOverride(member.userId,
                                member.packageName,
                                restore ? null : newId)) {
                            overrideWritten = false;
                        }
                    }
                } catch (Exception e) {
                    overrideWritten = false;
                    AppLog.error("Save",
                            "Instant Apply sync failed", e);
                }
                final boolean overrideOk = overrideWritten;
                boolean dataCleared = false;
                try {
                    if (clearData) {
                        dataCleared = RootShell.clearData(
                                app.packageName, app.userId).ok();
                    }
                    if (forceStop || instant) {
                        List<String[]> stopPairs = new ArrayList<>();
                        for (AppEntry member : group) {
                            if (dataCleared && member == app) {
                                continue;
                            }
                            stopPairs.add(new String[]{
                                    member.packageName,
                                    String.valueOf(member.userId)});
                        }
                        if (!stopPairs.isEmpty()) {
                            java.util.Set<String> stopped =
                                    RootShell.parseForceStopped(
                                            RootShell.forceStopAll(
                                                    stopPairs).out);
                            AppLog.log("I", "Save",
                                    "Force-stopped " + stopped.size()
                                            + " of " + stopPairs.size()
                                            + " signing-group apps: "
                                            + stopped);
                        }
                    }
                } catch (Exception e) {
                    warnings.add("post-save app action failed: "
                            + e.getMessage());
                    AppLog.error("Save", "Post-save action failed", e);
                }
                final boolean cleared = dataCleared;
                try {
                    appSettings.recordHistory(app.userId,
                            app.packageName, app.label,
                            effectivePrevious == null
                                    ? "" : effectivePrevious,
                            newId, restore);
                } catch (Exception e) {
                    warnings.add("change history could not be"
                            + " recorded: " + e.getMessage());
                    AppLog.error("Save", "History failed", e);
                }
                final String warning = warnings.isEmpty() ? null
                        : String.join("; ", warnings);
                final String backupPath = result.backupName;
                AppLog.log("I", "Save", (restore ? "Restore"
                        : "Save") + " finished for "
                        + app.packageName + ", instant override ok="
                        + overrideOk + ", data cleared=" + cleared
                        + ", backup=" + backupPath
                        + (warning == null ? ""
                                : ", warning=" + warning));
                PendingResultLogic.Result pending =
                        new PendingResultLogic.Result();
                pending.kind = PendingResultLogic.KIND_SINGLE;
                pending.packageName = app.packageName;
                pending.userId = app.userId;
                pending.newId = newId;
                pending.previousId = effectivePrevious;
                pending.restore = restore;
                pending.instantKind = !overrideOk ? "failed"
                        : instant ? "on"
                                : instantStateAtSave
                                                == SettingsLogic
                                                        .INSTANT_UNCONFIRMED
                                                && appSettings
                                                        .instantApplyEnabled()
                                        ? "unconfirmed" : "off";
                pending.cleared = cleared;
                pending.backup = backupPath;
                pending.warning = warning;
                deliverMainResult(pending);
                runOnUiThread(() -> {
                    endMutating();
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    setLoading(false);
                    Ui.haptic(overviewSummary, warning == null
                            ? Ui.HAPTIC_CONFIRM : Ui.HAPTIC_REJECT);
                    showPendingResultIfAny();
                    load();
                });
            } catch (Exception e) {
                AppLog.error("Save", "Save failed for "
                        + app.packageName, e);
                PendingResultLogic.Result pending =
                        new PendingResultLogic.Result();
                pending.kind = PendingResultLogic.KIND_MESSAGE;
                pending.message = getString(R.string.error_failed,
                        errorMessage(e));
                deliverMainResult(pending);
                runOnUiThread(() -> {
                    endMutating();
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    setLoading(false);
                    loadError = errorMessage(e);
                    updateOverviewSummary();
                    Ui.haptic(overviewSummary, Ui.HAPTIC_REJECT);
                    showPendingResultIfAny();
                });
            }
        });
        if (!queued) {
            endMutating();
            setLoading(false);
        }
    }

    private List<AppEntry> signatureGroup(AppEntry app) {
        List<AppEntry> group = new ArrayList<>();
        if (app.signingDigest != null) {
            for (AppEntry candidate : allApps) {
                if (app.signingDigest.equals(candidate.signingDigest)
                        && candidate.userId == app.userId
                        && candidate.canSave()) {
                    group.add(candidate);
                }
            }
        }
        if (group.isEmpty()) {
            group.add(app);
        }
        return group;
    }

    private static String signingDigest(PackageManager pm, String pkg) {
        int signingFlag = Build.VERSION.SDK_INT >= 28
                ? PackageManager.GET_SIGNING_CERTIFICATES
                : PackageManager.GET_SIGNATURES;
        int[] flagSets = {
                signingFlag | PackageManager.MATCH_DISABLED_COMPONENTS
                        | PackageManager.MATCH_UNINSTALLED_PACKAGES
                        | PackageManager.MATCH_ALL,
                signingFlag,
        };
        for (int flags : flagSets) {
            try {
                String digest = digestFromPackageInfo(
                        pm.getPackageInfo(pkg, flags));
                if (digest != null) {
                    return digest;
                }
            } catch (Exception ignored) {

            }
        }
        return null;
    }

    private static String digestFromPackageInfo(PackageInfo info) {
        try {
            Signature[] signatures;
            if (Build.VERSION.SDK_INT >= 28) {
                if (info == null || info.signingInfo == null) {
                    return null;
                }
                signatures = info.signingInfo.getApkContentsSigners();
            } else {
                signatures = info == null ? null : info.signatures;
            }
            if (signatures == null || signatures.length == 0) {
                return null;
            }
            List<String> digests = new ArrayList<>();
            for (Signature signature : signatures) {
                digests.add(sha256Hex(signature.toByteArray()));
            }
            digests.sort(null);
            if (digests.size() == 1) {
                return digests.get(0);
            }
            return sha256Hex(String.join(",", digests)
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String sha256Hex(byte[] data) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(data);
        StringBuilder out = new StringBuilder();
        for (byte b : hash) {
            out.append(String.format(Locale.US, "%02x", b & 0xFF));
        }
        return out.toString();
    }

    private void showBatchSelection() {
        showBatchSelection(null);
    }

    private void showBatchSelection(
            PendingResultLogic.BatchState restored) {
        if (mutatingBusy) {
            toast(getString(R.string.error_busy));
            return;
        }
        if (!rootOk) {
            toast(getString(R.string.error_root_unavailable));
            return;
        }
        if (!storeLoaded) {
            toast(getString(R.string.error_save_blocked));
            return;
        }
        List<AppEntry> favoriteApps = new ArrayList<>();
        for (AppEntry app : allApps) {
            if (AppLibraryLogic.isFavorite(favorites, app.userId, app.packageName)) {
                favoriteApps.add(app);
            }
        }
        if (favoriteApps.isEmpty()) {
            toast(getString(R.string.batch_no_favorites));
            return;
        }
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        TextView intro = Ui.text(this, R.style.Text_BodyMedium,
                getString(R.string.batch_intro));
        intro.setTextColor(getColor(R.color.on_surface_variant));
        content.addView(intro);
        java.util.Set<AppEntry> selected =
                new java.util.LinkedHashSet<>();
        batchState = restored == null
                ? new PendingResultLogic.BatchState() : restored;
        batchState.preview = false;
        batchState.previewIds.clear();
        java.util.Set<String> restoredKeys = restored == null
                ? null : new java.util.LinkedHashSet<>(
                        restored.selectedKeys);
        batchState.selectedKeys.clear();
        List<android.widget.CheckBox> boxes = new ArrayList<>();
        LinearLayout card = Ui.groupCard(this);
        for (AppEntry app : favoriteApps) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dpValue(this, 64));
            int rowPad = Ui.dp(this, R.dimen.space_s);
            row.setPaddingRelative(rowPad, rowPad, rowPad, rowPad);
            row.setBackgroundResource(R.drawable.bg_button_text);
            android.widget.CheckBox box =
                    new android.widget.CheckBox(this);
            box.setMinHeight(Ui.dp(this, R.dimen.touch_target));
            box.setMinWidth(Ui.dp(this, R.dimen.touch_target));
            box.setFocusable(false);
            box.setContentDescription(app.label + ", "
                    + app.packageName
                    + (app.canSave() ? ""
                            : ", " + getString(
                                    R.string.batch_cannot_save)));
            box.setEnabled(app.canSave());
            boolean initiallyChecked = app.canSave()
                    && (restoredKeys == null || restoredKeys.contains(
                            PendingResultLogic.memberKey(
                                    app.userId, app.packageName)));
            if (initiallyChecked) {
                box.setChecked(true);
                selected.add(app);
                batchState.selectedKeys.add(
                        PendingResultLogic.memberKey(
                                app.userId, app.packageName));
            }
            box.setOnCheckedChangeListener((view, checked) -> {
                String key = PendingResultLogic.memberKey(
                        app.userId, app.packageName);
                if (checked) {
                    selected.add(app);
                    if (batchState != null
                            && !batchState.selectedKeys
                                    .contains(key)) {
                        batchState.selectedKeys.add(key);
                    }
                } else {
                    selected.remove(app);
                    if (batchState != null) {
                        batchState.selectedKeys.remove(key);
                    }
                }
            });
            boxes.add(box);
            row.addView(box);
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams textsParams =
                    new LinearLayout.LayoutParams(0,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            textsParams.setMarginStart(Ui.dp(this, R.dimen.space_s));
            texts.setLayoutParams(textsParams);
            TextView label = Ui.text(this, R.style.Text_BodyLarge,
                    app.label);
            label.setMaxLines(2);
            texts.addView(label);
            TextView detail = Ui.text(this, R.style.Text_BodySmall,
                    app.packageName + " - "
                            + getString(R.string.backup_user_option,
                                    app.userId) + "\n"
                            + (app.ssaid == null
                                    ? getString(
                                            R.string.batch_current_none)
                                    : app.ssaid)
                            + (app.canSave() ? ""
                                    : "\n" + getString(
                                            R.string.batch_cannot_save)));
            detail.setTextDirection(View.TEXT_DIRECTION_LTR);
            texts.addView(detail);
            Ui.hideFromAccessibility(texts);
            row.addView(texts);
            row.setClickable(app.canSave());
            row.setFocusable(app.canSave());
            Ui.hideFromAccessibility(box);
            Ui.describeCheckableState(row,
                    box.getContentDescription(), box::isChecked,
                    app.canSave(),
                    android.widget.CheckBox.class.getName());
            row.setOnClickListener(view -> {
                Ui.haptic(view, Ui.HAPTIC_TAP);
                box.setChecked(!box.isChecked());
            });
            Ui.touchable(row);
            card.addView(row);
        }
        content.addView(card);
        LinearLayout buttons = batchButtonRow();
        buttons.addView(Ui.button(this, R.string.batch_select_all,
                false, view -> {
                    for (int i = 0; i < boxes.size(); i++) {
                        if (favoriteApps.get(i).canSave()) {
                            boxes.get(i).setChecked(true);
                        }
                    }
                }));
        buttons.addView(Ui.button(this, R.string.batch_select_none,
                false, view -> {
                    for (android.widget.CheckBox box : boxes) {
                        box.setChecked(false);
                    }
                }));
        content.addView(buttons);
        LinearLayout actions = batchButtonRow();
        final android.app.Dialog[] dialogHolder =
                new android.app.Dialog[1];
        actions.addView(Ui.button(this, R.string.action_cancel, false,
                view -> dialogHolder[0].dismiss()));
        actions.addView(Ui.button(this, R.string.batch_continue, true,
                view -> {
                    if (selected.isEmpty()) {
                        toast(getString(R.string.batch_none_selected));
                        return;
                    }
                    List<AppEntry> chosen = new ArrayList<>();
                    for (AppEntry app : favoriteApps) {
                        if (selected.contains(app)) {
                            chosen.add(app);
                        }
                    }
                    if (batchState != null) {
                        batchState.preview = true;
                        batchState.selectedKeys.clear();
                        for (AppEntry app : chosen) {
                            batchState.selectedKeys.add(
                                    PendingResultLogic.memberKey(
                                            app.userId,
                                            app.packageName));
                        }
                    }
                    dialogHolder[0].dismiss();
                    showBatchPreview(chosen);
                }));
        content.addView(actions);
        batchShowing = true;
        dialogHolder[0] = Sheet.showCustomDialog(this,
                R.string.batch_title, content);
        dialogHolder[0].setOnDismissListener(dismissed -> {
            batchShowing = false;
            if (!isChangingConfigurations()
                    && batchState != null && !batchState.preview) {
                batchState = null;
                showPendingResultIfAny();
            }
        });
    }

    private LinearLayout batchButtonRow() {
        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        buttons.setTag("button-row");
        buttons.setLayoutParams(Ui.matchWrapTopMargin(this,
                R.dimen.space_m));
        return buttons;
    }

    private Map<Integer, java.util.Set<String>> takenIdsByUser() {
        Map<Integer, java.util.Set<String>> taken = new HashMap<>();
        for (AppEntry app : allApps) {
            java.util.Set<String> ids = taken.get(app.userId);
            if (ids == null) {
                ids = new java.util.LinkedHashSet<>();
                taken.put(app.userId, ids);
            }
            String effective = overrides.overrideValue(app.userId,
                    app.packageName);
            if (effective != null) {
                ids.add(effective);
            }
            if (app.ssaid != null) {
                ids.add(app.ssaid);
            }
        }
        return taken;
    }

    private void showBatchPreview(List<AppEntry> chosen) {
        showBatchPreview(chosen, null);
    }

    private void showBatchPreview(List<AppEntry> chosen,
                                  Map<String, String> previewIds) {
        BatchLogic.Plan plan = previewIds == null
                ? BatchLogic.plan(allApps, chosen, takenIdsByUser())
                : BatchLogic.planWithPreviewIds(allApps, chosen,
                        takenIdsByUser(), previewIds);
        if (plan.groups.isEmpty()) {
            batchState = null;
            toast(getString(R.string.batch_none_selected));
            return;
        }
        batchState = new PendingResultLogic.BatchState();
        batchState.preview = true;
        for (AppEntry app : chosen) {
            batchState.selectedKeys.add(PendingResultLogic.memberKey(
                    app.userId, app.packageName));
        }
        for (BatchLogic.Group group : plan.groups) {
            AppEntry representative = group.selected.isEmpty()
                    ? group.members.get(0) : group.selected.get(0);
            batchState.previewIds.put(
                    BatchLogic.groupKey(representative), group.newId);
        }
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        TextView summary = Ui.text(this, R.style.Text_BodyMedium,
                getString(R.string.batch_preview_summary,
                        plan.memberCount(), plan.groups.size()));
        content.addView(summary);
        if (plan.anyShared()) {
            LinearLayout banner = Ui.banner(this, R.drawable.ic_key,
                    getString(R.string.batch_shared_warning), true);
            banner.setLayoutParams(Ui.matchWrapTopMargin(this,
                    R.dimen.space_m));
            content.addView(banner);
        }
        boolean forceStop = instantApplyEffective()
                || appSettings.forceStopDefault();
        TextView note = Ui.text(this, R.style.Text_BodySmall,
                getString(forceStop
                        ? R.string.batch_force_stop_note
                        : R.string.batch_no_force_stop_note));
        note.setTextColor(getColor(R.color.on_surface_variant));
        note.setLayoutParams(Ui.matchWrapTopMargin(this,
                R.dimen.space_s));
        content.addView(note);
        for (BatchLogic.Group group : plan.groups) {
            LinearLayout card = Ui.groupCard(this);
            int cardPad = Ui.dp(this, R.dimen.space_m);
            card.setPadding(cardPad, cardPad, cardPad, cardPad);
            for (AppEntry member : group.members) {
                boolean isSelected = group.selected.contains(member);
                TextView line = Ui.text(this,
                        R.style.Text_BodyLarge,
                        member.label + (isSelected ? ""
                                : " — " + getString(
                                        R.string.badge_shared))
                                + (member.userId != 0
                                        ? " — " + getString(
                                                R.string.note_other_user,
                                                member.userId)
                                        : ""));
                line.setMaxLines(2);
                card.addView(line);
                TextView pkg = Ui.text(this, R.style.Text_MonoSmall,
                        member.packageName);
                pkg.setTextColor(
                        getColor(R.color.on_surface_variant));
                pkg.setTextDirection(View.TEXT_DIRECTION_LTR);
                pkg.setMaxLines(2);
                card.addView(pkg);
            }
            TextView ids = Ui.text(this, R.style.Text_MonoSmall,
                    (group.previousId == null
                            ? getString(R.string.batch_current_none)
                            : group.previousId)
                            + "  →  " + group.newId);
            ids.setTextDirection(View.TEXT_DIRECTION_LTR);
            ids.setLayoutParams(Ui.matchWrapTopMargin(this,
                    R.dimen.space_s));
            card.addView(ids);
            content.addView(card);
        }
        LinearLayout actions = batchButtonRow();
        final android.app.Dialog[] dialogHolder =
                new android.app.Dialog[1];
        actions.addView(Ui.button(this, R.string.batch_regenerate,
                false, view -> {
                    dialogHolder[0].dismiss();
                    showBatchPreview(chosen);
                }));
        actions.addView(Ui.button(this, R.string.action_cancel, false,
                view -> dialogHolder[0].dismiss()));
        actions.addView(Ui.button(this, R.string.batch_confirm, true,
                view -> {
                    dialogHolder[0].dismiss();
                    executeBatch(plan, false);
                }));
        content.addView(actions);
        batchShowing = true;
        dialogHolder[0] = Sheet.showCustomDialog(this,
                R.string.batch_preview_title, content);
        dialogHolder[0].setOnDismissListener(dismissed -> {
            batchShowing = false;
            if (!isChangingConfigurations()) {
                batchState = null;
                showPendingResultIfAny();
            }
        });
    }

    private static final class BatchOutcome {
        final BatchLogic.Group group;
        boolean success;
        String error;
        String backup;
        String warning;

        BatchOutcome(BatchLogic.Group group) {
            this.group = group;
        }
    }

    private void executeBatch(BatchLogic.Plan plan, boolean restore) {
        if (!storeLoaded) {
            toast(getString(R.string.error_save_blocked));
            return;
        }
        if (!beginMutating()) {
            return;
        }
        final boolean instant = instantApplyEffective();
        final boolean forceStop = instant
                || appSettings.forceStopDefault();
        setLoading(true);
        if (overviewSummary != null) {
            overviewSummary.setText(R.string.status_saving);
        }
        AppLog.log("I", "Batch", (restore ? "Undo" : "Randomize")
                + " started: groups=" + plan.groups.size()
                + " apps=" + plan.memberCount()
                + " instant=" + instant
                + " forceStop=" + forceStop);
        boolean queued = execute(() -> {
            List<BatchOutcome> outcomes = new ArrayList<>();
            Map<Integer, List<BatchLogic.Group>> byUser =
                    BatchLogic.groupsByUser(plan);
            boolean overrideOk = true;
            List<String[]> stopPairs = new ArrayList<>();
            for (Map.Entry<Integer, List<BatchLogic.Group>> entry
                    : byUser.entrySet()) {
                List<SsaidStore.Assignment> assignments =
                        new ArrayList<>();
                for (BatchLogic.Group group : entry.getValue()) {
                    for (AppEntry member : group.members) {
                        if (member.canSave()) {
                            assignments.add(new SsaidStore.Assignment(
                                    new SsaidStore.Target(
                                            member.packageName,
                                            member.appId,
                                            member.userId),
                                    group.newId));
                        }
                    }
                }
                String backup = null;
                String error = null;
                String warning = null;
                SsaidStore.CommitResult result = null;
                try {
                    result = store.setAssignments(assignments);
                    backup = result.backupName;
                    warning = result.warning;
                } catch (Exception e) {
                    error = errorMessage(e);
                    AppLog.error("Batch", "Batch write failed for user "
                            + entry.getKey(), e);
                }
                if (error == null && result != null) {
                    List<String> warnings = new ArrayList<>();
                    if (warning != null) {
                        warnings.add(warning);
                    }
                    if (!restore) {
                        try {
                            Map<String, String> originals =
                                    new HashMap<>();
                            for (BatchLogic.Group group
                                    : entry.getValue()) {
                                for (AppEntry member
                                        : group.members) {
                                    String fresh = result
                                            .previousValues
                                            .get(member.packageName);
                                    if (fresh != null) {
                                        originals.put(
                                                OverrideKeys.key(
                                                        member.userId,
                                                        member.packageName),
                                                fresh);
                                    }
                                }
                            }
                            overrides.rememberOriginalsBatch(
                                    originals);
                        } catch (Exception e) {
                            warnings.add("original Android IDs"
                                    + " could not be recorded: "
                                    + e.getMessage());
                            AppLog.error("Batch",
                                    "Recording originals failed", e);
                        }
                    }
                    Map<String, String> overrideValues =
                            new HashMap<>();
                    for (BatchLogic.Group group : entry.getValue()) {
                        for (AppEntry member : group.members) {
                            overrideValues.put(OverrideKeys.key(
                                    member.userId, member.packageName),
                                    restore ? null : group.newId);
                            if (forceStop) {
                                stopPairs.add(new String[]{
                                        member.packageName,
                                        String.valueOf(member.userId)});
                            }
                        }
                        for (AppEntry member : group.selected) {
                            String freshPrevious = result
                                    .previousValues
                                    .containsKey(member.packageName)
                                    ? result.previousValues
                                            .get(member.packageName)
                                    : group.previousId;
                            try {
                                appSettings.recordHistory(
                                        member.userId,
                                        member.packageName,
                                        member.label,
                                        freshPrevious == null
                                                ? "" : freshPrevious,
                                        group.newId == null
                                                ? "" : group.newId,
                                        restore);
                            } catch (Exception e) {
                                warnings.add("change history could"
                                        + " not be recorded: "
                                        + e.getMessage());
                                AppLog.error("Batch",
                                        "History failed", e);
                            }
                        }
                    }
                    try {
                        if (!overrides.setOverridesBatch(
                                overrideValues)) {
                            overrideOk = false;
                        }
                    } catch (Exception e) {
                        overrideOk = false;
                        AppLog.error("Batch",
                                "Instant Apply sync failed", e);
                    }
                    warning = warnings.isEmpty() ? null
                            : String.join("; ", warnings);
                }
                for (BatchLogic.Group group : entry.getValue()) {
                    BatchOutcome outcome = new BatchOutcome(group);
                    outcome.success = error == null;
                    outcome.error = error;
                    outcome.backup = backup;
                    outcome.warning = warning;
                    outcomes.add(outcome);
                }
            }
            if (!stopPairs.isEmpty()) {
                try {
                    java.util.Set<String> stopped = RootShell
                            .parseForceStopped(
                                    RootShell.forceStopAll(
                                            stopPairs).out);
                    AppLog.log("I", "Batch", "Force-stopped "
                            + stopped.size() + " of "
                            + stopPairs.size() + " apps");
                } catch (Exception e) {
                    AppLog.error("Batch", "Force-stop failed", e);
                }
            }
            final boolean overridesOk = overrideOk;
            PendingResultLogic.Result pending =
                    new PendingResultLogic.Result();
            pending.kind = PendingResultLogic.KIND_BATCH;
            pending.restore = restore;
            pending.overridesOk = overridesOk;
            int doneCount = 0;
            int totalCount = 0;
            for (BatchOutcome outcome : outcomes) {
                PendingResultLogic.Outcome saved =
                        new PendingResultLogic.Outcome();
                saved.success = outcome.success;
                saved.error = outcome.error;
                saved.backup = outcome.backup;
                saved.warning = outcome.warning;
                saved.groupUserId = outcome.group.userId;
                saved.previousId = outcome.group.previousId;
                saved.newId = outcome.group.newId;
                for (AppEntry member : outcome.group.members) {
                    totalCount++;
                    if (outcome.success) {
                        doneCount++;
                    }
                    saved.members.add(new PendingResultLogic.Member(
                            member.userId, member.packageName,
                            member.label, member.canSave()));
                }
                for (AppEntry member : outcome.group.selected) {
                    saved.selectedKeys.add(
                            PendingResultLogic.memberKey(
                                    member.userId,
                                    member.packageName));
                }
                pending.outcomes.add(saved);
            }
            AppLog.log("I", "Batch", "Finished: " + doneCount
                    + " of " + totalCount + " apps, restore="
                    + restore + ", overridesOk=" + overridesOk);
            deliverMainResult(pending);
            final boolean allDone = doneCount == totalCount;
            runOnUiThread(() -> {
                endMutating();
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                setLoading(false);
                Ui.haptic(overviewSummary, allDone
                        ? Ui.HAPTIC_CONFIRM : Ui.HAPTIC_REJECT);
                showPendingResultIfAny();
                load();
            });
        });
        if (!queued) {
            endMutating();
            setLoading(false);
        }
    }

    private void exportCsv() {
        AppLog.log("I", "Export", "CSV export requested for "
                + allApps.size() + " apps");
        CsvExport.writeAndShare(this, executor,
                CsvExport.buildCsv(new ArrayList<>(allApps)));
    }

    private void openSettings() {
        if (mutatingBusy) {
            toast(getString(R.string.error_busy));
            return;
        }
        if (!hasLoadedOnce) {
            pendingOpenSettings = true;
            return;
        }
        Intent intent = new Intent(this, SettingsActivity.class);
        intent.putExtra(SettingsActivity.EXTRA_INSTANT_STATE,
                instantState());
        intent.putExtra(SettingsActivity.EXTRA_MODULE_LOADED,
                isInstantApplyModuleActive());
        intent.putExtra(SettingsActivity.EXTRA_HOOK_CONFIRMED,
                hookConfirmed);
        intent.putExtra(SettingsActivity.EXTRA_ROOT_OK, rootOk);
        intent.putExtra(SettingsActivity.EXTRA_APP_COUNT, allApps.size());
        intent.putExtra(SettingsActivity.EXTRA_FILE_COUNT,
                store.fileCount());
        intent.putExtra(SettingsActivity.EXTRA_BACKUP_DIR,
                backupDir.getAbsolutePath());
        CsvExport.rememberCatalog(allApps);
        intent.putExtra(SettingsActivity.EXTRA_WITH_ID_COUNT,
                countWithEntry());
        intent.putExtra(SettingsActivity.EXTRA_FAVORITES_COUNT,
                countFavorites());
        intent.putExtra(SettingsActivity.EXTRA_ROOT_MANAGER,
                rootManagerName);
        startActivityForResult(intent, REQUEST_SETTINGS);
    }

    private void updateInstantChip() {
        if (instantChip == null || instantChipLabel == null) {
            return;
        }
        int state = appSettings.instantApplyEnabled()
                ? instantState() : SettingsLogic.INSTANT_INACTIVE;
        int background;
        int dot;
        int onContainer;
        int icon;
        int label;
        if (state == SettingsLogic.INSTANT_CONFIRMED) {
            background = R.drawable.bg_status_active;
            dot = R.drawable.bg_status_dot_active;
            onContainer = R.color.on_status_active_container;
            icon = R.drawable.ic_bolt;
            label = R.string.instant_chip_active;
        } else if (state == SettingsLogic.INSTANT_UNCONFIRMED) {
            background = R.drawable.bg_status_warning;
            dot = R.drawable.bg_status_dot_warning;
            onContainer = R.color.on_status_warning_container;
            icon = R.drawable.ic_warning;
            label = R.string.instant_chip_unconfirmed;
        } else {
            background = R.drawable.bg_status_inactive;
            dot = R.drawable.bg_status_dot_inactive;
            onContainer = R.color.on_status_inactive_container;
            icon = R.drawable.ic_warning;
            label = R.string.instant_chip_inactive;
        }
        instantChip.setBackgroundResource(background);
        instantChipLabel.setText(label);
        instantChip.setContentDescription(getString(label) + ". "
                + getString(R.string.instant_chip_description));
        instantChipLabel.setTextColor(getColor(onContainer));
        if (instantChipDot != null) {
            instantChipDot.setBackgroundResource(dot);
        }
        if (instantChipIcon != null) {
            instantChipIcon.setImageResource(icon);
            DynamicTheme.tintIcon(instantChipIcon,
                    getColor(onContainer));
        }
        if (instantChipChevron != null) {
            DynamicTheme.tintIcon(instantChipChevron,
                    getColor(onContainer));
        }
    }

    private void showHelp() {
        showHelpTopic(-1);
    }

    private void showHelpTopic(int topic) {
        Intent intent = new Intent(this, HelpActivity.class);
        intent.putExtra(HelpActivity.EXTRA_TOPIC, topic);
        startActivity(intent);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
