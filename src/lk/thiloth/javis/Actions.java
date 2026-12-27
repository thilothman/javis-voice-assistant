package lk.thiloth.javis;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.SearchManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.AlarmClock;
import android.provider.ContactsContract;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Everything the phone itself can do: open an app, search YouTube, alarm, reminder, call, time. */
public final class Actions {

    private Actions() {
    }

    /** Runs the action and returns the English line to speak (never null). */
    public static String run(Context ctx, JSONObject a) {
        if (a == null) return "I could not do that.";
        String type = a.optString("type", "");
        try {
            if ("open_app".equals(type)) return openApp(ctx, a.optString("name", ""));
            if ("alarm".equals(type)) return setAlarm(ctx, a.optInt("hour", -1), a.optInt("minute", 0),
                    a.optString("label", ""));
            if ("reminder".equals(type)) return setReminder(ctx, a.optInt("minutes", 0),
                    a.optString("text", ""));
            if ("call".equals(type)) return placeCall(ctx, a.optString("contact", "")).said;
            if ("youtube_search".equals(type)) return youtubeSearch(ctx, a.optString("query", ""));
            if ("time".equals(type)) return time();
        } catch (Throwable t) {
            return "That did not work (" + t.getClass().getSimpleName() + ").";
        }
        return "I could not do that.";
    }

    // ------------------------------------------------------------- open app

    private static String openApp(Context ctx, String name) {
        String want = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        if (want.length() == 0) return "Which app?";
        PackageManager pm = ctx.getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(main, 0);
        ResolveInfo best = null;
        ResolveInfo partial = null;
        for (ResolveInfo ri : apps) {
            if (ri == null || ri.activityInfo == null) continue;
            String label = ri.loadLabel(pm).toString().toLowerCase(Locale.ROOT);
            String pkg = ri.activityInfo.packageName.toLowerCase(Locale.ROOT);
            if (label.equals(want) || pkg.equals(want)) {
                best = ri;
                break;
            }
            if (partial == null && want.length() >= 3
                    && (label.startsWith(want) || pkg.endsWith("." + want))) {
                partial = ri;
            }
            if (partial == null && want.length() >= 4 && label.contains(want)) partial = ri;
        }
        if (best == null) best = partial;
        if (best == null) return "I could not find " + name + " on this phone.";
        try {
            Intent launch = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            launch.setClassName(best.activityInfo.packageName, best.activityInfo.name);
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(launch);
            return "Opening " + best.loadLabel(pm).toString() + ".";
        } catch (Exception e) {
            return "I could not open " + name + ".";
        }
    }

    // ------------------------------------------------------------- youtube

