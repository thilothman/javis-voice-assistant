package lk.thiloth.javis;

import java.util.ArrayDeque;

/** Frame-by-frame speech detector: 20 ms frames in, a finished utterance out. */
public final class Segmenter {

    public static final int FRAME = 320;        // 20 ms at 16 kHz
    private static final int PREROLL = 15;      // 300 ms kept before speech starts
    private static final int MAX_FRAMES = 600;  // 12 s cap
    private static final int MIN_VOICED = 10;   // 200 ms minimum
    private static final int HANG = 60;         // 1.2 s of silence ends the utterance
    private static final int TRIGGER = 4;       // 80 ms of speech to start

    private final ArrayDeque<short[]> pre = new ArrayDeque<short[]>();
    private short[] cur;
    private int curLen;
    private int voiced;
    private int silence;
    private int run;
    private boolean active;
    private double noise = 250;

    public void reset() {
        pre.clear();
        active = false;
        cur = null;
        curLen = 0;
        voiced = 0;
        silence = 0;
        run = 0;
        noise = 250;
    }

    public short[] push(short[] f, int n) {
        double rms = rms(f, n);
        boolean isVoiced = rms > Math.max(noise * 2.5, 260);
        if (!active) {
            if (rms < noise * 2.5) noise = 0.97 * noise + 0.03 * rms;
            if (noise < 60) noise = 60;
            short[] copy = new short[n];
            System.arraycopy(f, 0, copy, 0, n);
            pre.addLast(copy);
            while (pre.size() > PREROLL) pre.removeFirst();
            if (isVoiced) {
                run++;
                if (run >= TRIGGER) begin();
            } else {
                run = 0;
            }
            return null;
        }
        append(f, n);
        if (isVoiced) {
            voiced++;
            silence = 0;
        } else {
            silence++;
        }
        if (silence >= HANG || curLen >= MAX_FRAMES * FRAME) return finish();
        return null;
    }

    public short[] flush() {
        return active ? finish() : null;
    }

    private void begin() {
        active = true;
        cur = new short[MAX_FRAMES * FRAME];
        curLen = 0;
        voiced = run;
        silence = 0;
        for (short[] p : pre) append(p, p.length);
        pre.clear();
    }

    private void append(short[] f, int n) {
        if (curLen + n > cur.length) n = cur.length - curLen;
        if (n <= 0) return;
        System.arraycopy(f, 0, cur, curLen, n);
        curLen += n;
    }

    private short[] finish() {
        short[] out = null;
        if (voiced >= MIN_VOICED && curLen > 0) {
            out = new short[curLen];
            System.arraycopy(cur, 0, out, 0, curLen);
        }
        active = false;
        cur = null;
        curLen = 0;
        voiced = 0;
        silence = 0;
        run = 0;
        pre.clear();
        return out;
    }

    public static double rms(short[] f, int n) {
        double s = 0;
        for (int i = 0; i < n; i++) s += (double) f[i] * f[i];
        return n > 0 ? Math.sqrt(s / n) : 0;
    }
}
