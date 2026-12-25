package com.ssaid.changer.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.ssaid.changer.R;
import com.ssaid.changer.core.AppEntry;
import com.ssaid.changer.core.SsaidIds;

final class EditorDialog {
    interface Listener {
        void onApply(AppEntry app, String newId, boolean forceStop,
                     boolean clearData, boolean restore);
    }

    interface StateListener {
        void onState(String typedId, boolean clearData,
                     boolean forceStop);

        void onDismissed();
    }

    private EditorDialog() {}

    static void show(Activity activity, AppEntry app, String originalId,
                     boolean instantEffective, boolean clearDataDefault,
                     boolean forceStopDefault,
                     java.util.Map<String, String> takenIds,
                     Listener listener) {
        show(activity, app, originalId, instantEffective,
                clearDataDefault, forceStopDefault, takenIds,
                listener, null, null, null, null);
    }

    static void show(Activity activity, AppEntry app, String originalId,
                     boolean instantEffective, boolean clearDataDefault,
                     boolean forceStopDefault,
                     java.util.Map<String, String> takenIds,
                     Listener listener, String initialTypedId,
                     Boolean initialClearData, Boolean initialForceStop,
                     StateListener stateListener) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        int pad = Ui.dp(activity, R.dimen.space_l);
        int gap = Ui.dp(activity, R.dimen.space_s);
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(pad, gap, pad, pad);
        column.setBackgroundResource(R.drawable.bg_sheet);

        View handle = new View(activity);
        handle.setBackgroundResource(R.drawable.bg_handle);
        LinearLayout.LayoutParams handleParams = new LinearLayout.LayoutParams(
                Ui.dpValue(activity, 32), Ui.dpValue(activity, 4));
        handleParams.gravity = Gravity.CENTER_HORIZONTAL;
        handleParams.bottomMargin = Ui.dp(activity, R.dimen.space_m);
        Ui.hideFromAccessibility(handle);
        column.addView(handle, handleParams);

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout iconBox = new FrameLayout(activity);
        int boxSize = Ui.dp(activity, R.dimen.icon_container_size);
        iconBox.setLayoutParams(new LinearLayout.LayoutParams(boxSize, boxSize));
        iconBox.setBackgroundResource(R.drawable.bg_icon_container);
        ImageView icon = new ImageView(activity);
        AppIconLoader.loadInto(icon, app);
        int iconSize = Ui.dp(activity, R.dimen.row_icon_size);
        FrameLayout.LayoutParams iconParams =
                new FrameLayout.LayoutParams(iconSize, iconSize);
        iconParams.gravity = Gravity.CENTER;
        icon.setLayoutParams(iconParams);
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        Ui.hideFromAccessibility(iconBox);
        iconBox.addView(icon);
        header.addView(iconBox);
        LinearLayout titles = new LinearLayout(activity);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titlesParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titlesParams.setMarginStart(Ui.dp(activity, R.dimen.space_m));
        titles.setLayoutParams(titlesParams);
        TextView label = Ui.text(activity, R.style.Text_TitleLarge, app.label);
        label.setSingleLine(false);
        label.setMaxLines(2);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        Ui.heading(label);
        titles.addView(label);
        TextView pkg = Ui.text(activity, R.style.Text_MonoSmall,
                app.packageName);
        pkg.setTextColor(activity.getColor(R.color.on_surface_variant));
        pkg.setSingleLine(false);
        pkg.setMaxLines(2);
        pkg.setTextDirection(View.TEXT_DIRECTION_LTR);
        pkg.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titles.addView(pkg);
        header.addView(titles);
        header.addView(Ui.iconButton(activity, R.drawable.ic_info,
                R.string.editor_app_info, R.color.on_surface_variant,
                view -> {
                    Ui.haptic(view, Ui.HAPTIC_TAP);
                    try {
                        android.content.Intent intent =
                                new android.content.Intent(
                                        android.provider.Settings
                                                .ACTION_APPLICATION_DETAILS_SETTINGS,
                                        android.net.Uri.parse("package:"
                                                + app.packageName));
                        activity.startActivity(intent);
                    } catch (Exception ignored) {

                    }
                }));
        header.addView(Ui.iconButton(activity, R.drawable.ic_close,
                R.string.action_close, R.color.on_surface_variant,
                view -> dialog.dismiss()));
        column.addView(header);

