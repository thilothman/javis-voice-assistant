package lk.thiloth.javis;

import android.content.Context;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Learns his own voice. Every time a command is understood while the phone is online, the audio
 * and the action it produced are kept. Later, with no connection at all, the same words are
 * matched against those recordings and the stored action runs. Nothing has to be set up and no
 * phrase list is ever shown to him: the offline commands are exactly the ones he has already used.
 */
public final class Learn {

    private static final int MAGIC = 0x42554455;   // "BUDU"
    private static final int MAX_ITEMS = 60;
    private static final int MAX_PER_ACTION = 3;
    /** Same voice, same words land around 0.1-0.3; a different voice or different words 0.6+. */
    public static final float ACCEPT = 0.55f;

    public static final class Item {
        public final String action;
        public final String label;
        public final float[][] f;
        Item(String a, String l, float[][] f) { action = a; label = l; this.f = f; }
    }

    private static volatile List<Item> cache;
    private static final Object LOCK = new Object();

    private Learn() {
    }

    private static File file(Context c) {
        return new File(c.getFilesDir(), "learned.bin");
    }

    public static List<Item> load(Context c) {
        List<Item> have = cache;
        if (have != null) return have;
        List<Item> out = new ArrayList<Item>();
        File f = file(c);
        if (f.exists()) {
            DataInputStream d = null;
            try {
                d = new DataInputStream(new BufferedInputStream(new FileInputStream(f)));
                if (d.readInt() == MAGIC) {
                    int n = d.readInt();
                    for (int i = 0; i < n; i++) {
                        String label = d.readUTF();
                        String action = d.readUTF();
                        int rows = d.readShort() & 0xFFFF;
                        int cols = d.readShort() & 0xFFFF;
                        if (rows < 4 || cols < 1 || rows > 4000) break;
                        float[][] m = new float[rows][cols];
                        for (int r = 0; r < rows; r++) {
                            for (int k = 0; k < cols; k++) m[r][k] = d.readFloat();
                        }
                        out.add(new Item(action, label, m));
                    }
                }
            } catch (Exception ignored) {
            } finally {
                try { if (d != null) d.close(); } catch (Exception ignored) { }
            }
        }
        cache = out;
        return out;
    }

    /** Keeps one recording per command shape, up to a few per action. Cheap and safe to call often. */
    public static void remember(Context c, short[] pcm, String actionJson, String label) {
        if (pcm == null || actionJson == null || actionJson.length() < 5) return;
        if (label == null) label = "";
        float[][] q = Mfcc.features(Wav.normalise(pcm));
        if (q.length < 8) return;
        synchronized (LOCK) {
            List<Item> items = new ArrayList<Item>(load(c));
            int sameAction = 0;
            for (int i = 0; i < items.size(); i++) {
                Item it = items.get(i);
                if (!it.action.equals(actionJson)) continue;
                sameAction++;
                if (dtw(it.f, q) < 0.30f) return;          // already have this one
            }
            if (sameAction >= MAX_PER_ACTION) {
                for (int i = items.size() - 1; i >= 0; i--) {
                    if (items.get(i).action.equals(actionJson)) { items.remove(i); break; }
                }
            }
            items.add(new Item(actionJson, label, q));
            while (items.size() > MAX_ITEMS) items.remove(0);
            save(c, items);
            cache = items;
        }
    }

    private static void save(Context c, List<Item> items) {
        DataOutputStream d = null;
        try {
            d = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(file(c))));
            d.writeInt(MAGIC);
            d.writeInt(items.size());
            for (int i = 0; i < items.size(); i++) {
                Item it = items.get(i);
                d.writeUTF(it.label);
                d.writeUTF(it.action);
                d.writeShort(it.f.length);
                d.writeShort(it.f[0].length);
                for (float[] row : it.f) {
                    for (float v : row) d.writeFloat(v);
                }
            }
            d.flush();
        } catch (Exception ignored) {
        } finally {
            try { if (d != null) d.close(); } catch (Exception ignored) { }
        }
    }

    public static final class Match {
        public final Item item;
        public final float score;
        public final float second;
        Match(Item i, float s, float second) { this.item = i; this.score = s; this.second = second; }
    }

    /** Best learned command for this recording, or null when nothing is close enough. */
    public static Match match(Context c, short[] pcm) {
        List<Item> items = load(c);
        if (items.isEmpty() || pcm == null) return null;
        float[][] q = Mfcc.features(Wav.normalise(pcm));
        if (q.length < 8) return null;
        float best = 99f, second = 99f;
        Item bi = null;
        for (int i = 0; i < items.size(); i++) {
            Item it = items.get(i);
            float s = dtw(it.f, q);
            if (s < best) {
                second = best;
                best = s;
                bi = it;
            } else if (s < second) {
                second = s;
            }
        }
        if (bi == null || best > ACCEPT) return null;
        if (second < 90f && best > second * 0.80f) return null;    // too close to call
        return new Match(bi, best, second);
    }

    public static int count(Context c) {
        return load(c).size();
    }

    static float dtw(float[][] t, float[][] q) {
        int n = t.length, m = q.length;
        if (n < 3 || m < 3) return 99f;
        double[] prev = new double[m], cur = new double[m];
        for (int i = 0; i < n; i++) {
            float[] ti = t[i];
            for (int j = 0; j < m; j++) {
                float[] qj = q[j];
                int dim = Math.min(ti.length, qj.length);
                double cost = 0;
                for (int k = 0; k < dim; k++) {
                    double d = ti[k] - qj[k];
                    cost += d * d;
                }
                cost /= Math.max(1, dim);
                if (i == 0) {
                    cur[j] = cost;
                } else {
                    double a = j > 0 ? cur[j - 1] : Double.MAX_VALUE;
                    double b = prev[j];
                    double cc = j > 0 ? prev[j - 1] : Double.MAX_VALUE;
                    cur[j] = cost + Math.min(a, Math.min(b, cc));
                }
            }
            double[] sw = prev; prev = cur; cur = sw;
        }
        double best = Double.MAX_VALUE;
        for (int j = 0; j < m; j++) if (prev[j] < best) best = prev[j];
        return (float) (best / n);
    }
}
