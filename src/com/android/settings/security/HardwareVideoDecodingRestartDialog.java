/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 The DiamaneOS Project
 */
package com.android.settings.security;

import android.app.Dialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.os.PowerManager;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.android.settings.R;
import com.android.settings.core.instrumentation.InstrumentedDialogFragment;

/**
 * Offers a restart after a Hardware video decoding choice that differs from the running boot,
 * which the device applies only at boot. Restart goes through PowerManager, so the system saves
 * its pending state first. Not now keeps the choice, and the page keeps its restart note.
 */
public class HardwareVideoDecodingRestartDialog extends InstrumentedDialogFragment
        implements DialogInterface.OnClickListener {

    private static final String TAG = "HardwareVideoDecodingRestart";

    static void show(Fragment host) {
        FragmentManager manager = host.getChildFragmentManager();
        if (!manager.isStateSaved() && manager.findFragmentByTag(TAG) == null) {
            new HardwareVideoDecodingRestartDialog().show(manager, TAG);
        }
    }

    @Override
    public int getMetricsCategory() {
        return METRICS_CATEGORY_UNKNOWN;
    }

    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        return new AlertDialog.Builder(requireActivity())
                .setTitle(R.string.memtag_reboot_title)
                .setMessage(R.string.bluetooth_disable_hw_offload_dialog_message)
                .setPositiveButton(R.string.memtag_reboot_yes, this)
                .setNegativeButton(R.string.memtag_reboot_no, null)
                .create();
    }

    @Override
    public void onClick(DialogInterface dialog, int which) {
        if (which != DialogInterface.BUTTON_POSITIVE) {
            return;
        }
        PowerManager powerManager = requireContext().getSystemService(PowerManager.class);
        if (powerManager != null) {
            powerManager.reboot(null);
        }
    }
}
