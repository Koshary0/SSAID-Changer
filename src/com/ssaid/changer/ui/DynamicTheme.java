package com.ssaid.changer.ui;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.ColorFilter;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.Switch;
import android.widget.TextView;

import com.ssaid.changer.R;
import com.ssaid.changer.core.AppLog;
import com.ssaid.changer.core.AppSettings;
import com.ssaid.changer.core.SettingsLogic;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

final class DynamicTheme {
    private static final int NONE = 0;
    private static final int SLOT_THUMB = 0;
    private static final int SLOT_TRACK = 1;
    private static final int SLOT_BUTTON = 2;
    private static final int SLOT_PROGRESS = 3;
    private static final int SLOT_INDETERMINATE = 4;
    private static final int SLOT_SECONDARY = 5;
    private static final int SLOT_PROGRESS_BACKGROUND = 6;
    private static final int SLOT_COUNT = 7;
    private static final int[][] CHECKABLE_STATES = {
            {android.R.attr.state_checked,
                    android.R.attr.state_enabled},
            {-android.R.attr.state_checked,
                    android.R.attr.state_enabled},
            {android.R.attr.state_checked,
                    -android.R.attr.state_enabled},
            {-android.R.attr.state_checked,
                    -android.R.attr.state_enabled},
    };
    private static final int[][] SINGLE_STATE = {{}};
    private static final WeakHashMap<View, int[]> ORIGINALS =
            new WeakHashMap<>();
    private static final WeakHashMap<Context, Map<Integer, Integer>>
            PALETTES = new WeakHashMap<>();
    private static final WeakHashMap<Context, Boolean> DYNAMIC =
            new WeakHashMap<>();
    private static final WeakHashMap<ImageView, IconFilter>
            ICON_FILTERS = new WeakHashMap<>();
    private static final WeakHashMap<View, TintState[]> TINTS =
            new WeakHashMap<>();
    private static final WeakHashMap<Drawable, int[]>
            DRAWABLE_COLORS = new WeakHashMap<>();

    private static final class IconFilter {
        final int original;
        ColorFilter appliedFilter;
        int appliedColor;

        IconFilter(int original, ColorFilter appliedFilter) {
            this.original = original;
            this.appliedFilter = appliedFilter;
            this.appliedColor = original;
        }
    }

    private static final class TintState {
        final int[] original;
        int[] applied;

        TintState(int[] original) {
            this.original = original.clone();
            this.applied = original.clone();
        }
    }

    private DynamicTheme() {}

    static boolean isDynamic(Context context) {
        Boolean cached = DYNAMIC.get(context);
        if (cached != null) {
            return cached;
        }
        boolean dynamic = SettingsLogic.THEME_DYNAMIC.equals(
                new AppSettings(context).theme());
        DYNAMIC.put(context, dynamic);
        return dynamic;
    }

    static boolean isSupported() {
        return Build.VERSION.SDK_INT >= 31;
    }

    static void tintIcon(ImageView view, int color) {
        view.setColorFilter(color);
        ICON_FILTERS.put(view,
                new IconFilter(color, view.getColorFilter()));
    }

    static int remapColor(Context context, int color) {
        if (!isDynamic(context)) {
            return color;
        }
        Integer mapped = palette(context).get(color);
        return mapped == null ? color : mapped;
    }

    static void apply(Activity activity) {
        if (activity == null || !isDynamic(activity)) {
            return;
        }
        Map<Integer, Integer> palette = palette(activity);
        if (palette.isEmpty()) {
            AppLog.log("I", "Theme",
                    "Dynamic theme unavailable, using standard palette");
            return;
        }
        View decor = activity.getWindow().getDecorView();
        applyToViewTree(activity, decor, palette);
        Integer surface = palette.get(activity.getColor(R.color.surface));
        if (surface != null) {
            activity.getWindow().setBackgroundDrawable(
                    new ColorDrawable(surface));
            activity.getWindow().setStatusBarColor(surface);
            activity.getWindow().setNavigationBarColor(surface);
        }
    }

    static void applyToViewTree(Context context, View root) {
        if (root == null || !isDynamic(context)) {
            return;
        }
        Map<Integer, Integer> palette = palette(context);
        if (!palette.isEmpty()) {
            applyToViewTree(context, root, palette);
        }
    }

