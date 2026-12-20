package com.libra.mixer;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;

import java.nio.ByteBuffer;

/**
 * Previsualización del vídeo: decodifica la pista de vídeo directamente sobre
 * el Surface de un SurfaceView y la mantiene sincronizada con la línea de
 * tiempo (cursor del mezclador cuando suena, fotograma pedido cuando no).
 */
public final class VideoPreview implements SurfaceHolder.Callback {

    /** Tolerancia: dos fotogramas por debajo del objetivo se descartan. */
    private static final long DROP_US = 30000;

    private final Context ctx;
    private final SurfaceView view;
    private final ImageFxView imageView;
    private final View fadeView;
    private final Mixer mixer;
    private final float[] fx = new float[4];

    private volatile Surface surface;
    private volatile Thread thread;
    private volatile boolean running;

    private volatile java.util.List<Track> tracks = new java.util.ArrayList<Track>();
    private volatile double requestedSec = 0;
    private volatile boolean hasRequest = false;

    // --- estado del hilo decodificador ---
    private MediaExtractor ex;
    private MediaCodec codec;
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    private Uri openUri;
    private Surface openSurface;
    private boolean inputDone;
    private long lastTargetUs = Long.MIN_VALUE;
    private boolean lastPlaying = false;
    private long lastRenderedUs = -1;
    private boolean visible = true;

    // --- imagen fija y efectos (fundido/deslizar/zoom) ---
    private Track shownImage;
    /** Tamaño del lienzo de salida (el mismo que el MP4 exportado). */
    private volatile int canvasW, canvasH;
    private float lastAlpha = -1f, lastDx = 0f, lastDy = 0f, lastScale = 1f;
    private boolean lastVideoFx = false;
    /** Última actualización de efectos pendiente (se agrupan por fotograma). */
    private Runnable fxTask;
    private boolean fxQueued;

    public VideoPreview(Context ctx, SurfaceView view, ImageFxView imageView,
                        View fadeView, Mixer mixer) {
        this.ctx = ctx;
        this.view = view;
        this.imageView = imageView;
        this.fadeView = fadeView;
        this.mixer = mixer;
        view.getHolder().addCallback(this);
        // El hilo arranca ya: las fotos no necesitan Surface y el vídeo espera
        // a que el SurfaceView esté listo (aunque empiece oculto).
        startLoop();
    }

    private void startLoop() {
        if (running) return;
        running = true;
        thread = new Thread(new Runnable() {
            @Override public void run() { loop(); }
        }, "video-preview");
        thread.start();
    }

    /** Pistas de la línea de tiempo: se muestra la que esté activa en cada momento. */
    public void setTracks(java.util.List<Track> list) {
        java.util.ArrayList<Track> copy = new java.util.ArrayList<Track>();
        if (list != null) for (Track t : list) if (t != null && t.hasVisual()) copy.add(t);
        java.util.List<Track> old = tracks;
        boolean same = old != null && old.size() == copy.size();
        if (same) {
            for (int i = 0; i < copy.size(); i++) {
                if (old.get(i) != copy.get(i)) { same = false; break; }
            }
        }
        tracks = copy;
        if (!same) {
            lastTargetUs = Long.MIN_VALUE;
            lastRenderedUs = -1;
            lastVideoFx = false;
            lastAlpha = -1f;
        }
        requestedSec = mixer.getPlayhead();
        hasRequest = true;
        if (copy.isEmpty()) closeCodec();
    }

    /**
     * Pista de vídeo visible en 'sec': la última de la lista que esté activa
     * (si dos se solapan, se ve la que está más abajo en la línea de tiempo).
     */
    private Track activeAt(double sec) {
        java.util.List<Track> list = tracks;
        Track best = null;
        for (int i = 0; i < list.size(); i++) {
            Track t = list.get(i);
            if (t.hasVisual() && sec >= t.start - 0.001 && sec < t.end()) best = t;
        }
        return best;
    }

    /** Fija el tamaño del lienzo para que los desplazamientos cuadren al exportar. */
    public void setCanvasSize(int w, int h) {
        if (w == canvasW && h == canvasH) return;
        canvasW = w;
        canvasH = h;
        invalidateFx();
    }

