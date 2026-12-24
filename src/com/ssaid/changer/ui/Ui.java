package com.ssaid.changer.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.os.Build;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import com.ssaid.changer.R;
import com.ssaid.changer.core.AppSettings;
import com.ssaid.changer.core.SettingsLogic;

final class Ui {
    static final int HAPTIC_TAP = 0;
    static final int HAPTIC_CONFIRM = 1;
    static final int HAPTIC_REJECT = 2;

    private Ui() {}

    static boolean hapticsOn(Context context) {
        return context != null && SettingsLogic.shouldVibrate(
                new AppSettings(context).hapticsEnabled());
    }

    static void haptic(View view, int kind) {
        if (view == null || !hapticsOn(view.getContext())) {
            return;
        }
        int constant;
        if (kind == HAPTIC_CONFIRM
                && android.os.Build.VERSION.SDK_INT >= 30) {
            constant = android.view.HapticFeedbackConstants.CONFIRM;
        } else if (kind == HAPTIC_REJECT
                && android.os.Build.VERSION.SDK_INT >= 30) {
            constant = android.view.HapticFeedbackConstants.REJECT;
        } else {
            constant = android.view.HapticFeedbackConstants.VIRTUAL_KEY;
        }
        view.setHapticFeedbackEnabled(true);
        view.performHapticFeedback(constant);
    }

    static <T extends View> T touchable(T view) {
        view.setHapticFeedbackEnabled(hapticsOn(view.getContext()));
        return view;
    }

