/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 The DiamaneOS Project
 */
package com.android.settings.network;

import java.util.function.Consumer;

/**
 * Asks the vendor service rkpnames whether KeyMint has the device's names, or to store them. A
 * request is a new number in a system property, which starts the service once. The service ends
 * by itself and answers with the same number and one word. One request runs at a time.
 */
final class RkpNamesClient {

    enum Request {
        /** Writes nothing. */
        CHECK("diamaneos.rkpnames.check"),
        /** Checks again, and stores the names if they are needed. */
        STORE("diamaneos.rkpnames.store");

        final String property;

        Request(String property) {
            this.property = property;
        }
    }

    enum Answer {
        /** Certificate requests work. */
        WORKS,
        /** They work, but the secure storage has no room for further writes. */
        WORKS_STORAGE_FULL,
        /** They fail for want of the names. */
        NEEDED,
        /** The same, and the secure storage has no room for them. Nothing was written. */
        STORAGE_FULL,
        LOW_BATTERY,
        /** Anything else the service says. */
        NO,
        /** The service has not answered in time. It may still be storing the names. */
        NONE,
    }

    /** What the client needs from Android. */
    interface Platform {
        void setProperty(String name, String value);

        String getProperty(String name);

        void postDelayed(Runnable runnable, long millis);

        /** 1 to 999999999, another one each time. */
        int newNumber();
    }

    static final String RESULT_PROPERTY = "vendor.diamaneos.rkpnames.result";
    static final long POLL_MILLIS = 100;
    // init ends a check after 60 seconds.
    static final int MAX_POLLS = 650;

    private final Platform mPlatform;
    /** The request that runs, or null. */
    private Request mRunning;
    private Consumer<Answer> mOnAnswer;

    RkpNamesClient(Platform platform) {
        mPlatform = platform;
    }

    /**
     * Main thread only. A check while another check runs takes over its answer, which then goes to
     * the newest asker only. Otherwise returns false and asks nothing while a request runs.
     */
    boolean send(Request request, Consumer<Answer> onAnswer) {
        if (mRunning != null && (mRunning != Request.CHECK || request != Request.CHECK)) {
            return false;
        }
        mOnAnswer = onAnswer;
        if (mRunning == null) {
            mRunning = request;
            int number = mPlatform.newNumber();
            mPlatform.setProperty(request.property, Integer.toString(number));
            poll(number, MAX_POLLS);
        }
        return true;
    }

    private void poll(int number, int left) {
        mPlatform.postDelayed(() -> {
            Answer answer = parse(mPlatform.getProperty(RESULT_PROPERTY), number);
            if (answer == null && left > 1) {
                poll(number, left - 1);
                return;
            }
            Consumer<Answer> onAnswer = mOnAnswer;
            mRunning = null;
            mOnAnswer = null;
            onAnswer.accept(answer != null ? answer : Answer.NONE);
        }, POLL_MILLIS);
    }

    /** Returns null unless the result belongs to this request. */
    static Answer parse(String result, int number) {
        String prefix = number + " ";
        if (!result.startsWith(prefix)) {
            return null;
        }
        switch (result.substring(prefix.length())) {
            case "works":
                return Answer.WORKS;
            case "works-full":
                return Answer.WORKS_STORAGE_FULL;
            case "needed":
                return Answer.NEEDED;
            case "full":
                return Answer.STORAGE_FULL;
            case "battery":
                return Answer.LOW_BATTERY;
            default:
                return Answer.NO;
        }
    }
}
