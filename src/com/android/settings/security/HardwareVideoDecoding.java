/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 The DiamaneOS Project
 */
package com.android.settings.security;

import android.content.Context;
import android.ext.settings.IntSysProperty;
import android.ext.settings.app.AswUseHardwareVideoDecoding;
import android.os.SystemProperties;

import com.android.settings.R;

/**
 * Hardware video decoding: which apps may decode video with the device's hardware decoders instead
 * of the sandboxed software decoders, and whether protected video uses them with hardware-backed
 * Widevine. Never and off by default. The device applies both at the next boot and reports the
 * state of the running boot, so a change waits for a restart.
 */
public final class HardwareVideoDecoding {
    /** No hardware decoder for ordinary video. */
    public static final int NEVER = AswUseHardwareVideoDecoding.MODE_NEVER;
    /** The hardware decoders for all video. */
    public static final int ALL_VIDEO = AswUseHardwareVideoDecoding.MODE_ALL_VIDEO;
    /** The hardware decoders for the apps the user selects (AswUseHardwareVideoDecoding). */
    public static final int SELECTED_APPS = AswUseHardwareVideoDecoding.MODE_SELECTED_APPS;

    // What the device reads and only Settings may set: the choice, or its form with protected video.
    private static final IntSysProperty SETTING = new IntSysProperty(
            AswUseHardwareVideoDecoding.MODE_PROPERTY, NEVER,
            NEVER, ALL_VIDEO, SELECTED_APPS,
            AswUseHardwareVideoDecoding.withProtectedVideo(NEVER),
            AswUseHardwareVideoDecoding.withProtectedVideo(ALL_VIDEO),
            AswUseHardwareVideoDecoding.withProtectedVideo(SELECTED_APPS));

    // The state of the running boot, set by the device at boot, with the same values.
    private static final String BOOT_STATE = "ro.vendor.diamaneos.hw_video_decode";

    private HardwareVideoDecoding() {}

    /** Whether the device applies the choice (a device overlay sets it). */
    public static boolean isSupported(Context context) {
        return context.getResources().getBoolean(R.bool.config_show_hardware_video_decoding);
    }

    /** Whether the device offers protected video (a device overlay sets it). */
    public static boolean offersProtectedVideo(Context context) {
        return context.getResources().getBoolean(
                R.bool.config_hardware_video_decoding_protected_video);
    }

    /** Whether the device offers selected apps (a device overlay sets it). */
    public static boolean offersSelectedApps(Context context) {
        return isSupported(context) && context.getResources().getBoolean(
                R.bool.config_hardware_video_decoding_selected_apps);
    }

    /** The user's choice for ordinary video: NEVER, ALL_VIDEO or SELECTED_APPS. */
    public static int getChoice() {
        return AswUseHardwareVideoDecoding.getMode();
    }

    /**
     * Whether protected video uses the hardware decoders, with hardware-backed Widevine. Otherwise
     * it is protected in software only.
     */
    public static boolean isProtectedVideoOn(Context context) {
        return SETTING.get(context) != getChoice();
    }

    /** Stores the choice for ordinary video. Protected video stays as it is. */
    public static boolean setChoice(Context context, int choice) {
        return store(context, choice, isProtectedVideoOn(context));
    }

    /** Turns protected video on or off. The choice for ordinary video stays as it is. */
    public static boolean setProtectedVideo(Context context, boolean on) {
        return store(context, getChoice(), on);
    }

    private static boolean store(Context context, int choice, boolean protectedVideo) {
        return SETTING.put(context, protectedVideo
                ? AswUseHardwareVideoDecoding.withProtectedVideo(choice) : choice);
    }

    /** Whether what the user chose differs from the state of the running boot. */
    public static boolean isRestartPending(Context context) {
        String boot = SystemProperties.get(BOOT_STATE);
        if (boot.isEmpty()) {
            return false;
        }
        return !Integer.toString(SETTING.get(context)).equals(boot);
    }
}
