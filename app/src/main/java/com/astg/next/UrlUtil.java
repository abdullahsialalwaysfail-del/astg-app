package com.astg.next;

import android.content.Intent;
import android.net.Uri;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns links that other apps send us (YouTube links) into a watch page url. */
public final class UrlUtil {
    private static final Pattern URL = Pattern.compile("(https?://\\S+)");

    private UrlUtil() { }

    /** The video url from a VIEW or SEND intent, or null if there is none. */
    public static String extract(final Intent intent) {
        if (intent == null) {
            return null;
        }
        String text = null;
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            text = intent.getStringExtra(Intent.EXTRA_TEXT);
        } else if (Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            text = intent.getData().toString();
        }
        if (text == null) {
            return null;
        }
        final Matcher matcher = URL.matcher(text);
        return normalize(matcher.find() ? matcher.group(1) : text);
    }

    public static String normalize(final String url) {
        try {
            final Uri uri = Uri.parse(url.trim());
            final String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
            final String path = uri.getPath() == null ? "" : uri.getPath();
            String id = null;
            if (host.equals("youtu.be")) {
                id = uri.getPathSegments().isEmpty() ? null : uri.getPathSegments().get(0);
            } else if (host.endsWith("youtube.com")) {
                if (path.startsWith("/watch")) {
                    id = uri.getQueryParameter("v");
                } else if (path.startsWith("/shorts/") || path.startsWith("/live/")
                        || path.startsWith("/embed/")) {
                    id = uri.getPathSegments().size() > 1 ? uri.getPathSegments().get(1) : null;
                }
            }
            return id == null || id.isEmpty() ? null : "https://www.youtube.com/watch?v=" + id;
        } catch (final RuntimeException e) {
            return null;
        }
    }
}
