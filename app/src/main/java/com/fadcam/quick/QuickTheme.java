package com.fadcam.quick;

import android.app.Activity;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;

/**
 * Applies the theme the user selected in settings to a Quick tools screen. The activities call
 * this before inflating so their cards, buttons and text resolve against the same palette as the
 * main app instead of the default manifest theme.
 */
public final class QuickTheme {
    private QuickTheme() {}

    public static void apply(Activity activity) {
        activity.setTheme(styleFor(SharedPreferencesManager.getInstance(activity).sharedPreferences
                .getString(Constants.PREF_APP_THEME, Constants.DEFAULT_APP_THEME)));
    }

    static int styleFor(String themeName) {
        if (themeName == null) return R.style.Theme_FadCam_Red;
        switch (themeName) {
            case "Faded Night":
            case "AMOLED":
            case "Amoled":
            case "amoled":
                return R.style.Theme_FadCam_Amoled;
            case "Midnight Dusk":
                return R.style.Theme_FadCam_MidnightDusk;
            case "Premium Gold":
                return R.style.Theme_FadCam_Gold;
            case "Silent Forest":
                return R.style.Theme_FadCam_SilentForest;
            case "Shadow Alloy":
                return R.style.Theme_FadCam_ShadowAlloy;
            case "Pookie Pink":
                return R.style.Theme_FadCam_PookiePink;
            case "Snow Veil":
                return R.style.Theme_FadCam_SnowVeil;
            case "Crimson Bloom":
            default:
                return R.style.Theme_FadCam_Red;
        }
    }
}
