package lk.thiloth.javis;

/** Small MFCC front end (16 kHz, 25 ms frames, 10 ms hop) used by the offline matcher. */
public final class Mfcc {

    public static final int SR = 16000;
    public static final int FRAME = 400;
    public static final int HOP = 160;
    public static final int FFTN = 512;
    public static final int NBANDS = 24;
    public static final int NCEP = 12;
    public static final int NDIM = NCEP * 2;

    private static final double[][] FILTER = buildFilters();
    private static final double[] WINDOW = buildWindow();

    private Mfcc() {
    }

    private static double[] buildWindow() {
        double[] w = new double[FRAME];
        for (int i = 0; i < FRAME; i++) {
            w[i] = 0.54 - 0.46 * Math.cos(2 * Math.PI * i / (FRAME - 1));
        }
        return w;
    }

    private static double hzToMel(double hz) {
        return 2595.0 * Math.log10(1.0 + hz / 700.0);
    }

    private static double melToHz(double mel) {
        return 700.0 * (Math.pow(10.0, mel / 2595.0) - 1.0);
    }

    private static double[][] buildFilters() {
        double ml = hzToMel(80), mh = hzToMel(7600);
        double[] pts = new double[NBANDS + 2];
        for (int i = 0; i < pts.length; i++) {
            pts[i] = melToHz(ml + (mh - ml) * i / (NBANDS + 1));
        }
        int bins = FFTN / 2 + 1;
        double[][] f = new double[NBANDS][bins];
        for (int b = 0; b < NBANDS; b++) {
            double lo = pts[b], ce = pts[b + 1], hi = pts[b + 2];
            for (int k = 0; k < bins; k++) {
                double hz = k * (double) SR / FFTN;
                double v = 0;
                if (hz >= lo && hz <= ce) v = (hz - lo) / Math.max(1e-9, ce - lo);
                else if (hz > ce && hz <= hi) v = (hi - hz) / Math.max(1e-9, hi - ce);
                f[b][k] = v;
            }
        }
        return f;
    }

    private static void fft(double[] re, double[] im) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) {
                double t = re[i]; re[i] = re[j]; re[j] = t;
                t = im[i]; im[i] = im[j]; im[j] = t;
            }
        }
        for (int len = 2; len <= n; len <<= 1) {
            double ang = -2 * Math.PI / len;
            double wr = Math.cos(ang), wi = Math.sin(ang);
            for (int i = 0; i < n; i += len) {
                double cr = 1, ci = 0;
                for (int k = 0; k < len / 2; k++) {
                    int a = i + k, b = i + k + len / 2;
                    double xr = re[b] * cr - im[b] * ci;
                    double xi = re[b] * ci + im[b] * cr;
                    re[b] = re[a] - xr; im[b] = im[a] - xi;
                    re[a] += xr; im[a] += xi;
                    double ncr = cr * wr - ci * wi;
                    ci = cr * wi + ci * wr; cr = ncr;
                }
            }
        }
    }

    /** Cepstra plus deltas, each dimension normalised over the utterance. */
    public static float[][] features(short[] pcm) {
        int n = pcm == null ? 0 : pcm.length;
        if (n < FRAME * 2) return new float[0][];
        double[] pre = new double[n];
        pre[0] = pcm[0] / 32768.0;
        for (int i = 1; i < n; i++) pre[i] = pcm[i] / 32768.0 - 0.97 * (pcm[i - 1] / 32768.0);

        int frames = 1 + (n - FRAME) / HOP;
        double[][] cep = new double[frames][NCEP];
        double[] re = new double[FFTN], im = new double[FFTN];
        int bins = FFTN / 2 + 1;
        double[] power = new double[bins];
        double[] logMel = new double[NBANDS];

        for (int f = 0; f < frames; f++) {
            java.util.Arrays.fill(re, 0);
            java.util.Arrays.fill(im, 0);
            int off = f * HOP;
            for (int k = 0; k < FRAME; k++) re[k] = pre[off + k] * WINDOW[k];
            fft(re, im);
            for (int k = 0; k < bins; k++) power[k] = re[k] * re[k] + im[k] * im[k];
            for (int b = 0; b < NBANDS; b++) {
                double s = 0;
                for (int k = 0; k < bins; k++) s += power[k] * FILTER[b][k];
                logMel[b] = Math.log(s + 1e-8);
            }
            for (int c = 0; c < NCEP; c++) {
                double s = 0;
                for (int b = 0; b < NBANDS; b++) {
                    s += logMel[b] * Math.cos(Math.PI * (c + 1) * (b + 0.5) / NBANDS);
                }
                cep[f][c] = s;
            }
        }

        float[][] raw = new float[frames][NDIM];
        for (int f = 0; f < frames; f++) {
            for (int c = 0; c < NCEP; c++) raw[f][c] = (float) cep[f][c];
        }
        for (int f = 0; f < frames; f++) {
            for (int c = 0; c < NCEP; c++) {
                double sum = 0, wsum = 0;
                for (int k = 1; k <= 2; k++) {
                    int a = f - k < 0 ? 0 : f - k;
                    int b = f + k > frames - 1 ? frames - 1 : f + k;
                    sum += k * (cep[b][c] - cep[a][c]);
                    wsum += 2.0 * k * k;
                }
                raw[f][NCEP + c] = (float) (sum / Math.max(1e-9, wsum));
            }
        }
        for (int c = 0; c < NDIM; c++) {
            double mean = 0;
            for (int f = 0; f < frames; f++) mean += raw[f][c];
            mean /= frames;
            double var = 0;
            for (int f = 0; f < frames; f++) {
                double d = raw[f][c] - mean;
                var += d * d;
            }
            double sd = Math.sqrt(var / frames) + 1e-4;
            for (int f = 0; f < frames; f++) raw[f][c] = (float) ((raw[f][c] - mean) / sd);
        }
        return raw;
    }
}
