package com.libra.mixer;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Process;

/**
 * Graba del micrófono a PCM mono 16 bits.
 *
 * Usa la frecuencia nativa del dispositivo (normalmente 48 kHz) y una fuente
 * pensada para voz, en vez de forzar 44,1 kHz sobre el camino de captura. Al
 * terminar limpia la toma (quita retumbe/DC y filtra antes de remuestrear) y la
 * convierte al formato interno del proyecto.
 */
public class Recorder {

    public interface Level {
        void onLevel(float peak, double seconds);
    }

    private AudioRecord record;
    private Thread thread;
    private volatile boolean running = false;
    private final Utils.ShortBuilder data = new Utils.ShortBuilder();
    private int sampleRate = Mixer.SR;
    private int audioSource = MediaRecorder.AudioSource.VOICE_RECOGNITION;
    private Level levelListener;

    public void setLevelListener(Level l) { this.levelListener = l; }

    public boolean isRecording() { return running; }

    /** Frecuencia real a la que se está capturando (no la del proyecto). */
    public int getSampleRate() { return sampleRate; }

    public double seconds() {
        synchronized (data) { return data.size() / (double) sampleRate; }
    }

    public void start() throws Exception {
        AudioRecord r = openRecord();
        if (r == null) throw new Exception("Micrófono no disponible");
        record = r;
        try {
            record.startRecording();
        } catch (Exception e) {
            try { record.release(); } catch (Exception ignored) {}
            record = null;
            throw new Exception("Micrófono ocupado");
        }
        running = true;
        thread = new Thread(new Runnable() {
            @Override public void run() { loop(); }
        }, "recorder");
        thread.start();
    }

    /**
     * Prueba primero la fuente de voz y la frecuencia nativa. Así se evita el
     * AGC/realce agresivo de algunas ROMs y el remuestreo interno del sistema,
     * que es lo que solía dejar la voz con bombeo y artefactos metálicos.
     */
    private AudioRecord openRecord() {
        int[] sources = new int[]{
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                MediaRecorder.AudioSource.MIC,
                MediaRecorder.AudioSource.UNPROCESSED,
                MediaRecorder.AudioSource.DEFAULT
        };
        int[] rates = new int[]{48000, 44100, 16000};
        for (int source : sources) {
            for (int rate : rates) {
                int min = AudioRecord.getMinBufferSize(rate,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                if (min <= 0) continue;
                int buf = Math.max(min * 4, rate * 2); // ~1 s, margen para no perder bloques
                AudioRecord r = null;
                try {
                    r = new AudioRecord(source, rate,
                            AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT, buf);
                } catch (Exception ignored) {
                }
                if (r != null && r.getState() == AudioRecord.STATE_INITIALIZED) {
                    sampleRate = rate;
                    audioSource = source;
                    return r;
                }
                if (r != null) {
                    try { r.release(); } catch (Exception ignored) {}
                }
            }
        }
        return null;
    }

    private void loop() {
        final AudioRecord rec = record;
        if (rec == null) return;
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO);
        } catch (Exception ignored) {}

