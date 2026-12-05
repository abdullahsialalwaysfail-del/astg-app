package com.astg.next.ai;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Understands what the user typed: a search, or a request about a video. */
public final class QueryParser {
    public static final String SUMMARY = "summary";
    public static final String CHAPTERS = "chapters";
    public static final String QUIZ = "quiz";
    public static final String NOTES = "notes";
    public static final String ASK = "ask";
    public static final String SEARCH = "search";

    /** Result of parsing. */
    public static final class Parsed {
        public final String intent;
        public final String keywords;
        public final String lang;

        Parsed(final String intent, final String keywords, final String lang) {
            this.intent = intent;
            this.keywords = keywords;
            this.lang = lang;
        }
    }

    private static final Set<String> SUMMARY_WORDS = set(
            "summary", "summarize", "summarise", "tldr", "khulasa", "khulasah", "mukhtasar",
            "\u062E\u0644\u0627\u0635\u06C1", "\u062E\u0644\u0627\u0635\u0647", "\u0645\u062E\u062A\u0635\u0631",
            "\u0A38\u0A3E\u0A30");
    private static final Set<String> CHAPTER_WORDS = set(
            "chapter", "chapters", "sections", "outline", "bab", "\u0686\u06CC\u067E\u0679\u0631",
            "\u0686\u06CC\u067E\u0679\u0631\u0632", "\u0A1A\u0A48\u0A2A\u0A1F\u0A30");
    private static final Set<String> QUIZ_WORDS = set(
            "quiz", "test", "mcq", "\u06A9\u0648\u0626\u0632", "\u0A15\u0A41\u0A07\u0A1C\u0A3C",
            "\u0A15\u0A41\u0A07\u0A1C");
    private static final Set<String> NOTES_WORDS = set(
            "notes", "note", "revise", "revision", "\u0646\u0648\u0679\u0633", "\u0A28\u0A4B\u0A1F\u0A38");
    private static final Set<String> QUESTION_WORDS = set(
            "what", "why", "how", "when", "who", "where", "which", "does", "did", "is", "are", "can",
            "kya", "kyun", "kyon", "kaise", "kese", "kab", "kaun", "kahan", "kitna", "kitne",
            "\u06A9\u06CC\u0627", "\u06A9\u06CC\u0648\u06BA", "\u06A9\u06CC\u0633\u06D2", "\u06A9\u0628",
            "\u06A9\u0648\u0646", "\u06A9\u06C1\u0627\u06BA", "\u06A9\u062A\u0646\u0627",
            "\u0A15\u0A40", "\u0A15\u0A3F\u0A09\u0A02", "\u0A15\u0A3F\u0A35\u0A47\u0A02", "\u0A15\u0A26\u0A4B\u0A02",
            "\u0A15\u0A3F\u0A71\u0A25\u0A47");
    private static final Set<String> FILLER = set(
            "find", "search", "show", "me", "videos", "video", "about", "please", "give", "get", "on", "for",
            "dikhao", "dikha", "mujhe", "ke", "bare", "baare", "mein", "ki", "ka", "ko", "do", "dhoondo",
            "dhundo", "talash", "chahiye", "batao", "bata",
            "\u0688\u06BE\u0648\u0646\u0688\u0648", "\u062F\u06A9\u06BE\u0627\u0624", "\u0645\u062C\u06BE\u06D2",
            "\u0648\u06CC\u0688\u06CC\u0648", "\u0648\u06CC\u0688\u06CC\u0648\u0632", "\u06A9\u06D2",
            "\u0628\u0627\u0631\u06D2", "\u0645\u06CC\u06BA",
            "\u0A32\u0A71\u0A2D\u0A4B", "\u0A26\u0A3F\u0A16\u0A3E\u0A13", "\u0A35\u0A40\u0A21\u0A40\u0A13",
            "\u0A2C\u0A3E\u0A30\u0A47");

    private QueryParser() { }

    private static Set<String> set(final String... items) {
        final Set<String> s = new HashSet<>();
        for (final String i : items) {
            s.add(TextTools.normalize(i));
        }
        return s;
    }

    public static Parsed parse(final String query) {
        final String q = query == null ? "" : query.trim();
        final List<TextTools.Token> tokens = TextTools.tokenize(q);
        final List<String> norms = new ArrayList<>();
        for (final TextTools.Token t : tokens) {
            norms.add(TextTools.normalize(t.raw));
        }
        final String lang = TextTools.language(q);

        if (any(norms, SUMMARY_WORDS)) {
            return new Parsed(SUMMARY, "", lang);
        }
        if (any(norms, CHAPTER_WORDS)) {
            return new Parsed(CHAPTERS, "", lang);
        }
        if (any(norms, QUIZ_WORDS)) {
            return new Parsed(QUIZ, "", lang);
        }
        if (any(norms, NOTES_WORDS)) {
            return new Parsed(NOTES, "", lang);
        }
        final boolean questionMark = q.endsWith("?") || q.endsWith("\u061F");
        final boolean questionWord = !norms.isEmpty() && (QUESTION_WORDS.contains(norms.get(0))
                || (norms.size() > 1 && QUESTION_WORDS.contains(norms.get(norms.size() - 1))));
        if (questionMark || questionWord) {
            return new Parsed(ASK, keywordsOf(tokens), lang);
        }
        return new Parsed(SEARCH, keywordsOf(tokens), lang);
    }

    private static boolean any(final List<String> norms, final Set<String> words) {
        for (final String n : norms) {
            if (words.contains(n)) {
                return true;
            }
        }
        return false;
    }

    private static String keywordsOf(final List<TextTools.Token> tokens) {
        final StringBuilder sb = new StringBuilder();
        for (final TextTools.Token t : tokens) {
            final String n = TextTools.normalize(t.raw);
            if (FILLER.contains(n) || QUESTION_WORDS.contains(n)) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(t.raw);
        }
        if (sb.length() == 0) {
            for (final TextTools.Token t : tokens) {
                if (sb.length() > 0) {
                    sb.append(' ');
                }
                sb.append(t.raw);
            }
        }
        return sb.toString();
    }
}
