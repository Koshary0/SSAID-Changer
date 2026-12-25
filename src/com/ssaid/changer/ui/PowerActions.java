package com.ssaid.changer.ui;

import android.app.Activity;
import android.widget.Toast;

import com.ssaid.changer.R;
import com.ssaid.changer.core.AppSettings;
import com.ssaid.changer.core.RootShell;
import com.ssaid.changer.core.SettingsLogic;

import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;

final class PowerActions {
    private PowerActions() {}

    static void showPowerMenu(Activity activity,
                              ExecutorService executor,
                              AppSettings settings) {
        Sheet.showOptions(activity, R.string.action_power,
                Arrays.asList(
                        new Sheet.Option(R.drawable.ic_soft_reboot,
                                activity.getString(
                                        R.string.action_soft_reboot),
                                activity.getString(
                                        R.string.soft_reboot_sub)),
                        new Sheet.Option(R.drawable.ic_power,
                                activity.getString(
                                        R.string.action_reboot),
                                activity.getString(
                                        R.string.reboot_sub))),
                -1, index -> {
                    if (SettingsLogic.powerOptionValid(index)) {
                        confirm(activity, executor, settings,
                                SettingsLogic.powerOptionIsSoft(index));
                    }
                });
    }

    private static void confirm(Activity activity,
                                ExecutorService executor,
                                AppSettings settings, boolean soft) {
        Sheet.showConfirm(activity,
                soft ? R.drawable.ic_soft_reboot : R.drawable.ic_power,
                soft ? R.string.soft_reboot_title
                        : R.string.reboot_title,
                activity.getString(soft
                        ? R.string.soft_reboot_message
                        : R.string.reboot_confirm_message),
                soft ? R.string.action_soft_reboot
                        : R.string.action_reboot,
                true,
                () -> run(activity, executor, settings, soft));
    }

    private static void run(Activity activity, ExecutorService executor,
                            AppSettings settings, boolean soft) {
        try {
            executor.execute(() -> {
            RootShell.Result result = soft
                    ? RootShell.softReboot() : RootShell.reboot();
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()
                        || result.ok()) {
                    return;
                }
                String detail = result.err != null
                        && !result.err.trim().isEmpty()
                        ? result.err.trim() : "code " + result.code;
                Ui.haptic(activity.getWindow().getDecorView(),
                        Ui.HAPTIC_REJECT);
                Toast.makeText(activity,
                        activity.getString(R.string.power_failed, detail),
                        Toast.LENGTH_LONG).show();
            });
            });
        } catch (RejectedExecutionException rejected) {
            Toast.makeText(activity,
                    activity.getString(R.string.error_busy),
                    Toast.LENGTH_LONG).show();
        }
    }
}
