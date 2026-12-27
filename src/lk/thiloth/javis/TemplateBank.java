package lk.thiloth.javis;

import android.content.Context;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Offline keyword bank. Each entry is a template (MFCC frames) built from spoken phrase audio;
 * a recording is matched against every template with subsequence DTW, which lets the phrase sit
 * anywhere inside what he said ("buddy, open the camera please" still matches "camera").
 */
public final class TemplateBank {

    public static final int MAGIC = 0x42554454;   // "BUDT"

    public static final class Tpl {
        public final String key;
        public final float[][] f;
        Tpl(String k, float[][] f) { this.key = k; this.f = f; }
    }

    public static final class Hit {
        public final String key;
        public final float score;
        public final int pos;
        Hit(String k, float s, int p) { key = k; score = s; pos = p; }
        public String toString() { return key + "=" + String.format(java.util.Locale.US, "%.2f", score) + "@" + pos; }
    }

    private final List<Tpl> tpls = new ArrayList<Tpl>();

    public int size() { return tpls.size(); }

    public static TemplateBank load(Context ctx) {
        TemplateBank b = new TemplateBank();
        InputStream in = null;
        try {
            in = ctx.getAssets().open("templates.bin");
            b.read(in);
        } catch (Exception ignored) {
        } finally {
            close(in);
        }
        File f = new File(ctx.getFilesDir(), "contacts.bin");
        if (f.exists()) {
            FileInputStream fi = null;
            try {
                fi = new FileInputStream(f);
                b.read(fi);
            } catch (Exception ignored) {
            } finally {
                close(fi);
            }
        }
        return b;
    }

    private static void close(java.io.Closeable c) {
        try { if (c != null) c.close(); } catch (Exception ignored) { }
    }

    public void read(InputStream in) throws java.io.IOException {
        DataInputStream d = new DataInputStream(new BufferedInputStream(in));
        int magic = d.readInt();
        if (magic != MAGIC) return;
        int n = d.readInt();
        for (int i = 0; i < n; i++) {
            String key = d.readUTF();
            int rows = d.readShort() & 0xFFFF;
            int cols = d.readShort() & 0xFFFF;
            float[][] f = new float[rows][cols];
            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < cols; c++) f[r][c] = d.readFloat();
            }
            if (rows > 3 && cols > 0) tpls.add(new Tpl(key, f));
        }
    }

    /** Best score per key, sorted by how well they match. */
    public List<Hit> match(float[][] q) {
        Map<String, Hit> best = new HashMap<String, Hit>();
        for (int i = 0; i < tpls.size(); i++) {
            Tpl t = tpls.get(i);
            float[] r = dtw(t.f, q);
            Hit old = best.get(t.key);
            if (old == null || r[0] < old.score) best.put(t.key, new Hit(t.key, r[0], (int) r[1]));
        }
        List<Hit> out = new ArrayList<Hit>(best.values());
        java.util.Collections.sort(out, new java.util.Comparator<Hit>() {
            public int compare(Hit a, Hit b) { return Float.compare(a.score, b.score); }
        });
        return out;
    }

    /** Score for one key only, or 99 when it is not in the bank. */
    public float scoreOf(String key, float[][] q) {
        float best = 99f;
        for (int i = 0; i < tpls.size(); i++) {
            Tpl t = tpls.get(i);
            if (!t.key.equals(key)) continue;
            float[] r = dtw(t.f, q);
            if (r[0] < best) best = r[0];
        }
        return best;
    }

    private static float dist(float[] a, float[] b) {
        float s = 0;
        int n = Math.min(a.length, b.length);
        for (int i = 0; i < n; i++) {
            float d = a[i] - b[i];
            s += d * d;
        }
        return s / Math.max(1, n);
    }

    /** Subsequence DTW: the template may start and end anywhere inside the recording. */
    private static float[] dtw(float[][] t, float[][] q) {
        int n = t.length, m = q.length;
        if (n < 3 || m < 3) return new float[]{99f, 0};
        double[] prev = new double[m];
        double[] cur = new double[m];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < m; j++) {
                double cost = dist(t[i], q[j]);
                if (i == 0) {
                    cur[j] = cost;
                } else {
                    double a = j > 0 ? cur[j - 1] : Double.MAX_VALUE;
                    double b = prev[j];
                    double c = j > 0 ? prev[j - 1] : Double.MAX_VALUE;
                    cur[j] = cost + Math.min(a, Math.min(b, c));
                }
            }
            double[] swap = prev; prev = cur; cur = swap;
        }
        double best = Double.MAX_VALUE;
        int pos = 0;
        for (int j = 0; j < m; j++) {
            if (prev[j] < best) { best = prev[j]; pos = j; }
        }
        return new float[]{(float) (best / n), pos};
    }
}
