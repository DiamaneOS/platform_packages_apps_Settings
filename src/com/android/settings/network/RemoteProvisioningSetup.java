/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 The DiamaneOS Project
 */
package com.android.settings.network;

import android.app.Activity;
import android.content.Context;
import android.ext.settings.RemoteKeyProvisioningSettings;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemProperties;
import android.widget.Toast;

import androidx.fragment.app.FragmentManager;

import com.android.settings.R;
import com.android.settings.network.RemoteProvisioningFlow.Choice;
import com.android.settings.network.RemoteProvisioningFlow.Page;
import com.android.settings.network.RkpNamesClient.Answer;
import com.android.settings.network.RkpNamesClient.Request;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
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

    // One for all pages, so that Off on one counts against a request of another. Main thread only.
    private static RemoteProvisioningFlow sFlow;

    private RemoteProvisioningSetup() {}

    /**
     * For a choice elsewhere that needs certificate requests to work and stores something itself.
     * Writes nothing. The answer is the text that says why not, or 0.
     */
    public static void check(IntConsumer onAnswer) {
        boolean sent = sClient.send(Request.CHECK, answer -> onAnswer.accept(switch (answer) {
            case WORKS -> 0;
            case WORKS_STORAGE_FULL -> R.string.tally_remote_provisioning_storage_full;
            case NONE -> R.string.tally_remote_provisioning_no_answer;
            default -> R.string.tally_protected_video_needs_provisioning;
        }));
        if (!sent) {
            onAnswer.accept(R.string.tally_remote_provisioning_no_answer);
        }
    }

    /**
     * Turns it on, or shows the dialog first (see {@link RemoteProvisioningFlow#start}). While the
     * dialog is open, {@link RemoteProvisioningDialog.Host} gets the answer.
     */
    static void start(Activity activity, FragmentManager manager, int server,
            Consumer<Boolean> onAnswer) {
        flow(activity).start(new Page() {
            @Override
            public boolean isGone() {
                return activity.isFinishing() || manager.isDestroyed() || manager.isStateSaved();
            }

            @Override
            public void showDialog(int chosenServer) {
                RemoteProvisioningDialog.show(manager, chosenServer);
            }
        }, server, onAnswer);
    }

    /** The user has chosen Off. A request that still runs does not turn it on any more. */
    static void keepOff(Context context) {
        flow(context).keepOff();
    }

    /** Only for the button of {@link RemoteProvisioningDialog}. */
    static void storeNames(Context context, int server, Consumer<Boolean> onAnswer) {
        flow(context).storeNames(server, onAnswer);
    }

    static void toast(Context context, int text) {
        Toast.makeText(context, text, Toast.LENGTH_LONG).show();
    }

    private static RemoteProvisioningFlow flow(Context pageContext) {
        if (sFlow == null) {
            sFlow = createFlow(pageContext.getApplicationContext());
        }
        return sFlow;
    }

    private static RemoteProvisioningFlow createFlow(Context context) {
        return new RemoteProvisioningFlow(sClient, new Choice() {
            @Override
            public boolean put(int server) {
                // The page observes the setting.
                return RemoteKeyProvisioningSettings.SERVER_SETTING.put(context, server);
            }

            @Override
            public void explain(Answer answer) {
                toast(context, switch (answer) {
                    // After a request to store, a restart could still hit the write.
                    case NONE -> R.string.tally_remote_provisioning_no_answer;
                    case LOW_BATTERY -> R.string.tally_remote_provisioning_low_battery;
                    case STORAGE_FULL -> R.string.tally_remote_provisioning_storage_full;
                    default -> R.string.tally_remote_provisioning_failed;
                });
            }
        });
    }
}
