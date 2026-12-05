package com.astg.next.ai;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Language helpers for English, Urdu and Punjabi (and Roman Urdu). Pure Java. */
public final class TextTools {
    /** One word of a text. */
    public static final class Token {
        /** Normalized, lightly stemmed form used for matching. */
        public final String norm;
        /** The word as written. */
        public final String raw;
        public final int start;
        public final int end;

        Token(final String norm, final String raw, final int start, final int end) {
            this.norm = norm;
            this.raw = raw;
            this.start = start;
            this.end = end;
        }
    }

    private static final Set<String> STOP = new HashSet<>();

    static {
        add("a an the and or but if then else when while of at by for with about against between into "
                + "through during before after above below to from up down in out on off over under again "
                + "further once here there all any both each few more most other some such no nor not only "
                + "own same so than too very can will just don should now is are was were be been being "
                + "have has had having do does did doing i me my myself we our ours you your yours he him "
                + "his she her hers it its they them their what which who whom this that these those am as "
                + "until because would could also get got like really actually thing things going gonna "
                + "want one know yeah okay ok um uh hmm let lets make say said see much many even still "
                + "well way new use used using s t");
        add("hai hain tha thi the ho hoga hogi ka ki ke ko mein me se aur ya ye yeh woh wo is us in un "
                + "par pe per nahi nahin na bhi to toh hi kya koi kuch sab ek bohat bahut abhi phir lekin "
                + "magar agar jab tak kar kara kiya karna karo rahe raha rahi liye lye apne apni apna hum "
                + "ham aap main mai tum mujhe mera meri mere tumhara");
        add("\u06C1\u06D2 \u06C1\u06CC\u06BA \u06A9\u0627 \u06A9\u06CC \u06A9\u06D2 \u06A9\u0648 "
                + "\u0645\u06CC\u06BA \u0633\u06D2 \u0627\u0648\u0631 \u06CC\u06C1 \u0648\u06C1 "
                + "\u0646\u06D2 \u067E\u0631 \u06A9\u06C1 \u062A\u0648 \u0628\u06BE\u06CC "
                + "\u06C1\u0648 \u062A\u06BE\u0627 \u062A\u06BE\u06CC \u062A\u06BE\u06D2 "
                + "\u06C1\u0648\u06BA \u06AF\u0627 \u06AF\u06CC \u06AF\u06D2 \u06A9\u0631 "
                + "\u06A9\u06CC\u0627 \u062C\u0648 \u0627\u0633 \u0627\u0646 \u06C1\u0645 "
                + "\u0622\u067E \u0627\u06CC\u06A9 \u0644\u06CC\u06D2 \u0644\u0626\u06D2 "
                + "\u0633\u0627\u062A\u06BE \u0628\u06C1\u062A \u0646\u06C1\u06CC\u06BA "
                + "\u06C1\u06CC \u0631\u06C1\u0627 \u0631\u06C1\u06CC \u0631\u06C1\u06D2 "
                + "\u0648\u0627\u0644\u0627 \u0648\u0627\u0644\u06CC \u0648\u0627\u0644\u06D2 "
                + "\u062C\u0627 \u062C\u0628 \u062A\u06A9 \u0627\u0628 \u06A9\u0648\u0626\u06CC "
                + "\u06A9\u0686\u06BE \u0633\u0628 \u067E\u06BE\u0631 \u0645\u06AF\u0631 "
                + "\u0644\u06CC\u06A9\u0646 \u06CC\u0627 \u0627\u06AF\u0631 \u062F\u06CC\u0627 "
                + "\u06C1\u0648\u0627 \u06C1\u0648\u0626\u06CC \u0645\u06CC\u06BA \u0627\u0633 "
                + "\u06A9\u06CC\u0648\u0646\u06A9\u06C1");
        add("\u0A26\u0A3E \u0A26\u0A40 \u0A26\u0A47 \u0A28\u0A42\u0A70 \u0A35\u0A3F\u0A71\u0A1A "
                + "\u0A35\u0A3F\u0A1A \u0A24\u0A4B\u0A02 \u0A05\u0A24\u0A47 \u0A07\u0A39 \u0A09\u0A39 "
                + "\u0A39\u0A48 \u0A39\u0A28 \u0A38\u0A40 \u0A38\u0A28 \u0A28\u0A47 \u0A24\u0A47 "
                + "\u0A39\u0A40 \u0A35\u0A40 \u0A1C\u0A4B \u0A15\u0A3F \u0A28\u0A3E\u0A32 \u0A32\u0A08 "
                + "\u0A07\u0A71\u0A15 \u0A2C\u0A39\u0A41\u0A24 \u0A28\u0A39\u0A40\u0A02 \u0A15\u0A4B\u0A08 "
                + "\u0A15\u0A41\u0A1D \u0A38\u0A2D \u0A2B\u0A3F\u0A30 \u0A2A\u0A30 \u0A1C\u0A3E\u0A02 "
                + "\u0A1C\u0A47 \u0A39\u0A4B \u0A15\u0A30 \u0A15\u0A30\u0A15\u0A47 \u0A39\u0A41\u0A70\u0A26\u0A3E "
                + "\u0A39\u0A41\u0A70\u0A26\u0A40 \u0A39\u0A4B\u0A07\u0A06 \u0A39\u0A4B\u0A08 "
                + "\u0A24\u0A41\u0A38\u0A40\u0A02 \u0A05\u0A38\u0A40\u0A02 \u0A2E\u0A48\u0A02 \u0A24\u0A42\u0A70");
    }

