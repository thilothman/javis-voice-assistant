package lk.thiloth.javis;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

/** The little the app remembers. No settings, no toggles. */
public final class Store {

    public static final String PREFS = "buddy";
    public static final String K_WAKE = "wake_word";
    public static final String K_HISTORY = "history";
    public static final String K_MIC = "mic_on";
    public static final String DEFAULT_WAKE = "buddy";

    private Store() {
    }

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The key is built in, so there is nothing to paste and nothing to configure. */
    public static String apiKey(Context c) {
        return Keys.GROQ;
    }

    /** The mic switch he taps. On until he turns it off. */
    public static boolean micOn(Context c) {
        return prefs(c).getBoolean(K_MIC, true);
    }

    public static void setMicOn(Context c, boolean on) {
        prefs(c).edit().putBoolean(K_MIC, on).apply();
    }

    public static String wakeWord(Context c) {
        String w = prefs(c).getString(K_WAKE, DEFAULT_WAKE);
        return w == null || w.trim().length() == 0 ? DEFAULT_WAKE : w.trim();
    }

    /** "buddy" plus the spellings Tamil speech recognition produces for it. */
    public static String[] wakeVariants(Context c) {
        return new String[]{
                "buddy", "budy", "படி", "பட்டி", "படீ", "பட்டீ", "படிய", "பட்டிய",
                "பட்டி,", "படி,", "பட்டி!", "படி!"
        };
    }

    public static List<String[]> history(Context c) {
        List<String[]> out = new ArrayList<String[]>();
        String raw = prefs(c).getString(K_HISTORY, "");
        if (raw == null || raw.length() == 0) return out;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONArray m = arr.optJSONArray(i);
                if (m != null && m.length() >= 2) out.add(new String[]{m.optString(0), m.optString(1)});
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    public static synchronized void addHistory(Context c, String role, String text) {
        List<String[]> h = history(c);
        h.add(new String[]{role, text});
        while (h.size() > 20) h.remove(0);
        JSONArray arr = new JSONArray();
        try {
            for (String[] m : h) {
                JSONArray one = new JSONArray();
                one.put(m[0]);
                one.put(m[1]);
                arr.put(one);
            }
        } catch (Exception ignored) {
        }
        prefs(c).edit().putString(K_HISTORY, arr.toString()).apply();
    }
}
