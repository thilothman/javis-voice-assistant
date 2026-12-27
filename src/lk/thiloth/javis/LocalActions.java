package lk.thiloth.javis;

import org.json.JSONObject;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Everything the phone can do without any network: open an app, search YouTube, set an alarm,
 * set a reminder, open the dialer, tell the time. Strict on purpose - a normal sentence must
 * never turn into an action.
 */
public final class LocalActions {

    private static final String[][] APPS = {
            {"வாட்ஸ்அப்", "WhatsApp"}, {"வாட்ஸ்ஆப்", "WhatsApp"}, {"வாட்ஸப்", "WhatsApp"},
            {"வாட்ஸாப்", "WhatsApp"}, {"whatsapp", "WhatsApp"},
            {"யூடியூப்", "YouTube"}, {"யூட்யூப்", "YouTube"}, {"யுட்யூப்", "YouTube"},
            {"youtube", "YouTube"},
            {"கேமரா", "Camera"}, {"காமரா", "Camera"}, {"camera", "Camera"},
            {"கேலரி", "Gallery"}, {"போட்டோ", "Gallery"}, {"gallery", "Gallery"},
            {"காலண்டர்", "Calendar"}, {"நாட்காட்டி", "Calendar"}, {"calendar", "Calendar"},
            {"மெசேஜ்", "Messages"}, {"செய்தி", "Messages"}, {"messages", "Messages"},
            {"செட்டிங்ஸ்", "Settings"}, {"அமைப்பு", "Settings"}, {"settings", "Settings"},
            {"மேப்ஸ்", "Maps"}, {"வரைபடம்", "Maps"}, {"maps", "Maps"},
            {"இன்ஸ்டாகிராம்", "Instagram"}, {"instagram", "Instagram"},
            {"ஃபேஸ்புக்", "Facebook"}, {"பேஸ்புக்", "Facebook"}, {"facebook", "Facebook"},
            {"டெலிகிராம்", "Telegram"}, {"telegram", "Telegram"},
            {"குரோம்", "Chrome"}, {"chrome", "Chrome"},
            {"கால்குலேட்டர்", "Calculator"}, {"calculator", "Calculator"},
            {"கிளாக்", "Clock"}, {"கடிகாரம்", "Clock"}, {"clock", "Clock"},
            {"ஸ்பாட்டிஃபை", "Spotify"}, {"spotify", "Spotify"},
            {"கூகுள்", "Google"}, {"google", "Google"},
            {"ப்ளே ஸ்டோர்", "Play Store"}, {"play store", "Play Store"},
            {"போன்", "Phone"}, {"phone", "Phone"}, {"டயல்", "Phone"},
            {"காண்டாக்ட்ஸ்", "Contacts"}, {"தொடர்பு", "Contacts"}, {"contacts", "Contacts"},
            {"ஜிமெயில்", "Gmail"}, {"மெயில்", "Gmail"}, {"gmail", "Gmail"},
            {"டிரைவ்", "Drive"}, {"drive", "Drive"},
            {"டிக்டாக்", "TikTok"}, {"tiktok", "TikTok"},
            {"வைபர்", "Viber"}, {"viber", "Viber"}, {"இமோ", "imo"}, {"imo", "imo"},
            {"நெட்ஃபிளிக்ஸ்", "Netflix"}, {"netflix", "Netflix"},
            {"ஸ்னாப்சாட்", "Snapchat"}, {"snapchat", "Snapchat"},
            {"லிங்க்டின்", "LinkedIn"}, {"linkedin", "LinkedIn"},
            {"ஜூம்", "Zoom"}, {"zoom", "Zoom"}, {"கேன்வா", "Canva"}, {"canva", "Canva"},
            {"லைட்ரூம்", "Lightroom"}, {"lightroom", "Lightroom"},
            {"கேப்கட்", "CapCut"}, {"capcut", "CapCut"}, {"இன்ஷாட்", "InShot"}, {"inshot", "InShot"},
            {"பைல்ஸ்", "My Files"}, {"files", "My Files"}, {"நோட்ஸ்", "Notes"}, {"notes", "Notes"},
            {"டெர்மக்ஸ்", "Termux"}, {"termux", "Termux"}
    };