        short[] buf = new short[2048];
        while (running) {
            int n = rec.read(buf, 0, buf.length);
            if (n <= 0) {
                if (!running) break;
                try { Thread.sleep(2); } catch (InterruptedException ignored) {}
                continue;
            }
            float peak = 0f;
            synchronized (data) {
                data.add(buf, 0, n);
            }
            for (int i = 0; i < n; i++) {
                float v = Math.abs(buf[i] / 32768f);
                if (v > peak) peak = v;
            }
            if (levelListener != null) {
                levelListener.onLevel(peak, seconds());
            }
        }
    }

    /** Detiene y devuelve el PCM mono grabado a la frecuencia de captura. */
    public short[] stop() {
        running = false;
        AudioRecord r = record;
        record = null;
        // stop() desbloquea un read() que estuviera esperando.
        if (r != null) {
            try { r.stop(); } catch (Exception ignored) {}
        }
        Thread t = thread;
        if (t != null) {
            try { t.join(800); } catch (InterruptedException ignored) {}
        }
        thread = null;
        if (r != null) {
            try { r.release(); } catch (Exception ignored) {}
        }
        synchronized (data) {
            return data.toArray();
        }
    }

    public void cancel() {
        running = false;
        AudioRecord r = record;
        record = null;
        if (r != null) {
            try { r.stop(); } catch (Exception ignored) {}
        }
        Thread t = thread;
        if (t != null) {
            try { t.join(600); } catch (InterruptedException ignored) {}
        }
        thread = null;
        if (r != null) {
            try { r.release(); } catch (Exception ignored) {}
        }
        synchronized (data) { data.clear(); }
    }

    /**
     * Limpia la toma y la convierte a estéreo @ Mixer.SR.
     * 'srcRate' es la frecuencia real de captura que devolvió {@link #getSampleRate()}.
     */
    public static Track toTrack(String name, short[] mono, int srcRate, int color) {
        short[] clean = prepareMono(mono, srcRate);
        // Deja un poco de margen: una toma que llega al tope suena áspera al
        // mezclarla y, si se suma con música, el recorte se nota mucho más.
        int peak = 0;
        for (short v : clean) {
            int a = v < 0 ? -(int) v : v;
            if (a > peak) peak = a;
        }
        int ceiling = (int) (32767 * 0.89); // ~ -1 dBFS
        if (peak > ceiling) {
            double g = ceiling / (double) peak;
            for (int i = 0; i < clean.length; i++) {
                clean[i] = (short) Math.round(clean[i] * g);
            }
        }
        short[] st = new short[clean.length * 2];
        for (int i = 0; i < clean.length; i++) {
            st[i * 2] = clean[i];
            st[i * 2 + 1] = clean[i];
        }
        Track t = new Track();
        t.name = name;
        t.pcm = st;
        t.frames = clean.length;
        t.trimStart = 0;
        t.trimEnd = clean.length;
        t.color = color;
        t.computePeaks();
        return t;
    }

    private static short[] prepareMono(short[] in, int srcRate) {
        if (in == null || in.length == 0) return new short[0];
        if (srcRate <= 0) srcRate = Mixer.SR;
        short[] out = in;
        // Quita DC/retumbe por debajo de la voz.
        out = highPass(out, srcRate, 70.0);
        // Antes de bajar de 48 kHz a 44,1 kHz hay que quitar lo que no cabe:
        // si no, ese contenido vuelve como ruido metálico (aliasing).
        if (srcRate > Mixer.SR) {
            double fc = Mixer.SR * 0.45; // ~19,8 kHz
            out = lowPass(out, srcRate, fc);
            out = lowPass(out, srcRate, fc);
        }
        if (srcRate != Mixer.SR) out = resampleLinear(out, srcRate, Mixer.SR);
        return out;
    }

    /** Filtro paso alto de 2º orden (Butterworth) aplicado en sitio. */
    private static short[] highPass(short[] data, int rate, double fc) {
        double w0 = 2.0 * Math.PI * fc / rate;
        double cos = Math.cos(w0);
        double alpha = Math.sin(w0) / (2.0 * 0.7071067811865476);
        double a0 = 1.0 + alpha;
        double b0 = (1.0 + cos) / (2.0 * a0);
        double b1 = -(1.0 + cos) / a0;
        double b2 = (1.0 + cos) / (2.0 * a0);
        double a1 = (-2.0 * cos) / a0;
        double a2 = (1.0 - alpha) / a0;

        double x1 = data[0], x2 = data[0], y1 = 0.0, y2 = 0.0;
        for (int i = 0; i < data.length; i++) {
            double x = data[i];
            double y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
            x2 = x1; x1 = x;
            y2 = y1; y1 = y;
            data[i] = toShort(y);
        }
        return data;
    }

    /** Filtro paso bajo de 2º orden (Butterworth) aplicado en sitio. */
    private static short[] lowPass(short[] data, int rate, double fc) {
        if (fc >= rate * 0.499) return data;
        double w0 = 2.0 * Math.PI * fc / rate;
        double cos = Math.cos(w0);
        double alpha = Math.sin(w0) / (2.0 * 0.7071067811865476);
        double a0 = 1.0 + alpha;
        double b0 = (1.0 - cos) / (2.0 * a0);
        double b1 = (1.0 - cos) / a0;
        double b2 = (1.0 - cos) / (2.0 * a0);
        double a1 = (-2.0 * cos) / a0;
        double a2 = (1.0 - alpha) / a0;

        double x1 = data[0], x2 = data[0], y1 = 0.0, y2 = 0.0;
        for (int i = 0; i < data.length; i++) {
            double x = data[i];
            double y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
            x2 = x1; x1 = x;
            y2 = y1; y1 = y;
            data[i] = toShort(y);
        }
        return data;
    }

    /**
     * Remuestreo lineal después del filtro antialias. Para voz es suficiente
     * y mucho más rápido que una convolución sinc por muestra.
     */
    private static short[] resampleLinear(short[] in, int inRate, int outRate) {
        if (in.length == 0 || inRate == outRate) return in;
        int outLen = (int) Math.round(in.length * (double) outRate / inRate);
        if (outLen < 1) outLen = 1;
        short[] out = new short[outLen];
        double step = (double) inRate / outRate;
        for (int i = 0; i < outLen; i++) {
            double pos = i * step;
            int i0 = (int) pos;
            if (i0 >= in.length) i0 = in.length - 1;
            int i1 = Math.min(in.length - 1, i0 + 1);
            double frac = pos - i0;
            double v = in[i0] + (in[i1] - in[i0]) * frac;
            out[i] = toShort(v);
        }
        return out;
    }

    private static short toShort(double v) {
        if (v > 32767.0) v = 32767.0;
        if (v < -32768.0) v = -32768.0;
        return (short) Math.round(v);
    }
}
