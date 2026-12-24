package com.ssaid.changer.ui;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ssaid.changer.R;

import java.util.List;

final class Sheet {
    interface OnPick {
        void onPick(int index);
    }

    static final class Option {
        final int iconRes;
        final String label;
        final String supporting;

        Option(int iconRes, String label, String supporting) {
            this.iconRes = iconRes;
            this.label = label;
            this.supporting = supporting;
        }
    }

    private Sheet() {}

    static void showOptions(Activity activity, int titleRes,
                            List<Option> options, int selectedIndex,
                            OnPick listener) {
        Dialog dialog = newDialog(activity);
        LinearLayout column = column(activity);
        column.addView(handle(activity));
        column.addView(header(activity, dialog,
                activity.getString(titleRes)));
        for (int i = 0; i < options.size(); i++) {
            final int index = i;
            Option option = options.get(i);
            boolean selected = index == selectedIndex;
            LinearLayout row = optionRow(activity, option, selected);
            row.setOnClickListener(view -> {
                Ui.haptic(view, Ui.HAPTIC_TAP);
                dialog.dismiss();
                listener.onPick(index);
            });
            column.addView(row);
        }
        show(activity, dialog, column);
    }

    static void showCustom(Activity activity, int titleRes,
                           View content) {
        showCustomDialog(activity, titleRes, content);
    }

    static Dialog showCustomDialog(Activity activity, int titleRes,
                                   View content) {
        Dialog dialog = newDialog(activity);
        LinearLayout column = column(activity);
        column.addView(handle(activity));
        column.addView(header(activity, dialog,
                activity.getString(titleRes)));
        column.addView(content);
        show(activity, dialog, column);
        return dialog;
    }

    static void showActions(Activity activity, int titleRes,
                            List<Option> actions, OnPick listener) {
        showOptions(activity, titleRes, actions, -1, listener);
    }

    static Dialog showConfirm(Activity activity, int iconRes,
                              int titleRes, CharSequence message,
                              int confirmRes, Runnable onConfirm) {
        return showConfirm(activity, iconRes, titleRes, message,
                confirmRes, false, onConfirm);
    }

    static Dialog showConfirm(Activity activity, int iconRes,
                              int titleRes, CharSequence message,
                              int confirmRes, boolean destructive,
                              Runnable onConfirm) {
        Dialog dialog = newDialog(activity);
        LinearLayout column = column(activity);
        column.addView(handle(activity));
        LinearLayout titleRow = new LinearLayout(activity);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.addView(iconBox(activity, iconRes));
        TextView title = Ui.text(activity, R.style.Text_TitleLarge,
                activity.getString(titleRes));
        Ui.heading(title);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.setMarginStart(Ui.dp(activity, R.dimen.space_m));
        title.setLayoutParams(titleParams);
        titleRow.addView(title);
        column.addView(titleRow);
        if (message != null && message.length() > 0) {
            TextView body = Ui.text(activity, R.style.Text_BodyMedium,
                    message);
            body.setTextColor(activity.getColor(
                    R.color.on_surface_variant));
            body.setLayoutParams(Ui.matchWrapTopMargin(activity,
                    R.dimen.space_m));
            column.addView(body);
        }
        LinearLayout buttons = buttonRow(activity);
        buttons.addView(Ui.button(activity, R.string.action_cancel, false,
                view -> dialog.dismiss()));
        View.OnClickListener confirmClick = view -> {
            Ui.haptic(view, Ui.HAPTIC_TAP);
            dialog.dismiss();
            onConfirm.run();
        };
        buttons.addView(destructive
                ? Ui.buttonDanger(activity, confirmRes, confirmClick)
                : Ui.button(activity, confirmRes, true, confirmClick));
        column.addView(buttons);
        show(activity, dialog, column);
        return dialog;
    }