    private static final String[][] NUMBERS = {
            {"பன்னிரண்டு", "12"}, {"பதினொன்று", "11"}, {"பதினைந்து", "15"},
            {"பத்து", "10"}, {"ஒன்பது", "9"}, {"ஒம்பது", "9"}, {"எட்டு", "8"},
            {"ஏழு", "7"}, {"ஆறு", "6"}, {"ஐந்து", "5"}, {"அஞ்சு", "5"},
            {"நான்கு", "4"}, {"நாலு", "4"}, {"மூன்று", "3"}, {"மூணு", "3"},
            {"இரண்டு", "2"}, {"ரெண்டு", "2"}, {"ஒன்று", "1"}, {"ஒண்ணு", "1"},
            {"இருபது", "20"}, {"முப்பது", "30"}, {"நாற்பது", "40"}, {"ஐம்பது", "50"}
    };

    private static final String[] OPEN_VERBS = {"திற", "ஓபன்", "open", "launch", "ஆரம்பி"};

    private LocalActions() {
    }

    /** Returns an action for the sentence, or null when the sentence is an ordinary question. */
    public static JSONObject parse(String cmd) {
        if (cmd == null) return null;
        String t = cmd.toLowerCase(Locale.ROOT).trim();
        if (t.length() == 0) return null;
        JSONObject a = youtube(t);
        if (a != null) return a;
        a = webSearch(t);
        if (a != null) return a;
        a = alarm(t);
        if (a != null) return a;
        a = reminder(t);
        if (a != null) return a;
        a = call(t);
        if (a != null) return a;
        a = time(t);
        if (a != null) return a;
        return openApp(t);
    }

    // ------------------------------------------------------------- youtube

    private static JSONObject youtube(String t) {
        boolean named = t.contains("யூட்யூப்") || t.contains("யுட்யூப்") || t.contains("youtube");
        if (!named) return null;
        boolean verb = t.contains("டைப்") || t.contains("type") || t.contains("தேடு")
                || t.contains("search") || t.contains("போடு") || t.contains("podunga")
                || t.contains("pannu") || t.contains("பண்ணு");
        if (!verb) return null;
        String query = between(t);
        if (query == null || query.length() == 0) return null;
        try {
            JSONObject o = new JSONObject();
            o.put("type", "youtube_search");
            o.put("query", query);
            return o;
        } catch (Exception e) {
            return null;
        }
    }

