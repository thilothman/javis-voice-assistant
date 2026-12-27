package lk.thiloth.javis;

import android.os.Handler;
import android.os.Looper;

/** Carries lines and status from the listening service to whatever screen is open. */
public final class Ui {

    public interface Listener {
        void onLine(String role, String text);

        void onStatus(String status);
    }

    private static volatile Listener listener;
    private static final Handler H = new Handler(Looper.getMainLooper());

    private Ui() {
    }

    public static void setListener(Listener l) {
        listener = l;
    }

    public static void line(final String role, final String text) {
        H.post(new Runnable() {
            public void run() {
                Listener l = listener;
                if (l != null) l.onLine(role, text);
            }
        });
    }

    public static void status(final String text) {
        H.post(new Runnable() {
            public void run() {
                Listener l = listener;
                if (l != null) l.onStatus(text);
            }
        });
    }
}
