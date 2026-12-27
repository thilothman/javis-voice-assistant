package lk.thiloth.javis;

import java.text.Normalizer;

/** Wake-word matching that tolerates the different ways speech recognition spells a name. */
public final class WakeWord {

    private WakeWord() {
    }

    /** Lowercase, strip punctuation and spaces, keep letters and digits. */
    public static String norm(String s) {
        if (s == null) return "";
        String t = Normalizer.normalize(s, Normalizer.Form.NFC).toLowerCase();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (Character.isLetterOrDigit(c)) sb.append(c);
        }
        return sb.toString();
    }

    public static boolean contains(String text, String word) {
        return indexOfWord(text, word) >= 0;
    }

    /**
     * Stricter: the name must be in the first three words. Keeps common Tamil words that
     * sound like a wake word from waking it up in the middle of a sentence.
     */
    public static boolean leading(String text, String word) {
        if (text == null) return false;
        String[] tokens = text.split("[\\s,.;:!?\\u2014\\-]+");
        int limit = Math.min(3, tokens.length);
        for (int i = 0; i < limit; i++) {
            if (tokenMatches(tokens[i], word)) return true;
        }
        String nw = norm(word);
        String nt = norm(text);
        return nw.length() >= 4 && nt.startsWith(nw);
    }

    /** Removes the wake word (and anything before it) and returns the rest of the sentence. */
    public static String strip(String text, String word) {
        if (text == null) return "";
        String[] tokens = text.split("[\\s,.;:!?\\u2014\\-]+");
        int hit = -1;
        for (int i = 0; i < tokens.length; i++) {
            if (tokenMatches(tokens[i], word)) {
                hit = i;
                break;
            }
        }
        if (hit < 0) return text.trim();
        StringBuilder sb = new StringBuilder();
        for (int i = hit + 1; i < tokens.length; i++) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(tokens[i]);
        }
        return sb.toString().trim();
    }

    private static int indexOfWord(String text, String word) {
        if (text == null || word == null) return -1;
        String nw = norm(word);
        if (nw.length() == 0) return -1;
        String nt = norm(text);
        int direct = nt.indexOf(nw);
        if (direct >= 0) return direct;
        String[] tokens = text.split("[\\s,.;:!?\\u2014\\-]+");
        for (int i = 0; i < tokens.length; i++) {
            if (tokenMatches(tokens[i], word)) return 1;   // any positive value means "found"
        }
        return -1;
    }

    private static boolean tokenMatches(String token, String word) {
        String a = norm(token);
        String b = norm(word);
        if (a.length() == 0 || b.length() == 0) return false;
        if (a.equals(b)) return true;
        if (a.contains(b) && b.length() >= 3) return true;
        if (b.length() >= 4 && a.length() >= 3) {
            int max = b.length() >= 6 ? 2 : 1;
            if (Math.abs(a.length() - b.length()) <= max && levenshtein(a, b) <= max) return true;
        }
        return false;
    }

    static int levenshtein(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] t = prev;
            prev = cur;
            cur = t;
        }
        return prev[b.length()];
    }
}
