package com.astg.next.ai;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * On-device video understanding from a transcript: summary, chapters, search inside the
 * video, notes and quiz. It uses statistics (TF-IDF, BM25), not a cloud model. Pure Java.
 */
public final class VideoBrain {
    /** A moment of the video with its text. */
    public static final class Passage {
        public final long startMs;
        public final String text;
        public final double score;

        Passage(final long startMs, final String text, final double score) {
            this.startMs = startMs;
            this.text = text;
            this.score = score;
        }
    }

    /** A section of the video. */
    public static final class Chapter {
        public final long startMs;
        public final String title;
        public final String firstLine;
        public final List<Passage> points;

        Chapter(final long startMs, final String title, final String firstLine,
                final List<Passage> points) {
            this.startMs = startMs;
            this.title = title;
            this.firstLine = firstLine;
            this.points = points;
        }
    }

    /** A multiple choice question made from the video. */
    public static final class Quiz {
        public final String question;
        public final List<String> options;
        public final int answerIndex;
        public final long startMs;

        Quiz(final String question, final List<String> options, final int answerIndex,
             final long startMs) {
            this.question = question;
            this.options = options;
            this.answerIndex = answerIndex;
            this.startMs = startMs;
        }
    }

    private static final class Seg {
        long startMs;
        long endMs;
        String text;
        List<TextTools.Token> tokens;
        Map<String, Integer> tf = new HashMap<>();
        double score;
    }

    private final List<Seg> segs = new ArrayList<>();
    private final Map<String, Double> idf = new HashMap<>();
    private final Map<String, String> display = new HashMap<>();
    private final long durationMs;
    private final String lang;
    private double avgLen;

    public VideoBrain(final List<Cue> cues) {
        buildSegments(cues);
        long end = 0;
        for (final Seg s : segs) {
            end = Math.max(end, s.endMs);
        }
        durationMs = end;
        final StringBuilder sample = new StringBuilder();
        for (int i = 0; i < Math.min(segs.size(), 20); i++) {
            sample.append(segs.get(i).text).append(' ');
        }
        lang = TextTools.language(sample.toString());
        buildIndex();
    }

    public boolean isEmpty() {
        return segs.isEmpty();
    }

    public long durationMs() {
        return durationMs;
    }

    public String language() {
        return lang;
    }

    // ---------- building ----------

    private void buildSegments(final List<Cue> cues) {
        Seg cur = null;
        int words = 0;
        for (final Cue c : cues) {
            final boolean gap = cur != null && c.startMs - cur.endMs > 2500;
            final boolean tooLong = cur != null && c.endMs - cur.startMs > 12000;
            if (cur != null && (gap || tooLong || words >= 14 || endsSentence(cur.text))) {
                finish(cur);
                cur = null;
            }
            if (cur == null) {
                cur = new Seg();
                cur.startMs = c.startMs;
                cur.text = "";
                words = 0;
            }
            cur.text = cur.text.isEmpty() ? c.text : cur.text + " " + c.text;
            cur.endMs = c.endMs;
            words = TextTools.tokenize(cur.text).size();
        }
        if (cur != null) {
            finish(cur);
        }
    }

    private static boolean endsSentence(final String text) {
        if (text.isEmpty()) {
            return false;
        }
        final char c = text.charAt(text.length() - 1);
        return c == '.' || c == '?' || c == '!' || c == '\u06D4' || c == '\u061F' || c == '\u0964';
    }

    private void finish(final Seg s) {
        s.tokens = TextTools.tokenize(s.text);
        segs.add(s);
    }

    private void buildIndex() {
        final Map<String, Integer> df = new HashMap<>();
        double totalLen = 0;
        for (final Seg s : segs) {
            final Set<String> seen = new HashSet<>();
            for (final TextTools.Token t : s.tokens) {
                if (!TextTools.isContent(t)) {
                    continue;
                }
                s.tf.merge(t.norm, 1, Integer::sum);
                display.putIfAbsent(t.norm, t.raw.toLowerCase());
                if (seen.add(t.norm)) {
                    df.merge(t.norm, 1, Integer::sum);
                }
            }
            totalLen += s.tokens.size();
        }
        final int n = Math.max(1, segs.size());
        avgLen = totalLen / n;
        for (final Map.Entry<String, Integer> e : df.entrySet()) {
            idf.put(e.getKey(), Math.log(1 + (n - e.getValue() + 0.5) / (e.getValue() + 0.5)));
        }
        for (final Seg s : segs) {
            double sum = 0;
            for (final Map.Entry<String, Integer> e : s.tf.entrySet()) {
                sum += idf.getOrDefault(e.getKey(), 0.0) * (1 + Math.log(e.getValue()));
            }
            s.score = sum / Math.sqrt(Math.max(6, s.tokens.size()));
        }
    }