    /** Pulls the words between the YouTube mention and the verb out of the sentence. */
    private static String between(String t) {
        String[] platform = {"யூட்யூப்ல", "யூட்யூப்-ல", "யூட்யூப் ல", "யூட்யூப்", "யுட்யூப்",
                "youtube-ல", "youtube la", "youtube", "யூட்யூபில்"};
        String[] verb = {"டைப்", "type", "தேடு", "search", "போடு", "podunga", "pannu", "பண்ணு"};
        int pStart = -1, pEnd = -1;
        for (int i = 0; i < platform.length; i++) {
            int at = t.indexOf(platform[i]);
            if (at >= 0) {
                pStart = at;
                pEnd = at + platform[i].length();
                break;
            }
        }
        if (pStart < 0) return null;
        int vAt = -1;
        for (int i = 0; i < verb.length; i++) {
            int at = t.indexOf(verb[i], pEnd);
            if (at >= 0 && (vAt < 0 || at < vAt)) vAt = at;
        }
        String query;
        if (vAt > pEnd) {
            query = t.substring(pEnd, vAt);
        } else {
            // query may sit before the platform: "kutty story னு யூட்யூப்ல தேடு"
            int v2 = -1;
            for (int i = 0; i < verb.length; i++) {
                int at = t.indexOf(verb[i]);
                if (at >= 0) {
                    v2 = at;
                    break;
                }
            }
            query = pStart > 0 ? t.substring(0, pStart) : null;
            if (query == null) return null;
            if (v2 >= 0 && v2 < pStart) query = t.substring(0, v2);
        }
        query = query.replace("\"", " ").replace("'", " ").replace("-", " ");
        String[] words = query.split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            String w = words[i].trim();
            if (w.length() == 0) continue;
            if (w.equals("னு") || w.equals("nu") || w.equals("ன்னு") || w.equals("என்று")
                    || w.equals("என") || w.equals("என்று,") || w.equals("the")) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(w);
        }
        query = sb.toString().trim();
        return query.length() >= 2 ? query : null;
    }

    // ----------------------------------------------------------- web search

    private static final String[] SEARCH_FILLER = {
            "search this on the net and tell me", "search this on the internet and tell me",
            "search on the internet and tell me", "search the internet and tell me",
            "search on the net and tell me", "search the net and tell me",
            "search on the internet", "search the internet", "search on the net",
            "search the net", "search on internet", "search internet", "google it and tell me",
            "google it", "on the internet", "on the net", "internet la", "net la",
            "இண்டர்நெட்டுல", "இன்டர்நெட்டுல", "நெட்டுல", "வலையில", "இணையத்துல",
            "தேடி சொல்லு", "தேடி", "தேடு", "சொல்லு", "and tell me", "tell me",
            "search", "google", "internet", "net", "pannu", "பண்ணு", "please", "buddy",
            "படி", "பட்டி"
    };

    private static JSONObject webSearch(String t) {
        boolean wants = t.contains("search") || t.contains("google") || t.contains("internet")
                || t.contains("net") || t.contains("தேடு") || t.contains("தேடி")
                || t.contains("வலை") || t.contains("இணைய");
        if (!wants) return null;
        String q = t;
        for (int i = 0; i < SEARCH_FILLER.length; i++) q = q.replace(SEARCH_FILLER[i], " ");
        q = q.replaceAll("\\s+", " ").trim();
        if (q.length() < 3) return null;
        try {
            JSONObject o = new JSONObject();
            o.put("type", "web_search");
            o.put("query", q);
            return o;
        } catch (Exception e) {
            return null;
        }
    }

    // ---------------------------------------------------------------- alarm

    private static JSONObject alarm(String t) {
        if (!(t.contains("அலாரம்") || t.contains("alarm") || t.contains("எழுப்பு"))) return null;
        int hour = -1, minute = 0;
        Matcher m = Pattern.compile("(\\d{1,2})\\s*[:.]\\s*(\\d{1,2})").matcher(t);
        if (m.find()) {
            hour = Integer.parseInt(m.group(1));
            minute = Integer.parseInt(m.group(2));
        } else {
            m = Pattern.compile("(\\d{1,2})\\s*(?:மணி|மணிக்கு|o.?clock|hour|am|pm)").matcher(t);
            if (m.find()) hour = Integer.parseInt(m.group(1));
        }
        if (hour < 0) {
            for (int i = 0; i < NUMBERS.length; i++) {
                if (t.contains(NUMBERS[i][0])) {
                    hour = Integer.parseInt(NUMBERS[i][1]);
                    break;
                }
            }
        }
        if (hour < 0) return null;
        boolean evening = t.contains("மாலை") || t.contains("இரவு") || t.contains("பிற்பகல்")
                || t.contains("pm") || t.contains("evening") || t.contains("night");
        boolean morning = t.contains("காலை") || t.contains("am") || t.contains("morning");
        if (evening && hour < 12) hour += 12;
        if (morning && hour == 12) hour = 0;
        if (hour > 23 || minute > 59) return null;
        try {
            JSONObject o = new JSONObject();
            o.put("type", "alarm");
            o.put("hour", hour);
            o.put("minute", minute);
            o.put("label", "buddy");
            return o;
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------- reminder

    private static JSONObject reminder(String t) {
        if (!(t.contains("நினைவூட்ட") || t.contains("ஞாபக") || t.contains("remind"))) return null;
        int minutes = -1;
        Matcher m = Pattern.compile("(\\d{1,3})\\s*(?:நிமிஷ|நிமிட|minute|min)").matcher(t);
        if (m.find()) minutes = Integer.parseInt(m.group(1));
        if (minutes < 0) {
            for (int i = 0; i < NUMBERS.length; i++) {
                if (t.contains(NUMBERS[i][0])) {
                    minutes = Integer.parseInt(NUMBERS[i][1]);
                    break;
                }
            }
        }
        if (minutes <= 0) minutes = 10;
        try {
            JSONObject o = new JSONObject();
            o.put("type", "reminder");
            o.put("minutes", minutes);
            o.put("text", "நினைவூட்டல்");
            return o;
        } catch (Exception e) {
            return null;
        }
    }

    // ----------------------------------------------------------------- call

    private static JSONObject call(String t) {
        String[] verbs = {"கூப்பிடு", "கூப்பிட", "அழை", "call", "dial", "டயல்"};
        for (int i = 0; i < verbs.length; i++) {
            int at = t.indexOf(verbs[i]);
            if (at < 0) continue;
            String name = at == 0 ? t.substring(verbs[i].length()).trim() : t.substring(0, at).trim();
            if (at == 0) {
                String[] lead = {"to ", "me ", "please ", "up "};
                for (int q = 0; q < lead.length; q++) {
                    if (name.startsWith(lead[q])) name = name.substring(lead[q].length()).trim();
                }
            }
            name = name.replace("ஐ", " ").replace("க்கு", " ").replace("to", " ").trim();
            String[] drop = {"please", "buddy", "படி", "பட்டி", "தயவுசெய்து"};
            for (int d = 0; d < drop.length; d++) name = name.replace(drop[d], " ").trim();
            if (name.length() > 0) {
                try {
                    JSONObject o = new JSONObject();
                    o.put("type", "call");
                    o.put("contact", name);
                    return o;
                } catch (Exception e) {
                    return null;
                }
            }
        }
        return null;
    }

    // ----------------------------------------------------------------- time

    private static JSONObject time(String t) {
        boolean asks = (t.contains("மணி") || t.contains("நேரம்") || t.contains("time"))
                && (t.contains("என்ன") || t.contains("what") || t.contains("சொல்லு"));
        if (!asks) return null;
        if (t.contains("அலாரம்") || t.contains("alarm")) return null;
        try {
            JSONObject o = new JSONObject();
            o.put("type", "time");
            return o;
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------- open app

    private static JSONObject openApp(String t) {
        if (!hasOpenVerb(t)) return null;
        String mapped = appNameIn(t);
        if (mapped == null) return null;
        try {
            JSONObject o = new JSONObject();
            o.put("type", "open_app");
            o.put("name", mapped);
            return o;
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean hasOpenVerb(String t) {
        String[] tokens = t.split("[\\s,.;:!?]+");
        for (int i = 0; i < tokens.length; i++) {
            String tok = tokens[i];
            if (tok.length() == 0) continue;
            for (int v = 0; v < OPEN_VERBS.length; v++) {
                if (tok.equals(OPEN_VERBS[v])) return true;
            }
            if (tok.startsWith("திற") && !tok.startsWith("திறமை") && !tok.startsWith("திறன்")
                    && !tok.startsWith("திறவ")) return true;
        }
        return false;
    }

    private static String appNameIn(String t) {
        for (int i = 0; i < APPS.length; i++) {
            if (t.contains(APPS[i][0])) return APPS[i][1];
        }
        return null;
    }
}
