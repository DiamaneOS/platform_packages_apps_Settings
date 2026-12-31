/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 The DiamaneOS Project
 */
package com.android.settings.network;

import android.content.Context;
import android.ext.settings.RemoteKeyProvisioningSettings;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemProperties;
import android.widget.Toast;

import androidx.fragment.app.Fragment;

import com.android.settings.R;
import com.android.settings.network.RkpNamesClient.Answer;
import com.android.settings.network.RkpNamesClient.Request;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntConsumer;

/**
 * Turns attestation key provisioning on where KeyMint may still need the device's names. A check
 * comes first and writes nothing. Only if it finds that they are needed does the user see
 * {@link RemoteProvisioningDialog}, and only its button starts the write. The chosen server is
 * stored once certificate requests work.
 */
public final class RemoteProvisioningSetup {

    private static final RkpNamesClient sClient = new RkpNamesClient(new RkpNamesClient.Platform() {
        private final Handler mHandler = new Handler(Looper.getMainLooper());

        @Override
        public void setProperty(String name, String value) {
            SystemProperties.set(name, value);
        }

        @Override
        public String getProperty(String name) {
            return SystemProperties.get(name);
        }

        @Override
        public void postDelayed(Runnable runnable, long millis) {
            mHandler.postDelayed(runnable, millis);
        }

        @Override
        public int newNumber() {
            return ThreadLocalRandom.current().nextInt(1, 1_000_000_000);
        }
    });

    private RemoteProvisioningSetup() {}

    /**
     * For a choice elsewhere that needs certificate requests to work and stores something itself.
     * Writes nothing. The answer is the text that says why not, or 0.
     */
    public static void check(IntConsumer onAnswer) {
        sClient.send(Request.CHECK, answer -> onAnswer.accept(switch (answer) {
            case WORKS -> 0;
            case WORKS_STORAGE_FULL -> R.string.tally_remote_provisioning_storage_full;
            case NONE -> R.string.tally_remote_provisioning_no_answer;
            default -> R.string.tally_protected_video_needs_provisioning;
        }));
    }

    /** Turns it on, or shows the dialog first. */
    static void start(Fragment page, int server) {
        Context context = page.requireContext().getApplicationContext();
        sClient.send(Request.CHECK, answer -> {
            if (!page.isResumed()) {
                return;
            }
            if (answer == Answer.NEEDED) {
                RemoteProvisioningDialog.show(page, server);
            } else {
                finish(context, server, answer);
            }
        });
    }

    /** The user has confirmed the dialog. The answer counts also if they have left the page. */
    static void storeNames(Context dialogContext, int server) {
        Context context = dialogContext.getApplicationContext();
        sClient.send(Request.STORE, answer -> {
            if (answer == Answer.NONE) {
                // Not a failure: a restart could hit the write.
                toast(context, R.string.tally_remote_provisioning_no_answer);
            } else {
                finish(context, server, answer);
            }
        });
    }

    private static void finish(Context context, int server, Answer answer) {
        switch (answer) {
            case WORKS, WORKS_STORAGE_FULL ->
                // The page observes the setting.
                RemoteKeyProvisioningSettings.SERVER_SETTING.put(context, server);
            case LOW_BATTERY -> toast(context, R.string.tally_remote_provisioning_low_battery);
            case STORAGE_FULL -> toast(context, R.string.tally_remote_provisioning_storage_full);
            default -> toast(context, R.string.tally_remote_provisioning_failed);
        }
    }

    private static void toast(Context context, int text) {
        Toast.makeText(context, text, Toast.LENGTH_LONG).show();
    }
}