    // ---------- keywords ----------

    public List<String> keywords(final int k) {
        final Map<String, Double> weight = new HashMap<>();
        for (final Seg s : segs) {
            for (final Map.Entry<String, Integer> e : s.tf.entrySet()) {
                // frequent words matter too: a topic word is in many sentences (low idf)
                weight.merge(e.getKey(), e.getValue() * (0.7 + idf.getOrDefault(e.getKey(), 0.0)),
                        Double::sum);
            }
        }
        final List<Map.Entry<String, Double>> list = new ArrayList<>(weight.entrySet());
        Collections.sort(list, new Comparator<Map.Entry<String, Double>>() {
            @Override
            public int compare(final Map.Entry<String, Double> a, final Map.Entry<String, Double> b) {
                return Double.compare(b.getValue(), a.getValue());
            }
        });
        final List<String> out = new ArrayList<>();
        for (final Map.Entry<String, Double> e : list) {
            if (out.size() >= k) {
                break;
            }
            out.add(display.get(e.getKey()));
        }
        return out;
    }

    // ---------- summary ----------

    /** The most important moments, one per part of the video, in time order. */
    public List<Passage> summary(final int n) {
        final List<Passage> out = new ArrayList<>();
        if (segs.isEmpty() || n <= 0) {
            return out;
        }
        final long span = Math.max(1, durationMs);
        final Seg[] best = new Seg[n];
        for (final Seg s : segs) {
            if (s.tokens.size() < 5) {
                continue;
            }
            final int bucket = (int) Math.min(n - 1, s.startMs * n / span);
            if (best[bucket] == null || s.score > best[bucket].score) {
                best[bucket] = s;
            }
        }
        for (final Seg s : best) {
            if (s != null) {
                out.add(new Passage(s.startMs, shorten(s.text, 220), s.score));
            }
        }
        return out;
    }

    // ---------- chapters ----------

    public List<Chapter> chapters(final int maxChapters) {
        final List<Chapter> out = new ArrayList<>();
        if (segs.isEmpty()) {
            return out;
        }
        final int count = segs.size();
        // blocks of consecutive segments
        final List<int[]> blocks = new ArrayList<>();
        int from = 0;
        for (int i = 1; i <= count; i++) {
            if (i == count || segs.get(i - 1).endMs - segs.get(from).startMs >= 20000
                    && i - from >= 3) {
                blocks.add(new int[]{from, i});
                from = i;
            }
        }
        final long minLen = Math.max(40_000, durationMs / Math.max(3, maxChapters * 2));
        final int target = durationMs < 100_000 ? 1 : (int) Math.max(2, Math.min(maxChapters,
                Math.round(durationMs / 90_000.0)));
        final List<Integer> boundaries = new ArrayList<>(); // block index where a chapter starts
        if (blocks.size() > 2 && target > 1) {
            final List<double[]> sims = new ArrayList<>();
            for (int b = 0; b + 1 < blocks.size(); b++) {
                sims.add(new double[]{b + 1, cosine(blockVector(blocks.get(b)),
                        blockVector(blocks.get(b + 1)))});
            }
            Collections.sort(sims, new Comparator<double[]>() {
                @Override
                public int compare(final double[] a, final double[] b) {
                    return Double.compare(a[1], b[1]);
                }
            });
            for (final double[] cand : sims) {
                if (boundaries.size() >= target - 1) {
                    break;
                }
                final int blockIndex = (int) cand[0];
                final long at = segs.get(blocks.get(blockIndex)[0]).startMs;
                boolean ok = at - segs.get(0).startMs >= minLen && durationMs - at >= minLen;
                for (final int other : boundaries) {
                    if (Math.abs(segs.get(blocks.get(other)[0]).startMs - at) < minLen) {
                        ok = false;
                    }
                }
                if (ok) {
                    boundaries.add(blockIndex);
                }
            }
        }
        Collections.sort(boundaries);
        int segStart = 0;
        for (int i = 0; i <= boundaries.size(); i++) {
            final int segEnd = i < boundaries.size() ? blocks.get(boundaries.get(i))[0] : count;
            if (segEnd > segStart) {
                out.add(makeChapter(segStart, segEnd));
            }
            segStart = segEnd;
        }
        return out;
    }

