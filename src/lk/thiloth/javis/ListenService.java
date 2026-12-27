package lk.thiloth.javis;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import org.json.JSONObject;

import java.util.Locale;

/**
 * Listening and answering. The microphone is recorded here, cut on silence, and the clip is
 * transcribed by Groq Whisper (which does understand his Tamil); the phone's own recogniser is
 * not used at all. Commands (open app, YouTube search, alarm, reminder, call, time) are handled
 * on the device; questions go to the model; "search it and tell me" goes to the web.
 */
public class ListenService extends Service {

    public static final String ACTION_START = "lk.thiloth.javis.action.START";
    public static final String ACTION_STOP = "lk.thiloth.javis.action.STOP";
    public static final String ACTION_WINDOW = "lk.thiloth.javis.action.WINDOW";
    public static final String CHANNEL = "buddy_listen";
    private static final int NOTIF_ID = 7;
    private static final long ACTIVE_MS = 5000;
    private static final int SR = 16000;

    private static volatile boolean runningFlag;
    public static volatile String lastError = null;
    public static volatile String lastStep = null;

    private Thread worker;
    private volatile boolean running;
    private Speech speech;
    private PowerManager.WakeLock wakeLock;
    private volatile long activeUntil;
    private volatile long muteUntil;
    private volatile long lastOfflineSaid;
    private volatile String lastHeard = "";
    private java.util.List<String[]> pendingCalls;
    private long pendingUntil;