        LinearLayout currentRow = new LinearLayout(activity);
        currentRow.setOrientation(LinearLayout.HORIZONTAL);
        currentRow.setGravity(Gravity.CENTER_VERTICAL);
        currentRow.setLayoutParams(
                Ui.matchWrapTopMargin(activity, R.dimen.space_m));
        currentRow.addView(Ui.text(activity, R.style.Text_LabelLarge,
                activity.getString(R.string.editor_current_label)));
        TextView currentChip = Ui.text(activity, R.style.Text_MonoSmall,
                app.hasEntry() ? app.ssaid
                        : activity.getString(R.string.editor_no_entry));
        currentChip.setBackgroundResource(R.drawable.bg_ssaid_chip);
        int chipPadH = Ui.dpValue(activity, 8);
        int chipPadV = Ui.dpValue(activity, 4);
        currentChip.setPadding(chipPadH, chipPadV, chipPadH, chipPadV);
        currentChip.setTextDirection(View.TEXT_DIRECTION_LTR);
        currentChip.setContentDescription(activity.getString(
                R.string.editor_current_label) + ", "
                + currentChip.getText());
        LinearLayout.LayoutParams currentParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        currentParams.setMarginStart(gap);
        currentRow.addView(currentChip, currentParams);
        if (app.hasEntry()) {
            currentRow.addView(Ui.iconButton(activity, R.drawable.ic_copy,
                    R.string.editor_copy, R.color.on_surface_variant,
                    view -> {
                        Ui.haptic(view, Ui.HAPTIC_TAP);
                        copyToClipboard(activity, app.ssaid);
                    }));
        }
        column.addView(currentRow);
        if (originalId != null) {
            TextView original = Ui.text(activity, R.style.Text_BodySmall,
                    activity.getString(R.string.editor_original, originalId));
            original.setLayoutParams(
                    Ui.matchWrapTopMargin(activity, R.dimen.space_xs));
            column.addView(original);
        }

        if (app.note != null && !app.note.isEmpty()) {
            LinearLayout banner = Ui.banner(activity, R.drawable.ic_info,
                    app.note, false);
            banner.setLayoutParams(
                    Ui.matchWrapTopMargin(activity, R.dimen.space_m));
            column.addView(banner);
        }
        if (app.signatureGroupSize > 1 || app.sharedWithPackage != null) {
            LinearLayout banner = Ui.banner(activity, R.drawable.ic_key,
                    activity.getString(R.string.editor_shared_note,
                            app.signatureGroupSize), true);
            banner.setLayoutParams(
                    Ui.matchWrapTopMargin(activity, R.dimen.space_m));
            column.addView(banner);
        }

        LinearLayout inputLabelRow = new LinearLayout(activity);
        inputLabelRow.setOrientation(LinearLayout.HORIZONTAL);
        inputLabelRow.setGravity(Gravity.CENTER_VERTICAL);
        inputLabelRow.setLayoutParams(
                Ui.matchWrapTopMargin(activity, R.dimen.space_m));
        TextView inputLabel = Ui.text(activity, R.style.Text_LabelLarge,
                activity.getString(R.string.editor_input_label));
        LinearLayout.LayoutParams inputLabelParams =
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        inputLabelRow.addView(inputLabel, inputLabelParams);
        column.addView(inputLabelRow);

        TextView supporting = Ui.text(activity, R.style.Text_BodySmall,
                activity.getString(R.string.editor_input_supporting));
        supporting.setAccessibilityLiveRegion(
                View.ACCESSIBILITY_LIVE_REGION_POLITE);
        supporting.setLayoutParams(
                Ui.matchWrapTopMargin(activity, R.dimen.space_xs));

