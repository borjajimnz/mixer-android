package com.libra.mixer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.media.Image;
import android.media.ImageReader;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.view.Surface;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Compone el vídeo final fotograma a fotograma: elige la pista de vídeo activa
 * en cada instante, la escala al tamaño de salida, dibuja los rótulos de texto
 * y lo codifica en H.264. Se usa cuando hay varios vídeos, texto o un tamaño
 * distinto del original (la copia directa solo vale para un vídeo sin retoques).
 */
public final class VideoComposer {

    private VideoComposer() {}

    public static void compose(Context ctx, Mixer mixer, List<Track> tracks,
                               List<TextItem> texts, int outW, int outH, int fps,
                               int audioBitrate, File out,
                               Mp4Exporter.Progress progress) throws Exception {
        double end = 0;
        for (Track t : tracks) end = Math.max(end, t.end());
        compose(ctx, mixer, tracks, texts, outW, outH, fps, audioBitrate,
                0, end, out, progress);
    }

    /** Compone solo el tramo [fromSec, toSec] (tiempos absolutos de la línea de tiempo). */
    public static void compose(Context ctx, Mixer mixer, List<Track> tracks,
                               List<TextItem> texts, int outW, int outH, int fps,
                               int audioBitrate, double fromSec, double toSec,
                               File out, Mp4Exporter.Progress progress) throws Exception {
        double projectEnd = 0;
        for (Track t : tracks) projectEnd = Math.max(projectEnd, t.end());
        double from = Math.max(0, Math.min(fromSec, projectEnd));
        double to = Math.min(projectEnd, Math.max(from, toSec));
        double total = to - from;
        if (total <= 0.02) throw new Exception("No hay nada que exportar");
        if (fps <= 0) fps = 30;

        // El tamaño de salida lo marca la imagen MÁS GRANDE del proyecto, no la
        // primera pista: si delante hay un logo pequeño, el vídeo entero saldría
        // a la resolución del logo (pixelado).
        int refW = 0, refH = 0;
        long refArea = -1;
        for (Track t : tracks) {
            if (!t.hasVisual() || t.visualWidth() <= 0 || t.visualHeight() <= 0) continue;
            long area = (long) t.visualWidth() * t.visualHeight();
            if (area > refArea) {
                refArea = area;
                refW = t.visualWidth();
                refH = t.visualHeight();
            }
        }
        if (refW <= 0 || refH <= 0) { refW = 1280; refH = 720; }

        if (outW <= 0 || outH <= 0) {
            double s = 1.0;
            int maxSide = Math.max(refW, refH);
            if (maxSide > 1920) s = 1920.0 / maxSide;
            outW = ((int) Math.round(refW * s)) & ~1;
            outH = ((int) Math.round(refH * s)) & ~1;
        }
        if (outW < 16) outW = 16;
        if (outH < 16) outH = 16;
        outW &= ~1;
        outH &= ~1;

        int bitrate = videoBitrate(outW, outH, fps);

        MediaCodec enc = MediaCodec.createEncoderByType("video/avc");
        boolean nv12 = false;
        try {
            int[] formats = enc.getCodecInfo().getCapabilitiesForType("video/avc").colorFormats;
            for (int f : formats) {
                if (f == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar) nv12 = true;
            }
        } catch (Exception ignored) {}

        MediaFormat vf = MediaFormat.createVideoFormat("video/avc", outW, outH);
        vf.setInteger(MediaFormat.KEY_COLOR_FORMAT, nv12
                ? MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar
                : MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        vf.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
        vf.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
        vf.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);

        MediaCodec.BufferInfo vInfo = new MediaCodec.BufferInfo();
        AacEncoder aac = null;
        MediaMuxer mux = null;
        SourceReader[] readers = new SourceReader[tracks.size()];
        Bitmap frame = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
        int[] pixels = new int[outW * outH];
        boolean started = false;
        int vTrack = -1, aTrack = -1;
        ArrayList<byte[]> pending = new ArrayList<byte[]>();
        ArrayList<Long> pendingPts = new ArrayList<Long>();
        ArrayList<Integer> pendingFlags = new ArrayList<Integer>();
        boolean encEos = false;

        try {
            enc.configure(vf, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            enc.start();

            aac = new AacEncoder(mixer, from, total, audioBitrate);
            aac.prepare();
            if (aac.format == null) throw new Exception("No se pudo inicializar el codificador de audio");

            mux = new MediaMuxer(out.getAbsolutePath(),
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);

            Canvas canvas = new Canvas(frame);
            Paint draw = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
            Rect dst = new Rect();
            RectF dstFx = new RectF();
            float[] fx = new float[4];

            int totalFrames = (int) Math.ceil(total * fps);
            for (int i = 0; i < totalFrames; i++) {
                double t = from + i / (double) fps;

                canvas.drawColor(Color.BLACK);
                int vi = activeVisual(tracks, t);
                if (vi >= 0) {
                    Track tr = tracks.get(vi);
                    Bitmap b;
                    if (tr.hasImage()) {
                        b = tr.imageBmp;
                    } else {
                        SourceReader sr = readers[vi];
                        if (sr == null) {
                            sr = new SourceReader(ctx, tr);
                            readers[vi] = sr;
                        }
                        b = sr.frameAt(t);
                    }
                    if (b != null && !b.isRecycled()) {
                        fitRect(b.getWidth(), b.getHeight(), outW, outH, dst);
                        // Entrada y salida: opacidad, desplazamiento y zoom.
                        tr.visualAt(t - tr.start, fx);
                        int alpha = Math.round(255f * fx[0]);
                        if (alpha > 0) {
                            // Colocación de la imagen (posición y tamaño elegidos
                            // en la pista) más el desplazamiento/zoom del efecto.
                            float baseCx = tr.hasImage() ? outW * tr.imgX
                                    : (dst.left + dst.right) / 2f;
                            float baseCy = tr.hasImage() ? outH * tr.imgY
                                    : (dst.top + dst.bottom) / 2f;
                            float imgScale = tr.hasImage() ? tr.imgScale : 1f;
                            float cx = baseCx + fx[1] * outW;
                            float cy = baseCy + fx[2] * outH;
                            float hw = dst.width() * imgScale * fx[3] / 2f;
                            float hh = dst.height() * imgScale * fx[3] / 2f;
                            dstFx.set(Math.round(cx - hw), Math.round(cy - hh),
                                    Math.round(cx + hw), Math.round(cy + hh));
                            if (tr.hasImage()) {
                                // Mismo dibujo que en la vista previa (forma,
                                // borde, sombra y relieve 3D).
                                ImageRenderer.draw(canvas, b, dstFx, tr, fx[0]);
                            } else {
                                draw.setAlpha(alpha);
                                canvas.drawBitmap(b, null, dstFx, draw);
                                draw.setAlpha(255);
                            }
                        }
                    }
                }
                TextItem.drawAll(canvas, outW, outH, t, texts);
                frame.getPixels(pixels, 0, outW, 0, 0, outW, outH);

                long ptsUs = (long) (i * 1000000L / fps);
                int inIdx = enc.dequeueInputBuffer(10000);
                for (int tries = 0; inIdx < 0 && tries < 20; tries++) {
                    inIdx = enc.dequeueInputBuffer(10000);
                }
                if (inIdx >= 0) {
                    if (nv12) {
                        ByteBuffer ib = enc.getInputBuffer(inIdx);
                        if (ib == null) throw new Exception("Sin búfer de entrada");
                        ib.clear();
                        bitmapToNv12(pixels, ib, outW, outH);
                        enc.queueInputBuffer(inIdx, 0, outW * outH * 3 / 2, ptsUs, 0);
                    } else {
                        Image yuv = enc.getInputImage(inIdx);
                        if (yuv == null) throw new Exception("El codificador no acepta imagen YUV");
                        bitmapToYuv(frame, yuv, pixels);
                        enc.queueInputBuffer(inIdx, 0, outW * outH * 3 / 2, ptsUs, 0);
                    }
                }

                // Recoger lo que vaya soltando el codificador.
                while (true) {
                    int idx = enc.dequeueOutputBuffer(vInfo, 0);
                    if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        if (!started) {
                            vTrack = mux.addTrack(enc.getOutputFormat());
                            aTrack = mux.addTrack(aac.format);
                            mux.start();
                            started = true;
                            for (int k = 0; k < pending.size(); k++) {
                                write(mux, vTrack, pending.get(k), pendingPts.get(k), pendingFlags.get(k));
                            }
                            pending.clear();
                            pendingPts.clear();
                            pendingFlags.clear();
                        }
                        continue;
                    }
                    if (idx == MediaCodec.INFO_TRY_AGAIN_LATER) break;
                    if (idx < 0) continue;
                    boolean cfg = (vInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
                    if (vInfo.size > 0 && !cfg) {
                        byte[] data = new byte[vInfo.size];
                        ByteBuffer ob = enc.getOutputBuffer(idx);
                        if (ob != null) {
                            ob.position(vInfo.offset);
                            ob.limit(vInfo.offset + vInfo.size);
                            ob.get(data);
                        }
                        if (started) write(mux, vTrack, data, vInfo.presentationTimeUs,
                                vInfo.flags & ~MediaCodec.BUFFER_FLAG_CODEC_CONFIG);
                        else {
                            pending.add(data);
                            pendingPts.add(vInfo.presentationTimeUs);
                            pendingFlags.add(vInfo.flags & ~MediaCodec.BUFFER_FLAG_CODEC_CONFIG);
                        }
                    }
                    if ((vInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) encEos = true;
                    enc.releaseOutputBuffer(idx, false);
                }

                if (progress != null && (i % 6) == 0) {
                    progress.onProgress((float) (i / (double) totalFrames) * 0.9f);
                }
            }

            // Fin del flujo de vídeo.
            int inIdx = enc.dequeueInputBuffer(20000);
            if (inIdx >= 0) {
                enc.queueInputBuffer(inIdx, 0, 0,
                        (long) (totalFrames * 1000000L / fps),
                        MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            }
            for (int guard = 0; guard < 200 && !encEos; guard++) {
                int idx = enc.dequeueOutputBuffer(vInfo, 5000);
                if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (!started) {
                        vTrack = mux.addTrack(enc.getOutputFormat());
                        aTrack = mux.addTrack(aac.format);
                        mux.start();
                        started = true;
                        for (int k = 0; k < pending.size(); k++) {
                            write(mux, vTrack, pending.get(k), pendingPts.get(k), pendingFlags.get(k));
                        }
                        pending.clear();
                        pendingPts.clear();
                        pendingFlags.clear();
                    }
                    continue;
                }
                if (idx < 0) continue;
                boolean cfg = (vInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
                if (vInfo.size > 0 && !cfg) {
                    byte[] data = new byte[vInfo.size];
                    ByteBuffer ob = enc.getOutputBuffer(idx);
                    if (ob != null) {
                        ob.position(vInfo.offset);
                        ob.limit(vInfo.offset + vInfo.size);
                        ob.get(data);
                    }
                    if (started) write(mux, vTrack, data, vInfo.presentationTimeUs,
                            vInfo.flags & ~MediaCodec.BUFFER_FLAG_CODEC_CONFIG);
                }
                if ((vInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) encEos = true;
                enc.releaseOutputBuffer(idx, false);
            }

            if (!started) throw new Exception("El codificador de vídeo no arrancó");

            aac.writeAll(mux, aTrack);
            mux.stop();
            if (progress != null) progress.onProgress(1f);
        } finally {
            for (SourceReader sr : readers) if (sr != null) sr.close();
            if (aac != null) aac.close();
            try { enc.stop(); } catch (Exception ignored) {}
            try { enc.release(); } catch (Exception ignored) {}
            if (mux != null) {
                try { mux.stop(); } catch (Exception ignored) {}
                try { mux.release(); } catch (Exception ignored) {}
            }
            frame.recycle();
        }
    }

    private static void write(MediaMuxer mux, int track, byte[] data, long pts, int flags) {
        MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
        bi.set(0, data.length, pts, flags);
        mux.writeSampleData(track, ByteBuffer.wrap(data), bi);
    }

    /** Índice de la pista con imagen visible en 't' (la de más abajo manda). */
    private static int activeVisual(List<Track> tracks, double t) {
        int best = -1;
        for (int i = 0; i < tracks.size(); i++) {
            Track tr = tracks.get(i);
            if (tr.hasVisual() && t >= tr.start - 0.001 && t < tr.end()) best = i;
        }
        return best;
    }

    private static int videoBitrate(int w, int h, int fps) {
        // Presupuesto generoso para que los degradados y el movimiento no se
        // llenen de bloques (antes 0,09 bpp dejaba el 480p muy justo).
        double perPixel = 0.12;   // bits por píxel y fotograma (aprox. H.264)
        int b = (int) (w * (long) h * fps * perPixel);
        if (b < 2000000) b = 2000000;
        if (b > 20000000) b = 20000000;
        return b;
    }

    /** Encaja un rectángulo conservando la proporción dentro del lienzo. */
    private static void fitRect(int sw, int sh, int dw, int dh, Rect out) {
        if (sw <= 0 || sh <= 0) { out.set(0, 0, dw, dh); return; }
        double scale = Math.min(dw / (double) sw, dh / (double) sh);
        int w = (int) Math.round(sw * scale);
        int h = (int) Math.round(sh * scale);
        int l = (dw - w) / 2;
        int t = (dh - h) / 2;
        out.set(l, t, l + w, t + h);
    }

    // ==================== lectura de cada vídeo ====================

    private static final class SourceReader {
        private final MediaExtractor ex;
        private final MediaCodec dec;
        private final ImageReader reader;
        private final int rot;
        private final long trimUs;
        private final long startUs;
        private boolean eof = false;
        private boolean inputDone = false;
        private long lastPts = -1;
        private Bitmap raw;
        private Bitmap shown;
        private final int[] argb;

        SourceReader(Context ctx, Track t) throws Exception {
            MediaExtractor e = new MediaExtractor();
            e.setDataSource(ctx, t.videoUri, null);
            int idx = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < e.getTrackCount(); i++) {
                MediaFormat mf = e.getTrackFormat(i);
                String m = mf.getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("video/")) { idx = i; fmt = mf; break; }
            }
            if (idx < 0 || fmt == null) {
                e.release();
                throw new Exception("El vídeo no tiene imagen");
            }
            e.selectTrack(idx);
            int w = fmt.containsKey(MediaFormat.KEY_WIDTH) ? fmt.getInteger(MediaFormat.KEY_WIDTH) : 0;
            int h = fmt.containsKey(MediaFormat.KEY_HEIGHT) ? fmt.getInteger(MediaFormat.KEY_HEIGHT) : 0;
            if (w <= 0 || h <= 0) { e.release(); throw new Exception("Vídeo sin tamaño"); }

            this.ex = e;
            this.rot = t.videoRotation;
            this.trimUs = (long) (t.trimStart * 1000000.0 / Mixer.SR);
            this.startUs = (long) (t.start * 1000000.0);

            reader = ImageReader.newInstance(w, h, ImageFormat.YUV_420_888, 3);
            MediaCodec c = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            c.configure(fmt, reader.getSurface(), null, 0);
            c.start();
            dec = c;

            argb = new int[w * h];
            raw = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            if (rot == 90 || rot == 270) shown = Bitmap.createBitmap(h, w, Bitmap.Config.ARGB_8888);
            else if (rot != 0) shown = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);

            if (trimUs > 0) {
                try { e.seekTo(trimUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC); } catch (Exception ignored) {}
            }
        }

        /** Fotograma visible en 'sec' (el último con PTS <= sec). */
        Bitmap frameAt(double sec) throws Exception {
            long target = (long) (sec * 1000000.0) - startUs + trimUs;
            if (target < 0) target = 0;
            int guard = 0;
            while (!eof && (lastPts < 0 || lastPts < target) && guard++ < 600) {
                if (!pump()) break;
            }
            return shown != null ? shown : raw;
        }

        private boolean pump() throws Exception {
            if (!inputDone) {
                int inIdx = dec.dequeueInputBuffer(0);
                if (inIdx >= 0) {
                    ByteBuffer ib = dec.getInputBuffer(inIdx);
                    if (ib == null) {
                        dec.queueInputBuffer(inIdx, 0, 0, 0, 0);
                    } else {
                        ib.clear();
                        int size = ex.readSampleData(ib, 0);
                        if (size < 0) {
                            dec.queueInputBuffer(inIdx, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            dec.queueInputBuffer(inIdx, 0, size, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
            }

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int outIdx = dec.dequeueOutputBuffer(info, 3000);
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) return true;
            if (outIdx < 0) return true;

            boolean end = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
            if (info.size > 0) {
                dec.releaseOutputBuffer(outIdx, true);
                Image img = null;
                for (int i = 0; i < 60 && img == null; i++) {
                    img = reader.acquireNextImage();
                    if (img == null) { try { Thread.sleep(2); } catch (InterruptedException ignored) {} }
                }
                if (img != null) {
                    convert(img);
                    img.close();
                    lastPts = info.presentationTimeUs;
                }
            } else {
                dec.releaseOutputBuffer(outIdx, false);
            }
            if (end) eof = true;
            return true;
        }

        private void convert(Image img) {
            int w = img.getWidth(), h = img.getHeight();
            Image.Plane[] pl = img.getPlanes();
            ByteBuffer yb = pl[0].getBuffer();
            ByteBuffer ub = pl[1].getBuffer();
            ByteBuffer vb = pl[2].getBuffer();
            int yRowStride = pl[0].getRowStride(), yPix = pl[0].getPixelStride();
            int uRowStride = pl[1].getRowStride(), uPix = pl[1].getPixelStride();
            int vRowStride = pl[2].getRowStride(), vPix = pl[2].getPixelStride();

            byte[] yAll = new byte[yb.remaining()];
            yb.position(0);
            yb.get(yAll);
            byte[] uAll = new byte[ub.remaining()];
            ub.position(0);
            ub.get(uAll);
            byte[] vAll = new byte[vb.remaining()];
            vb.position(0);
            vb.get(vAll);

            for (int y = 0; y < h; y++) {
                int yBase = y * yRowStride;
                int uvBase = (y >> 1) * uRowStride;
                int row = y * w;
                for (int x = 0; x < w; x++) {
                    int Y = yAll[yBase + x * yPix] & 0xFF;
                    int U = uAll[uvBase + (x >> 1) * uPix] & 0xFF;
                    int V = vAll[uvBase + (x >> 1) * vPix] & 0xFF;
                    int r = (298 * Y + 409 * V - 57088) >> 8;
                    int g = (298 * Y - 100 * U - 208 * V + 34816) >> 8;
                    int b = (298 * Y + 516 * U - 70688) >> 8;
                    if (r < 0) r = 0; else if (r > 255) r = 255;
                    if (g < 0) g = 0; else if (g > 255) g = 255;
                    if (b < 0) b = 0; else if (b > 255) b = 255;
                    argb[row + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
                }
            }
            raw.setPixels(argb, 0, w, 0, 0, w, h);

            if (shown != null) {
                // Girar el fotograma y encajarlo en el lienzo de destino. Con
                // 90/270 el bitmap girado tiene el ancho y el alto
                // intercambiados: hay que girar sobre el origen y trasladar
                // según el rectángulo resultante. Girando sobre el centro del
                // fotograma original, la imagen salía desplazada y recortada.
                Matrix m = new Matrix();
                m.postRotate(rot);
                RectF spin = new RectF(0, 0, w, h);
                m.mapRect(spin);
                m.postTranslate(-spin.left, -spin.top);
                Canvas c = new Canvas(shown);
                c.drawColor(Color.BLACK);
                c.drawBitmap(raw, m, new Paint(Paint.FILTER_BITMAP_FLAG));
            }
        }

        void close() {
            try { dec.stop(); } catch (Exception ignored) {}
            try { dec.release(); } catch (Exception ignored) {}
            try { reader.close(); } catch (Exception ignored) {}
            try { ex.release(); } catch (Exception ignored) {}
            if (shown != null) shown.recycle();
            if (raw != null) raw.recycle();
        }
    }

    // ==================== conversión de color ====================

    /** ARGB -> NV12 (Y plano + UV intercalado, U primero), sin depender del códec. */
    private static void bitmapToNv12(int[] argb, ByteBuffer out, int w, int h) {
        int ySize = w * h;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int c = argb[row + x];
                int Y = ((66 * ((c >> 16) & 0xFF) + 129 * ((c >> 8) & 0xFF)
                        + 25 * (c & 0xFF) + 128) >> 8) + 16;
                if (Y < 0) Y = 0; else if (Y > 255) Y = 255;
                out.put(row + x, (byte) Y);
            }
        }
        for (int y = 0; y < h; y += 2) {
            int row0 = y * w;
            int row1 = Math.min(h - 1, y + 1) * w;
            int uvRow = ySize + (y / 2) * w;
            for (int x = 0; x < w; x += 2) {
                int x1 = Math.min(w - 1, x + 1);
                int c0 = argb[row0 + x], c1 = argb[row0 + x1];
                int c2 = argb[row1 + x], c3 = argb[row1 + x1];
                int r = (((c0 >> 16) & 0xFF) + ((c1 >> 16) & 0xFF)
                        + ((c2 >> 16) & 0xFF) + ((c3 >> 16) & 0xFF)) / 4;
                int g = (((c0 >> 8) & 0xFF) + ((c1 >> 8) & 0xFF)
                        + ((c2 >> 8) & 0xFF) + ((c3 >> 8) & 0xFF)) / 4;
                int b = ((c0 & 0xFF) + (c1 & 0xFF) + (c2 & 0xFF) + (c3 & 0xFF)) / 4;
                int U = ((-38 * r - 74 * g + 112 * b + 128) >> 8) + 128;
                int V = ((112 * r - 94 * g - 18 * b + 128) >> 8) + 128;
                if (U < 0) U = 0; else if (U > 255) U = 255;
                if (V < 0) V = 0; else if (V > 255) V = 255;
                out.put(uvRow + x, (byte) U);
                out.put(uvRow + x + 1, (byte) V);
            }
        }
    }

    private static void bitmapToYuv(Bitmap bmp, Image yuv, int[] argb) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        Image.Plane[] pl = yuv.getPlanes();
        ByteBuffer yb = pl[0].getBuffer();
        ByteBuffer ub = pl[1].getBuffer();
        ByteBuffer vb = pl[2].getBuffer();
        int yRow = pl[0].getRowStride(), yPix = pl[0].getPixelStride();
        int uRow = pl[1].getRowStride(), uPix = pl[1].getPixelStride();
        int vRow = pl[2].getRowStride(), vPix = pl[2].getPixelStride();

        byte[] yLine = new byte[Math.max(w * yPix + 8, yRow)];
        byte[] uLine = new byte[Math.max((w / 2) * uPix + 8, uRow)];
        byte[] vLine = new byte[Math.max((w / 2) * vPix + 8, vRow)];

        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int c = argb[row + x];
                int r = (c >> 16) & 0xFF;
                int g = (c >> 8) & 0xFF;
                int b = c & 0xFF;
                int Y = ((66 * r + 129 * g + 25 * b + 128) >> 8) + 16;
                if (Y < 0) Y = 0; else if (Y > 255) Y = 255;
                yLine[x * yPix] = (byte) Y;
            }
            yb.position(y * yRow);
            yb.put(yLine, 0, Math.min(yRow, yb.remaining()));
        }

        for (int y = 0; y < h; y += 2) {
            int row0 = y * w;
            int row1 = Math.min(h - 1, y + 1) * w;
            for (int x = 0; x < w; x += 2) {
                int x1 = Math.min(w - 1, x + 1);
                int c0 = argb[row0 + x], c1 = argb[row0 + x1];
                int c2 = argb[row1 + x], c3 = argb[row1 + x1];
                int r = (((c0 >> 16) & 0xFF) + ((c1 >> 16) & 0xFF)
                        + ((c2 >> 16) & 0xFF) + ((c3 >> 16) & 0xFF)) / 4;
                int g = (((c0 >> 8) & 0xFF) + ((c1 >> 8) & 0xFF)
                        + ((c2 >> 8) & 0xFF) + ((c3 >> 8) & 0xFF)) / 4;
                int b = ((c0 & 0xFF) + (c1 & 0xFF) + (c2 & 0xFF) + (c3 & 0xFF)) / 4;
                int U = ((-38 * r - 74 * g + 112 * b + 128) >> 8) + 128;
                int V = ((112 * r - 94 * g - 18 * b + 128) >> 8) + 128;
                if (U < 0) U = 0; else if (U > 255) U = 255;
                if (V < 0) V = 0; else if (V > 255) V = 255;
                uLine[(x / 2) * uPix] = (byte) U;
                vLine[(x / 2) * vPix] = (byte) V;
            }
            ub.position((y / 2) * uRow);
            ub.put(uLine, 0, Math.min(uRow, ub.remaining()));
            vb.position((y / 2) * vRow);
            vb.put(vLine, 0, Math.min(vRow, vb.remaining()));
        }
    }
}
