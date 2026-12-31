/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 The DiamaneOS Project
 */
package com.android.settings.network;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.settings.SettingsEnums;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.ext.settings.RemoteKeyProvisioningSettings;
import android.os.Bundle;
import android.provider.Settings;
import android.text.format.DateUtils;

import com.android.settings.R;
import com.android.settings.core.SubSettingLauncher;
import com.android.settings.ext.RadioButtonPickerFragment2;

/**
 * Tells a user who set the phone up before setup asked about attestation key provisioning that it
 * is off. The notification makes no sound and only opens the page. It returns after a restart until
 * the user has opened the page or swiped it away: both store Off, the default, as their choice.
 */
public final class RemoteProvisioningNotice extends BroadcastReceiver {

    private static final String ACTION_DISMISSED =
            "com.android.settings.network.REMOTE_PROVISIONING_NOTICE_DISMISSED";
    private static final String CHANNEL = "tally_remote_provisioning";
    private static final String TAG = "tally_remote_provisioning";
    private static final int GROUP_ID = 1;
    private static final String PREF_KEY = "remote_provisioning_settings";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (ACTION_DISMISSED.equals(intent.getAction())) {
            settle(context);
        } else if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()) && isDue(context)) {
            show(context);
        }
    }

    /** The user knows about the choice. Stores Off if they have not chosen anything. */
    static void settle(Context context) {
        if (isUndecided(context)) {
            RemoteKeyProvisioningSettings.SERVER_SETTING.put(
                    context, RemoteKeyProvisioningSettings.OFF);
        }
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.cancel(TAG, 0);
        manager.cancel(TAG, GROUP_ID);
    }

    private static boolean isDue(Context context) {
        return context.getUser().isSystem()
                && context.getResources().getBoolean(R.bool.config_remote_key_provisioning_choice)
                && isUndecided(context)
                // Until setup ends, setup asks.
                && Settings.Global.getInt(context.getContentResolver(),
                        Settings.Global.DEVICE_PROVISIONED, 0) != 0;
    }

    private static boolean isUndecided(Context context) {
        return RemoteKeyProvisioningSettings.needsNames(context)
                && Settings.Global.getString(context.getContentResolver(),
                        Settings.Global.REMOTE_KEY_PROVISIONING_SERVER) == null;
    }

    private static void show(Context context) {
        CharSequence title = context.getText(R.string.remote_provisioning_title);
        CharSequence text = context.getText(R.string.tally_remote_provisioning_notice);
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(
                CHANNEL, title, NotificationManager.IMPORTANCE_LOW));
        Notification.Builder notice = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_settings_24dp)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(PendingIntent.getActivity(context, 0, page(context),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setDeleteIntent(PendingIntent.getBroadcast(context, 0,
                        new Intent(ACTION_DISMISSED).setClass(
                                context, RemoteProvisioningNotice.class),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                // Android removes a notification after three days by default, and that would
                // store Off as if the user had swiped it away.
                .setTimeoutAfter(10 * DateUtils.YEAR_IN_MILLIS)
                .setGroup(TAG);
        manager.notify(TAG, 0, notice.build());
        // A group of its own. Otherwise Android puts it in one with other notifications of
        // Settings, such as the one about the SIM, and a tap there opens the start page.
        manager.notify(TAG, GROUP_ID, notice.setGroupSummary(true).build());
    }

    private static Intent page(Context context) {
        Bundle args = new Bundle();
        RadioButtonPickerFragment2.fillArgs(
                args, RemoteProvisioningPrefController.class, PREF_KEY, false);
        Intent page = new SubSettingLauncher(context)
                .setDestination(RadioButtonPickerFragment2.class.getName())
                .setArguments(args)
                .setTitleRes(R.string.remote_provisioning_title)
                .setSourceMetricsCategory(SettingsEnums.PAGE_UNKNOWN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .toIntent();
        // Extras do not count when Android compares intents. Without this, a notification for
        // another page would share the PendingIntent, and a task started by one would be reused.
        return page.setIdentifier(PREF_KEY);
    }
}