    static void applyDialogInsets(final View root) {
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
            android.graphics.Insets ime = insets.getInsets(
                    android.view.WindowInsets.Type.ime());
            view.setPadding(start + bars.left, top,
                    end + bars.right,
                    bottom + Math.max(bars.bottom, ime.bottom));
            return insets;
        });
        root.requestApplyInsets();
    }

    static void hideFromAccessibility(View view) {
        if (view != null) {
            view.setImportantForAccessibility(
                    View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
    }

    static void describeCheckable(View view, CharSequence label,
                                  boolean checked) {
        describeCheckableState(view, label, () -> checked, true,
                android.widget.CompoundButton.class.getName());
    }

    static void describeCheckableState(View view, CharSequence label,
                                       java.util.function.BooleanSupplier checked,
                                       boolean enabled,
                                       String className) {
        view.setContentDescription(label);
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host,
                    android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(className);
                info.setCheckable(true);
                info.setChecked(checked.getAsBoolean());
                info.setEnabled(enabled);
            }
        });
    }

    static void describeButton(View view) {
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host,
                    android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(
                        android.widget.Button.class.getName());
            }
        });
    }

    static void applyHapticPolicy(View view) {
        if (view == null) {
            return;
        }
        view.setHapticFeedbackEnabled(hapticsOn(view.getContext()));
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                applyHapticPolicy(group.getChildAt(i));
            }
        }
    }

    static Button buttonDanger(Context context, int stringRes,
                               View.OnClickListener listener) {
        Button button = new Button(context);
        button.setText(stringRes);
        button.setTextAppearance(R.style.Text_LabelLarge);
        button.setTextColor(context.getColor(R.color.on_error_solid));
        button.setBackgroundResource(R.drawable.bg_button_danger);
        button.setAllCaps(false);
        button.setSingleLine(false);
        button.setMaxLines(2);
        button.setMinHeight(dp(context, R.dimen.touch_target));
        button.setMinimumHeight(dp(context, R.dimen.touch_target));
        button.setMinWidth(dp(context, R.dimen.touch_target));
        button.setMinimumWidth(dp(context, R.dimen.touch_target));
        int pad = dp(context, R.dimen.space_m);
        button.setPadding(pad, 0, pad, 0);
        button.setOnClickListener(listener);
        return touchable(button);
    }

    static LinearLayout statusPanel(Context context, int state,
                                    CharSequence title,
                                    CharSequence subtitle) {
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.HORIZONTAL);
        panel.setGravity(Gravity.CENTER_VERTICAL);
        boolean confirmed = state
                == com.ssaid.changer.core.SettingsLogic.INSTANT_CONFIRMED;
        boolean unconfirmed = state
                == com.ssaid.changer.core.SettingsLogic.INSTANT_UNCONFIRMED;
        panel.setBackgroundResource(confirmed
                ? R.drawable.bg_status_active
                : unconfirmed ? R.drawable.bg_status_warning
                        : R.drawable.bg_status_inactive);
        int pad = dp(context, R.dimen.space_m);
        panel.setPaddingRelative(pad, pad, pad, pad);
        LinearLayout.LayoutParams params = matchWrap();
        int margin = dpValue(context, 6);
        params.setMargins(margin, margin, margin, margin);
        panel.setLayoutParams(params);
        int onContainer = confirmed
                ? R.color.on_status_active_container
                : unconfirmed ? R.color.on_status_warning_container
                        : R.color.on_status_inactive_container;
        View dot = new View(context);
        int dotSize = dpValue(context, 10);
        LinearLayout.LayoutParams dotParams =
                new LinearLayout.LayoutParams(dotSize, dotSize);
        dotParams.setMarginEnd(dp(context, R.dimen.space_s));
        dot.setLayoutParams(dotParams);
        dot.setBackgroundResource(confirmed
                ? R.drawable.bg_status_dot_active
                : unconfirmed ? R.drawable.bg_status_dot_warning
                        : R.drawable.bg_status_dot_inactive);
        panel.addView(dot);
        panel.addView(icon(context,
                confirmed ? R.drawable.ic_check_circle
                        : R.drawable.ic_warning,
                22, onContainer));
        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textsParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textsParams.setMarginStart(dp(context, R.dimen.space_m));
        texts.setLayoutParams(textsParams);
        TextView titleView = text(context, R.style.Text_TitleMedium,
                title);
        titleView.setTextColor(context.getColor(onContainer));
        heading(titleView);
        texts.addView(titleView);
        if (subtitle != null && subtitle.length() > 0) {
            TextView sub = text(context, R.style.Text_BodySmall,
                    subtitle);
            sub.setTextColor(context.getColor(onContainer));
            texts.addView(sub);
        }
        panel.addView(texts);
        panel.setContentDescription(title + ". " + subtitle);
        panel.setFocusable(true);
        for (int i = 0; i < panel.getChildCount(); i++) {
            hideFromAccessibility(panel.getChildAt(i));
        }
        return panel;
    }

    static int dp(Context context, int dimenRes) {
        return context.getResources().getDimensionPixelSize(dimenRes);
    }

    static int dpValue(Context context, int value) {
        return Math.round(value
                * context.getResources().getDisplayMetrics().density);
    }

    static TextView text(Context context, int styleRes, CharSequence value) {
        TextView view = new TextView(context);
        view.setTextAppearance(styleRes);
        view.setText(value);
        view.setGravity(Gravity.START);
        return view;
    }

    static TextView text(Context context, int styleRes, int stringRes,
                         Object... args) {
        return text(context, styleRes, context.getString(stringRes, args));
    }

    static Button button(Context context, int stringRes, boolean filled,
                         View.OnClickListener listener) {
        Button button = new Button(context);
        button.setText(stringRes);
        button.setTextAppearance(R.style.Text_LabelLarge);
        button.setTextColor(context.getColor(
                filled ? R.color.on_primary : R.color.primary));
        button.setBackgroundResource(
                filled ? R.drawable.bg_button_filled
                        : R.drawable.bg_button_text);
        button.setAllCaps(false);
        button.setSingleLine(false);
        button.setMaxLines(2);
        button.setMinHeight(dp(context, R.dimen.touch_target));
        button.setMinimumHeight(dp(context, R.dimen.touch_target));
        int pad = dp(context, R.dimen.space_m);
        button.setPadding(pad, 0, pad, 0);
        button.setOnClickListener(listener);
        return touchable(button);
    }

    static ImageButton iconButton(Context context, int iconRes,
                                  int descriptionRes, int tintColorRes,
                                  View.OnClickListener listener) {
        ImageButton button = new ImageButton(context);
        button.setImageResource(iconRes);
        DynamicTheme.tintIcon(button,
                context.getColor(tintColorRes));
        button.setBackgroundResource(R.drawable.bg_icon_button);
        button.setContentDescription(context.getString(descriptionRes));
        int size = dp(context, R.dimen.touch_target);
        button.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        int pad = dpValue(context, 12);
        button.setPadding(pad, pad, pad, pad);
        button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        button.setOnClickListener(listener);
        return touchable(button);
    }

    static ImageView icon(Context context, int iconRes, int sizeDp,
                          int tintColorRes) {
        ImageView view = new ImageView(context);
        view.setImageResource(iconRes);
        DynamicTheme.tintIcon(view,
                context.getColor(tintColorRes));
        int size = dpValue(context, sizeDp);
        view.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        view.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        view.setImportantForAccessibility(
                View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    static View avatar(Context context, int sizeDp) {
        int size = dpValue(context, sizeDp);
        try (java.io.InputStream stream = context.getAssets()
                .open("developer_avatar.jpg")) {
            Bitmap source = BitmapFactory.decodeStream(stream);
            if (source != null) {
                Bitmap circle = Bitmap.createBitmap(source.getWidth(),
                        source.getHeight(), Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(circle);
                Path clip = new Path();
                clip.addOval(new RectF(0, 0, source.getWidth(),
                        source.getHeight()), Path.Direction.CW);
                canvas.clipPath(clip);
                canvas.drawBitmap(source, 0, 0,
                        new Paint(Paint.ANTI_ALIAS_FLAG
                                | Paint.FILTER_BITMAP_FLAG));
                ImageView view = new ImageView(context);
                view.setImageBitmap(circle);
                view.setScaleType(ImageView.ScaleType.CENTER_CROP);
                view.setLayoutParams(
                        new LinearLayout.LayoutParams(size, size));
                view.setContentDescription(context.getString(
                        R.string.developer_avatar_desc));
                return view;
            }
        } catch (Exception ignored) {
        }
        TextView initials = text(context, R.style.Text_TitleMedium, "K");
        initials.setGravity(Gravity.CENTER);
        initials.setTextColor(context.getColor(R.color.on_primary));
        initials.setBackgroundResource(R.drawable.bg_button_filled);
        initials.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        initials.setContentDescription(context.getString(
                R.string.developer_avatar_desc));
        return initials;
    }

    static FrameLayout chip(Context context, CharSequence label,
                            boolean selected,
                            View.OnClickListener listener) {
        FrameLayout frame = new FrameLayout(context);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        params.setMarginEnd(dp(context, R.dimen.space_xs));
        frame.setLayoutParams(params);
        frame.setClickable(true);
        frame.setFocusable(true);
        frame.setMinimumHeight(dp(context, R.dimen.touch_target));
        TextView text = text(context, R.style.Text_LabelLarge, label);
        text.setGravity(Gravity.CENTER);
        text.setSingleLine(false);
        text.setMaxLines(2);
        text.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13);
        int padH = dp(context, R.dimen.space_xs);
        int padV = dp(context, R.dimen.space_xs);
        text.setPadding(padH, padV, padH, padV);
        text.setMinimumHeight(dp(context, R.dimen.chip_height));
        hideFromAccessibility(text);
        FrameLayout.LayoutParams textParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        textParams.gravity = Gravity.CENTER_VERTICAL;
        frame.addView(text, textParams);
        frame.setTag(text);
        setChipSelected(context, frame, selected);
        frame.setOnClickListener(listener);
        return touchable(frame);
    }

    static void setChipSelected(Context context, FrameLayout chip,
                                boolean selected) {
        TextView text = (TextView) chip.getTag();
        text.setBackgroundResource(selected
                ? R.drawable.bg_chip_selected
                : R.drawable.bg_chip_unselected);
        text.setTextColor(context.getColor(selected
                ? R.color.on_accent_solid
                : R.color.on_surface_variant));
        chip.setSelected(selected);
        describeCheckable(chip, text.getText(), selected);
        DynamicTheme.applyToViewTree(context, chip);
        if (text.getBackground() instanceof RippleDrawable) {
            ((RippleDrawable) text.getBackground()).setColor(
                    ColorStateList.valueOf(DynamicTheme.remapColor(
                            context, context.getColor(selected
                                    ? R.color.on_primary_container
                                    : R.color.primary_container))));
        }
        if (text.getBackground() instanceof LayerDrawable) {
            LayerDrawable layers =
                    (LayerDrawable) text.getBackground();
            if (layers.getNumberOfLayers() > 0
                    && layers.getDrawable(0)
                            instanceof GradientDrawable) {
                GradientDrawable shape = (GradientDrawable)
                        layers.getDrawable(0).mutate();
                shape.setStroke(dpValue(context, 1),
                        DynamicTheme.remapColor(context,
                                context.getColor(selected
                                        ? R.color.accent_solid
                                        : R.color.outline)));
            }
        }
    }

    static void setChipLabel(FrameLayout chip, CharSequence label) {
        TextView text = (TextView) chip.getTag();
        text.setText(label);
        describeCheckable(chip, label, chip.isSelected());
    }

    static TextView badge(Context context, CharSequence label,
                          boolean warning) {
        TextView view = text(context, R.style.Text_LabelSmall, label);
        view.setGravity(Gravity.CENTER);
        view.setSingleLine(false);
        view.setMaxLines(2);
        view.setBackgroundResource(warning
                ? R.drawable.bg_badge_warning : R.drawable.bg_badge_tonal);
        view.setTextColor(context.getColor(warning
                ? R.color.on_tertiary_container
                : R.color.on_secondary_container));
        int padH = dpValue(context, 8);
        int padV = dpValue(context, 3);
        view.setPadding(padH, padV, padH, padV);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMarginStart(dp(context, R.dimen.space_s));
        view.setLayoutParams(params);
        return view;
    }

    static void styleSwitch(Context context, Switch toggle) {
        int[][] states = {
                {android.R.attr.state_checked},
                {-android.R.attr.state_checked},
        };
        toggle.setThumbTintList(new ColorStateList(states, new int[]{
                context.getColor(R.color.on_primary),
                context.getColor(R.color.outline),
        }));
        toggle.setTrackTintList(new ColorStateList(states, new int[]{
                context.getColor(R.color.accent_solid),
                context.getColor(R.color.surface_container_high),
        }));
        toggle.setShowText(false);
    }

    static LinearLayout banner(Context context, int iconRes,
                               CharSequence message, boolean warning) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(warning
                ? R.drawable.bg_banner : R.drawable.bg_banner_neutral);
        int pad = dp(context, R.dimen.space_m);
        row.setPadding(pad, pad, pad, pad);
        row.addView(icon(context, iconRes, 20, warning
                ? R.color.on_tertiary_container : R.color.primary));
        TextView text = text(context, R.style.Text_BodyMedium, message);
        text.setTextColor(context.getColor(warning
                ? R.color.on_tertiary_container : R.color.on_surface));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        params.setMarginStart(dp(context, R.dimen.space_s));
        row.addView(text, params);
        row.setContentDescription(message);
        row.setFocusable(true);
        for (int i = 0; i < row.getChildCount(); i++) {
            hideFromAccessibility(row.getChildAt(i));
        }
        return row;
    }

    static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams matchWrapTopMargin(Context context,
                                                        int dimenRes) {
        LinearLayout.LayoutParams params = matchWrap();
        params.topMargin = dp(context, dimenRes);
        return params;
    }

    static void heading(View view) {
        if (Build.VERSION.SDK_INT >= 28) {
            view.setAccessibilityHeading(true);
        }
    }

    static TextView sectionHeader(Context context, int titleRes) {
        TextView view = text(context, R.style.Text_LabelLarge,
                context.getString(titleRes));
        view.setTextColor(context.getColor(R.color.primary));
        view.setLayoutParams(matchWrapTopMargin(context,
                R.dimen.space_l));
        heading(view);
        return view;
    }

    static LinearLayout groupCard(Context context) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card);
        int pad = dpValue(context, 6);
        card.setPadding(pad, pad, pad, pad);
        card.setLayoutParams(matchWrapTopMargin(context,
                R.dimen.space_s));
        return card;
    }

    static LinearLayout settingRow(Context context, int iconRes,
                                   CharSequence title,
                                   CharSequence subtitle,
                                   View trailing,
                                   View.OnClickListener listener) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dpValue(context, 64));
        int pad = dp(context, R.dimen.space_s);
        row.setPaddingRelative(pad, pad, pad, pad);
        if (listener != null) {
            row.setClickable(true);
            row.setFocusable(true);
            row.setBackgroundResource(R.drawable.bg_button_text);
            row.setOnClickListener(listener);
        }
        FrameLayout iconBox = new FrameLayout(context);
        int box = dpValue(context, 40);
        iconBox.setLayoutParams(new LinearLayout.LayoutParams(box, box));
        iconBox.setBackgroundResource(R.drawable.bg_glyph_container);
        ImageView icon = icon(context, iconRes, 20,
                R.color.on_primary_container);
        FrameLayout.LayoutParams iconParams = new FrameLayout.LayoutParams(
                dpValue(context, 20), dpValue(context, 20));
        iconParams.gravity = Gravity.CENTER;
        iconBox.addView(icon, iconParams);
        row.addView(iconBox);
        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textsParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textsParams.setMarginStart(dp(context, R.dimen.space_m));
        texts.setLayoutParams(textsParams);
        texts.addView(text(context, R.style.Text_BodyLarge, title));
        if (subtitle != null && subtitle.length() > 0) {
            TextView sub = text(context, R.style.Text_BodySmall,
                    subtitle);
            sub.setLayoutParams(matchWrapTopMargin(context,
                    R.dimen.space_xs));
            texts.addView(sub);
        }
        row.addView(texts);
        if (trailing != null) {
            row.addView(trailing);
        }
        StringBuilder description = new StringBuilder();
        description.append(title);
        if (subtitle != null && subtitle.length() > 0) {
            description.append(", ").append(subtitle);
        }
        if (trailing instanceof TextView) {
            CharSequence value = ((TextView) trailing).getText();
            if (value != null && value.length() > 0) {
                description.append(", ").append(value);
            }
        }
        row.setContentDescription(description.toString());
        if (listener != null) {
            describeButton(row);
        }
        hideFromAccessibility(iconBox);
        hideFromAccessibility(texts);
        if (trailing != null
                && !(trailing instanceof Switch)) {
            hideFromAccessibility(trailing);
        }
        return touchable(row);
    }

    static Switch switchRow(Context context, LinearLayout parent,
                            int iconRes, int titleRes, int subtitleRes,
                            boolean checked,
                            java.util.function.Consumer<Boolean> onChange) {
        Switch toggle = new Switch(context);
        toggle.setChecked(checked);
        toggle.setContentDescription(subtitleRes == 0
                ? context.getString(titleRes)
                : context.getString(titleRes) + ", "
                        + context.getString(subtitleRes));
        toggle.setMinHeight(dp(context, R.dimen.touch_target));
        toggle.setMinWidth(dp(context, R.dimen.touch_target));
        toggle.setFocusable(false);
        styleSwitch(context, toggle);
        touchable(toggle);
        toggle.setOnCheckedChangeListener((view, value) -> {
            onChange.accept(value);
            applyHapticPolicy(view.getRootView());
            haptic(view, HAPTIC_TAP);
        });
        LinearLayout row = settingRow(context, iconRes,
                context.getString(titleRes),
                subtitleRes == 0 ? null
                        : context.getString(subtitleRes),
                toggle, view -> toggle.setChecked(!toggle.isChecked()));
        hideFromAccessibility(toggle);
        describeCheckableState(row, toggle.getContentDescription(),
                toggle::isChecked, true,
                Switch.class.getName());
        parent.addView(row);
        return toggle;
    }

    static void setSettingRowSubtitle(LinearLayout row,
                                      CharSequence subtitle) {
        if (row == null || row.getChildCount() < 2
                || !(row.getChildAt(1) instanceof LinearLayout)) {
            return;
        }
        LinearLayout texts = (LinearLayout) row.getChildAt(1);
        if (texts.getChildCount() < 2
                || !(texts.getChildAt(1) instanceof TextView)) {
            return;
        }
        ((TextView) texts.getChildAt(1)).setText(subtitle);
        StringBuilder description = new StringBuilder();
        if (texts.getChildAt(0) instanceof TextView) {
            description.append(
                    ((TextView) texts.getChildAt(0)).getText());
        }
        if (subtitle != null && subtitle.length() > 0) {
            description.append(", ").append(subtitle);
        }
        row.setContentDescription(description.toString());
    }

    static TextView valueText(Context context, CharSequence value) {
        TextView view = text(context, R.style.Text_BodyMedium, value);
        view.setTextColor(context.getColor(R.color.on_surface_variant));
        view.setSingleLine(false);
        view.setMaxLines(2);
        view.setGravity(Gravity.END);
        return view;
    }

    static LinearLayout numberedStep(Context context, int number,
                                     CharSequence body) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        row.setLayoutParams(matchWrapTopMargin(context,
                R.dimen.space_s));
        TextView badge = text(context, R.style.Text_LabelMedium,
                String.valueOf(number));
        badge.setGravity(Gravity.CENTER);
        badge.setBackgroundResource(R.drawable.bg_badge_tonal);
        badge.setTextColor(context.getColor(
                R.color.on_secondary_container));
        int size = dpValue(context, 24);
        badge.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        hideFromAccessibility(badge);
        row.addView(badge);
        TextView text = text(context, R.style.Text_BodyMedium, body);
        text.setTextSize(15f);
        text.setLineSpacing(0f, 1.25f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        params.setMarginStart(dp(context, R.dimen.space_s));
        text.setLayoutParams(params);
        row.addView(text);
        return row;
    }

    static View divider(Context context) {
        View view = new View(context);
        view.setBackgroundColor(context.getColor(R.color.outline_variant));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        params.setMarginStart(dpValue(context, 64));
        params.setMarginEnd(dp(context, R.dimen.space_s));
        view.setLayoutParams(params);
        hideFromAccessibility(view);
        return view;
    }
}