    public static boolean isRunning() {
        return runningFlag;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL, "buddy",
                        NotificationManager.IMPORTANCE_LOW);
                ch.setShowBadge(false);
                nm.createNotificationChannel(ch);
            }
        }
        speech = new Speech();
        speech.init(this, new Speech.Listener() {
            public void onReady(boolean ok) {
                if (!ok) fail("Text to speech is not available, so answers will only appear as text.");
            }
        });
        acquireWakeLock();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_WINDOW.equals(intent.getAction())) {
            activeUntil = System.currentTimeMillis() + 8000;
            return START_STICKY;
        }
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            Store.setMicOn(this, false);      // the notification's Stop button is the same switch
            stopListening();
            return START_NOT_STICKY;
        }
        try {
            startForeground(NOTIF_ID, notification("Listening"));
        } catch (Throwable t) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (running) return START_STICKY;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            fail("Microphone permission is off. Allow it in the app settings.");
            stopSelf();
            return START_NOT_STICKY;
        }
        running = true;
        runningFlag = true;
        worker = new Thread(new Runnable() {
            public void run() {
                loop();
            }
        }, "buddy-listen");
        worker.setPriority(Thread.NORM_PRIORITY + 1);
        worker.start();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        stopListening();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void stopListening() {
        running = false;
        runningFlag = false;
        Thread w = worker;
        worker = null;
        if (w != null) {
            try {
                w.join(1500);
            } catch (InterruptedException ignored) {
            }
        }
        if (speech != null) {
            speech.shutdown();
            speech = null;
        }
        releaseWakeLock();
        stopForeground(true);
        stopSelf();
    }

    // ------------------------------------------------------------------ loop

    private void loop() {
        int min = AudioRecord.getMinBufferSize(SR, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord r;
        try {
            r = new AudioRecord(MediaRecorder.AudioSource.MIC, SR, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min > 0 ? min : 3200, 6400));
            if (r.getState() != AudioRecord.STATE_INITIALIZED) {
                fail("The microphone could not be opened. Type in the box below.");
                running = false;
                runningFlag = false;
                stopSelf();
                return;
            }
            r.startRecording();
        } catch (Exception e) {
            fail("The microphone could not be opened (" + e.getClass().getSimpleName() + ").");
            running = false;
            runningFlag = false;
            stopSelf();
            return;
        }

        Segmenter seg = new Segmenter();
        short[] frame = new short[Segmenter.FRAME];
        while (running) {
            try {
                if (System.currentTimeMillis() < muteUntil) {
                    r.read(frame, 0, frame.length);      // it is speaking: keep the buffer moving
                    continue;
                }
                int n = r.read(frame, 0, frame.length);
                if (n <= 0) {
                    sleep(30);
                    continue;
                }
                short[] utt = seg.push(frame, n);
                if (utt != null) {
                    try {
                        handle(utt);
                    } catch (Throwable t) {
                        fail("Something went wrong while handling that (" + t.getClass().getSimpleName() + ").");
                    }
                    seg.reset();
                }
            } catch (Throwable t) {
                sleep(100);
            }
        }
        try {
            r.stop();
        } catch (Exception ignored) {
        }
        try {
            r.release();
        } catch (Exception ignored) {
        }
    }

    // --------------------------------------------------------------- handling

    private void handle(short[] pcm) {
        long now = System.currentTimeMillis();
        if (pcm.length < SR * 6 / 10) return;                 // under 0.6 s: noise

        if (!online()) {
            handleOffline(pcm);
            return;
        }

        trace("Transcribing…");
        short[] loud = Wav.normalise(pcm);
        short[] clip = Wav.withTail(loud, SR, 400);
        String text;
        try {
            text = GroqClient.transcribe(Store.apiKey(this), Wav.wrap(clip, clip.length, SR),
                    "speech.wav", "ta", GroqClient.WHISPER_PROMPT);
        } catch (GroqClient.ApiException e) {
            fail(apiError(e));
            return;
        } catch (Exception e) {
            fail("Could not reach the transcriber (" + e.getClass().getSimpleName() + "). Check the connection.");
            return;
        }
        if (text == null || text.trim().length() == 0) {
            handleOffline(pcm);                                // nothing heard: try his own voice prints
            return;
        }
        lastHeard = text.trim();
        lastError = null;
        Ui.line("heard", lastHeard);
        trace("Heard: " + lastHeard);
        updateNotification(lastHeard);

        String[] variants = Store.wakeVariants(this);
        String matched = null;
        for (int i = 0; i < variants.length; i++) {
            if (WakeWord.leading(lastHeard, variants[i])) {
                matched = variants[i];
                break;
            }
        }
        String command;
        if (matched != null) {
            command = WakeWord.strip(lastHeard, matched);
            activeUntil = now + ACTIVE_MS;
        } else if (now < activeUntil) {
            command = lastHeard;
            activeUntil = now + ACTIVE_MS;
        } else {
            return;                                            // not for us
        }
        if (command.trim().length() < 2) return;               // just the name: window is open
        act(command.trim(), pcm);
    }

    /** No connection: match the recording against commands he has already used and run that. */
    private void handleOffline(short[] pcm) {
        Learn.Match m = Learn.match(this, pcm);
        if (m == null) {
            long now = System.currentTimeMillis();
            if (now - lastOfflineSaid > 20000) {
                lastOfflineSaid = now;
                int known = Learn.count(this);
                trace("Offline: not recognised (" + known + " commands learned)");
                Ui.line("heard", "?");
            }
            return;
        }
        lastOfflineSaid = 0;
        Ui.line("heard", m.item.label);
        trace("Offline match: " + m.item.label);
        updateNotification(m.item.label);
        try {
            runAction(new JSONObject(m.item.action));
        } catch (Exception e) {
            fail("That command could not be repeated offline.");
        }
    }

    /** Runs a stored action with no network at all. */
    private void runAction(JSONObject action) {
        String type = action.optString("type", "");
        if ("web_search".equals(type)) {
            finishTurn("That one needs the internet. The phone commands still work offline.");
            return;
        }
        if ("call".equals(type)) {
            Actions.Call call = Actions.placeCall(this, action.optString("contact", ""));
            if (call.candidates != null && call.candidates.size() > 0) {
                pendingCalls = call.candidates;
                pendingUntil = System.currentTimeMillis() + 20000;
            }
            finishTurn(call.said);
            return;
        }
        String said = Actions.run(this, action);
        finishTurn(said == null ? "Done." : said);
    }

    private void act(final String command, final short[] pcm) {
        Ui.line("user", command);
        Store.addHistory(this, "user", command);
        trace("Command: " + command);

        if (pendingCalls != null && System.currentTimeMillis() < pendingUntil) {
            String picked = choose(command);
            if (picked != null) {
                pendingCalls = null;
                finishTurn(Actions.placeCall(this, picked).said);
                return;
            }
            pendingCalls = null;
        }

        JSONObject action = LocalActions.parse(command);
        if (action != null) {
            trace("Phone action: " + action.optString("type"));
            Learn.remember(this, pcm, action.toString(), command);   // so it works offline next time
            if ("web_search".equals(action.optString("type"))) {
                runSearch(action.optString("query", ""));
                return;
            }
            if ("call".equals(action.optString("type"))) {
                Actions.Call call = Actions.placeCall(this, action.optString("contact", ""));
                if (call.candidates != null && call.candidates.size() > 0) {
                    pendingCalls = call.candidates;
                    pendingUntil = System.currentTimeMillis() + 20000;
                }
                finishTurn(call.said);
                return;
            }
            String said = Actions.run(this, action);
            finishTurn(said == null ? "Done." : said);
            return;
        }

        if (!online()) {
            fail("No internet - open questions need it. The phone commands still work.");
            finishTurn(Engine.offlineLine());
            return;
        }
        trace("Asking the AI…");
        final long started = System.currentTimeMillis();
        new Thread(new Runnable() {
            public void run() {
                String answer;
                String problem = null;
                try {
                    answer = Engine.reply(ListenService.this, command);
                } catch (GroqClient.ApiException e) {
                    problem = apiError(e);
                    answer = problem;
                } catch (java.io.IOException e) {
                    problem = "No connection or a very slow network (" + e.getClass().getSimpleName() + ").";
                    answer = problem;
                } catch (Throwable t) {
                    problem = "No answer: " + t.getClass().getSimpleName();
                    answer = problem;
                }
                final String a = answer;
                final String err = problem;
                new android.os.Handler(getMainLooper()).post(new Runnable() {
                    public void run() {
                        long ms = System.currentTimeMillis() - started;
                        if (err != null) {
                            fail(err);
                        } else {
                            lastError = null;
                            trace("Answer received (" + (ms / 1000) + "s)");
                        }
                        finishTurn(a);
                    }
                });
            }
        }).start();
    }

    /** "search it and tell me": look it up and answer from the results. */
    private void runSearch(final String query) {
        trace("Searching the web for: " + query);
        new Thread(new Runnable() {
            public void run() {
                String spoken;
                String screen = null;
                if (!online()) {
                    spoken = "This one needs the internet, and the phone is offline right now.";
                    fail("No internet - the search command needs it.");
                } else {
                    java.util.List<Search.Hit> hits = Search.web(query);
                    if (hits.isEmpty()) {
                        spoken = "I could not find anything useful for that.";
                    } else {
                        try {
                            Engine.WebAnswer w = Engine.webAnswer(query, hits);
                            spoken = w.spoken;
                            screen = w.spoken + "\n\n" + w.sources;
                        } catch (GroqClient.ApiException e) {
                            spoken = apiError(e);
                        } catch (Exception e) {
                            spoken = "I found results but could not summarise them ("
                                    + e.getClass().getSimpleName() + ").";
                        }
                    }
                }
                final String a = spoken;
                final String sc = screen;
                new android.os.Handler(getMainLooper()).post(new Runnable() {
                    public void run() {
                        finishTurn(a, sc);
                    }
                });
            }
        }).start();
    }

    private String choose(String said) {
        if (pendingCalls == null) return null;
        String t = said.toLowerCase(Locale.ROOT);
        String[][] ordinals = {{"first", "1"}, {"one", "1"}, {"1", "1"}, {"ஒண்ணு", "1"}, {"முதல்", "1"},
                {"second", "2"}, {"two", "2"}, {"2", "2"}, {"ரெண்டு", "2"}, {"ரெண்டாவது", "2"},
                {"third", "3"}, {"three", "3"}, {"3", "3"}, {"மூணு", "3"}};
        for (int i = 0; i < ordinals.length; i++) {
            if (t.contains(ordinals[i][0])) {
                int idx = Integer.parseInt(ordinals[i][1]) - 1;
                if (idx >= 0 && idx < pendingCalls.size()) return pendingCalls.get(idx)[1];
            }
        }
        for (int i = 0; i < pendingCalls.size(); i++) {
            String name = pendingCalls.get(i)[0] == null ? "" : pendingCalls.get(i)[0].toLowerCase(Locale.ROOT);
            if (name.length() > 0 && t.contains(name)) return pendingCalls.get(i)[1];
        }
        return null;
    }

    private String apiError(GroqClient.ApiException e) {
        if (e.status == 401 || e.status == 403) return "The AI key was rejected (401).";
        if (e.status == 404) return "The AI model was not found (404).";
        if (e.status == 429) return "The free AI quota is used up for now (429). Try again later.";
        if (e.status == 400) return "The request was refused (400).";
        if (e.status >= 500) return "The AI service had a problem (" + e.status + ").";
        return "No answer from the AI (" + e.status + ").";
    }

    private void trace(String step) {
        lastStep = step;
        Ui.status(step);
    }

    private void finishTurn(String said) {
        finishTurn(said, said);
    }

    private void finishTurn(String said, String screenText) {
        activeUntil = System.currentTimeMillis() + ACTIVE_MS;
        Ui.line("assistant", screenText == null ? said : screenText);
        updateNotification(said);
        Ui.status("Speaking…");
        speak(said);
    }

    private void speak(String text) {
        if (text == null || text.length() == 0) return;
        muteUntil = System.currentTimeMillis() + Speech.estimateMs(text);
        if (speech != null) speech.speak(text);
    }

    private void fail(String english) {
        lastError = english;
        updateNotification(english);
    }

    private boolean online() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            Network n = cm.getActiveNetwork();
            if (n == null) return false;
            NetworkCapabilities c = cm.getNetworkCapabilities(n);
            return c != null && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception e) {
            return true;
        }
    }

    // ----------------------------------------------------------- notification

    private Notification notification(String text) {
        Intent open = new Intent(this, MainActivity.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, flags);
        Intent stop = new Intent(this, ListenService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stop, flags);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("buddy")
                .setContentText(text)
                .setOngoing(true)
                .setContentIntent(pi)
                .addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPi).build());
        return b.build();
    }

    private void updateNotification(String text) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIF_ID, notification(text));
        } catch (Exception ignored) {
        }
    }

    // ---------------------------------------------------------------- helpers

    private void acquireWakeLock() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm == null) return;
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "buddy:listen");
            wakeLock.setReferenceCounted(false);
            wakeLock.acquire();
        } catch (Exception ignored) {
        }
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Exception ignored) {
        }
        wakeLock = null;
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
        }
    }

    public static void start(Context c) {
        Intent i = new Intent(c, ListenService.class).setAction(ACTION_START);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
        else c.startService(i);
    }

    public static void openWindow(Context c) {
        Intent i = new Intent(c, ListenService.class).setAction(ACTION_WINDOW);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
        else c.startService(i);
    }

    public static void stop(Context c) {
        c.startService(new Intent(c, ListenService.class).setAction(ACTION_STOP));
    }
}
