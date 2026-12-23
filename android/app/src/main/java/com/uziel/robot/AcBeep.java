package com.uziel.robot;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;

// ❄️ turn the Tornado AC on/off and listen for its beep; retry until it beeps (max 12 tries)
public class AcBeep {
    public interface Done { void done(int tries, String err); }   // tries = -1 → never heard a beep
    static volatile boolean busy = false;

    public static void run(final Context c, final boolean on, final int temp, final int mode, final int max, final Done cb) {
        if (busy) { cb.done(0, "busy"); return; }
        busy = true;
        new Thread(() -> {
            try {
                if (!IrCodes.hasIr(c)) { cb.done(0, "noir"); return; }
                IrCodes.State s = new IrCodes.State(); s.power = on; s.temp = temp; s.mode = mode;
                double base = level(c, 350, null);
                for (int i = 1; i <= max; i++) {
                    String e = IrCodes.send(c, 1, s, IrCodes.K_POWER);
                    if (e != null) { cb.done(0, e); return; }
                    boolean[] beep = {false};
                    level(c, 900, new double[]{base, 0}, beep);
                    if (beep[0]) { cb.done(i, null); return; }
                    Thread.sleep(400);
                }
                cb.done(-1, null);
            } catch (Throwable t) { cb.done(0, String.valueOf(t.getMessage())); }
            finally { busy = false; }
        }).start();
    }

    static double level(Context c, int ms, double[] b) { return level(c, ms, b, null); }

    // records ms of sound; returns the average loudness. When beep[] is given, looks for a short pure tone (1.5–5 kHz) much louder than the room
    static double level(Context c, int ms, double[] b, boolean[] beep) {
        int rate = 16000, n = rate * ms / 1000;
        int min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord r = null;
        try {
            r = new AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, n * 2));
            short[] buf = new short[n];
            r.startRecording();
            int got = 0;
            while (got < n) { int k = r.read(buf, got, n - got); if (k <= 0) break; got += k; }
            double tot = 0; for (int i = 0; i < got; i++) tot += Math.abs(buf[i]);
            double avg = got > 0 ? tot / got : 0;
            if (beep != null) {
                double base = Math.max(b == null ? 0 : b[0], 30);
                int fr = 320; // 20 ms frames
                int hits = 0;
                for (int st = 0; st + fr <= got; st += fr) {
                    double e = 0; for (int i = st; i < st + fr; i++) e += (double) buf[i] * buf[i];
                    double rms = Math.sqrt(e / fr);
                    if (rms < base * 3) { hits = 0; continue; }
                    double best = 0;
                    for (int f = 1500; f <= 5000; f += 125) best = Math.max(best, goertzel(buf, st, fr, f, rate));
                    double ratio = best / (e * fr / 2 + 1);
                    if (ratio > 0.35) { if (++hits >= 3) { beep[0] = true; break; } } else hits = 0;
                }
            }
            return avg;
        } catch (Throwable t) { return 0; }
        finally { try { if (r != null) { r.stop(); r.release(); } } catch (Throwable t) {} }
    }

    static double goertzel(short[] x, int st, int n, double f, int rate) {
        double w = 2 * Math.PI * f / rate, co = 2 * Math.cos(w), s1 = 0, s2 = 0;
        for (int i = st; i < st + n; i++) { double s0 = x[i] + co * s1 - s2; s2 = s1; s1 = s0; }
        return s1 * s1 + s2 * s2 - co * s1 * s2;
    }
}