    private Chapter makeChapter(final int from, final int to) {
        final Map<String, Double> weight = new HashMap<>();
        for (int i = from; i < to; i++) {
            for (final Map.Entry<String, Integer> e : segs.get(i).tf.entrySet()) {
                weight.merge(e.getKey(), e.getValue() * idf.getOrDefault(e.getKey(), 0.0), Double::sum);
            }
        }
        final List<Map.Entry<String, Double>> list = new ArrayList<>(weight.entrySet());
        Collections.sort(list, new Comparator<Map.Entry<String, Double>>() {
            @Override
            public int compare(final Map.Entry<String, Double> a, final Map.Entry<String, Double> b) {
                return Double.compare(b.getValue(), a.getValue());
            }
        });
        final StringBuilder title = new StringBuilder();
        for (int i = 0; i < Math.min(3, list.size()); i++) {
            if (i > 0) {
                title.append(", ");
            }
            title.append(display.get(list.get(i).getKey()));
        }
        if (title.length() > 0) {
            title.setCharAt(0, Character.toUpperCase(title.charAt(0)));
        } else {
            title.append("Part");
        }
        // two best sentences of the chapter
        final List<Seg> part = new ArrayList<>(segs.subList(from, to));
        final List<Seg> ranked = new ArrayList<>(part);
        Collections.sort(ranked, new Comparator<Seg>() {
            @Override
            public int compare(final Seg a, final Seg b) {
                return Double.compare(b.score, a.score);
            }
        });
        final List<Seg> chosen = new ArrayList<>();
        for (final Seg s : ranked) {
            if (chosen.size() >= 2) {
                break;
            }
            if (s.tokens.size() >= 5) {
                chosen.add(s);
            }
        }
        Collections.sort(chosen, new Comparator<Seg>() {
            @Override
            public int compare(final Seg a, final Seg b) {
                return Long.compare(a.startMs, b.startMs);
            }
        });
        final List<Passage> points = new ArrayList<>();
        for (final Seg s : chosen) {
            points.add(new Passage(s.startMs, shorten(s.text, 200), s.score));
        }
        return new Chapter(segs.get(from).startMs, title.toString(),
                shorten(segs.get(from).text, 110), points);
    }

    private Map<String, Double> blockVector(final int[] block) {
        final Map<String, Double> v = new HashMap<>();
        for (int i = block[0]; i < block[1]; i++) {
            for (final Map.Entry<String, Integer> e : segs.get(i).tf.entrySet()) {
                v.merge(e.getKey(), e.getValue() * idf.getOrDefault(e.getKey(), 0.0), Double::sum);
            }
        }
        return v;
    }

    private static double cosine(final Map<String, Double> a, final Map<String, Double> b) {
        double dot = 0;
        double na = 0;
        double nb = 0;
        for (final Map.Entry<String, Double> e : a.entrySet()) {
            na += e.getValue() * e.getValue();
            final Double o = b.get(e.getKey());
            if (o != null) {
                dot += e.getValue() * o;
            }
        }
        for (final double x : b.values()) {
            nb += x * x;
        }
        return na == 0 || nb == 0 ? 0 : dot / Math.sqrt(na * nb);
    }

    // ---------- ask the video ----------

