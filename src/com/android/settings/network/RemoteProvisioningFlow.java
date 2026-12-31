/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 The DiamaneOS Project
 */
package com.android.settings.network;

import com.android.settings.network.RkpNamesClient.Answer;
import com.android.settings.network.RkpNamesClient.Request;

import java.util.function.Consumer;

/**
 * The steps that turn attestation key provisioning on. {@link #start} only ever checks. The request
 * to store the names is in {@link #storeNames}, which only the button of the dialog calls.
 */
final class RemoteProvisioningFlow {

    /** Where the user has asked for it. */
    interface Page {
        /** The user has left it, also if it is not destroyed yet. */
        boolean isGone();

        void showDialog(int server);
    }

    /** The stored choice, and the words for why it did not change. */
    interface Choice {
        boolean put(int server);

        void explain(Answer answer);
    }

    private final RkpNamesClient mClient;
    private final Choice mChoice;
    private int mTimesKeptOff;
    private boolean mStoring;

    RemoteProvisioningFlow(RkpNamesClient client, Choice choice) {
        mClient = client;
        mChoice = choice;
    }

    /**
     * Turns it on if certificate requests work already, or shows the dialog. The answer says
     * whether it is on now. It does not come after the dialog was shown, or if the user has left
     * the page, chosen Off or asked again since. While the names are being stored, it says that
     * this takes longer.
     */
    void start(Page page, int server, Consumer<Boolean> onAnswer) {
        int timesKeptOff = mTimesKeptOff;
        boolean sent = mClient.send(Request.CHECK, answer -> {
            if (page.isGone() || timesKeptOff != mTimesKeptOff) {
                return;
            }
            if (answer == Answer.NEEDED) {
                page.showDialog(server);
            } else {
                onAnswer.accept(finish(server, answer, true));
            }
        });
        if (!sent) {
            mChoice.explain(Answer.NONE);
            onAnswer.accept(false);
        }
    }

    /** The user has chosen Off or skipped the question, also if it is off already. */
    void keepOff() {
        mTimesKeptOff++;
    }

    /**
     * The user has confirmed the dialog. The answer counts also if they have left the page, but it
     * does not turn this on if they have chosen Off since. A second tap on the button changes
     * nothing: the first one gets the answer.
     */
    void storeNames(int server, Consumer<Boolean> onAnswer) {
        if (mStoring) {
            return;
        }
        int timesKeptOff = mTimesKeptOff;
        mStoring = mClient.send(Request.STORE, answer -> {
            mStoring = false;
            onAnswer.accept(finish(server, answer, timesKeptOff == mTimesKeptOff));
        });
        if (!mStoring) {
            mChoice.explain(Answer.NONE);
            onAnswer.accept(false);
        }
    }

    private boolean finish(int server, Answer answer, boolean wanted) {
        if (answer == Answer.WORKS || answer == Answer.WORKS_STORAGE_FULL) {
            return wanted && mChoice.put(server);
        }
        mChoice.explain(answer);
        return false;
    }
}