    private static String youtubeSearch(Context ctx, String query) {
        String q = query == null ? "" : query.trim();
        if (q.length() == 0) return "What should I search for?";
        try {
            Intent i = new Intent(Intent.ACTION_SEARCH);
            i.setPackage("com.google.android.youtube");
            i.putExtra(SearchManager.QUERY, q);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return "Searching YouTube for " + q + ".";
        } catch (Exception e) {
            try {
                Intent v = new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(q)));
                v.setPackage("com.google.android.youtube");
                v.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(v);
                return "Searching YouTube for " + q + ".";
            } catch (Exception e2) {
                return "I could not find the YouTube app.";
            }
        }
    }

    // ---------------------------------------------------------------- alarm

    private static String setAlarm(Context ctx, int hour, int minute, String label) {
        if (hour < 0 || hour > 23 || minute < 0 || minute > 59) return "I did not catch the time.";
        try {
            Intent i = new Intent(AlarmClock.ACTION_SET_ALARM);
            i.putExtra(AlarmClock.EXTRA_HOUR, hour);
            i.putExtra(AlarmClock.EXTRA_MINUTES, minute);
            i.putExtra(AlarmClock.EXTRA_SKIP_UI, true);
            if (label != null && label.length() > 0) i.putExtra(AlarmClock.EXTRA_MESSAGE, label);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return String.format(Locale.US, "Alarm set for %02d:%02d.", hour, minute);
        } catch (Exception e) {
            return "I could not set the alarm.";
        }
    }

    // ------------------------------------------------------------- reminder

    private static String setReminder(Context ctx, int minutes, String text) {
        if (minutes <= 0) return "How many minutes?";
        if (minutes > 24 * 60) minutes = 24 * 60;
        long at = System.currentTimeMillis() + minutes * 60000L;
        Intent i = new Intent(ctx, ReminderReceiver.class);
        i.putExtra("text", text);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getBroadcast(ctx, (int) (at % 100000), i, flags);
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return "I could not set the reminder.";
        am.set(AlarmManager.RTC_WAKEUP, at, pi);
        return "I will remind you in " + minutes + " minutes.";
    }

    // ----------------------------------------------------------------- call

    public static final class Call {
        public String said;
        public List<String[]> candidates;   // {name, number} when he has to choose
    }

    /** Places the call itself. Resolves a name against his contacts, or a spoken number. */
    public static Call placeCall(Context ctx, String who) {
        Call out = new Call();
        String want = who == null ? "" : who.trim();
        if (want.length() == 0) {
            out.said = "Who should I call?";
            return out;
        }
        String number = parseNumber(want);
        if (number != null) {
            out.said = dial(ctx, number, null);
            return out;
        }
        if (ctx.checkSelfPermission(android.Manifest.permission.READ_CONTACTS)
                != PackageManager.PERMISSION_GRANTED) {
            out.said = "I need permission to read your contacts before I can call someone.";
            return out;
        }
        String[] proj = {ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER};
        Cursor c = null;
        List<String[]> found = new ArrayList<String[]>();
        List<String> seen = new ArrayList<String>();
        try {
            c = ctx.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    proj, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
                    new String[]{"%" + want + "%"}, null);
            while (c != null && c.moveToNext() && found.size() < 6) {
                String n = c.getString(0);
                String num = c.getString(1) == null ? "" : c.getString(1).replace(" ", "");
                if (num.length() < 5 || seen.contains(num)) continue;
                seen.add(num);
                found.add(new String[]{n, num});
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        if (found.isEmpty()) {
            out.said = "I could not find " + want + " in your contacts.";
            return out;
        }
        if (found.size() == 1) {
            out.said = dial(ctx, found.get(0)[1], found.get(0)[0]);
            return out;
        }
        out.candidates = found;
        StringBuilder sb = new StringBuilder("I found " + found.size() + ": ");
        for (int i = 0; i < found.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(found.get(i)[0]);
        }
        sb.append(". Which one?");
        out.said = sb.toString();
        return out;
    }

    private static String dial(Context ctx, String number, String name) {
        if (ctx.checkSelfPermission(android.Manifest.permission.CALL_PHONE)
                != PackageManager.PERMISSION_GRANTED) {
            try {
                Intent ask = new Intent(ctx, MainActivity.class);
                ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(ask);
            } catch (Exception ignored) {
            }
            return "I need permission to make calls. Please allow Phone in the app, then ask again.";
        }
        try {
            Intent call = new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + number));
            call.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(call);
            return name == null ? "Calling " + number + "." : "Calling " + name + ".";
        } catch (Exception e) {
            return "I could not place the call.";
        }
    }

    /** Turns spoken digits ("zero seven seven..." / "பூஜ்யம் ஏழு...") into a number. */
    public static String parseNumber(String text) {
        if (text == null) return null;
        String t = text.toLowerCase(Locale.ROOT);
        StringBuilder digits = new StringBuilder();
        String[] tokens = t.split("[\\s,.;:!?\\-]+");
        String[][] words = {
                {"zero", "0"}, {"oh", "0"}, {"one", "1"}, {"two", "2"}, {"three", "3"},
                {"four", "4"}, {"five", "5"}, {"six", "6"}, {"seven", "7"}, {"eight", "8"},
                {"nine", "9"}, {"பூஜ்யம்", "0"}, {"சுழியம்", "0"}, {"ஒன்று", "1"}, {"ஒண்ணு", "1"},
                {"இரண்டு", "2"}, {"ரெண்டு", "2"}, {"மூன்று", "3"}, {"மூணு", "3"},
                {"நான்கு", "4"}, {"நாலு", "4"}, {"ஐந்து", "5"}, {"அஞ்சு", "5"},
                {"ஆறு", "6"}, {"ஏழு", "7"}, {"எட்டு", "8"}, {"ஒன்பது", "9"}, {"ஒம்பது", "9"}
        };
        for (int i = 0; i < tokens.length; i++) {
            String tok = tokens[i];
            if (tok.length() == 0) continue;
            boolean allDigits = true;
            for (int k = 0; k < tok.length(); k++) {
                if (!Character.isDigit(tok.charAt(k))) {
                    allDigits = false;
                    break;
                }
            }
            if (allDigits) {
                digits.append(tok);
                continue;
            }
            for (int w = 0; w < words.length; w++) {
                if (tok.equals(words[w][0])) {
                    digits.append(words[w][1]);
                    break;
                }
            }
        }
        String d = digits.toString();
        if (d.length() == 9 && d.startsWith("7")) d = "0" + d;
        if (d.length() < 7) return null;
        return d;
    }

    // ----------------------------------------------------------------- time

    private static String time() {
        java.util.Calendar c = java.util.Calendar.getInstance();
        int h = c.get(java.util.Calendar.HOUR_OF_DAY);
        int m = c.get(java.util.Calendar.MINUTE);
        String part = h < 12 ? "in the morning" : (h < 16 ? "in the afternoon" : (h < 19 ? "in the evening" : "at night"));
        int hour12 = h % 12;
        if (hour12 == 0) hour12 = 12;
        if (m == 0) return "It is " + hour12 + " " + part + ".";
        return "It is " + hour12 + ":" + (m < 10 ? "0" + m : String.valueOf(m)) + " " + part + ".";
    }
}