        LinearLayout inputRow = new LinearLayout(activity);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        EditText input = new EditText(activity);
        input.setHint(R.string.editor_input_hint);
        input.setContentDescription(
                activity.getString(R.string.editor_input_description));
        input.setSingleLine(true);
        input.setSelectAllOnFocus(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setTextDirection(View.TEXT_DIRECTION_LTR);
        Runnable invalidInputFeedback = () -> {
            supporting.setText(R.string.editor_invalid_id);
            supporting.setTextColor(activity.getColor(R.color.error));
            input.setBackgroundResource(R.drawable.bg_field_error);
            Ui.haptic(input, Ui.HAPTIC_REJECT);
        };
        input.setFilters(new android.text.InputFilter[]{
                (source, start, end, dest, dstart, dend) -> {
                    if (end <= start) {
                        return null;
                    }
                    StringBuilder cleaned = new StringBuilder();
                    for (int i = start; i < end; i++) {
                        char c = source.charAt(i);
                        if (c <= ' ' || Character.isWhitespace(c)
                                || c == '\u00a0') {
                            continue;
                        }
                        cleaned.append(c);
                    }
                    String value = cleaned.toString();
                    if (value.length() >= 2 && value.charAt(0) == '0'
                            && (value.charAt(1) == 'x'
                                    || value.charAt(1) == 'X')) {
                        value = value.substring(2);
                    }
                    boolean valid = !value.isEmpty();
                    for (int i = 0; i < value.length(); i++) {
                        char c = value.charAt(i);
                        boolean hex = (c >= '0' && c <= '9')
                                || (c >= 'a' && c <= 'f')
                                || (c >= 'A' && c <= 'F');
                        if (!hex) {
                            valid = false;
                            break;
                        }
                    }
                    if (!valid) {
                        input.post(invalidInputFeedback);
                        return dest.subSequence(dstart, dend);
                    }
                    int room = 16 - (dest.length() - (dend - dstart));
                    if (room <= 0) {
                        return dest.subSequence(dstart, dend);
                    }
                    if (value.length() > room) {
                        value = value.substring(0, room);
                    }
                    return value.equals(
                            source.subSequence(start, end).toString())
                            ? null : value;
                },
        });
        input.setTextAppearance(R.style.Text_Mono);
        input.setTextColor(activity.getColor(R.color.on_surface));
        input.setBackgroundResource(R.drawable.bg_field);
        int fieldPad = Ui.dp(activity, R.dimen.space_m);
        input.setPadding(fieldPad, gap, fieldPad, gap);
        input.setMinHeight(Ui.dpValue(activity, 56));
        if (initialTypedId != null) {
            input.setText(initialTypedId);
        } else if (app.ssaid != null) {
            input.setText(app.ssaid);
        }
        inputRow.addView(input, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        inputRow.addView(Ui.iconButton(activity, R.drawable.ic_random,
                R.string.editor_random, R.color.primary,
                view -> input.setText(SsaidIds.randomAvoiding(
                        takenIds == null ? null : takenIds.keySet()))));
        column.addView(inputRow);
        column.addView(supporting);

        final Switch[] switches = new Switch[2];
        Runnable reportState = () -> {
            if (stateListener != null && switches[0] != null
                    && switches[1] != null) {
                stateListener.onState(input.getText().toString(),
                        switches[0].isChecked(),
                        switches[1].isChecked());
            }
        };
        Switch clearData = switchRow(activity, column,
                R.string.editor_clear_data,
                R.string.editor_clear_data_note,
                initialClearData != null ? initialClearData
                        : clearDataDefault,
                false, reportState);
        switches[0] = clearData;
        Switch forceStop = switchRow(activity, column,
                R.string.editor_force_stop,
                instantEffective
                        ? R.string.editor_force_stop_instant_note : 0,
                instantEffective || (initialForceStop != null
                        ? initialForceStop : forceStopDefault),
                instantEffective, reportState);
        switches[1] = forceStop;


        LinearLayout buttons = new LinearLayout(activity);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        buttons.setLayoutParams(
                Ui.matchWrapTopMargin(activity, R.dimen.space_m));
        Button restore = Ui.button(activity, R.string.action_restore, false,
                view -> {
                    if (originalId == null) {
                        Toast.makeText(activity, R.string.editor_no_backup,
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    Runnable run = () -> {
                        dialog.dismiss();
                        listener.onApply(app, originalId, forceStop.isChecked(),
                                clearData.isChecked(), true);
                    };
                    if (clearData.isChecked()) {
                        Sheet.showConfirm(activity, R.drawable.ic_warning,
                                R.string.editor_clear_confirm_title,
                                activity.getString(
                                        R.string.editor_clear_confirm_message,
                                        app.label),
                                R.string.editor_clear_confirm_action, true, run);
                    } else {
                        run.run();
                    }
                });
        restore.setEnabled(originalId != null);
        if (originalId == null) {
            restore.setAlpha(0.4f);
        }
        buttons.addView(restore, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button cancel = Ui.button(activity, R.string.action_cancel,
                false, view -> dialog.dismiss());
        LinearLayout.LayoutParams cancelParams =
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cancelParams.setMarginStart(gap);
        buttons.addView(cancel, cancelParams);
        Button save = Ui.button(activity, R.string.action_save, true,
                view -> {
                    String id = SsaidIds.normalize(
                            input.getText().toString());
                    if (id == null) {
                        Ui.haptic(view, Ui.HAPTIC_REJECT);
                        supporting.setText(R.string.editor_invalid_id);
                        supporting.setTextColor(
                                activity.getColor(R.color.error));
                        input.setBackgroundResource(
                                R.drawable.bg_field_error);
                        input.requestFocus();
                        return;
                    }
                    Runnable run = () -> {
                        dialog.dismiss();
                        listener.onApply(app, id, forceStop.isChecked(),
                                clearData.isChecked(), false);
                    };
                    if (clearData.isChecked()) {
                        Sheet.showConfirm(activity, R.drawable.ic_warning,
                                R.string.editor_clear_confirm_title,
                                activity.getString(
                                        R.string.editor_clear_confirm_message,
                                        app.label),
                                R.string.editor_clear_confirm_action, true, run);
                    } else {
                        run.run();
                    }
                });
        LinearLayout.LayoutParams saveParams =
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        saveParams.setMarginStart(gap);
        buttons.addView(save, saveParams);
        column.addView(buttons);

        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void afterTextChanged(Editable text) {
                reportState.run();
                String value = text.toString().trim();
                boolean valid = SsaidIds.normalize(value) != null;
                save.setEnabled(valid);
                save.setAlpha(valid ? 1f : 0.4f);
                String collision = valid && takenIds != null
                        ? takenIds.get(SsaidIds.normalize(value)) : null;
                if (collision != null) {
                    supporting.setText(activity.getString(
                            R.string.editor_collision_warning,
                            collision));
                    supporting.setTextColor(activity.getColor(
                            R.color.on_tertiary_container));
                    input.setBackgroundResource(R.drawable.bg_field);
                } else if (value.isEmpty() || valid) {
                    supporting.setText(R.string.editor_input_supporting);
                    supporting.setTextColor(activity.getColor(
                            R.color.on_surface_variant));
                    input.setBackgroundResource(R.drawable.bg_field);
                } else {
                    supporting.setText(activity.getString(
                            R.string.editor_invalid_id_count,
                            value.length()));
                    supporting.setTextColor(
                            activity.getColor(R.color.error));
                    input.setBackgroundResource(R.drawable.bg_field_error);
                }
                DynamicTheme.applyToViewTree(activity, column);
            }

            @Override
            public void beforeTextChanged(CharSequence s, int a, int b,
                                          int c) {}

            @Override
            public void onTextChanged(CharSequence s, int a, int b,
                                      int c) {}
        });
        boolean initiallyValid =
                SsaidIds.normalize(input.getText().toString()) != null;
        save.setEnabled(initiallyValid);
        save.setAlpha(initiallyValid ? 1f : 0.4f);
        String initialCollision = initiallyValid && takenIds != null
                ? takenIds.get(SsaidIds.normalize(
                        input.getText().toString())) : null;
        if (initialCollision != null) {
            supporting.setText(activity.getString(
                    R.string.editor_collision_warning,
                    initialCollision));
            supporting.setTextColor(activity.getColor(
                    R.color.on_tertiary_container));
        }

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
        if (stateListener != null) {
            dialog.setOnDismissListener(
                    dismissed -> stateListener.onDismissed());
            reportState.run();
        }
        dialog.show();
    }

    private static Switch switchRow(Activity activity, LinearLayout column,
                                    int titleRes, int noteRes,
                                    boolean checked, boolean locked,
                                    Runnable onChanged) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(activity, R.dimen.touch_target));
        row.setLayoutParams(
                Ui.matchWrapTopMargin(activity, R.dimen.space_m));
        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        texts.addView(Ui.text(activity, R.style.Text_BodyLarge,
                activity.getString(titleRes)));
        if (noteRes != 0) {
            texts.addView(Ui.text(activity, R.style.Text_BodySmall,
                    activity.getString(noteRes)));
        }
        row.addView(texts);
        Switch toggle = new Switch(activity);
        toggle.setChecked(checked);
        toggle.setEnabled(!locked);
        if (locked) {
            toggle.setAlpha(0.6f);
        }
        toggle.setMinHeight(Ui.dp(activity, R.dimen.touch_target));
        toggle.setMinWidth(Ui.dp(activity, R.dimen.touch_target));
        toggle.setFocusable(false);
        Ui.touchable(toggle);
        toggle.setOnCheckedChangeListener((view, value) -> {
            Ui.haptic(view, Ui.HAPTIC_TAP);
            if (onChanged != null) {
                onChanged.run();
            }
        });
        toggle.setContentDescription(noteRes == 0
                ? activity.getString(titleRes)
                : activity.getString(titleRes) + ", "
                        + activity.getString(noteRes));
        Ui.styleSwitch(activity, toggle);
        row.addView(toggle);
        row.setClickable(true);
        row.setFocusable(true);
        row.setBackgroundResource(R.drawable.bg_button_text);
        row.setOnClickListener(view -> {
            if (!locked) {
                toggle.setChecked(!toggle.isChecked());
            }
        });
        Ui.touchable(row);
        Ui.hideFromAccessibility(texts);
        Ui.hideFromAccessibility(toggle);
        Ui.describeCheckableState(row, toggle.getContentDescription(),
                toggle::isChecked, !locked, Switch.class.getName());
        column.addView(row);
        return toggle;
    }

    private static void copyToClipboard(Context context, String value) {
        ClipboardManager clipboard = (ClipboardManager)
                context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("Android ID", value));
            Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show();
        }
    }
}
