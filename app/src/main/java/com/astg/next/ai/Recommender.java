package com.astg.next.ai;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Learns what the user likes from what is stored on the phone. No cloud. Pure Java. */
public final class Recommender {
    /** Interest profile. */
    public static final class Profile {
        final Map<String, Double> words = new HashMap<>();
        final Map<String, String> display = new HashMap<>();
        final Map<String, Double> channels = new HashMap<>();

        public boolean isEmpty() {
            return words.isEmpty() && channels.isEmpty();
        }
    }

    private Recommender() { }

    /** titles[i] has weight weights[i] (newer or saved videos get a bigger weight). */
    public static Profile build(final List<String> titles, final List<Double> weights,
                                final List<String> channels) {
        final Profile p = new Profile();
        for (int i = 0; i < titles.size(); i++) {
            final double w = weights.get(i);
            for (final TextTools.Token t : TextTools.tokenize(titles.get(i))) {
                if (TextTools.isContent(t)) {
                    p.words.merge(t.norm, w, Double::sum);
                    p.display.putIfAbsent(t.norm, t.raw.toLowerCase());
                }
            }
            if (i < channels.size() && channels.get(i) != null && !channels.get(i).isEmpty()) {
                p.channels.merge(TextTools.normalize(channels.get(i)), w, Double::sum);
            }
        }
        return p;
    }

    /** The words the user is most interested in. */
    public static List<String> topKeywords(final Profile p, final int k) {
        final List<Map.Entry<String, Double>> entries = new ArrayList<>(p.words.entrySet());
        Collections.sort(entries, new Comparator<Map.Entry<String, Double>>() {
            @Override
            public int compare(final Map.Entry<String, Double> a, final Map.Entry<String, Double> b) {
                return Double.compare(b.getValue(), a.getValue());
            }
        });
        final List<String> out = new ArrayList<>();
        for (final Map.Entry<String, Double> e : entries) {
            if (out.size() >= k) {
                break;
            }
            out.add(p.display.get(e.getKey()));
        }
        return out;
    }

    /** Higher = more likely to be liked. */
    public static double score(final Profile p, final String title, final String channel) {
        double s = 0;
        for (final TextTools.Token t : TextTools.tokenize(title)) {
            final Double w = p.words.get(t.norm);
            if (w != null && TextTools.isContent(t)) {
                s += Math.log(1 + w);
            }
        }
        if (channel != null) {
            final Double c = p.channels.get(TextTools.normalize(channel));
            if (c != null) {
                s += 1.5 * Math.log(1 + c);
            }
        }
        return s;
    }
}
