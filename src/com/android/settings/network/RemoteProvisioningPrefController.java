/*
 * Copyright (C) 2022 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.settings.network;

import android.content.Context;
import android.ext.settings.RemoteKeyProvisioningSettings;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.lifecycle.LifecycleOwner;
import androidx.preference.PreferenceScreen;

import com.android.settings.R;
import com.android.settings.ext.IntSettingPrefController;
import com.android.settings.ext.RadioButtonPickerFragment2;

public class RemoteProvisioningPrefController extends IntSettingPrefController {

    public RemoteProvisioningPrefController(Context ctx, String key) {
        super(ctx, key, RemoteKeyProvisioningSettings.SERVER_SETTING);
    }

    @Override
    public int getAvailabilityStatus() {
        if (!mContext.getResources().getBoolean(R.bool.config_remote_key_provisioning_choice)) {
            return UNSUPPORTED_ON_DEVICE;
        }
        return super.getAvailabilityStatus();
    }

    @Override
    public void onResume(@NonNull LifecycleOwner owner) {
        super.onResume(owner);
        if (fragment != null) {
            // The page is open, so the notification has nothing left to say.
            RemoteProvisioningNotice.settle(mContext);
        }
    }

    @Override
    public void addPrefsAfterList(RadioButtonPickerFragment2 fragment, PreferenceScreen screen) {
        CharSequence footer = getText(R.string.tally_remote_provisioning_footer);
        if (RemoteKeyProvisioningSettings.needsNames(mContext)) {
            footer = TextUtils.concat(footer, "\n\n",
                    getText(R.string.tally_remote_provisioning_footer_names));
        }
        addFooterPreference(screen, footer, null, null);
    }

    @Override
    protected void getEntries(Entries entries) {
        entries.add(R.string.remote_provisioning_enabled_grapheneos_proxy, RemoteKeyProvisioningSettings.GRAPHENEOS_PROXY);
        entries.add(R.string.remote_provisioning_enabled_google_server, RemoteKeyProvisioningSettings.STANDARD_SERVER);
        if (RemoteKeyProvisioningSettings.needsNames(mContext)) {
            entries.add(R.string.remote_provisioning_disabled, RemoteKeyProvisioningSettings.OFF);
        }
    }

    @Override
    protected void onCurrentValueChosen(int val) {
        if (val == RemoteKeyProvisioningSettings.OFF) {
            RemoteProvisioningSetup.keepOff(mContext);
        }
    }

    @Override
    protected boolean setValue(int val) {
        if (!RemoteKeyProvisioningSettings.needsNames(mContext)
                || getCurrentValue() != RemoteKeyProvisioningSettings.OFF
                || val == RemoteKeyProvisioningSettings.OFF) {
            return super.setValue(val);
        }
        // Turning it on: the page stays at Off until certificate requests work.
        if (fragment != null) {
            RemoteProvisioningSetup.start(fragment.requireActivity(),
                    fragment.getChildFragmentManager(), val, on -> {});
        }
        return false;
    }
}
