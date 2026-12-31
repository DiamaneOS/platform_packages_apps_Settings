/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 The DiamaneOS Project
 */
package com.android.settings.network;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.android.settings.network.RkpNamesClient.Answer;
import com.android.settings.network.RkpNamesClientTest.FakePlatform;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Plain JUnit: {@link RemoteProvisioningFlow} uses no Android classes. */
public class RemoteProvisioningFlowTest {

    private static final int PROXY = 0;
    private static final String CHECK = "diamaneos.rkpnames.check=";
    private static final String STORE = "diamaneos.rkpnames.store=";

    private static class FakePage implements RemoteProvisioningFlow.Page {
        final List<Integer> dialogs = new ArrayList<>();
        boolean gone;

        @Override
        public boolean isGone() {
            return gone;
        }

        @Override
        public void showDialog(int server) {
            dialogs.add(server);
        }
    }

    private static class FakeChoice implements RemoteProvisioningFlow.Choice {
        final List<Answer> explained = new ArrayList<>();
        String stored;

        @Override
        public boolean put(int server) {
            stored = Integer.toString(server);
            return true;
        }

        @Override
        public void explain(Answer answer) {
            explained.add(answer);
        }
    }

    private final FakePlatform mPlatform = new FakePlatform();
    private final FakePage mPage = new FakePage();
    private final FakeChoice mChoice = new FakeChoice();
    private final List<Boolean> mAnswers = new ArrayList<>();
    private final RemoteProvisioningFlow mFlow =
            new RemoteProvisioningFlow(new RkpNamesClient(mPlatform), mChoice);

    private void start(String word) {
        mFlow.start(mPage, PROXY, mAnswers::add);
        answer(word);
    }

    private void answer(String word) {
        mPlatform.result = mPlatform.number + " " + word;
        mPlatform.run(1);
    }

    @Test
    public void start_worksAlready_turnsOnWithoutDialog() {
        for (String word : Arrays.asList("works", "works-full")) {
            mChoice.stored = null;
            start(word);
            assertEquals("0", mChoice.stored);
        }
        assertEquals(Arrays.asList(true, true), mAnswers);
        assertTrue(mPage.dialogs.isEmpty());
    }

    @Test
    public void start_namesNeeded_onlyShowsTheDialog() {
        start("needed");
        assertEquals(Arrays.asList(PROXY), mPage.dialogs);
        assertTrue(mAnswers.isEmpty());
        assertNull(mChoice.stored);
        assertEquals(Arrays.asList(CHECK + 101), mPlatform.set);
        assertTrue(mPlatform.posted.isEmpty());
    }

    @Test
    public void start_neverAsksToStore() {
        List<String> checks = new ArrayList<>();
        for (String word : Arrays.asList(
                "works", "works-full", "needed", "full", "battery", "no", "other")) {
            start(word);
            checks.add(CHECK + mPlatform.number);
        }
        mFlow.start(mPage, PROXY, mAnswers::add);
        mPlatform.run(RkpNamesClient.MAX_POLLS);
        checks.add(CHECK + mPlatform.number);
        assertEquals(checks, mPlatform.set);
    }

    @Test
    public void start_fails_saysWhyAndStaysOff() {
        start("no");
        start("full");
        assertEquals(Arrays.asList(false, false), mAnswers);
        assertEquals(Arrays.asList(Answer.NO, Answer.STORAGE_FULL), mChoice.explained);
        assertNull(mChoice.stored);
        assertTrue(mPage.dialogs.isEmpty());
    }

    @Test
    public void start_pageLeftDuringTheCheck_changesNothing() {
        for (String word : Arrays.asList("works", "needed", "no")) {
            mPage.gone = false;
            mFlow.start(mPage, PROXY, mAnswers::add);
            mPage.gone = true;
            answer(word);
        }
        assertNull(mChoice.stored);
        assertTrue(mPage.dialogs.isEmpty());
        assertTrue(mAnswers.isEmpty());
        assertTrue(mChoice.explained.isEmpty());
    }

    /** A tap on Off while the page still waits for the check. */
    @Test
    public void start_offChosenSince_changesNothing() {
        mChoice.stored = "2";
        for (String word : Arrays.asList("works", "needed")) {
            mFlow.start(mPage, PROXY, mAnswers::add);
            mFlow.keepOff();
            answer(word);
        }
        assertEquals("2", mChoice.stored);
        assertTrue(mPage.dialogs.isEmpty());
        assertTrue(mAnswers.isEmpty());
    }

