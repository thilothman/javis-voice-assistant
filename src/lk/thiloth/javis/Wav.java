package lk.thiloth.javis;

/** 16-bit mono PCM WAV for the transcription upload. */
public final class Wav {

    private Wav() {
    }

    public static short[] normalise(short[] pcm) {
        int peak = 0;
        for (int i = 0; i < pcm.length; i++) {
            int v = Math.abs(pcm[i]);
            if (v > peak) peak = v;
        }
        if (peak < 200) return pcm;
        double gain = 22000.0 / peak;
        if (gain > 5.0) gain = 5.0;
        if (gain < 1.05) return pcm;
        short[] out = new short[pcm.length];
        for (int i = 0; i < pcm.length; i++) {
            int v = (int) (pcm[i] * gain);
            if (v > 32767) v = 32767;
            if (v < -32768) v = -32768;
            out[i] = (short) v;
        }
        return out;
    }

    public static short[] withTail(short[] pcm, int sampleRate, int ms) {
        int extra = sampleRate * ms / 1000;
        short[] out = new short[pcm.length + extra];
        System.arraycopy(pcm, 0, out, 0, pcm.length);
        return out;
    }

    public static byte[] wrap(short[] pcm, int len, int sampleRate) {
        int dataBytes = len * 2;
        byte[] out = new byte[44 + dataBytes];
        putAscii(out, 0, "RIFF");
        putInt(out, 4, 36 + dataBytes);
        putAscii(out, 8, "WAVE");
        putAscii(out, 12, "fmt ");
        putInt(out, 16, 16);
        putShort(out, 20, 1);
        putShort(out, 22, 1);
        putInt(out, 24, sampleRate);
        putInt(out, 28, sampleRate * 2);
        putShort(out, 32, 2);
        putShort(out, 34, 16);
        putAscii(out, 36, "data");
        putInt(out, 40, dataBytes);
        for (int i = 0; i < len; i++) {
            short s = pcm[i];
            out[44 + i * 2] = (byte) (s & 0xFF);
            out[45 + i * 2] = (byte) ((s >> 8) & 0xFF);
        }
        return out;
    }

    private static void putAscii(byte[] b, int off, String s) {
        for (int i = 0; i < s.length(); i++) b[off + i] = (byte) s.charAt(i);
    }

    private static void putInt(byte[] b, int off, int v) {
        b[off] = (byte) (v & 0xFF);
        b[off + 1] = (byte) ((v >> 8) & 0xFF);
        b[off + 2] = (byte) ((v >> 16) & 0xFF);
        b[off + 3] = (byte) ((v >> 24) & 0xFF);
    }

    private static void putShort(byte[] b, int off, int v) {
        b[off] = (byte) (v & 0xFF);
        b[off + 1] = (byte) ((v >> 8) & 0xFF);
    }
}