    private static void applyToViewTree(Context context, View view,
                                        Map<Integer, Integer> palette) {
        int[] originals = ORIGINALS.get(view);
        if (originals == null || originals.length < 6) {
            originals = new int[]{NONE, NONE, NONE, NONE, NONE, NONE};
            ORIGINALS.put(view, originals);
        }
        if (view instanceof TextView) {
            TextView text = (TextView) view;
            originals[0] = refreshOriginal(originals[0], originals[3],
                    text.getCurrentTextColor());
            Integer mapped = palette.get(originals[0]);
            if (mapped != null) {
                text.setTextColor(mapped);
                originals[3] = mapped;
            } else {
                originals[3] = NONE;
            }
            originals[1] = refreshOriginal(originals[1], originals[4],
                    text.getCurrentHintTextColor());
            Integer hint = palette.get(originals[1]);
            if (hint != null) {
                text.setHintTextColor(hint);
                originals[4] = hint;
            } else {
                originals[4] = NONE;
            }
        }
        if (view instanceof EditText) {
            applyCursorColor(context, (EditText) view, palette);
        }
        if (view instanceof ImageView) {
            ImageView image = (ImageView) view;
            ColorStateList tint = image.getImageTintList();
            if (tint != null) {
                originals[2] = refreshOriginal(originals[2],
                        originals[5], tint.getDefaultColor());
                Integer mapped = palette.get(originals[2]);
                if (mapped != null) {
                    image.setImageTintList(
                            ColorStateList.valueOf(mapped));
                    originals[5] = mapped;
                } else {
                    originals[5] = NONE;
                }
            }
            applyIconFilter(image, palette);
        }
        if (view instanceof Switch) {
            Switch toggle = (Switch) view;
            remapTint(toggle, SLOT_THUMB, toggle.getThumbTintList(),
                    CHECKABLE_STATES, palette, NONE,
                    toggle::setThumbTintList);
            remapTint(toggle, SLOT_TRACK, toggle.getTrackTintList(),
                    CHECKABLE_STATES, palette, NONE,
                    toggle::setTrackTintList);
        } else if (view instanceof CheckBox) {
            CheckBox box = (CheckBox) view;
            remapTint(box, SLOT_BUTTON, box.getButtonTintList(),
                    CHECKABLE_STATES, palette,
                    context.getColor(R.color.primary),
                    box::setButtonTintList);
        }
        if (view instanceof ProgressBar) {
            ProgressBar progress = (ProgressBar) view;
            int primary = context.getColor(R.color.primary);
            remapTint(progress, SLOT_PROGRESS,
                    progress.getProgressTintList(), SINGLE_STATE,
                    palette, primary,
                    progress::setProgressTintList);
            remapTint(progress, SLOT_INDETERMINATE,
                    progress.getIndeterminateTintList(), SINGLE_STATE,
                    palette, primary,
                    progress::setIndeterminateTintList);
            remapTint(progress, SLOT_SECONDARY,
                    progress.getSecondaryProgressTintList(),
                    SINGLE_STATE, palette, primary,
                    progress::setSecondaryProgressTintList);
            remapTint(progress, SLOT_PROGRESS_BACKGROUND,
                    progress.getProgressBackgroundTintList(),
                    SINGLE_STATE, palette, NONE,
                    progress::setProgressBackgroundTintList);
        }
        Drawable background = view.getBackground();
        if (background != null) {
            tintDrawable(background.mutate(), palette);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                applyToViewTree(context, group.getChildAt(i), palette);
            }
        }
    }

    private static void applyIconFilter(ImageView image,
                                        Map<Integer, Integer> palette) {
        IconFilter record = ICON_FILTERS.get(image);
        if (record == null) {
            return;
        }
        if (image.getColorFilter() != record.appliedFilter) {
            ICON_FILTERS.remove(image);
            return;
        }
        Integer mapped = palette.get(record.original);
        if (mapped != null && mapped != record.appliedColor) {
            image.setColorFilter(mapped);
            record.appliedFilter = image.getColorFilter();
            record.appliedColor = mapped;
        }
    }

    private static void applyCursorColor(Context context, EditText edit,
                                         Map<Integer, Integer> palette) {
        if (Build.VERSION.SDK_INT < 29) {
            return;
        }
        Integer mapped = palette.get(context.getColor(R.color.primary));
        if (mapped == null) {
            return;
        }
        Drawable cursor = edit.getTextCursorDrawable();
        if (cursor == null) {
            GradientDrawable created = new GradientDrawable();
            created.setShape(GradientDrawable.RECTANGLE);
            created.setColor(mapped);
            int width = Math.max(1, Math.round(2f * context
                    .getResources().getDisplayMetrics().density));
            created.setSize(width, 0);
            edit.setTextCursorDrawable(created);
            return;
        }
        Drawable mutated = cursor.mutate();
        if (mutated instanceof GradientDrawable) {
            ((GradientDrawable) mutated).setColor(mapped);
        } else {
            mutated.setTint(mapped);
        }
        edit.setTextCursorDrawable(mutated);
    }

    private static void remapTint(View view, int slot,
                                  ColorStateList current,
                                  int[][] states,
                                  Map<Integer, Integer> palette,
                                  int fallback,
                                  Consumer<ColorStateList> setter) {
        int[] currentColors = new int[states.length];
        if (current == null) {
            if (fallback == NONE) {
                return;
            }
            Arrays.fill(currentColors, fallback);
        } else if (states == SINGLE_STATE) {
            currentColors[0] = current.getDefaultColor();
        } else {
            for (int i = 0; i < states.length; i++) {
                currentColors[i] = current.getColorForState(
                        states[i], current.getDefaultColor());
            }
        }
        TintState[] slots = TINTS.get(view);
        if (slots == null) {
            slots = new TintState[SLOT_COUNT];
            TINTS.put(view, slots);
        }
        TintState state = slots[slot];
        if (state == null
                || !Arrays.equals(currentColors, state.applied)) {
            state = new TintState(currentColors);
            slots[slot] = state;
        }
        int[] mapped = new int[states.length];
        for (int i = 0; i < states.length; i++) {
            Integer color = palette.get(state.original[i]);
            mapped[i] = color == null ? state.original[i] : color;
        }
        if (!Arrays.equals(mapped, currentColors)) {
            setter.accept(new ColorStateList(states, mapped.clone()));
        }
        state.applied = mapped;
    }

    private static int refreshOriginal(int original, int applied,
                                       int current) {
        if (original == NONE || applied == NONE
                || current != applied) {
            return current;
        }
        return original;
    }

    private static int remapTracked(Drawable drawable, int slot,
                                    int current,
                                    Map<Integer, Integer> palette) {
        int[] record = DRAWABLE_COLORS.get(drawable);
        if (record == null) {
            record = new int[]{NONE, NONE};
            DRAWABLE_COLORS.put(drawable, record);
        }
        int original = refreshOriginal(record[slot], record[slot + 1],
                current);
        record[slot] = original;
        Integer mapped = palette.get(original);
        int result = mapped == null ? original : mapped;
        record[slot + 1] = result;
        return result;
    }

    private static void tintDrawable(Drawable drawable,
                                     Map<Integer, Integer> palette) {
        if (drawable instanceof LayerDrawable) {
            LayerDrawable layers = (LayerDrawable) drawable;
            for (int i = 0; i < layers.getNumberOfLayers(); i++) {
                Drawable layer = layers.getDrawable(i);
                if (layer != null) {
                    tintDrawable(layer.mutate(), palette);
                }
            }
        } else if (drawable instanceof GradientDrawable) {
            GradientDrawable shape = (GradientDrawable) drawable;
            ColorStateList solid = shape.getColor();
            if (solid != null) {
                int mapped = remapTracked(shape, 0,
                        solid.getDefaultColor(), palette);
                if (mapped != solid.getDefaultColor()) {
                    shape.setColor(mapped);
                }
            }
        } else if (drawable instanceof ColorDrawable) {
            ColorDrawable color = (ColorDrawable) drawable;
            int mapped = remapTracked(color, 0, color.getColor(),
                    palette);
            if (mapped != color.getColor()) {
                color.setColor(mapped);
            }
        }
    }

    private static Map<Integer, Integer> palette(Context context) {
        Map<Integer, Integer> cached = PALETTES.get(context);
        if (cached != null) {
            return cached;
        }
        Map<Integer, Integer> map = buildPalette(context);
        PALETTES.put(context, map);
        return map;
    }

    private static Map<Integer, Integer> buildPalette(Context context) {
        Map<Integer, Integer> map = new HashMap<>();
        if (!isSupported()) {
            return map;
        }
        boolean night = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        boolean inverted = SettingsLogic.paletteInverted(
                systemColor(context, "system_neutral1_0"),
                systemColor(context, "system_neutral1_1000"));
        if (inverted) {
            AppLog.log("I", "Theme",
                    "Dynamic palette uses inverted tone scale");
        }
        String[][] roles = SettingsLogic.dynamicColorRoles(night,
                inverted);
        int[] colorRes = {
                R.color.primary, R.color.on_primary,
                R.color.primary_container, R.color.on_primary_container,
                R.color.accent_solid, R.color.on_accent_solid,
                R.color.secondary, R.color.on_secondary,
                R.color.secondary_container,
                R.color.on_secondary_container,
                R.color.tertiary, R.color.on_tertiary,
                R.color.tertiary_container, R.color.on_tertiary_container,
                R.color.surface, R.color.on_surface,
                R.color.on_surface_variant, R.color.surface_container_low,
                R.color.surface_container, R.color.surface_container_high,
                R.color.outline, R.color.outline_variant,
        };
        for (int i = 0; i < colorRes.length && i < roles.length; i++) {
            int dynamic = systemColor(context, roles[i][1]);
            if (dynamic != NONE) {
                map.put(context.getColor(colorRes[i]), dynamic);
            }
        }
        return map;
    }

    private static int systemColor(Context context, String name) {
        try {
            int id = context.getResources().getIdentifier(name, "color",
                    "android");
            return id == 0 ? NONE : context.getColor(id);
        } catch (Exception ignored) {
            return NONE;
        }
    }
}
