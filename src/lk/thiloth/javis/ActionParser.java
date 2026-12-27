package lk.thiloth.javis;

import org.json.JSONObject;

import java.util.Locale;

/** Splits a model reply into the part to speak and the phone action it asked for. */
public final class ActionParser {

    public static final String MARK = "[[ACTION]]";
    private static final String[] TYPES = {"open_app", "alarm", "reminder", "call"};

    public static final class Parsed {
        public String spoken;
        public JSONObject action;

        public Parsed(String spoken, JSONObject action) {
            this.spoken = spoken;
            this.action = action;
        }
    }

    private ActionParser() {
    }

    public static Parsed parse(String reply) {
        if (reply == null) return new Parsed("", null);
        String lower = reply.toLowerCase(Locale.ROOT);
        int at = lower.indexOf("[[action]]");
        String spoken;
        String tail;
        if (at >= 0) {
            spoken = reply.substring(0, at);
            tail = reply.substring(at + MARK.length());
        } else {
            int brace = findActionJson(reply);
            if (brace < 0) return new Parsed(clean(reply), null);
            spoken = reply.substring(0, brace);
            tail = reply.substring(brace);
        }
        JSONObject action = firstActionObject(tail);
        if (action == null) {
            int brace = findActionJson(reply);
            if (brace >= 0) {
                action = firstActionObject(reply.substring(brace));
                if (action != null) spoken = reply.substring(0, brace);
            }
        }
        return new Parsed(clean(spoken), action);
    }

    private static int findActionJson(String s) {
        for (int i = s.indexOf('{'); i >= 0; i = s.indexOf('{', i + 1)) {
            int end = matchBrace(s, i);
            if (end < 0) continue;
            try {
                JSONObject o = new JSONObject(s.substring(i, end + 1));
                if (knownType(o.optString("type", ""))) return i;
            } catch (Exception ignored) {
            }
        }
        return -1;
    }

    private static JSONObject firstActionObject(String s) {
        for (int i = s.indexOf('{'); i >= 0; i = s.indexOf('{', i + 1)) {
            int end = matchBrace(s, i);
            if (end < 0) continue;
            try {
                JSONObject o = new JSONObject(s.substring(i, end + 1));
                if (knownType(o.optString("type", ""))) return o;
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private static boolean knownType(String t) {
        for (int i = 0; i < TYPES.length; i++) {
            if (TYPES[i].equals(t)) return true;
        }
        return false;
    }

    /** Removes action markers, stray asterisks and trailing punctuation from what we speak. */
    private static String clean(String s) {
        if (s == null) return "";
        String t = s.replaceAll("(?i)\\[\\[\\s*action\\s*\\]\\]?", " ");
        t = t.replace("**", "").replace("`", "").trim();
        while (t.endsWith(":") || t.endsWith("-") || t.endsWith("\n")) {
            t = t.substring(0, t.length() - 1).trim();
        }
        return t.trim();
    }

    private static int matchBrace(String s, int open) {
        int depth = 0;
        boolean inStr = false;
        for (int i = open; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inStr) {
                if (c == '\\') i++;
                else if (c == '"') inStr = false;
            } else if (c == '"') {
                inStr = true;
            } else if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) return i;
            }
        }
        return -1;
    }
}
