package com.libra.mixer;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.List;

/**
 * Exporta la mezcla a MP4: la imagen del vídeo se copia tal cual (sin
 * recomprimir, así no se pierde calidad ni se tarda una eternidad) y el audio
 * se genera a partir de la mezcla y se codifica en AAC.
 *
 * Si la pista de vídeo tiene recorte o desplazamiento, se respeta: los tiempos
 * de los fotogramas se recalculan sobre la línea de tiempo.
 */
public final class Mp4Exporter {

    public interface Progress {
        void onProgress(float fraction);
    }

    private Mp4Exporter() {}

    /**
     * Escribe el MP4 en 'os'. Se trabaja sobre un archivo temporal porque
     * MediaMuxer necesita un path/FileDescriptor, y para que un fallo a medias
     * no deje un archivo corrupto en Descargas.
     */
    public static void export(Context ctx, Mixer mixer, List<Track> tracks, List<TextItem> texts,
                              int outW, int outH, int fps, int audioBitrate,
                              OutputStream os, Progress progress) throws Exception {
        export(ctx, mixer, tracks, texts, outW, outH, fps, audioBitrate,
                0, mixer.totalDuration(), os, progress);
    }

    /** Exporta solo el tramo [fromSec, toSec] de la línea de tiempo. */
    public static void export(Context ctx, Mixer mixer, List<Track> tracks, List<TextItem> texts,
                              int outW, int outH, int fps, int audioBitrate,
                              double fromSec, double toSec,
                              OutputStream os, Progress progress) throws Exception {
        double total = mixer.totalDuration();
        double from = Math.max(0, Math.min(fromSec, total));
        double to = Math.min(total, Math.max(from, toSec));
        if (to - from <= 0.02) throw new Exception("El rango está vacío");
        boolean full = from <= 0.0001 && to >= total - 0.01;
        File tmp = File.createTempFile("mezcla_", ".mp4", ctx.getCacheDir());
        try {
            if (full && canCopy(tracks, texts, outW)) {
                muxTo(ctx, mixer, tracks, onlyVideo(tracks), tmp, audioBitrate, progress);
            } else {
                VideoComposer.compose(ctx, mixer, tracks, texts, outW, outH, fps,
                        audioBitrate, from, to, tmp, progress);
            }
            InputStream in = new FileInputStream(tmp);
            try {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            } finally {
                try { in.close(); } catch (Exception ignored) {}
            }
            os.flush();
        } finally {
            try { tmp.delete(); } catch (Exception ignored) {}
        }
    }

    private static void muxTo(Context ctx, Mixer mixer, List<Track> tracks, Track video,
                              File out, int audioBitrate, Progress progress) throws Exception {
        double totalSec = 0;
        for (Track t : tracks) totalSec = Math.max(totalSec, t.end());
        if (totalSec <= 0.02) throw new Exception("No hay nada que exportar");

        MediaMuxer mux = new MediaMuxer(out.getAbsolutePath(),
                MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        VideoCursor vc = null;
        AacEncoder enc = null;
        int vTrack = -1, aTrack = -1;
        try {
            // ---- vídeo (copia directa) ----
            MediaFormat vFormat = null;
            if (video != null && video.hasVideo()) {
                vc = new VideoCursor(ctx, video);
                vFormat = vc.format;
                if (video.videoRotation != 0) {
                    try { mux.setOrientationHint(video.videoRotation); } catch (Exception ignored) {}
                }
            }

            // ---- audio (mezcla -> AAC) ----
            enc = new AacEncoder(mixer, totalSec, audioBitrate);
            enc.prepare();   // hasta obtener el formato de salida del codificador
            if (enc.format == null) throw new Exception("No se pudo inicializar el codificador de audio");

            if (vFormat != null) vTrack = mux.addTrack(vFormat);
            aTrack = mux.addTrack(enc.format);
            mux.start();

            long totalUs = (long) (totalSec * 1000000L);
            boolean vReady = false, aReady = false, vEof = (vc == null), aEof = false;
            int guard = 0;

            while (true) {
                if (!vEof && !vReady) {
                    vReady = vc.advance();
                    if (!vReady) vEof = true;
                }
                if (!aEof && !aReady) {
                    aReady = enc.advance();
                    if (!aReady) aEof = true;
                }
                if (!vReady && !aReady) break;

                boolean writeAudio = aReady && (!vReady || enc.pts() <= vc.outPts());
                if (writeAudio) {
                    enc.write(mux, aTrack);
                    aReady = false;
                } else {
                    vc.write(mux, vTrack);
                    vReady = false;
                }

                if (progress != null && (guard++ % 24) == 0) {
                    float fa = (float) Math.min(1.0, enc.positionSec() / totalSec);
                    float fv = (float) Math.min(1.0,
                            vc == null ? 0 : vc.outPts() / (double) Math.max(1, totalUs));
                    progress.onProgress(Math.max(fa, fv));
                }
                if (Thread.currentThread().isInterrupted()) throw new Exception("Cancelado");
            }
            if (progress != null) progress.onProgress(1f);
        } finally {
            try { mux.stop(); } catch (Exception ignored) {}
            try { mux.release(); } catch (Exception ignored) {}
            if (vc != null) vc.close();
            if (enc != null) enc.close();
        }
    }

    // ==================== vídeo: copia de muestras ====================

    private static final class VideoCursor {
        final MediaFormat format;
        private final MediaExtractor ex;
        private final ByteBuffer buf;
        private final long trimUs;
        private final long startUs;
        private final long endUs;
        private long ptsUs = 0;

        /** Muestras leídas pero aún sin emitir, ordenadas por PTS. */
        private final java.util.ArrayList<Sample> reorder = new java.util.ArrayList<Sample>();
        /** Con B-frames hay que mirar varios fotogramas por delante. */
        private static final int REORDER = 12;
        private boolean readEof = false;

        private static final class Sample {
            final byte[] data;
            final long pts;
            final int flags;
            Sample(byte[] d, long p, int f) { data = d; pts = p; flags = f; }
        }

        VideoCursor(Context ctx, Track t) throws Exception {
            MediaExtractor e = new MediaExtractor();
            e.setDataSource(ctx, t.videoUri, null);
            int idx = -1;
            MediaFormat f = null;
            for (int i = 0; i < e.getTrackCount(); i++) {
                MediaFormat mf = e.getTrackFormat(i);
                String m = mf.getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("video/")) { idx = i; f = mf; break; }
            }
            if (idx < 0 || f == null) {
                e.release();
                throw new Exception("El vídeo no tiene imagen");
            }
            e.selectTrack(idx);

            this.ex = e;
            this.format = f;
            this.trimUs = (long) (t.trimStart * 1000000.0 / Mixer.SR);
            this.startUs = (long) (t.start * 1000000.0);
            this.endUs = trimUs + (long) (t.duration() * 1000000.0);

            int max = f.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)
                    ? f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) : 0;
            if (max < (1 << 20)) max = 4 << 20;
            buf = ByteBuffer.allocateDirect(max);