    static void showInfo(Activity activity, int titleRes,
                         List<String[]> rows, int actionRes,
                         Runnable onAction) {
        Dialog dialog = newDialog(activity);
        LinearLayout column = column(activity);
        column.addView(handle(activity));
        LinearLayout titleRow = new LinearLayout(activity);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.addView(iconBox(activity, R.drawable.ic_info));
        TextView title = Ui.text(activity, R.style.Text_TitleLarge,
                activity.getString(titleRes));
        Ui.heading(title);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.setMarginStart(Ui.dp(activity, R.dimen.space_m));
        title.setLayoutParams(titleParams);
        titleRow.addView(title);
        titleRow.addView(Ui.iconButton(activity, R.drawable.ic_close,
                R.string.action_close, R.color.on_surface_variant,
                view -> dialog.dismiss()));
        column.addView(titleRow);
        ScrollView scroll = new ScrollView(activity);
        LinearLayout card = Ui.groupCard(activity);
        for (int i = 0; i < rows.size(); i++) {
            String[] row = rows.get(i);
            LinearLayout line = new LinearLayout(activity);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            int pad = Ui.dp(activity, R.dimen.space_s);
            line.setPaddingRelative(pad, pad, pad, pad);
            TextView label = Ui.text(activity, R.style.Text_BodyMedium,
                    row[0]);
            label.setTextColor(activity.getColor(
                    R.color.on_surface_variant));
            label.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            line.addView(label);
            TextView value = Ui.text(activity, R.style.Text_BodyMedium,
                    row[1]);
            value.setGravity(Gravity.END);
            LinearLayout.LayoutParams valueParams =
                    new LinearLayout.LayoutParams(0,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            valueParams.setMarginStart(
                    Ui.dp(activity, R.dimen.space_m));
            value.setLayoutParams(valueParams);
            if (row.length > 2 && "ltr".equals(row[2])) {
                value.setTextDirection(View.TEXT_DIRECTION_LTR);
            }
            line.addView(value);
            line.setContentDescription(row[0] + ", " + row[1]);
            line.setFocusable(true);
            Ui.hideFromAccessibility(label);
            Ui.hideFromAccessibility(value);
            card.addView(line);
            if (i < rows.size() - 1) {
                card.addView(Ui.divider(activity));
            }
        }
        scroll.addView(card);
        column.addView(scroll);
        LinearLayout buttons = buttonRow(activity);
        if (actionRes != 0 && onAction != null) {
            buttons.addView(Ui.button(activity, actionRes, false,
                    view -> {
                        dialog.dismiss();
                        onAction.run();
                    }));
        }
        buttons.addView(Ui.button(activity, R.string.action_ok, true,
                view -> dialog.dismiss()));
        column.addView(buttons);
        show(activity, dialog, column);
    }

    static void showResult(Activity activity, int titleRes,
                           List<String[]> rows, Runnable onUndo) {
        showResult(activity, titleRes, rows, onUndo, null);
    }

    static void showResult(Activity activity, int titleRes,
                           List<String[]> rows, Runnable onUndo,
                           Runnable onDismiss) {
        Dialog dialog = newDialog(activity);
        LinearLayout column = column(activity);
        column.addView(handle(activity));
        LinearLayout titleRow = new LinearLayout(activity);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.addView(iconBox(activity, R.drawable.ic_check_circle));
        TextView title = Ui.text(activity, R.style.Text_TitleLarge,
                activity.getString(titleRes));
        Ui.heading(title);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.setMarginStart(Ui.dp(activity, R.dimen.space_m));
        title.setLayoutParams(titleParams);
        titleRow.addView(title);
        titleRow.addView(Ui.iconButton(activity, R.drawable.ic_close,
                R.string.action_close, R.color.on_surface_variant,
                view -> dialog.dismiss()));
        column.addView(titleRow);
        LinearLayout card = Ui.groupCard(activity);
        for (int i = 0; i < rows.size(); i++) {
            String[] row = rows.get(i);
            LinearLayout line = new LinearLayout(activity);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            int pad = Ui.dp(activity, R.dimen.space_s);
            line.setPaddingRelative(pad, pad, pad, pad);
            TextView label = Ui.text(activity, R.style.Text_BodyMedium,
                    row[0]);
            label.setTextColor(activity.getColor(
                    R.color.on_surface_variant));
            label.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            line.addView(label);
            TextView value = Ui.text(activity, R.style.Text_BodyMedium,
                    row[1]);
            value.setGravity(Gravity.END);
            LinearLayout.LayoutParams valueParams =
                    new LinearLayout.LayoutParams(0,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            valueParams.setMarginStart(
                    Ui.dp(activity, R.dimen.space_m));
            value.setLayoutParams(valueParams);
            value.setTextDirection(View.TEXT_DIRECTION_LTR);
            line.addView(value);
            line.setContentDescription(row[0] + ", " + row[1]);
            line.setFocusable(true);
            Ui.hideFromAccessibility(label);
            Ui.hideFromAccessibility(value);
            card.addView(line);
            if (i < rows.size() - 1) {
                card.addView(Ui.divider(activity));
            }
        }
        column.addView(card);
        LinearLayout buttons = buttonRow(activity);
        if (onUndo != null) {
            buttons.addView(Ui.button(activity, R.string.action_undo,
                    false, view -> {
                        dialog.dismiss();
                        onUndo.run();
                    }));
        }
        Button ok = Ui.button(activity, R.string.action_ok, true,
                view -> dialog.dismiss());
        buttons.addView(ok);
        column.addView(buttons);
        if (onDismiss != null) {
            dialog.setOnDismissListener(
                    dismissed -> onDismiss.run());
        }
        show(activity, dialog, column);
    }

    private static LinearLayout optionRow(Activity activity, Option option,
                                          boolean selected) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dpValue(activity, 64));
        int pad = Ui.dp(activity, R.dimen.space_m);
        row.setPaddingRelative(pad, Ui.dp(activity, R.dimen.space_s),
                pad, Ui.dp(activity, R.dimen.space_s));
        row.setBackgroundResource(selected
                ? R.drawable.bg_option_selected
                : R.drawable.bg_button_text);
        row.setClickable(true);
        row.setFocusable(true);
        Ui.touchable(row);
        row.setSelected(selected);
        String description = option.supporting == null
                || option.supporting.isEmpty()
                ? option.label
                : option.label + ", " + option.supporting;
        if (selected) {
            Ui.describeCheckable(row, description, true);
        } else {
            row.setContentDescription(description);
            Ui.describeButton(row);
        }
        row.setLayoutParams(Ui.matchWrapTopMargin(activity,
                R.dimen.space_xs));
        row.addView(iconBox(activity, option.iconRes));
        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textsParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textsParams.setMarginStart(Ui.dp(activity, R.dimen.space_m));
        texts.setLayoutParams(textsParams);
        TextView label = Ui.text(activity, R.style.Text_BodyLarge,
                option.label);
        if (selected) {
            label.setTextColor(activity.getColor(
                    R.color.on_primary_container));
        }
        texts.addView(label);
        if (option.supporting != null && !option.supporting.isEmpty()) {
            TextView sub = Ui.text(activity, R.style.Text_BodySmall,
                    option.supporting);
            if (selected) {
                sub.setTextColor(activity.getColor(
                        R.color.on_primary_container));
            }
            texts.addView(sub);
        }
        row.addView(texts);
        if (selected) {
            row.addView(Ui.icon(activity, R.drawable.ic_check, 22,
                    R.color.primary));
        }
        for (int i = 0; i < row.getChildCount(); i++) {
            Ui.hideFromAccessibility(row.getChildAt(i));
        }
        return row;
    }

