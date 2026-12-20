package com.libra.mixer;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.util.Log;

import java.io.OutputStream;
import java.util.List;

/** Motor de reproducción en vivo y de mezcla final. */
public class Mixer {

    public static final int SR = 44100;
    private static final String TAG = "Mezclador";

    public interface Listener {
        void onPosition(double seconds, boolean finished);
    }

    private final Context context;
    private final List<Track> tracks;
    private AudioTrack audioTrack;
    private Thread thread;
    private volatile boolean playing = false;
    private volatile boolean stopFlag = false;
    private volatile double playhead = 0;
    private long playStartFrame = 0;
    private float master = 1f;
    private boolean preferHeadset = false;
    private Listener listener;

    private AudioManager audioManager;
    private AudioManager.OnAudioFocusChangeListener focusListener;
    private volatile boolean hasFocus = false;
    private String routeName = "sistema";

    public Mixer(Context context, List<Track> tracks) {
        this.context = context;
        this.tracks = tracks;
        if (context != null) {
            audioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        }
    }

    public void setListener(Listener l) { this.listener = l; }

    /**
     * Si es true, intenta sacar el sonido por los auriculares conectados
     * (cable, USB o Bluetooth A2DP). Útil al grabar: así el micrófono no capta
     * la reproducción de la línea de tiempo.
     */
    public void setPreferHeadset(boolean b) { this.preferHeadset = b; }

    /** Nombre legible de la salida que se está usando (para diagnóstico). */
    public String getRouteName() { return routeName; }

    public void setMaster(float m) { this.master = m; }

    public float getMaster() { return master; }

    public boolean isPlaying() { return playing; }

    public double getPlayhead() { return playhead; }

    /**
     * Posición que se está oyendo ahora mismo (la del altavoz), no la que se
     * acaba de escribir en el búfer. Es la que usa la preview para ir sincronizada.
     */
    public double getAudiblePlayhead() {
        AudioTrack t = audioTrack;
        if (t != null && playing) {
            try {
                long played = t.getPlaybackHeadPosition() & 0xFFFFFFFFL;
                return (playStartFrame + played) / (double) SR;
            } catch (Exception ignored) {}
        }
        return playhead;
    }

    public void setPlayhead(double p) {
        playhead = Math.max(0, p);
        if (listener != null) listener.onPosition(playhead, false);
    }

    public double totalDuration() {
        double d = 0;
        for (Track t : tracks) d = Math.max(d, t.end());
        return d;
    }

    public synchronized void play(final double from) {
        if (playing) return;
        stopFlag = false;
        playhead = Math.max(0, from);
        playStartFrame = (long) (playhead * SR);

        int minBuf = AudioTrack.getMinBufferSize(SR,
                AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
        if (minBuf < 0) minBuf = SR / 2;
        // Un segundo de margen evita microcortes (voz entrecortada o "robótica")
        // cuando el hilo de mezcla se retrasa un momento.
        int bufBytes = Math.max(minBuf, SR * 4);

        audioTrack = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SR)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build())
                .setBufferSizeInBytes(bufBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build();

        requestFocus();
        audioTrack.setVolume(1f);
        routeOutput(audioTrack);

        audioTrack.play();
        playing = true;
        thread = new Thread(new Runnable() {
            @Override public void run() { runPlayback(); }
        }, "mixer-play");
        thread.start();
    }

