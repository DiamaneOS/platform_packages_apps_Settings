package com.android.settings.fuelgauge;

import android.content.Context;
import android.ext.power.BatteryChargeLimit;
import android.ext.settings.BoolSetting;
import android.icu.text.NumberFormat;
import android.os.RemoteException;
import android.util.Log;

import androidx.preference.PreferenceScreen;

import com.android.settings.R;
import com.android.settings.ext.BoolSettingFragment;
import com.android.settings.widget.SeekBarPreference;
import com.android.settingslib.widget.FooterPreference;
import com.google.android.settings.fuelgauge.GoogleBattery;

import vendor.google.google_battery.IGoogleBattery;

public class BatteryChargingOptimizationFragment extends BoolSettingFragment {
    private static final String TAG = "BatteryChargingOptimizationFragment";

    private static final int MIN_CHARGE_LIMIT = 60;
    private static final int MAX_CHARGE_LIMIT = 90;
    private static final String KEY_CHARGE_LIMIT_SLIDER = "battery_charge_limit_slider";

    private SeekBarPreference slider;

    @Override
    protected boolean interceptMainSwitchChange(boolean newValue) {
        if (BatteryChargeLimit.isHealthHalLimit(requireContext())) {
            // BatteryService passes the setting to the health HAL.
            return false;
        }
        int policy = newValue ?
                IGoogleBattery.BatteryChargingPolicy.LONGLIFE :
                IGoogleBattery.BatteryChargingPolicy.DEFAULT;

        // block setting update if policy update fails
        return !setChargingPolicy(policy);
    }

    static boolean setChargingPolicy(int policy) {
        IGoogleBattery service = GoogleBattery.getService();
        if (service == null) {
            return false;
        }
        try {
            service.setChargingPolicy(policy);
            Log.d(TAG, "setChargingPolicy to " + policy);
            return true;
        } catch (RemoteException e) {
            Log.e(TAG, "", e);
            return false;
        }
    }

    @Override
    protected BoolSetting getSetting() {
        return BatteryChargeLimit.getSetting();
    }

    @Override
    protected CharSequence getTitle() {
        return getText(R.string.charging_optimization_title);
    }

    @Override
    protected CharSequence getMainSwitchTitle() {
        return requireContext().getString(
                R.string.charging_optimization_entry_summary_charge_limit,
                NumberFormat.getPercentInstance().format(
                        BatteryChargeLimit.getChargeLevel(requireContext()) / 100f));
    }

    @Override
    protected void onMainSwitchChanged(boolean state) {
        slider.setVisible(state);
        footer.setVisible(getSetting().get(requireContext()));
    }

    private FooterPreference footer;

    @Override
    public void accept(BoolSetting setting) {
        super.accept(setting);
        if (slider != null) {
            slider.setVisible(getSetting().get(requireContext()));
        }
    }

    @Override
    protected FooterPreference makeFooterPref(FooterPreference.Builder builder) {
        String text = requireContext().getString(
                R.string.charging_optimization_footer_message_charging_limit,
                NumberFormat.getPercentInstance().format(
                        BatteryChargeLimit.getChargeLevel(requireContext()) / 100f),
                NumberFormat.getPercentInstance().format(1f));

        builder.setTitle(text);

        FooterPreference pref = builder.build();
        pref.setVisible(getSetting().get(requireContext()));
        this.footer = pref;
        return pref;
    }

    @Override
    protected void addExtraPrefs(PreferenceScreen screen) {
        Context ctx = requireContext();

        slider = new SeekBarPreference(ctx);
        slider.setLayoutResource(R.layout.preference_widget_seekbar_settings);
        slider.setIconSpaceReserved(false);
        slider.setKey(KEY_CHARGE_LIMIT_SLIDER);
        slider.setMin(MIN_CHARGE_LIMIT);
        slider.setMax(MAX_CHARGE_LIMIT);
        slider.setContinuousUpdates(true);
        slider.setHapticFeedbackMode(SeekBarPreference.HAPTIC_FEEDBACK_MODE_ON_TICKS);
        slider.setOnPreferenceChangeListener((preference, newValue) -> {
            int level = (int) newValue;
            updateSliderTitle(slider, level);
            // Persist to Settings.Global so the value survives closing Settings and is readable
            // from anywhere in the OS via BatteryChargeLimit#getChargeLevel.
            BatteryChargeLimit.setChargeLevel(ctx, level);
            return true;
        });

        screen.addPreference(slider);

        // Restore the user's charge limit instead of always using the built-in limit, so the
        // value persists after closing Settings and is accessible OS-wide.
        int chargeLevel = BatteryChargeLimit.getChargeLevel(ctx);
        slider.setProgress(chargeLevel);
        updateSliderTitle(slider, slider.getProgress());

        slider.setVisible(getSetting().get(ctx));
    }

    private void updateSliderTitle(SeekBarPreference slider, int percent) {
        slider.setTitle(requireContext().getString(
                R.string.charging_optimization_charge_limit_slider_title,
                NumberFormat.getPercentInstance().format(percent / 100f)));
    }
}
