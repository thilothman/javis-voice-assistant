package lk.thiloth.javis;

import android.content.Context;
import android.media.AudioAttributes;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;

import java.util.Locale;

/** Speech out, in English, through the phone's own text-to-speech engine. */
public final class Speech {

    public interface Listener {
        void onReady(boolean ok);
    }

    private TextToSpeech tts;
    private volatile boolean ready;
    private volatile String pending;
    private long lastSpokenAt;
    private final Handler main = new Handler(Looper.getMainLooper());

    public void init(final Context ctx, final Listener listener) {
        try {
            tts = new TextToSpeech(ctx.getApplicationContext(), new TextToSpeech.OnInitListener() {
                public void onInit(final int status) {
                    main.post(new Runnable() {
                        public void run() {
                            configure(status, listener);
                        }
                    });
                }
            });
        } catch (Exception e) {
            ready = false;
            if (listener != null) listener.onReady(false);
        }
        main.postDelayed(new Runnable() {
            public void run() {
                if (!ready && listener != null) listener.onReady(tts != null);
            }
        }, 4000);
    }

    private void configure(int status, Listener listener) {
        if (status != TextToSpeech.SUCCESS || tts == null) {
            ready = false;
            if (listener != null) listener.onReady(false);
            return;
        }
        try {
            tts.setLanguage(Locale.ENGLISH);
            tts.setSpeechRate(0.98f);
            tts.setPitch(1.0f);
            if (android.os.Build.VERSION.SDK_INT >= 21) {
                tts.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build());
            }
            ready = true;
        } catch (Exception e) {
            ready = true;
        }
        if (listener != null) listener.onReady(ready);
        String queued = pending;
        pending = null;
        if (queued != null) speak(queued);
    }

    public boolean isReady() {
        return ready;
    }

    public long lastSpokenAt() {
        return lastSpokenAt;
    }

    public void speak(String text) {
        if (text == null || text.length() == 0) return;
        lastSpokenAt = System.currentTimeMillis();
        if (tts == null || !ready) {
            pending = text;
            return;
        }
        try {
            if (android.os.Build.VERSION.SDK_INT >= 21) {
                Bundle params = new Bundle();
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, "buddy");
            } else {
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, null);
            }
        } catch (Exception ignored) {
        }
    }

    public static long estimateMs(String text) {
        if (text == null) return 1500;
        return Math.max(1600, 95L * text.length() + 700);
    }

    public void stop() {
        try {
            if (tts != null) tts.stop();
        } catch (Exception ignored) {
        }
    }

    public void shutdown() {
        try {
            if (tts != null) {
                tts.stop();
                tts.shutdown();
            }
        } catch (Exception ignored) {
        }
        tts = null;
        ready = false;
    }
}
