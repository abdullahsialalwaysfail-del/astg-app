package com.astg.next;

import android.content.Context;
import android.content.SharedPreferences;

/** The few options of the app, stored on the phone. */
public final class AstgSettings {
    private static final String PREFS = "astg_settings";

    private AstgSettings() { }

    private static SharedPreferences prefs(final Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean autoplay(final Context context) {
        return prefs(context).getBoolean("autoplay", true);
    }

    public static void setAutoplay(final Context context, final boolean value) {
        prefs(context).edit().putBoolean("autoplay", value).apply();
    }

    /** On mobile data, Auto quality stays at 480p or lower. */
    public static boolean dataSaver(final Context context) {
        return prefs(context).getBoolean("data_saver", true);
    }

    public static void setDataSaver(final Context context, final boolean value) {
        prefs(context).edit().putBoolean("data_saver", value).apply();
    }

    public static boolean autoPip(final Context context) {
        return prefs(context).getBoolean("auto_pip", true);
    }

    public static void setAutoPip(final Context context, final boolean value) {
        prefs(context).edit().putBoolean("auto_pip", value).apply();
    }

    /** Use the phone's wallpaper colours (Material You, Android 12+). Needs a restart. */
    public static boolean dynamicColors(final Context context) {
        return prefs(context).getBoolean("dynamic_colors", false);
    }

    public static void setDynamicColors(final Context context, final boolean value) {
        prefs(context).edit().putBoolean("dynamic_colors", value).apply();
    }

    /** "en", "ur" or "pa": the language of the AI assistant labels. */
    public static String aiLang(final Context context) {
        return prefs(context).getString("ai_lang", "en");
    }

    public static void setAiLang(final Context context, final String lang) {
        prefs(context).edit().putString("ai_lang", lang).apply();
    }

    /** -1 = Auto, otherwise a height like 360, 480, 720, 1080. */
    public static int defaultQuality(final Context context) {
        return prefs(context).getInt("default_quality", -1);
    }

    public static void setDefaultQuality(final Context context, final int height) {
        prefs(context).edit().putInt("default_quality", height).apply();
    }
}
