/*
 * Copyright (C) 2015 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.settings.deviceinfo;

import static android.os.storage.DiskInfo.EXTRA_DISK_ID;

import static com.android.settings.deviceinfo.StorageWizardBase.EXTRA_FORMAT_FORGET_UUID;
import static com.android.settings.deviceinfo.StorageWizardBase.EXTRA_FORMAT_PRIVATE;
import static com.android.settings.flags.Flags.enableUpdatedFormatConfirm;

import android.app.Dialog;
import android.app.settings.SettingsEnums;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.storage.DiskInfo;
import android.os.storage.StorageManager;
import android.text.TextUtils;

import androidx.fragment.app.FragmentActivity;

import com.android.settings.R;
import com.android.settings.core.instrumentation.InstrumentedDialogFragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class StorageWizardFormatConfirm extends InstrumentedDialogFragment {
    private static final String TAG_FORMAT_WARNING = "format_warning";

    public static void showPublic(FragmentActivity activity, String diskId) {
        show(activity, diskId, null, false, false);
    }

    public static void showPublic(FragmentActivity activity, String diskId, String forgetUuid) {
        show(activity, diskId, forgetUuid, false, false);
    }

    public static void showPrivate(FragmentActivity activity, String diskId) {
        show(activity, diskId, null, true, false);
    }

    static void showPublicRetry(FragmentActivity activity, String diskId) {
        show(activity, diskId, null, false, true);
    }

    private static void show(FragmentActivity activity, String diskId, String formatForgetUuid,
            boolean formatPrivate, boolean retry) {
        final Bundle args = new Bundle();
        // DiamaneOS: capture the selected medium before showing any erase action.
        if (!StorageErase.capture(activity, diskId, args, retry)) return;
        args.putString(EXTRA_DISK_ID, diskId);
        args.putString(EXTRA_FORMAT_FORGET_UUID, formatForgetUuid);
        args.putBoolean(EXTRA_FORMAT_PRIVATE, formatPrivate);

        final StorageWizardFormatConfirm fragment = new StorageWizardFormatConfirm();
        fragment.setArguments(args);
        fragment.show(activity.getSupportFragmentManager(), TAG_FORMAT_WARNING);
    }

    @Override
    public int getMetricsCategory() {
        return SettingsEnums.DIALOG_VOLUME_FORMAT;
    }

    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        final Context context = getContext();

        final Bundle args = getArguments();
        final String diskId = args.getString(EXTRA_DISK_ID);
        final String formatForgetUuid = args.getString(EXTRA_FORMAT_FORGET_UUID);
        final boolean formatPrivate = args.getBoolean(EXTRA_FORMAT_PRIVATE, false);

        final DiskInfo disk = context.getSystemService(StorageManager.class)
                .findDiskById(diskId);

        if (!StorageErase.allowed(context, diskId, args)) {
            return new MaterialAlertDialogBuilder(context)
                    .setMessage(R.string.storage_medium_changed)
                    .setPositiveButton(android.R.string.ok, null).create();
        }
        final MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context);
        builder.setTitle(TextUtils.expandTemplate(
                getText(R.string.storage_wizard_format_confirm_v2_title),
                disk.getShortDescription()));
        if (formatPrivate) {
            builder.setMessage(TextUtils.expandTemplate(
                    getText(R.string.storage_wizard_format_confirm_v2_body),
                    disk.getDescription(),
                    disk.getShortDescription(),
                    disk.getShortDescription()));
        } else {
            if (enableUpdatedFormatConfirm()) {
                builder.setMessage(TextUtils.expandTemplate(
                    getText(R.string.storage_wizard_format_confirm_v3_body_external),
                    disk.getDescription()));
            } else {
                builder.setMessage(TextUtils.expandTemplate(
                    getText(R.string.storage_wizard_format_confirm_v2_body_external),
                    disk.getDescription(),
                    disk.getShortDescription(),
                    disk.getShortDescription()));
            }
        }

        builder.setNegativeButton(android.R.string.cancel, null);
        builder.setPositiveButton(
                TextUtils.expandTemplate(getText(R.string.storage_menu_format_option),
                        disk.getShortDescription()),
                (dialog, which) -> {
                    if (!StorageErase.allowed(context, diskId, args)) return;
                    final Intent intent = new Intent(context, StorageWizardFormatProgress.class);
                    intent.putExtra(EXTRA_DISK_ID, diskId);
                    intent.putExtra(StorageErase.GENERATION, args.getString(StorageErase.GENERATION));
                    intent.putExtra(StorageErase.BYTES, args.getLong(StorageErase.BYTES));
                    intent.putExtra(EXTRA_FORMAT_FORGET_UUID, formatForgetUuid);
                    intent.putExtra(EXTRA_FORMAT_PRIVATE, formatPrivate);
                    if (args.getBoolean(StorageErase.RETRY)) {
                        StorageErase.attachRetryConfirmation(intent);
                    }
                    context.startActivity(intent);
                });

        return builder.create();
    }
}
