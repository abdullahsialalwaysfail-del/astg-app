package com.astg.next.ai;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads subtitle files (WebVTT, SRT, TTML, YouTube xml) into timed lines. Pure Java. */
public final class TranscriptParser {
    private static final Pattern TIME_LINE = Pattern.compile(
            "((?:\\d+:)?\\d{1,2}:\\d{2}[.,]\\d{1,3})\\s*-->\\s*((?:\\d+:)?\\d{1,2}:\\d{2}[.,]\\d{1,3})");
    private static final Pattern P_TAG = Pattern.compile("<p\\b([^>]*)>(.*?)</p>",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern TEXT_TAG = Pattern.compile("<text\\b([^>]*)>(.*?)</text>",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    private TranscriptParser() { }

    public static List<Cue> parse(final String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return new ArrayList<>();
        }
        final String lower = raw.length() > 600 ? raw.substring(0, 600).toLowerCase() : raw.toLowerCase();
        final List<Cue> cues;
        if (raw.trim().startsWith("{") && raw.contains("\"events\"")) {
            cues = parseJson3(raw);
        } else if (lower.contains("<tt") || lower.contains("<transcript") || lower.contains("<timedtext")
                || (lower.contains("<p ") && !lower.contains("-->"))
                || lower.contains("<text ")) {
            cues = parseXml(raw);
        } else {
            cues = parseVtt(raw);
        }
        return clean(cues);
    }

    // ---------- WebVTT / SRT ----------

    private static List<Cue> parseVtt(final String raw) {
        final List<Cue> out = new ArrayList<>();
        final String[] blocks = raw.replace("\r\n", "\n").replace('\r', '\n').split("\n\\s*\n");
        for (final String block : blocks) {
            final String[] lines = block.split("\n");
            int timeIndex = -1;
            Matcher m = null;
            for (int i = 0; i < lines.length; i++) {
                final Matcher candidate = TIME_LINE.matcher(lines[i]);
                if (candidate.find()) {
                    timeIndex = i;
                    m = candidate;
                    break;
                }
            }
            if (m == null) {
                continue;
            }
            final long start = clockToMs(m.group(1));
            final long end = clockToMs(m.group(2));
            final StringBuilder text = new StringBuilder();
            for (int i = timeIndex + 1; i < lines.length; i++) {
                text.append(lines[i]).append(' ');
            }
            addCue(out, start, end, text.toString());
        }
        return out;
    }

    // ---------- XML (TTML, YouTube srv1 / srv3) ----------

    private static List<Cue> parseXml(final String raw) {
        final List<Cue> out = new ArrayList<>();
        Matcher m = P_TAG.matcher(raw);
        while (m.find()) {
            final String attrs = m.group(1);
            long start;
            long end;
            final String t = attr(attrs, "t");
            final String d = attr(attrs, "d");
            if (t != null && d != null) {
                start = parseLongSafe(t);
                end = start + parseLongSafe(d);
            } else {
                final String begin = attr(attrs, "begin");
                final String endAttr = attr(attrs, "end");
                final String dur = attr(attrs, "dur");
                if (begin == null) {
                    continue;
                }
                start = clockToMs(begin);
                end = endAttr != null ? clockToMs(endAttr)
                        : dur != null ? start + clockToMs(dur) : start + 3000;
            }
            addCue(out, start, end, m.group(2));
        }
        if (out.isEmpty()) {
            m = TEXT_TAG.matcher(raw);
            while (m.find()) {
                final String attrs = m.group(1);
                final String s = attr(attrs, "start");
                if (s == null) {
                    continue;
                }
                final long start = (long) (parseDouble(s) * 1000);
                final String dur = attr(attrs, "dur");
                final long end = dur != null ? start + (long) (parseDouble(dur) * 1000) : start + 3000;
                addCue(out, start, end, m.group(2));
            }
        }
        return out;
    }

    // ---------- YouTube json3 ----------

    private static List<Cue> parseJson3(final String raw) {
        final List<Cue> out = new ArrayList<>();
        final Matcher ev = Pattern.compile("\"tStartMs\"\\s*:\\s*(\\d+)(.*?)(?=\"tStartMs\"|$)",
                Pattern.DOTALL).matcher(raw);
        final Pattern dur = Pattern.compile("\"dDurationMs\"\\s*:\\s*(\\d+)");
        final Pattern utf = Pattern.compile("\"utf8\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
        while (ev.find()) {
            final long start = parseLongSafe(ev.group(1));
            final String rest = ev.group(2);
            final Matcher d = dur.matcher(rest);
            final long length = d.find() ? parseLongSafe(d.group(1)) : 2000;
            final Matcher u = utf.matcher(rest);
            final StringBuilder text = new StringBuilder();
            while (u.find()) {
                text.append(unescapeJson(u.group(1)));
            }
            addCue(out, start, start + length, text.toString());
        }
        return out;
    }

    private static String unescapeJson(final String s) {
        final StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            final char c = s.charAt(i);
            if (c != '\\' || i + 1 >= s.length()) {
                sb.append(c);
                continue;
            }
            final char n = s.charAt(++i);
            switch (n) {
                case 'n':
                case 't':
                case 'r':
                    sb.append(' ');
                    break;
                case 'u':
                    if (i + 4 < s.length()) {
                        try {
                            sb.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                            i += 4;
                        } catch (final NumberFormatException e) {
                            sb.append('u');
                        }
                    }
                    break;
                default:
                    sb.append(n);
            }
        }
        return sb.toString();
    }

    private static String attr(final String attrs, final String name) {
        final Matcher m = Pattern.compile("(?:^|\\s)" + name + "=\"([^\"]*)\"").matcher(attrs);
        return m.find() ? m.group(1) : null;
    }

    // ---------- helpers ----------

    private static void addCue(final List<Cue> out, final long start, final long end,
                               final String rawText) {
        final String text = cleanText(rawText);
        if (!text.isEmpty()) {
            out.add(new Cue(start, Math.max(end, start + 500), text));
        }
    }

    static String cleanText(final String raw) {
        String s = raw.replaceAll("(?i)<br\\s*/?>", " ");
        s = s.replaceAll("<[^>]*>", "");
        s = unescape(unescape(s));
        s = s.replaceAll("\\{[^}]*\\}", "");
        s = s.replaceAll("\\[(?:music|applause|laughter|\u0645\u0648\u0633\u06CC\u0642\u06CC)\\]", " ");
        return s.replaceAll("\\s+", " ").trim();
    }

    private static String unescape(final String s) {
        String r = s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&apos;", "'").replace("&nbsp;", " ");
        final Matcher dec = Pattern.compile("&#(\\d+);").matcher(r);
        final StringBuffer sb = new StringBuffer();
        while (dec.find()) {
            dec.appendReplacement(sb, Matcher.quoteReplacement(
                    new String(Character.toChars(Integer.parseInt(dec.group(1))))));
        }
        dec.appendTail(sb);
        r = sb.toString();
        final Matcher hex = Pattern.compile("&#x([0-9a-fA-F]+);").matcher(r);
        final StringBuffer sb2 = new StringBuffer();
        while (hex.find()) {
            hex.appendReplacement(sb2, Matcher.quoteReplacement(
                    new String(Character.toChars(Integer.parseInt(hex.group(1), 16)))));
        }
        hex.appendTail(sb2);
        return sb2.toString();
    }

    /** "01:02:03.500", "02:03,500", "12.5s", "1500ms". */
    static long clockToMs(final String value) {
        final String v = value.trim();
        try {
            if (v.endsWith("ms")) {
                return Long.parseLong(v.substring(0, v.length() - 2));
            }
            if (v.endsWith("s")) {
                return (long) (Double.parseDouble(v.substring(0, v.length() - 1)) * 1000);
            }
            final String[] parts = v.replace(',', '.').split(":");
            double seconds = 0;
            for (final String part : parts) {
                seconds = seconds * 60 + Double.parseDouble(part);
            }
            return (long) Math.round(seconds * 1000);
        } catch (final NumberFormatException e) {
            return 0;
        }
    }

    private static long parseLongSafe(final String s) {
        try {
            return Long.parseLong(s.trim());
        } catch (final NumberFormatException e) {
            return 0;
        }
    }

    private static double parseDouble(final String s) {
        try {
            return Double.parseDouble(s.trim());
        } catch (final NumberFormatException e) {
            return 0;
        }
    }

    /** Sorts, removes repeated lines and merges rolling auto-captions. */
    private static List<Cue> clean(final List<Cue> in) {
        final List<Cue> sorted = new ArrayList<>(in);
        Collections.sort(sorted, new Comparator<Cue>() {
            @Override
            public int compare(final Cue a, final Cue b) {
                return Long.compare(a.startMs, b.startMs);
            }
        });
        final List<Cue> out = new ArrayList<>();
        for (final Cue c : sorted) {
            if (!out.isEmpty()) {
                final Cue prev = out.get(out.size() - 1);
                if (c.text.equals(prev.text) || prev.text.contains(c.text)) {
                    continue;
                }
                if (c.text.startsWith(prev.text)) {
                    out.set(out.size() - 1, new Cue(prev.startMs, c.endMs, c.text));
                    continue;
                }
            }
            out.add(c);
        }
        return out;
    }
}