    private void requestFocus() {
        if (audioManager == null) return;
        try {
            if (focusListener == null) {
                focusListener = new AudioManager.OnAudioFocusChangeListener() {
                    @Override public void onAudioFocusChange(int change) {
                        if (change == AudioManager.AUDIOFOCUS_LOSS
                                || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                            pause();
                        }
                    }
                };
            }
            int r = audioManager.requestAudioFocus(focusListener,
                    AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
            hasFocus = r == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        } catch (Exception e) {
            Log.w(TAG, "Sin foco de audio: " + e);
        }
    }

    private void abandonFocus() {
        if (audioManager != null && focusListener != null && hasFocus) {
            try { audioManager.abandonAudioFocus(focusListener); } catch (Exception ignored) {}
        }
        hasFocus = false;
    }

    /**
     * Elige la salida. Si se ha pedido auriculares y hay uno conectado, lo fija.
     * Nunca usa Bluetooth SCO (requiere iniciar el perfil de manos libres y suele
     * quedar en silencio); para Bluetooth se deja que el sistema use A2DP.
     */
    private void routeOutput(AudioTrack track) {
        if (context == null) { routeName = "sistema"; return; }
        try {
            AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) { routeName = "sistema"; return; }
            AudioDeviceInfo wired = null, a2dp = null, usb = null;
            for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                switch (d.getType()) {
                    case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
                    case AudioDeviceInfo.TYPE_WIRED_HEADSET:
                        if (wired == null) wired = d;
                        break;
                    case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
                        if (a2dp == null) a2dp = d;
                        break;
                    case AudioDeviceInfo.TYPE_USB_HEADSET:
                    case AudioDeviceInfo.TYPE_USB_DEVICE:
                        if (usb == null) usb = d;
                        break;
                    default:
                        break;
                }
            }
            AudioDeviceInfo dev = wired != null ? wired : (usb != null ? usb : a2dp);
            if (dev == null) {
                routeName = preferHeadset
                        ? "altavoz (sin auriculares)" : "sistema";
                return;
            }
            routeName = dev.getProductName() == null ? "auriculares"
                    : dev.getProductName().toString();
            if (preferHeadset && !track.setPreferredDevice(dev)) {
                // Si el sistema no acepta el dispositivo, seguimos por el enrutado normal.
                routeName = routeName + " (por sistema)";
            }
            Log.i(TAG, "Salida de audio: " + routeName);
        } catch (Exception e) {
            routeName = "sistema";
            Log.w(TAG, "No se pudo enrutar: " + e);
        }
    }

    private void runPlayback() {
        try {
            android.os.Process.setThreadPriority(
                    android.os.Process.THREAD_PRIORITY_URGENT_AUDIO);
        } catch (Exception ignored) {}
        final int block = 1024;
        short[] out = new short[block * 2];
        long framePos = (long) (playhead * SR);
        long endFrame = (long) (totalDuration() * SR);
        int counter = 0;

        AudioTrack at = audioTrack;
        while (!stopFlag && at != null) {
            if (framePos >= endFrame) break;
            int n = (int) Math.min(block, endFrame - framePos);
            mixInto(framePos, n, out);
            if (!writeFully(at, out, n * 2)) break;
            framePos += n;
            playhead = framePos / (double) SR;
            if (listener != null && (counter++ % 4) == 0) {
                listener.onPosition(playhead, false);
            }
        }

        playing = false;
        try {
            at.stop();
        } catch (Exception ignored) {}
        try {
            at.release();
        } catch (Exception ignored) {}
        audioTrack = null;
        abandonFocus();
        if (listener != null) {
            if (stopFlag) listener.onPosition(playhead, false);
            else listener.onPosition(Math.min(playhead, endFrame / (double) SR), true);
        }
    }

    private static boolean writeFully(AudioTrack at, short[] data, int len) {
        int off = 0;
        while (off < len) {
            int w;
            try {
                w = at.write(data, off, len - off);
            } catch (Exception e) {
                return false;
            }
            if (w < 0) return false;
            if (w == 0) {
                try { Thread.sleep(1); } catch (InterruptedException ignored) {}
                continue;
            }
            off += w;
        }
        return true;
    }

    public synchronized void pause() {
        if (!playing) return;
        stopFlag = true;
        Thread t = thread;
        if (t != null) {
            try { t.join(400); } catch (InterruptedException ignored) {}
        }
        thread = null;
        playing = false;
        abandonFocus();
    }

    /** Mezcla un bloque de 'count' frames empezando en el frame 'startFrame'. */
    public void mixInto(long startFrame, int count, short[] out) {
        boolean anySolo = false;
        for (int ti = 0; ti < tracks.size(); ti++) {
            if (tracks.get(ti).solo) { anySolo = true; break; }
        }
        for (int i = 0; i < count; i++) {
            long f = startFrame + i;
            double sec = f / (double) SR;
            float l = 0f, r = 0f;
            for (int ti = 0; ti < tracks.size(); ti++) {
                Track t = tracks.get(ti);
                if (anySolo && !t.solo) continue;
                double local = sec - t.start;
                if (local < 0) continue;
                double d = t.duration();
                if (local >= d) continue;
                double localInLoop = local;
                if (t.loop && t.loopCount > 1 && t.baseDuration() > 0.001) {
                    localInLoop = local % t.baseDuration();
                }
                long lf = (long) (localInLoop * SR);
                long srcFrame = t.trimStart + lf;
                if (srcFrame >= t.trimEnd) continue;
                float g = t.gainAt(local);
                if (g == 0f) continue;
                int idx = (int) (srcFrame * 2);
                if (idx + 1 >= t.pcm.length) continue;
                l += t.pcm[idx] / 32768f * g;
                r += t.pcm[idx + 1] / 32768f * g;
            }
            l *= master;
            r *= master;
            out[i * 2] = (short) (softClip(l) * 32767f);
            out[i * 2 + 1] = (short) (softClip(r) * 32767f);
        }
    }

    /**
     * Limitador suave: por debajo de -0,9 dBFS no toca nada y, por encima,
     * redondea la cresta en vez de recortarla en seco. Así una voz grabada
     * fuerte no se vuelve áspera al mezclarla con otras pistas.
     */
    private static float softClip(float v) {
        float a = Math.abs(v);
        if (a <= 0.9f) return v;
        float y = 0.9f + 0.1f * (float) Math.tanh((a - 0.9f) / 0.1f);
        return v < 0f ? -y : y;
    }

    /** Renderiza toda la mezcla a un WAV en 'os'. */
    public void renderToWav(OutputStream os, Progress progress) throws Exception {
        renderRangeToWav(os, 0, totalDuration(), progress);
    }

    /** Renderiza solo el tramo [fromSec, toSec] de la línea de tiempo. */
    public void renderRangeToWav(OutputStream os, double fromSec, double toSec,
                                 Progress progress) throws Exception {
        double total = Math.max(0, toSec - fromSec);
        if (total <= 0.01) throw new Exception("No hay audio que exportar");
        long totalFrames = (long) (total * SR);
        long startFrame = (long) (Math.max(0, fromSec) * SR);
        WavWriter w = new WavWriter(os, SR, 2, totalFrames);
        w.writeHeader();

        final int block = 4096;
        short[] out = new short[block * 2];
        long pos = 0;
        while (pos < totalFrames) {
            int n = (int) Math.min(block, totalFrames - pos);
            mixInto(startFrame + pos, n, out);
            w.writeShorts(out, n * 2);
            pos += n;
            if (progress != null) {
                progress.onProgress((float) (pos / (double) totalFrames));
            }
            if (Thread.currentThread().isInterrupted()) throw new Exception("Cancelado");
        }
        os.flush();
    }

    public interface Progress {
        void onProgress(float fraction);
    }
}