    private TextTools() { }

    private static void add(final String words) {
        for (final String w : words.split("\\s+")) {
            if (!w.isEmpty()) {
                STOP.add(normalize(w));
            }
        }
    }

    /** Maps Arabic-script variants to one form and removes diacritics. */
    public static String normalize(final String s) {
        final StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            final char c = s.charAt(i);
            if ((c >= 0x064B && c <= 0x065F) || c == 0x0670 || c == 0x0640) {
                continue;
            }
            switch (c) {
                case '\u064A':
                case '\u0649':
                    sb.append('\u06CC');
                    break;
                case '\u0643':
                    sb.append('\u06A9');
                    break;
                case '\u0629':
                case '\u0647':
                case '\u06C3':
                    sb.append('\u06C1');
                    break;
                case '\u0623':
                case '\u0625':
                    sb.append('\u0627');
                    break;
                default:
                    sb.append(Character.toLowerCase(c));
            }
        }
        return sb.toString();
    }

    public static boolean isWordChar(final char c) {
        if (Character.isLetterOrDigit(c)) {
            return true;
        }
        final int type = Character.getType(c);
        return type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK;
    }

    public static boolean isStop(final String norm) {
        return STOP.contains(norm);
    }

    /** Very light English stemming (plurals, -ing, -ed). Other scripts are unchanged. */
    public static String stem(final String w) {
        if (w.length() < 4 || !isLatin(w)) {
            return w;
        }
        if (w.endsWith("ies") && w.length() > 4) {
            return w.substring(0, w.length() - 3) + "y";
        }
        if (w.endsWith("ing") && w.length() > 5) {
            return w.substring(0, w.length() - 3);
        }
        if (w.endsWith("ed") && w.length() > 4) {
            return w.substring(0, w.length() - 2);
        }
        if (w.endsWith("es") && w.length() > 4) {
            return w.substring(0, w.length() - 2);
        }
        if (w.endsWith("s") && !w.endsWith("ss") && w.length() > 3) {
            return w.substring(0, w.length() - 1);
        }
        return w;
    }

    private static boolean isLatin(final String w) {
        for (int i = 0; i < w.length(); i++) {
            final char c = w.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '\'')) {
                return false;
            }
        }
        return true;
    }

    public static List<Token> tokenize(final String text) {
        final List<Token> out = new ArrayList<>();
        int i = 0;
        final int n = text.length();
        while (i < n) {
            if (!isWordChar(text.charAt(i))) {
                i++;
                continue;
            }
            final int start = i;
            while (i < n) {
                final char c = text.charAt(i);
                if (isWordChar(c)) {
                    i++;
                } else if ((c == '\'' || c == '\u2019') && i + 1 < n && i > start
                        && Character.isLetter(text.charAt(i + 1))
                        && Character.isLetter(text.charAt(i - 1))) {
                    i++;
                } else {
                    break;
                }
            }
            final String raw = text.substring(start, i);
            out.add(new Token(stem(normalize(raw).replace('\u2019', '\'')), raw, start, i));
        }
        return out;
    }

    /** True for a word that carries meaning (not a filler word, not a number). */
    public static boolean isContent(final Token t) {
        if (isStop(t.norm) || isStop(normalize(t.raw))) {
            return false;
        }
        final int minLen = isLatin(t.norm) ? 3 : 2;
        if (t.norm.length() < minLen) {
            return false;
        }
        for (int i = 0; i < t.norm.length(); i++) {
            if (!Character.isDigit(t.norm.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    /** "en", "ur" (Arabic script) or "pa" (Gurmukhi), guessed from the letters. */
    public static String language(final String text) {
        int arabic = 0;
        int gurmukhi = 0;
        int latin = 0;
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c >= 0x0600 && c <= 0x06FF) {
                arabic++;
            } else if (c >= 0x0A00 && c <= 0x0A7F) {
                gurmukhi++;
            } else if (Character.isLetter(c)) {
                latin++;
            }
        }
        if (arabic >= gurmukhi && arabic > latin) {
            return "ur";
        }
        if (gurmukhi > latin) {
            return "pa";
        }
        return "en";
    }

    public static List<String> words(final String... list) {
        return Arrays.asList(list);
    }

    public static String lower(final String s) {
        return s.toLowerCase(Locale.ROOT);
    }
}
