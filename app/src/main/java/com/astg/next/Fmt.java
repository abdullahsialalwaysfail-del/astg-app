package com.astg.next;

import java.util.Locale;

/** Small text formatting helpers. */
public final class Fmt {
    private Fmt() { }

    public static String count(final long count) {
        if (count >= 1_000_000_000L) {
            return String.format(Locale.US, "%.1fB", count / 1_000_000_000.0);
        } else if (count >= 1_000_000L) {
            return String.format(Locale.US, "%.1fM", count / 1_000_000.0);
        } else if (count >= 1_000L) {
            return String.format(Locale.US, "%.1fK", count / 1_000.0);
        }
        return String.valueOf(count);
    }

    public static String bytes(final long value) {
        if (value >= 1024L * 1024 * 1024) {
            return String.format(Locale.US, "%.2f GB", value / (1024.0 * 1024 * 1024));
        } else if (value >= 1024L * 1024) {
            return String.format(Locale.US, "%.1f MB", value / (1024.0 * 1024));
        } else if (value >= 1024L) {
            return String.format(Locale.US, "%.0f KB", value / 1024.0);
        }
        return value + " B";
    }

    public static String duration(final long seconds) {
        final long h = seconds / 3600;
        final long m = (seconds % 3600) / 60;
        final long s = seconds % 60;
        if (h > 0) {
            return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        }
        return String.format(Locale.US, "%d:%02d", m, s);
    }
}
