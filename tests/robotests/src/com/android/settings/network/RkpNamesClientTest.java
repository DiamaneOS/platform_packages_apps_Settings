/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 The DiamaneOS Project
 */
package com.android.settings.network;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.android.settings.network.RkpNamesClient.Answer;
import com.android.settings.network.RkpNamesClient.Request;

import org.junit.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Plain JUnit: {@link RkpNamesClient} uses no Android classes. */
public class RkpNamesClientTest {

    static class FakePlatform implements RkpNamesClient.Platform {
        final List<String> set = new ArrayList<>();
        final ArrayDeque<Runnable> posted = new ArrayDeque<>();
        String result = "";
        int number = 100;

        @Override
        public void setProperty(String name, String value) {
            set.add(name + "=" + value);
        }

        @Override
        public String getProperty(String name) {
            assertEquals("vendor.diamaneos.rkpnames.result", name);
            return result;
        }

        @Override
        public void postDelayed(Runnable runnable, long millis) {
            posted.add(runnable);
        }

        @Override
        public int newNumber() {
            return ++number;
        }

        void run(int polls) {
            for (int i = 0; i < polls && !posted.isEmpty(); i++) {
                posted.remove().run();
            }
        }
    }

    private final FakePlatform mPlatform = new FakePlatform();
    private final RkpNamesClient mClient = new RkpNamesClient(mPlatform);
    private final List<Answer> mAnswers = new ArrayList<>();

    @Test
    public void send_answerWithItsNumber_isDelivered() {
        assertTrue(mClient.send(Request.CHECK, mAnswers::add));
        mPlatform.run(3);
        assertTrue(mAnswers.isEmpty());

        mPlatform.result = "101 needed";
        mPlatform.run(1);

        assertEquals(Arrays.asList("diamaneos.rkpnames.check=101"), mPlatform.set);
        assertEquals(Arrays.asList(Answer.NEEDED), mAnswers);
        assertTrue(mPlatform.posted.isEmpty());
    }

    @Test
    public void send_secondTap_asksNothing() {
        assertTrue(mClient.send(Request.STORE, mAnswers::add));
        assertFalse(mClient.send(Request.STORE, mAnswers::add));
        assertFalse(mClient.send(Request.CHECK, mAnswers::add));
        assertEquals(Arrays.asList("diamaneos.rkpnames.store=101"), mPlatform.set);

        mPlatform.result = "101 works";
        mPlatform.run(1);
        assertEquals(Arrays.asList(Answer.WORKS), mAnswers);

        assertTrue(mClient.send(Request.CHECK, mAnswers::add));
        assertEquals(2, mPlatform.set.size());
    }

    /** The user leaves one page during its check and asks on another, or asks again. */
    @Test
    public void send_checkDuringACheck_takesOverItsAnswer() {
        List<Answer> newest = new ArrayList<>();
        assertTrue(mClient.send(Request.CHECK, mAnswers::add));
        assertTrue(mClient.send(Request.CHECK, newest::add));
        assertFalse(mClient.send(Request.STORE, mAnswers::add));
        assertEquals(Arrays.asList("diamaneos.rkpnames.check=101"), mPlatform.set);
        assertEquals(1, mPlatform.posted.size());

        mPlatform.result = "101 needed";
        mPlatform.run(1);
        assertEquals(Arrays.asList(Answer.NEEDED), newest);
        assertTrue(mAnswers.isEmpty());
        assertTrue(mPlatform.posted.isEmpty());
    }

    /** Settings was killed during a request. The next one does not take the old answer. */
    @Test
    public void send_answerToAnEarlierRequest_isNotTaken() {
        mPlatform.result = "100 works";
        mClient.send(Request.CHECK, mAnswers::add);
        mPlatform.run(5);
        assertTrue(mAnswers.isEmpty());

        mPlatform.result = "101 no";
        mPlatform.run(1);
        assertEquals(Arrays.asList(Answer.NO), mAnswers);
    }

    @Test
    public void send_noAnswer_isNotAFailure() {
        mClient.send(Request.STORE, mAnswers::add);
        mPlatform.run(RkpNamesClient.MAX_POLLS - 1);
        assertTrue(mAnswers.isEmpty());
        mPlatform.run(1);
        assertEquals(Arrays.asList(Answer.NONE), mAnswers);
        assertTrue(mPlatform.posted.isEmpty());
        assertTrue(mClient.send(Request.CHECK, mAnswers::add));
    }

    @Test
    public void parse_readsTheWordsOfTheService() {
        assertEquals(Answer.WORKS, RkpNamesClient.parse("7 works", 7));
        assertEquals(Answer.WORKS_STORAGE_FULL, RkpNamesClient.parse("7 works-full", 7));
        assertEquals(Answer.NEEDED, RkpNamesClient.parse("7 needed", 7));
        assertEquals(Answer.STORAGE_FULL, RkpNamesClient.parse("7 full", 7));
        assertEquals(Answer.LOW_BATTERY, RkpNamesClient.parse("7 battery", 7));
        assertEquals(Answer.NO, RkpNamesClient.parse("7 no", 7));
        assertEquals(Answer.NO, RkpNamesClient.parse("7 other", 7));
        for (String result : Arrays.asList("", "7", "77 works", "17 works", " 7 works")) {
            assertNull(result, RkpNamesClient.parse(result, 7));
        }
    }
}