    /** The moments of the video that match the question best (BM25). */
    public List<Passage> ask(final String question, final int k) {
        final List<Passage> out = new ArrayList<>();
        if (segs.isEmpty()) {
            return out;
        }
        final List<String> query = new ArrayList<>();
        final List<String> all = new ArrayList<>();
        for (final TextTools.Token t : TextTools.tokenize(question)) {
            all.add(t.norm);
            if (TextTools.isContent(t)) {
                query.add(t.norm);
            }
        }
        final List<String> terms = query.isEmpty() ? all : query;
        if (terms.isEmpty()) {
            return out;
        }
        final double k1 = 1.5;
        final double b = 0.75;
        final List<Passage> scored = new ArrayList<>();
        for (int i = 0; i < segs.size(); i++) {
            final int last = Math.min(segs.size(), i + 3);
            final Map<String, Integer> tf = new HashMap<>();
            double len = 0;
            final StringBuilder text = new StringBuilder();
            for (int j = i; j < last; j++) {
                for (final TextTools.Token t : segs.get(j).tokens) {
                    tf.merge(t.norm, 1, Integer::sum);
                }
                len += segs.get(j).tokens.size();
                text.append(segs.get(j).text).append(' ');
            }
            double score = 0;
            for (final String term : new LinkedHashSet<>(terms)) {
                final Integer f = tf.get(term);
                if (f == null) {
                    continue;
                }
                final double termIdf = idf.getOrDefault(term, 0.5);
                score += termIdf * (f * (k1 + 1)) / (f + k1 * (1 - b + b * len / (avgLen * 3)));
            }
            if (score > 0) {
                scored.add(new Passage(segs.get(i).startMs, shorten(text.toString().trim(), 240), score));
            }
        }
        Collections.sort(scored, new Comparator<Passage>() {
            @Override
            public int compare(final Passage a, final Passage c) {
                return Double.compare(c.score, a.score);
            }
        });
        for (final Passage p : scored) {
            if (out.size() >= k) {
                break;
            }
            boolean near = false;
            for (final Passage o : out) {
                if (Math.abs(o.startMs - p.startMs) < 25_000) {
                    near = true;
                }
            }
            if (!near) {
                out.add(p);
            }
        }
        return out;
    }

    // ---------- quiz ----------

    /** Fill-in-the-blank multiple choice questions from the important sentences. */
    public List<Quiz> quiz(final int n) {
        final List<Quiz> out = new ArrayList<>();
        final List<Seg> candidates = new ArrayList<>();
        for (final Seg s : segs) {
            if (s.tokens.size() >= 7 && s.tokens.size() <= 28) {
                candidates.add(s);
            }
        }
        if (candidates.isEmpty() || n <= 0) {
            return out;
        }
        final List<Seg> ranked = new ArrayList<>(candidates);
        Collections.sort(ranked, new Comparator<Seg>() {
            @Override
            public int compare(final Seg a, final Seg b) {
                return Double.compare(b.score, a.score);
            }
        });
        final List<Seg> top = new ArrayList<>(ranked.subList(0, Math.min(ranked.size(), n * 3)));
        Collections.sort(top, new Comparator<Seg>() {
            @Override
            public int compare(final Seg a, final Seg b) {
                return Long.compare(a.startMs, b.startMs);
            }
        });
        final List<String> pool = keywords(40);
        for (int i = 0; i < top.size() && out.size() < n; i++) {
            final Seg s = top.get(i * top.size() / Math.max(1, Math.min(top.size(), top.size())));
            final Quiz q = makeQuiz(s, pool);
            if (q != null) {
                boolean dup = false;
                for (final Quiz o : out) {
                    if (o.startMs == q.startMs) {
                        dup = true;
                    }
                }
                if (!dup) {
                    out.add(q);
                }
            }
        }
        return out;
    }

    private Quiz makeQuiz(final Seg s, final List<String> pool) {
        TextTools.Token answer = null;
        double bestWeight = 0;
        for (final TextTools.Token t : s.tokens) {
            if (!TextTools.isContent(t) || t.raw.length() < 4) {
                continue;
            }
            final double w = idf.getOrDefault(t.norm, 0.0) * Math.min(10, t.raw.length());
            if (w > bestWeight) {
                bestWeight = w;
                answer = t;
            }
        }
        if (answer == null) {
            return null;
        }
        final String answerText = answer.raw;
        final String question = s.text.substring(0, answer.start) + "_____"
                + s.text.substring(answer.end);
        final List<String> distractors = new ArrayList<>();
        for (final String candidate : pool) {
            if (candidate == null || candidate.equalsIgnoreCase(answerText)) {
                continue;
            }
            if (TextTools.stem(TextTools.normalize(candidate)).equals(answer.norm)) {
                continue;
            }
            if (s.text.toLowerCase().contains(candidate.toLowerCase())) {
                continue;
            }
            distractors.add(candidate);
        }
        if (distractors.size() < 3) {
            return null;
        }
        final Random random = new Random(s.text.hashCode());
        Collections.shuffle(distractors, random);
        final List<String> options = new ArrayList<>(distractors.subList(0, 3));
        final int position = random.nextInt(4);
        options.add(position, answerText);
        return new Quiz(question, options, position, s.startMs);
    }

    private static String shorten(final String text, final int max) {
        if (text.length() <= max) {
            return text;
        }
        final int cut = text.lastIndexOf(' ', max);
        return text.substring(0, cut > max / 2 ? cut : max) + "\u2026";
    }
}
