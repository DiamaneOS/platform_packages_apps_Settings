/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 The DiamaneOS Project
 */
package com.android.settings.network;

import android.app.Dialog;
import android.os.Bundle;
import android.view.KeyEvent;
import android.widget.Button;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.android.settings.R;
import com.android.settings.core.instrumentation.InstrumentedDialogFragment;

/**
 * Says what turning attestation key provisioning on stores in the phone, and what could go wrong,
 * before it happens.
 */
public class RemoteProvisioningDialog extends InstrumentedDialogFragment {

    private static final String TAG = "RemoteProvisioningDialog";
    private static final String KEY_SERVER = "server";

    static void show(Fragment host, int server) {
        FragmentManager manager = host.getChildFragmentManager();
        if (manager.isStateSaved() || manager.findFragmentByTag(TAG) != null) {
            return;
        }
        Bundle args = new Bundle();
        args.putInt(KEY_SERVER, server);
        RemoteProvisioningDialog dialog = new RemoteProvisioningDialog();
        dialog.setArguments(args);
        dialog.show(manager, TAG);
    }

    @Override
    public int getMetricsCategory() {
        return METRICS_CATEGORY_UNKNOWN;
    }

    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        int server = requireArguments().getInt(KEY_SERVER);
        AlertDialog dialog = new AlertDialog.Builder(requireActivity())
                .setTitle(R.string.tally_remote_provisioning_dialog_title)
                .setMessage(R.string.tally_remote_provisioning_dialog_message)
                .setPositiveButton(R.string.confirmation_turn_on,
                        (d, which) -> RemoteProvisioningSetup.storeNames(requireContext(), server))
                .setNegativeButton(R.string.cancel, null)
                .create();
        // An app must not lead the user to the button by covering the text.
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setFilterTouchesWhenObscured(true));
        // Volume down and power held together force a restart, which must not hit the write.
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
                Button turnOn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
                turnOn.setEnabled(event.getAction() == KeyEvent.ACTION_UP);
            }
            return false;
        });
        return dialog;
    }
}
