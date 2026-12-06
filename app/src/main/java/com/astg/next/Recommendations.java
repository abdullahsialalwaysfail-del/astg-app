package com.astg.next;

import android.content.Context;

import com.astg.next.ai.Recommender;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** "For you": videos picked from what you watched, saved and subscribed to. All local. */
public final class Recommendations {
    private Recommendations() { }

    public static List<VideoEntry> load(final Context context) throws Exception {
        final List<VideoEntry> history = Library.history(context);
        final List<VideoEntry> saved = Library.saved(context);

        final List<String> titles = new ArrayList<>();
        final List<Double> weights = new ArrayList<>();
        final List<String> channels = new ArrayList<>();
        for (int i = 0; i < Math.min(history.size(), 30); i++) {
            titles.add(history.get(i).title);
            weights.add(Math.max(0.2, 1.0 - i * 0.03));
            channels.add(history.get(i).uploader);
        }
        for (final VideoEntry e : saved) {
            titles.add(e.title);
            weights.add(2.0);
            channels.add(e.uploader);
        }
        for (final ChannelEntry c : Library.subs(context)) {
            titles.add("");
            weights.add(1.5);
            channels.add(c.name);
        }

        final Recommender.Profile profile = Recommender.build(titles, weights, channels);
        if (profile.isEmpty()) {
            // nothing to learn from yet: show what is trending
            return Engine.kioskPaged(Engine.kioskIds().get(0)).items;
        }

        final List<String> keywords = Recommender.topKeywords(profile, 3);
        final List<String> queries = new ArrayList<>();
        if (keywords.size() >= 2) {
            queries.add(keywords.get(0) + " " + keywords.get(1));
        }
        for (final String k : keywords) {
            if (queries.size() >= 3) {
                break;
            }
            queries.add(k);
        }

        final Set<String> watched = new HashSet<>();
        for (final VideoEntry e : history) {
            watched.add(e.url);
        }
        final Set<String> seen = new HashSet<>();
        final List<VideoEntry> pool = new ArrayList<>();
        Exception last = null;
        for (final String q : queries) {
            try {
                for (final VideoEntry e : Engine.searchPaged(q).items) {
                    if (!watched.contains(e.url) && seen.add(e.url)) {
                        pool.add(e);
                    }
                }
            } catch (final Exception e) {
                last = e;
            }
        }
        if (pool.isEmpty() && last != null) {
            throw last;
        }
        Collections.sort(pool, new Comparator<VideoEntry>() {
            @Override
            public int compare(final VideoEntry a, final VideoEntry b) {
                return Double.compare(Recommender.score(profile, b.title, b.uploader),
                        Recommender.score(profile, a.title, a.uploader));
            }
        });
        return pool.size() > 40 ? new ArrayList<>(pool.subList(0, 40)) : pool;
    }
}
