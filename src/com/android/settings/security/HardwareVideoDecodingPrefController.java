/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 The DiamaneOS Project
 */
package com.android.settings.security;

import android.content.Context;
import android.ext.settings.RemoteKeyProvisioningSettings;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settings.R;
import com.android.settings.applications.AswAdapterUseHardwareVideoDecoding;
import com.android.settings.ext.AbstractListPreferenceController;
import com.android.settings.ext.ExtSettingControllerHelper;
import com.android.settings.ext.RadioButtonPickerFragment2;
import com.android.settings.network.RemoteProvisioningSetup;

/**
 * Exploit protection > Hardware video decoding, on devices that can apply the choice: the entry
 * and its page, a list of choices for ordinary video and a switch for protected video. Selected
 * apps is shown where the device offers it, with a link to the app list. The switch is shown
 * disabled where the device does not offer protected video, and asks before it turns on.
 */
public class HardwareVideoDecodingPrefController extends AbstractListPreferenceController {

    public HardwareVideoDecodingPrefController(Context ctx, String key) {
        super(ctx, key);
    }

    @Override
    public int getAvailabilityStatus() {
        if (!HardwareVideoDecoding.isSupported(mContext)) {
            return UNSUPPORTED_ON_DEVICE;
        }
        return ExtSettingControllerHelper.getGlobalSettingAvailability(mContext);
    }

    @Override
    protected void getEntries(Entries entries) {
        entries.add(R.string.tally_hw_video_decoding_never_default_title,
                R.string.tally_hw_video_decoding_never_summary,
                HardwareVideoDecoding.NEVER);
        if (HardwareVideoDecoding.offersSelectedApps(mContext)) {
            entries.add(R.string.tally_hw_video_decoding_selected_title,
                    R.string.tally_hw_video_decoding_selected_summary,
                    HardwareVideoDecoding.SELECTED_APPS);
        }
        entries.add(R.string.tally_hw_video_decoding_all_title,
                R.string.tally_hw_video_decoding_all_summary,
                HardwareVideoDecoding.ALL_VIDEO);
    }

    @Override
    public void updateState(Preference preference) {
        super.updateState(preference);
        // The entry names the choice, and protected video if it is on.
        CharSequence choice = preference.getSummary();
        if (choice == null) {
            return;
        }
        if (HardwareVideoDecoding.isProtectedVideoOn(mContext)) {
            choice = getCurrentValue() == HardwareVideoDecoding.NEVER
                    ? getText(R.string.tally_hw_video_decoding_protected_only)
                    : mContext.getString(R.string.tally_hw_video_decoding_and_protected, choice);
        }
        // Say so while the running boot still has another state.
        if (HardwareVideoDecoding.isRestartPending(mContext)) {
            choice = mContext.getString(
                    R.string.tally_hw_video_decoding_summary_after_restart, choice);
        }
        preference.setSummary(choice);
    }

    @Override
    protected int getCurrentValue() {
        return HardwareVideoDecoding.getChoice();
    }

    @Override
    protected boolean setValue(int val) {
        boolean stored = HardwareVideoDecoding.setChoice(mContext, val);
        if (stored && fragment != null) {
            onStored(fragment);
        }
        return stored;
    }

    private Preference createProtectedVideoSwitch(RadioButtonPickerFragment2 page, Context ctx) {
        SwitchPreferenceCompat pref = new SwitchPreferenceCompat(ctx);
        pref.setPersistent(false);
        pref.setTitle(R.string.tally_protected_video_title);
        if (!HardwareVideoDecoding.offersProtectedVideo(mContext)) {
            pref.setSummary(R.string.screensaver_unavailable_due_to_mode);
            pref.setEnabled(false);
            return pref;
        }
        pref.setSummary(R.string.tally_protected_video_summary);
        pref.setChecked(HardwareVideoDecoding.isProtectedVideoOn(mContext));
        // The switch never moves by itself: the page is built again once the change is stored.
        pref.setOnPreferenceChangeListener((p, on) -> {
            if (!(Boolean) on) {
                if (HardwareVideoDecoding.setProtectedVideo(mContext, false)) {
                    onStored(page);
                }
            } else if (RemoteKeyProvisioningSettings.needsNames(mContext)) {
                // Without the device's names Widevine gets no certificate.
                RemoteProvisioningSetup.check(whyNot -> askForProtectedVideo(page, whyNot));
            } else {
                askForProtectedVideo(page, 0);
            }
            return false;
        });
        return pref;
    }

    // Hardware-backed Widevine keeps writing to the phone's secure storage. So nothing is stored
    // here: the dialog does it once the user has confirmed it.
    private static void askForProtectedVideo(RadioButtonPickerFragment2 page, int whyNot) {
        if (!page.isResumed()) {
            return;
        }
        if (whyNot == 0) {
            ProtectedVideoDialog.show(page);
        } else {
            Toast.makeText(page.requireContext(), whyNot, Toast.LENGTH_LONG).show();
        }
    }

    /**
     * The choice is a system property, which has no observer: rebuild the page once the tap is
     * handled, so the restart note follows the choice. A choice that differs from the running
     * boot also offers a restart. Going back to the running boot needs none.
     */
    static void onStored(RadioButtonPickerFragment2 page) {
        page.requireContext().getMainThreadHandler().post(() -> {
            if (page.isAdded()) {
                page.updateCandidates();
                if (page.isResumed()
                        && HardwareVideoDecoding.isRestartPending(page.requireContext())) {
                    HardwareVideoDecodingRestartDialog.show(page);
                }
            }
        });
    }

    @Override
    public void addPrefsBeforeList(RadioButtonPickerFragment2 fragment, PreferenceScreen screen) {
        // Shown until the choice matches the running boot again.
        if (HardwareVideoDecoding.isRestartPending(mContext)) {
            Preference note = new Preference(screen.getContext());
            note.setPersistent(false);
            note.setSelectable(false);
            note.setTitle(R.string.bluetooth_disable_hw_offload_dialog_message);
            screen.addPreference(note);
        }
    }

    @Override
    public void addPrefsAfterList(RadioButtonPickerFragment2 fragment, PreferenceScreen screen) {
        CharSequence footer = getText(R.string.tally_hw_video_decoding_footer);
        if (HardwareVideoDecoding.offersSelectedApps(mContext)) {
            // The apps to select. Only while the choice is Selected apps.
            Preference apps = new Preference(screen.getContext());
            apps.setPersistent(false);
            apps.setTitle(R.string.default_see_all_apps_title);
            apps.setEnabled(getCurrentValue() == HardwareVideoDecoding.SELECTED_APPS);
            apps.setOnPreferenceClickListener(p -> {
                AswAdapterUseHardwareVideoDecoding.INSTANCE.openAppListPage(p.getContext());
                return true;
            });
            screen.addPreference(apps);
            footer = TextUtils.concat(footer, "\n\n",
                    getText(R.string.tally_hw_video_decoding_footer_selected_apps));
        }
        screen.addPreference(createProtectedVideoSwitch(fragment, screen.getContext()));
        if (HardwareVideoDecoding.offersProtectedVideo(mContext)) {
            footer = TextUtils.concat(footer, "\n\n",
                    getText(R.string.tally_hw_video_decoding_footer_protected));
        }
        addFooterPreference(screen, footer, null, null);
    }
}