    @Test
    public void start_secondTap_oneCheckAndOneDialog() {
        mFlow.start(mPage, PROXY, mAnswers::add);
        mFlow.start(mPage, PROXY, mAnswers::add);
        answer("needed");
        assertEquals(1, mPage.dialogs.size());
        assertEquals(1, mPlatform.set.size());
        assertTrue(mChoice.explained.isEmpty());
    }

    /** On, Off and another server, all during one check: the last tap counts. */
    @Test
    public void start_againAfterOffDuringTheCheck_counts() {
        mFlow.start(mPage, PROXY, mAnswers::add);
        mFlow.keepOff();
        mFlow.start(mPage, 1, mAnswers::add);
        answer("works");
        assertEquals("1", mChoice.stored);
        assertEquals(Arrays.asList(true), mAnswers);
        assertEquals(1, mPlatform.set.size());
    }

    @Test
    public void start_whileTheNamesAreStored_saysItTakesLonger() {
        mFlow.storeNames(PROXY, mAnswers::add);
        mFlow.start(mPage, PROXY, mAnswers::add);
        assertEquals(Arrays.asList(STORE + 101), mPlatform.set);
        assertEquals(Arrays.asList(false), mAnswers);
        assertEquals(Arrays.asList(Answer.NONE), mChoice.explained);
        answer("works");
        assertEquals("0", mChoice.stored);
        assertTrue(mPage.dialogs.isEmpty());
    }

    /** Android delivers both clicks if they come before the dialog closes. */
    @Test
    public void storeNames_secondTap_changesNothing() {
        mFlow.storeNames(PROXY, mAnswers::add);
        mFlow.storeNames(PROXY, mAnswers::add);
        assertTrue(mAnswers.isEmpty());
        assertTrue(mChoice.explained.isEmpty());
        answer("works");
        assertEquals(Arrays.asList(true), mAnswers);
        mFlow.storeNames(PROXY, mAnswers::add);
        assertEquals(Arrays.asList(STORE + 101, STORE + 102), mPlatform.set);
    }

    @Test
    public void storeNames_pageLeft_stillTurnsOn() {
        mPage.gone = true;
        mFlow.storeNames(PROXY, mAnswers::add);
        assertEquals(Arrays.asList(STORE + 101), mPlatform.set);
        assertNull(mChoice.stored);
        answer("works");
        assertEquals("0", mChoice.stored);
        assertEquals(Arrays.asList(true), mAnswers);
    }

    /** Turn on in the dialog, then Off or Skip before the service answers. */
    @Test
    public void storeNames_offChosenSince_staysOff() {
        for (String before : Arrays.asList(null, "2")) {
            mChoice.stored = before;
            mFlow.storeNames(PROXY, mAnswers::add);
            mFlow.keepOff();
            answer("works");
            assertEquals(before, mChoice.stored);
        }
        assertEquals(Arrays.asList(false, false), mAnswers);
    }

    @Test
    public void storeNames_offChosenBefore_turnsOn() {
        mChoice.stored = "2";
        mFlow.keepOff();
        mFlow.storeNames(PROXY, mAnswers::add);
        answer("works");
        assertEquals("0", mChoice.stored);
    }

    /** The names may still be written, so the user has to hear about it. */
    @Test
    public void storeNames_offChosenSinceAndNoAnswer_saysSo() {
        mFlow.storeNames(PROXY, mAnswers::add);
        mFlow.keepOff();
        mPlatform.run(RkpNamesClient.MAX_POLLS);
        assertEquals(Arrays.asList(Answer.NONE), mChoice.explained);
    }

    @Test
    public void storeNames_noAnswer_saysSoAndStaysOff() {
        mFlow.storeNames(PROXY, mAnswers::add);
        mPlatform.run(RkpNamesClient.MAX_POLLS);
        assertEquals(Arrays.asList(Answer.NONE), mChoice.explained);
        assertEquals(Arrays.asList(false), mAnswers);
        assertNull(mChoice.stored);
    }

    @Test
    public void storeNames_whileAnotherRequestRuns_asksNothing() {
        mFlow.start(mPage, PROXY, mAnswers::add);
        mFlow.storeNames(PROXY, mAnswers::add);
        assertEquals(Arrays.asList(CHECK + 101), mPlatform.set);
        assertEquals(Arrays.asList(false), mAnswers);
        assertEquals(Arrays.asList(Answer.NONE), mChoice.explained);
    }
}
