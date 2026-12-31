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

import com.android.settings.R;
import com.android.settings.applications.AswAdapterUseHardwareVideoDecoding;
import com.android.settings.ext.IntSettingPrefController;
import com.android.settings.ext.RadioButtonPickerFragment2;
import com.android.settings.network.RemoteProvisioningSetup;

/**
 * Exploit protection > Hardware video decoding, on devices that can apply the choice: the entry
 * and its page with the choices. Protected video only is shown disabled where the device does not
 * offer it, and asks first where it does. Selected apps is shown where the device offers it, with
 * a link to the app list.
 */
public class HardwareVideoDecodingPrefController extends IntSettingPrefController {

    public HardwareVideoDecodingPrefController(Context ctx, String key) {
        super(ctx, key, HardwareVideoDecoding.SETTING);
    }

    @Override
    public int getAvailabilityStatus() {
        if (!HardwareVideoDecoding.isSupported(mContext)) {
            return UNSUPPORTED_ON_DEVICE;
        }
        return super.getAvailabilityStatus();
    }

    @Override
    protected void getEntries(Entries entries) {
        if (HardwareVideoDecoding.offersProtectedVideo(mContext)) {
            entries.add(R.string.tally_hw_video_decoding_protected_title,
                    R.string.tally_hw_video_decoding_protected_summary,
                    HardwareVideoDecoding.PROTECTED_VIDEO);
        } else {
            entries.add(getText(R.string.tally_hw_video_decoding_protected_title),
                    getText(R.string.screensaver_unavailable_due_to_mode),
                    HardwareVideoDecoding.PROTECTED_VIDEO, false);
        }
        entries.add(R.string.tally_hw_video_decoding_all_title,
                R.string.tally_hw_video_decoding_all_summary,
                HardwareVideoDecoding.ALL_VIDEO);
        if (HardwareVideoDecoding.offersSelectedApps(mContext)) {
            entries.add(R.string.tally_hw_video_decoding_selected_title,
                    R.string.tally_hw_video_decoding_selected_summary,
                    HardwareVideoDecoding.SELECTED_APPS);
        }
        entries.add(R.string.tally_hw_video_decoding_never_default_title,
                HardwareVideoDecoding.offersProtectedVideo(mContext)
                        ? R.string.tally_hw_video_decoding_never_summary
                        : R.string.tally_hw_video_decoding_never_summary_without_protected,
                HardwareVideoDecoding.NEVER);
    }

    @Override
    public void updateState(Preference preference) {
        super.updateState(preference);
        // The entry names the choice. Say so while the running boot still has another state.
        CharSequence choice = preference.getSummary();
        if (choice != null && HardwareVideoDecoding.isRestartPending(mContext)) {
            preference.setSummary(mContext.getString(
                    R.string.tally_hw_video_decoding_summary_after_restart, choice));
        }
    }

    @Override
    protected boolean setValue(int val) {
        RadioButtonPickerFragment2 page = fragment;
        if (val == HardwareVideoDecoding.PROTECTED_VIDEO) {
            // Hardware-backed Widevine keeps writing to the phone's secure storage. So this never
            // stores the choice: the page stays at the present one until the user has confirmed
            // the dialog, which stores the new one.
            if (page != null) {
                if (RemoteKeyProvisioningSettings.needsNames(mContext)) {
                    // Without the device's names Widevine gets no certificate.
                    RemoteProvisioningSetup.check(whyNot -> askForProtectedVideo(page, whyNot));
                } else {
                    askForProtectedVideo(page, 0);
                }
            }
            return false;
        }
        boolean stored = super.setValue(val);
        if (stored && page != null) {
            onStored(page);
        }
        return stored;
    }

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
        if (HardwareVideoDecoding.offersProtectedVideo(mContext)) {
            footer = TextUtils.concat(footer, "\n\n",
                    getText(R.string.tally_hw_video_decoding_footer_protected));
        }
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
        addFooterPreference(screen, footer, null, null);
    }
}