    private static FrameLayout iconBox(Activity activity, int iconRes) {
        FrameLayout box = new FrameLayout(activity);
        int size = Ui.dpValue(activity, 40);
        box.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        box.setBackgroundResource(R.drawable.bg_glyph_container);
        ImageView icon = Ui.icon(activity, iconRes, 20,
                R.color.on_primary_container);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                Ui.dpValue(activity, 20), Ui.dpValue(activity, 20));
        params.gravity = Gravity.CENTER;
        box.addView(icon, params);
        Ui.hideFromAccessibility(box);
        return box;
    }

    private static LinearLayout header(Activity activity, Dialog dialog,
                                       String titleText) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(activity, R.style.Text_TitleLarge,
                titleText);
        Ui.heading(title);
        title.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(title);
        row.addView(Ui.iconButton(activity, R.drawable.ic_close,
                R.string.action_close, R.color.on_surface_variant,
                view -> dialog.dismiss()));
        return row;
    }

    private static LinearLayout buttonRow(Activity activity) {
        LinearLayout buttons = new LinearLayout(activity);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setTag("button-row");
        buttons.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        buttons.setLayoutParams(Ui.matchWrapTopMargin(activity,
                R.dimen.space_m));
        return buttons;
    }

    private static void applyButtonWeights(View view) {
        if (view instanceof LinearLayout
                && "button-row".equals(view.getTag())) {
            LinearLayout row = (LinearLayout) view;
            for (int i = 0; i < row.getChildCount(); i++) {
                View child = row.getChildAt(i);
                LinearLayout.LayoutParams params =
                        new LinearLayout.LayoutParams(0,
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                1f);
                if (i > 0) {
                    params.setMarginStart(Ui.dp(
                            view.getContext(), R.dimen.space_s));
                }
                child.setLayoutParams(params);
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                applyButtonWeights(group.getChildAt(i));
            }
        }
    }

    private static Dialog newDialog(Activity activity) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        return dialog;
    }

    private static LinearLayout column(Activity activity) {
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(activity, R.dimen.space_l);
        column.setPadding(pad, Ui.dp(activity, R.dimen.space_s), pad, pad);
        column.setBackgroundResource(R.drawable.bg_sheet);
        return column;
    }

    private static View handle(Activity activity) {
        View handle = new View(activity);
        handle.setBackgroundResource(R.drawable.bg_handle);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                Ui.dpValue(activity, 32), Ui.dpValue(activity, 4));
        params.gravity = Gravity.CENTER_HORIZONTAL;
        params.bottomMargin = Ui.dp(activity, R.dimen.space_m);
        handle.setLayoutParams(params);
        Ui.hideFromAccessibility(handle);
        return handle;
    }

    private static void show(Activity activity, Dialog dialog,
                             LinearLayout column) {
        applyButtonWeights(column);
        Ui.applyHapticPolicy(column);
        DynamicTheme.applyToViewTree(activity, column);
        Ui.applyDialogInsets(column);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(column);
        dialog.setContentView(scroll);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(
                    new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.BOTTOM);
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT);
            window.setWindowAnimations(R.style.Animation_Sheet);
        }
        dialog.show();
    }
}