            // Colocarse en el primer fotograma que entra en el recorte.
            if (trimUs > 0) {
                try { e.seekTo(trimUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC); } catch (Exception ignored) {}
            }
        }

        long outPts() { return ptsUs; }

        /** Prepara la siguiente muestra válida. false = fin. */
        boolean advance() {
            while (reorder.size() < REORDER && !readEof) readOne();
            if (reorder.isEmpty()) return false;
            // Las muestras ya están insertadas ordenadas por PTS.
            Sample s = reorder.remove(0);
            long p = s.pts;
            // Nunca hacia atrás: los fotogramas previos al recorte quedan a 0.
            if (p <= ptsUs) p = ptsUs + 1000;
            ptsUs = p;
            current = s.data;
            currentFlags = s.flags;
            return true;
        }

        private byte[] current;
        private int currentFlags = 0;

        private void readOne() {
            while (true) {
                buf.clear();
                int size = ex.readSampleData(buf, 0);
                if (size < 0) { readEof = true; return; }
                long src = ex.getSampleTime();
                int sflags = ex.getSampleFlags();
                ex.advance();
                if (src < trimUs - 45000) continue;      // anterior al recorte
                if (src > endUs) { readEof = true; return; }
                byte[] data = new byte[size];
                buf.position(0);
                buf.limit(size);
                buf.get(data);
                int flags = (sflags & MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                        ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                insert(new Sample(data, src - trimUs + startUs, flags));
                return;
            }
        }

        /** Inserción ordenada (el búfer es pequeño, 12 elementos como mucho). */
        private void insert(Sample s) {
            int i = reorder.size();
            while (i > 0 && reorder.get(i - 1).pts > s.pts) i--;
            reorder.add(i, s);
        }

        void write(MediaMuxer mux, int track) {
            byte[] data = current;
            if (data == null) return;
            MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
            bi.set(0, data.length, ptsUs, currentFlags);
            mux.writeSampleData(track, ByteBuffer.wrap(data), bi);
        }

        void close() {
            try { ex.release(); } catch (Exception ignored) {}
        }
    }

    /** Copia rápidamente los samples de vídeo sin recomprimir (caso simple). */
    static boolean canCopy(List<Track> tracks, List<TextItem> texts, int outW) {
        if (outW > 0) return false;
        if (texts != null && !texts.isEmpty()) return false;
        int n = 0;
        for (Track t : tracks) {
            if (t.hasImage()) return false;   // una foto siempre se compone
            if (t.hasVideo()) {
                n++;
                // Los fundidos y efectos necesitan recomponer los fotogramas.
                if (t.fadeIn > 0f || t.fadeOut > 0f
                        || t.enterFx != Track.FX_FADE
                        || t.exitFx != Track.FX_FADE) return false;
            }
        }
        return n == 1;
    }

    /** Único vídeo de la mezcla (para la copia directa). */
    static Track onlyVideo(List<Track> tracks) {
        for (Track t : tracks) if (t.hasVideo()) return t;
        return null;
    }
}
