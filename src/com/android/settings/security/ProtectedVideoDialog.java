/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 The DiamaneOS Project
 */
package com.android.settings.security;

import android.app.Dialog;
import android.os.Bundle;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.FragmentManager;

import com.android.settings.R;
import com.android.settings.core.instrumentation.InstrumentedDialogFragment;
import com.android.settings.ext.RadioButtonPickerFragment2;

/**
 * Says what hardware-backed Widevine stores in the phone again and again, and what could go wrong,
 * before Protected video only is turned on.
 */
public class ProtectedVideoDialog extends InstrumentedDialogFragment {

    private static final String TAG = "ProtectedVideoDialog";

    static void show(RadioButtonPickerFragment2 page) {
        FragmentManager manager = page.getChildFragmentManager();
        if (!manager.isStateSaved() && manager.findFragmentByTag(TAG) == null) {
            new ProtectedVideoDialog().show(manager, TAG);
        }
    }

    @Override
    public int getMetricsCategory() {
        return METRICS_CATEGORY_UNKNOWN;
    }

    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        AlertDialog dialog = new AlertDialog.Builder(requireActivity())
                .setTitle(R.string.tally_protected_video_dialog_title)
                .setMessage(R.string.tally_protected_video_dialog_message)
                .setPositiveButton(R.string.confirmation_turn_on, (d, which) -> turnOn())
                .setNegativeButton(R.string.cancel, null)
                .create();
        // An app must not lead the user to the button by covering the text.
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setFilterTouchesWhenObscured(true));
        return dialog;
    }

    private void turnOn() {
        if (HardwareVideoDecoding.SETTING.put(requireContext(),
                HardwareVideoDecoding.PROTECTED_VIDEO)) {
            HardwareVideoDecodingPrefController.onStored(
                    (RadioButtonPickerFragment2) requireParentFragment());
        }
    }
}
