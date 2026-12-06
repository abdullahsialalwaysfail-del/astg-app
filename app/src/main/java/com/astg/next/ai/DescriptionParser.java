package com.astg.next.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fallback for videos without subtitles: builds timed text from the title and the
 * description (chapter lines like "1:30 Setup" become timed lines). Pure Java.
 */
public final class DescriptionParser {
    private static final Pattern STAMP = Pattern.compile(
            "^\\s*[\\[(]?((?:\\d{1,2}:)?\\d{1,2}:\\d{2})[\\])]?\\s*[-\u2013\u2014:.)]?\\s*(.+)$");

    private DescriptionParser() { }

    public static List<Cue> toCues(final String title, final String description) {
        final List<Cue> out = new ArrayList<>();
        long last = 0;
        if (title != null && !title.trim().isEmpty()) {
            out.add(new Cue(0, 3000, end(title.trim())));
        }
        if (description != null) {
            for (final String raw : description.replace("\r", "").split("\n")) {
                final String line = raw.trim();
                if (line.isEmpty()) {
                    continue;
                }
                final Matcher m = STAMP.matcher(line);
                if (m.matches()) {
                    last = stampToMs(m.group(1));
                    final String chapter = m.group(2).trim();
                    if (!chapter.isEmpty()) {
                        out.add(new Cue(last, last + 5000, end(chapter)));
                    }
                    continue;
                }
                final String lower = line.toLowerCase();
                if (line.length() < 25 || lower.contains("http") || lower.contains("www.")
                        || line.startsWith("#") || line.startsWith("@")
                        || lower.contains("subscribe") || lower.contains("follow me")
                        || lower.contains("copyright") || lower.contains("business")) {
                    continue;
                }
                out.add(new Cue(last, last + 4000, end(line)));
            }
        }
        int chars = 0;
        for (final Cue c : out) {
            chars += c.text.length();
        }
        return chars < 60 ? new ArrayList<Cue>() : out;
    }

    private static String end(final String s) {
        final char c = s.charAt(s.length() - 1);
        return c == '.' || c == '?' || c == '!' || c == '\u06D4' || c == '\u061F' || c == '\u0964'
                ? s : s + ".";
    }

    private static long stampToMs(final String stamp) {
        final String[] parts = stamp.split(":");
        long seconds = 0;
        for (final String p : parts) {
            seconds = seconds * 60 + Long.parseLong(p);
        }
        return seconds * 1000;
    }
}