    /** Fotograma correspondiente a un instante de la línea de tiempo. */
    public void showAt(double timelineSec) {
        requestedSec = Math.max(0, timelineSec);
        hasRequest = true;
    }

    public void release() {
        running = false;
        Thread t = thread;
        thread = null;
        if (t != null) {
            try { t.join(700); } catch (InterruptedException ignored) {}
        }
        closeCodec();
    }

    // ------------- ciclo del Surface -------------

    @Override public void surfaceCreated(SurfaceHolder h) { attach(h.getSurface()); }

    @Override public void surfaceChanged(SurfaceHolder h, int format, int w, int hh) {
        attach(h.getSurface());
    }

    @Override public void surfaceDestroyed(SurfaceHolder h) {
        surface = null;
        closeCodec();
    }

    private void attach(Surface s) {
        surface = s;
        startLoop();
    }

    // ------------- bucle -------------

    private void loop() {
        while (running) {
            try {
                Surface s = surface;
                boolean playing = mixer.isPlaying();
                double target = playing ? mixer.getAudiblePlayhead() : requestedSec;
                Track t = activeAt(target);
                if (t == null) {
                    closeCodec();
                    setVisible(false);
                    hideImage();
                    setBlackout(0f);
                    lastVideoFx = false;
                    sleep(120);
                    continue;
                }
                if (t.hasImage()) {
                    // Foto fija: se pinta en un ImageView encima del Surface,
                    // así se le pueden aplicar opacidad, desplazamiento y zoom.
                    closeCodec();
                    setVisible(false);
                    showImage(t);
                    setBlackout(0f);
                    lastVideoFx = false;
                    t.visualAt(target - t.start, fx);
                    postImageFrame(t, fx);
                    sleep(playing ? 16 : 35);
                    continue;
                }
                if (s == null) {
                    // El Surface aún no está listo: se mantiene el último estado.
                    hideImage();
                    setVisible(false);
                    sleep(80);
                    continue;
                }
                hideImage();
                setVisible(true);
                if (codec == null || openUri == null || !t.videoUri.equals(openUri)
                        || s != openSurface) {
                    open(t, s);
                }
                t.visualAt(target - t.start, fx);
                applyVideoFx(fx);
                if (!playing && !hasRequest) { sleep(120); continue; }

                double srcSec = target - t.start + t.trimStart / (double) Mixer.SR;
                if (srcSec < -0.01) {
                    // Todavía no empieza esta pista: pantalla negra.
                    setVisible(false);
                    sleep(60);
                    continue;
                }
                setVisible(true);
                long targetUs = (long) (srcSec * 1000000L);
                // Si el vídeo es más corto que su audio, se queda en el último
                // fotograma en vez de ponerse en negro.
                if (t.videoDurationSec > 0) {
                    long maxUs = (long) (t.videoDurationSec * 1000000L);
                    if (targetUs > maxUs) targetUs = maxUs;
                }
                if (targetUs < 0) targetUs = 0;

                if (playing != lastPlaying) {
                    lastPlaying = playing;
                    if (!playing) seekTo(targetUs);   // al pausar, clavar el fotograma
                }
                if (lastTargetUs == Long.MIN_VALUE
                        || targetUs + 250000 < lastTargetUs
                        || targetUs > lastTargetUs + 1500000) {
                    seekTo(targetUs);
                    lastRenderedUs = -1;
                }
                lastTargetUs = targetUs;

                if (playing) renderPaced(targetUs, t.videoDurationSec);
                else renderClosest(targetUs);
                sleep(playing ? 4 : 90);
            } catch (Throwable e) {
                closeCodec();
                sleep(250);
            }
        }
    }

    private void open(Track t, Surface s) {
        closeCodec();
        try {
            MediaExtractor e = new MediaExtractor();
            e.setDataSource(ctx, t.videoUri, null);
            int idx = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < e.getTrackCount(); i++) {
                MediaFormat f = e.getTrackFormat(i);
                String m = f.getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("video/")) { idx = i; fmt = f; break; }
            }
            if (idx < 0 || fmt == null) { e.release(); return; }
            e.selectTrack(idx);

