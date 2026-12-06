package com.astg.next;

import android.app.Application;

import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.localization.ContentCountry;
import org.schabi.newpipe.extractor.localization.Localization;

/** Starts the NewPipe engine once. */
public class AstgApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        if (AstgSettings.dynamicColors(this)) {
            com.google.android.material.color.DynamicColors.applyToActivitiesIfAvailable(this);
        }
        NewPipe.init(AstgDownloader.getInstance(), Localization.DEFAULT, ContentCountry.DEFAULT);
    }
}
