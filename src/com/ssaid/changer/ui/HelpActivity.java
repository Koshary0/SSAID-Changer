package com.ssaid.changer.ui;

import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ssaid.changer.R;

public final class HelpActivity extends BaseActivity {
    static final String EXTRA_TOPIC = "topic";
    static final int TOPIC_START = 0;
    static final int TOPIC_INSTANT = 1;
    static final int TOPIC_BACKUP = 5;
    static final int TOPIC_OVERVIEW = 10;
    private static final String STATE_OPEN_TOPICS = "open_topics";
    private final java.util.Set<Integer> openTopics =
            new java.util.LinkedHashSet<>();
    private View deepLinkTarget;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        int openTopic = getIntent().getIntExtra(EXTRA_TOPIC, -1);
        if (savedInstanceState != null
                && savedInstanceState.containsKey(STATE_OPEN_TOPICS)) {
            int[] saved = savedInstanceState.getIntArray(
                    STATE_OPEN_TOPICS);
            if (saved != null) {
                for (int topic : saved) {
                    openTopics.add(topic);
                }
            }
            openTopic = -2;
        }
        setContentView(buildLayout(openTopic));
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        int[] saved = new int[openTopics.size()];
        int i = 0;
        for (int topic : openTopics) {
            saved[i++] = topic;
        }
        outState.putIntArray(STATE_OPEN_TOPICS, saved);
    }

    private View buildLayout(int openTopic) {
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
                getString(R.string.help_title));
        Ui.heading(title);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.setMarginStart(Ui.dp(this, R.dimen.space_s));
        title.setLayoutParams(titleParams);
        header.addView(title);
        root.addView(header);


        root.addView(topic(0, R.drawable.ic_shield,
                R.string.help_start_title, openTopic,
                body(R.string.help_start_body),
                Ui.numberedStep(this, 1,
                        getString(R.string.help_start_step1)),
                Ui.numberedStep(this, 2,
                        getString(R.string.help_start_step2)),
                Ui.numberedStep(this, 3,
                        getString(R.string.help_start_step3))));
        root.addView(topic(1, R.drawable.ic_bolt,
                R.string.help_instant_title, openTopic,
                body(R.string.help_instant_body),
                Ui.numberedStep(this, 1,
                        getString(R.string.settings_setup_step1)),
                Ui.numberedStep(this, 2,
                        getString(R.string.settings_setup_step2)),
                Ui.numberedStep(this, 3,
                        getString(R.string.settings_setup_step3))));
        root.addView(topic(2, R.drawable.ic_info,
                R.string.help_no_entry_title, openTopic,
                body(R.string.help_no_entry_body)));
        root.addView(topic(3, R.drawable.ic_key,
                R.string.help_shared_title, openTopic,
                body(R.string.help_shared_body)));
        root.addView(topic(4, R.drawable.ic_warning,
                R.string.help_recognized_title, openTopic,
                body(R.string.help_recognized_body),
                Ui.numberedStep(this, 1,
                        getString(R.string.help_recognized_step1)),
                Ui.numberedStep(this, 2,
                        getString(R.string.help_recognized_step2)),
                Ui.numberedStep(this, 3,
                        getString(R.string.help_recognized_step3))));
        root.addView(topic(9, R.drawable.ic_warning,
                R.string.help_data_title, openTopic,
                body(R.string.help_data_body)));
        root.addView(topic(TOPIC_BACKUP, R.drawable.ic_database,
                R.string.help_backup_title, openTopic,
                body(R.string.help_backup_body)));
        root.addView(topic(11, R.drawable.ic_export,
                R.string.help_transfer_title, openTopic,
                body(R.string.help_transfer_body)));
        root.addView(topic(6, R.drawable.ic_shield,
                R.string.help_safety_title, openTopic,
                body(R.string.help_safety_body)));
        root.addView(topic(7, R.drawable.ic_power,
                R.string.help_power_title, openTopic,
                body(R.string.help_power_body)));
        root.addView(topic(8, R.drawable.ic_star,
                R.string.help_library_title, openTopic,
                body(R.string.help_library_body)));
        root.addView(topic(TOPIC_OVERVIEW, R.drawable.ic_info,
                R.string.help_overview_title, openTopic,
                body(R.string.help_overview_body)));
        if (deepLinkTarget != null) {
            final View target = deepLinkTarget;
            scroll.addOnLayoutChangeListener(
                    new View.OnLayoutChangeListener() {
                        @Override
                        public void onLayoutChange(
                                View view, int left, int top,
                                int right, int bottom, int oldLeft,
                                int oldTop, int oldRight,
                                int oldBottom) {
                            if (root.getHeight() <= 0
                                    || scroll.getHeight() <= 0) {
                                return;
                            }
                            scroll.removeOnLayoutChangeListener(this);
                            int margin = Ui.dp(HelpActivity.this,
                                    R.dimen.space_m);
                            scroll.scrollTo(0, Math.max(0,
                                    target.getTop() - margin));
                        }
                    });
        }
        return scroll;
    }

    private TextView body(int stringRes) {
        TextView view = Ui.text(this, R.style.Text_BodyMedium,
                getString(stringRes));
        view.setTextSize(15f);
        view.setLineSpacing(0f, 1.25f);
        view.setLayoutParams(
                Ui.matchWrapTopMargin(this, R.dimen.space_s));
        return view;
    }

    private View topic(int index, int iconRes, int titleRes,
                       int openTopic, View... content) {
        LinearLayout card = Ui.groupCard(this);
        LinearLayout bodyColumn = new LinearLayout(this);
        bodyColumn.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, R.dimen.space_s);
        bodyColumn.setPaddingRelative(pad, 0, pad, pad);
        for (View view : content) {
            bodyColumn.addView(view);
        }
        boolean open = openTopic == -2 ? openTopics.contains(index)
                : openTopic == index || (openTopic < 0 && index == 0);
        if (openTopic >= 0 && openTopic == index) {
            deepLinkTarget = card;
        }
        if (open) {
            openTopics.add(index);
        }
        bodyColumn.setVisibility(open ? View.VISIBLE : View.GONE);
        ImageView chevron = Ui.icon(this, R.drawable.ic_chevron_down, 20,
                R.color.on_surface_variant);
        chevron.setRotation(open ? 180f : 0f);
        Runnable[] toggle = new Runnable[1];
        LinearLayout headerRow = Ui.settingRow(this, iconRes,
                getString(titleRes), null, chevron,
                view -> toggle[0].run());
        toggle[0] = () -> {
            boolean show =
                    bodyColumn.getVisibility() != View.VISIBLE;
            if (show) {
                openTopics.add(index);
            } else {
                openTopics.remove(index);
            }
            bodyColumn.animate().cancel();
            chevron.animate().cancel();
            bodyColumn.setVisibility(
                    show ? View.VISIBLE : View.GONE);
            if (show) {
                bodyColumn.setAlpha(0f);
                bodyColumn.animate().alpha(1f)
                        .setDuration(180).start();
            } else {
                bodyColumn.setAlpha(1f);
            }
            chevron.animate().rotation(show ? 180f : 0f)
                    .setDuration(180).start();
            applyTopicAccessibility(headerRow, titleRes, show,
                    toggle[0]);
        };
        applyTopicAccessibility(headerRow, titleRes, open, toggle[0]);
        Ui.heading(headerRow);
        card.addView(headerRow);
        card.addView(bodyColumn);
        return card;
    }

    private void applyTopicAccessibility(View header, int titleRes,
                                         boolean open,
                                         Runnable toggle) {
        String title = getString(titleRes);
        String state = getString(open
                ? R.string.help_topic_expanded
                : R.string.help_topic_collapsed);
        header.setContentDescription(title + ", " + state);
        header.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host,
                    android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(
                        android.widget.Button.class.getName());
                info.addAction(open
                        ? android.view.accessibility.AccessibilityNodeInfo
                                .AccessibilityAction.ACTION_COLLAPSE
                        : android.view.accessibility.AccessibilityNodeInfo
                                .AccessibilityAction.ACTION_EXPAND);
                if (Build.VERSION.SDK_INT >= 30) {
                    info.setStateDescription(state);
                }
            }

            @Override
            public boolean performAccessibilityAction(View host,
                    int action, Bundle args) {
                if (action == android.view.accessibility
                        .AccessibilityNodeInfo.ACTION_EXPAND) {
                    if (!open) {
                        toggle.run();
                    }
                    return true;
                }
                if (action == android.view.accessibility
                        .AccessibilityNodeInfo.ACTION_COLLAPSE) {
                    if (open) {
                        toggle.run();
                    }
                    return true;
                }
                return super.performAccessibilityAction(host, action,
                        args);
            }
        });
    }
}