            MediaCodec c = MediaCodec.createDecoderByType(
                    fmt.getString(MediaFormat.KEY_MIME));
            c.configure(fmt, s, null, 0);
            c.start();

            ex = e;
            codec = c;
            openUri = t.videoUri;
            openSurface = s;
            inputDone = false;
            lastTargetUs = Long.MIN_VALUE;
            lastRenderedUs = -1;
        } catch (Exception ignored) {
            closeCodec();
        }
    }

    private void closeCodec() {
        if (codec != null) {
            try { codec.stop(); } catch (Exception ignored) {}
            try { codec.release(); } catch (Exception ignored) {}
            codec = null;
        }
        if (ex != null) {
            try { ex.release(); } catch (Exception ignored) {}
            ex = null;
        }
        openUri = null;
        openSurface = null;
        lastTargetUs = Long.MIN_VALUE;
        lastRenderedUs = -1;
    }

    private void seekTo(long us) {
        try {
            codec.flush();
            ex.seekTo(us, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            inputDone = false;
            lastRenderedUs = -1;
        } catch (Exception e) {
            closeCodec();
        }
    }

    private void feed() {
        if (inputDone || codec == null || ex == null) return;
        int inIdx = codec.dequeueInputBuffer(0);
        if (inIdx < 0) return;
        ByteBuffer ib = codec.getInputBuffer(inIdx);
        if (ib == null) {
            codec.queueInputBuffer(inIdx, 0, 0, 0, 0);
            return;
        }
        ib.clear();
        int size = ex.readSampleData(ib, 0);
        if (size < 0) {
            codec.queueInputBuffer(inIdx, 0, 0, 0,
                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            inputDone = true;
        } else {
            long pts = ex.getSampleTime();
            codec.queueInputBuffer(inIdx, 0, size, pts, 0);
            ex.advance();
        }
    }

    /**
     * Reproducción: cada fotograma se programa para el instante que le toca
     * según el reloj de audio. Si el decodificador se retrasa, se tiran los
     * fotogramas viejos; nunca se adelanta (eso causaba el efecto "rápido").
     */
    private void renderPaced(long targetUs, double videoDurSec) {
        long nowNs = System.nanoTime();
        long maxUs = videoDurSec > 0 ? (long) (videoDurSec * 1000000L) : Long.MAX_VALUE;
        for (int guard = 0; guard < 240; guard++) {
            feed();
            int outIdx = codec.dequeueOutputBuffer(info, 3000);
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) continue;
            if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (inputDone) return;
                continue;
            }
            if (outIdx < 0) continue;
            long pts = info.presentationTimeUs;
            boolean end = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
            if (info.size == 0 && end) {
                codec.releaseOutputBuffer(outIdx, false);
                inputDone = true;
                return;
            }
            if (pts + 90000 < targetUs) {
                // Más de 90 ms tarde: no se pinta.
                codec.releaseOutputBuffer(outIdx, false);
                lastRenderedUs = pts;
                if (end) inputDone = true;
                continue;
            }
            long when = pts;
            if (when > maxUs) when = maxUs;
            long delay = when - targetUs;
            if (delay < 0) delay = 0;
            codec.releaseOutputBuffer(outIdx, nowNs + delay * 1000L);
            lastRenderedUs = pts;
            if (end) inputDone = true;
            return;
        }
    }

    /** Decodifica y pinta el fotograma más cercano a 'targetUs' (en pausa). */
    private void renderClosest(long targetUs) {
        for (int guard = 0; guard < 240; guard++) {
            feed();
            int outIdx = codec.dequeueOutputBuffer(info, 4000);
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) continue;
            if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (inputDone) return;
                continue;
            }
            if (outIdx < 0) continue;

            long pts = info.presentationTimeUs;
            boolean end = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
            if (info.size == 0 && end) {
                codec.releaseOutputBuffer(outIdx, false);
                inputDone = true;
                return;
            }
            if (pts + DROP_US < targetUs) {
                // Fotograma viejo (búsqueda hacia delante): se tira sin pintar.
                codec.releaseOutputBuffer(outIdx, false);
                lastRenderedUs = pts;
                if (end) inputDone = true;
                continue;
            }
            codec.releaseOutputBuffer(outIdx, true);
            lastRenderedUs = pts;
            if (end) inputDone = true;
            return;
        }
    }

    /** Muestra la foto de una pista (solo cambia el bitmap cuando cambia la pista). */
    private void showImage(final Track t) {
        if (t == shownImage) return;
        shownImage = t;
        lastAlpha = -1f;
    }

    /** Fuerza a repintar los efectos en la próxima iteración (p. ej. al cambiar el tamaño). */
    public void invalidateFx() {
        lastAlpha = -1f;
        lastVideoFx = false;
    }

    /** Oculta la capa de foto (sin tocar el bitmap para poder reutilizarlo). */
    private void hideImage() {
        if (shownImage == null) return;
        shownImage = null;
        view.post(new Runnable() {
            @Override public void run() {
                if (imageView != null) imageView.setVisibility(View.GONE);
            }
        });
    }

    /** Pinta la foto con su colocación y el efecto del instante actual. */
    private void postImageFrame(final Track t, float[] f) {
        final float alpha = f[0], dx = f[1], dy = f[2], scale = f[3];
        postFx(new Runnable() {
            @Override public void run() {
                if (fadeView != null) fadeView.setVisibility(View.GONE);
                if (imageView == null) return;
                if (imageView.getVisibility() != View.VISIBLE) {
                    imageView.setVisibility(View.VISIBLE);
                }
                imageView.setFrame(t, alpha, dx, dy, scale);
            }
        });
    }

    /**
     * Aplica el efecto al vídeo. El fundido se hace con una capa negra encima
     * (el Surface no siempre admite alfa) y el desplazamiento/zoom moviendo la
     * propia vista del Surface.
     */
    private void applyVideoFx(float[] f) {
        final float alpha = f[0], dx = f[1], dy = f[2], scale = f[3];
        if (lastVideoFx && near(lastAlpha, alpha) && near(lastDx, dx)
                && near(lastDy, dy) && near(lastScale, scale)) return;
        lastVideoFx = true;
        lastAlpha = alpha;
        lastDx = dx;
        lastDy = dy;
        lastScale = scale;
        postFx(new Runnable() {
            @Override public void run() {
                if (fadeView != null) {
                    float a = 1f - alpha;
                    if (a < 0f) a = 0f;
                    if (a > 1f) a = 1f;
                    fadeView.setAlpha(a);
                    fadeView.setVisibility(a <= 0.01f ? View.GONE : View.VISIBLE);
                }
                float cw = canvasW > 0 ? canvasW : view.getWidth();
                float chh = canvasH > 0 ? canvasH : view.getHeight();
                view.setScaleX(scale);
                view.setScaleY(scale);
                view.setTranslationX(dx * cw);
                view.setTranslationY(dy * chh);
            }
        });
    }

    /** Capa negra sobre el vídeo: alpha 0 = invisible, 1 = negro total. */
    private void setBlackout(final float alpha) {
        if (fadeView == null) return;
        postFx(new Runnable() {
            @Override public void run() {
                float a = alpha < 0f ? 0f : (alpha > 1f ? 1f : alpha);
                fadeView.setAlpha(a);
                fadeView.setVisibility(a <= 0.01f ? View.GONE : View.VISIBLE);
            }
        });
    }

    /**
     * Encola una actualización visual en el hilo de interfaz, pero solo deja
     * una pendiente: si llegan varias antes de pintar, gana la última. Así un
     * fundido a 60 Hz no satura la cola de mensajes.
     */
    private void postFx(final Runnable r) {
        synchronized (this) {
            fxTask = r;
            if (fxQueued) return;
            fxQueued = true;
        }
        view.post(new Runnable() {
            @Override public void run() {
                Runnable task;
                synchronized (VideoPreview.this) {
                    task = fxTask;
                    fxTask = null;
                    fxQueued = false;
                }
                if (task != null) task.run();
            }
        });
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 0.008f;
    }

    private void setVisible(final boolean v) {
        if (v == visible) return;
        visible = v;
        view.post(new Runnable() {
            @Override public void run() {
                view.setVisibility(v ? View.VISIBLE : View.INVISIBLE);
            }
        });
    }

    private void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
    }
}
