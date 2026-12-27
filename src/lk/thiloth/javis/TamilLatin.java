package lk.thiloth.javis;

import java.util.HashMap;
import java.util.Map;

/**
 * Rough Tamil -> Latin transliteration. It is only used when the phone has no Tamil
 * text-to-speech voice: the English voice then reads something close enough to be
 * understood instead of staying silent.
 */
public final class TamilLatin {

    private static final Map<Character, String> CONS = new HashMap<Character, String>();
    private static final Map<Character, String> INDEP = new HashMap<Character, String>();
    private static final Map<Character, String> SIGN = new HashMap<Character, String>();
    private static final char VIRAMA = '\u0BCD';

    static {
        String[][] c = {
                {"\u0B95", "k"}, {"\u0B99", "ng"}, {"\u0B9A", "ch"}, {"\u0B9E", "nj"},
                {"\u0B9F", "t"}, {"\u0BA3", "n"}, {"\u0BA4", "th"}, {"\u0BA8", "n"},
                {"\u0BAA", "p"}, {"\u0BAE", "m"}, {"\u0BAF", "y"}, {"\u0BB0", "r"},
                {"\u0BB2", "l"}, {"\u0BB5", "v"}, {"\u0BB4", "zh"}, {"\u0BB3", "l"},
                {"\u0BB1", "r"}, {"\u0BA9", "n"}, {"\u0B9C", "j"}, {"\u0BB7", "sh"},
                {"\u0BB8", "s"}, {"\u0BB9", "h"}, {"\u0BB6", "sh"}
        };
        for (String[] p : c) CONS.put(p[0].charAt(0), p[1]);

        String[][] iv = {
                {"\u0B85", "a"}, {"\u0B86", "aa"}, {"\u0B87", "i"}, {"\u0B88", "ii"},
                {"\u0B89", "u"}, {"\u0B8A", "uu"}, {"\u0B8E", "e"}, {"\u0B8F", "e"},
                {"\u0B90", "ai"}, {"\u0B92", "o"}, {"\u0B93", "o"}, {"\u0B94", "au"}
        };
        for (String[] p : iv) INDEP.put(p[0].charAt(0), p[1]);

        String[][] sg = {
                {"\u0BBE", "aa"}, {"\u0BBF", "i"}, {"\u0BC0", "ii"}, {"\u0BC1", "u"},
                {"\u0BC2", "uu"}, {"\u0BC6", "e"}, {"\u0BC7", "e"}, {"\u0BC8", "ai"},
                {"\u0BCA", "o"}, {"\u0BCB", "o"}, {"\u0BCC", "au"}
        };
        for (String[] p : sg) SIGN.put(p[0].charAt(0), p[1]);
    }

    private TamilLatin() {
    }

    public static String toLatin(String text) {
        if (text == null) return "";
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch >= '\u0B80' && ch <= '\u0BFF') {
                String cons = CONS.get(ch);
                if (cons != null) {
                    out.append(cons);
                    char next = i + 1 < text.length() ? text.charAt(i + 1) : 0;
                    if (next == VIRAMA) {
                        i++;
                    } else if (SIGN.containsKey(next)) {
                        out.append(SIGN.get(next));
                        i++;
                    } else {
                        out.append('a');
                    }
                } else if (INDEP.containsKey(ch)) {
                    out.append(INDEP.get(ch));
                } else if (ch == '\u0B83') {
                    out.append('h');
                } else if (ch == '\u0BCD') {
                    // stray virama
                } else if (ch >= '0' && ch <= '9') {
                    out.append(ch);
                } else if (ch == '\u0BE6') {
                    out.append('0');
                } else if (ch >= '\u0BE7' && ch <= '\u0BEF') {
                    out.append((char) ('1' + (ch - '\u0BE7')));
                } else {
                    out.append(' ');
                }
            } else {
                out.append(ch);
            }
        }
        return out.toString();
    }
}
