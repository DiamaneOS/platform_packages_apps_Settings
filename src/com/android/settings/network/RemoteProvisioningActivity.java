/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 The DiamaneOS Project
 */
package com.android.settings.network;

import android.ext.settings.RemoteKeyProvisioningSettings;
import android.os.Bundle;
import android.view.ContextThemeWrapper;
import android.view.WindowManager;
import android.widget.ProgressBar;

import androidx.fragment.app.FragmentActivity;

import com.android.settings.R;
import com.android.settingslib.core.lifecycle.HideNonSystemOverlayMixin;

/**
 * Carries out the user's answer in setup, which may not change the setting itself. Turning it on
 * goes through the DiamaneOS proxy, with the same check and the same dialog as on the page, without
 * the page. The result is RESULT_OK if the setting is now as the user answered.
 */
public class RemoteProvisioningActivity extends FragmentActivity
        implements RemoteProvisioningDialog.Host {

    private static final String ACTION_KEEP_OFF =
            "de.diamaneos.settings.KEEP_KEY_PROVISIONING_OFF";
    private static final long PROGRESS_DELAY_MILLIS = 500;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Nothing to restore: leaving ends it, and setup asks again.
        super.onCreate(null);
        getLifecycle().addObserver(new HideNonSystemOverlayMixin(this));
        boolean off = RemoteKeyProvisioningSettings.SERVER_SETTING.get(this)
                == RemoteKeyProvisioningSettings.OFF;
        if (!getUser().isSystem() || !RemoteKeyProvisioningSettings.needsNames(this)) {
            finish();
        } else if (ACTION_KEEP_OFF.equals(getIntent().getAction())) {
            // A choice made before stays. If that is on, setup says so.
            RemoteProvisioningSetup.keepOff(this);
            RemoteProvisioningNotice.settle(this);
            onProvisioningAnswered(off);
        } else if (!off) {
            onProvisioningAnswered(true);
        } else {
            showProgress();
            RemoteProvisioningSetup.start(this, getSupportFragmentManager(),
                    RemoteKeyProvisioningSettings.GRAPHENEOS_PROXY, this::onProvisioningAnswered);
        }
    }

    /** Setup's page stays visible behind it. Most requests end before it appears. */
    private void showProgress() {
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        // The theme of this activity has no progress bar.
        ProgressBar progress = new ProgressBar(new ContextThemeWrapper(
                this, android.R.style.Theme_DeviceDefault_DayNight));
        progress.setAlpha(0);
        setContentView(progress);
        progress.animate().alpha(1).setStartDelay(PROGRESS_DELAY_MILLIS);
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Without a page behind the dialog nobody could get back to it. A write that runs goes on.
        finish();
    }

    @Override
    public void onProvisioningAnswered(boolean asAnswered) {
        setResult(asAnswered ? RESULT_OK : RESULT_CANCELED);
        finish();
    }
}
