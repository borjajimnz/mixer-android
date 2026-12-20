package com.libra.mixer;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;

/**
 * Lee la información de vídeo de un archivo (resolución, rotación, duración) y
 * saca miniaturas para dibujar la pista en la línea de tiempo.
 */
public final class VideoSource {

    public final Uri uri;
    public final String mime;
    /** Tamaño visible (ya con la rotación aplicada). */
    public final int width;
    public final int height;
    public final int rotation;
    public final double durationSec;

    private VideoSource(Uri uri, String mime, int width, int height,
                        int rotation, double durationSec) {
        this.uri = uri;
        this.mime = mime;
        this.width = width;
        this.height = height;
        this.rotation = rotation;
        this.durationSec = durationSec;
    }

    /** Devuelve la info de vídeo del archivo, o null si no tiene pista de vídeo. */
    public static VideoSource probe(Context ctx, Uri uri) {
        MediaExtractor ex = new MediaExtractor();
        try {
            ex.setDataSource(ctx, uri, null);
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String m = f.getString(MediaFormat.KEY_MIME);
                if (m == null || !m.startsWith("video/")) continue;

                int w = f.containsKey(MediaFormat.KEY_WIDTH)
                        ? f.getInteger(MediaFormat.KEY_WIDTH) : 0;
                int h = f.containsKey(MediaFormat.KEY_HEIGHT)
                        ? f.getInteger(MediaFormat.KEY_HEIGHT) : 0;
                double dur = 0;
                if (f.containsKey(MediaFormat.KEY_DURATION)) {
                    dur = f.getLong(MediaFormat.KEY_DURATION) / 1000000.0;
                }

                int rotation = 0;
                MediaMetadataRetriever r = new MediaMetadataRetriever();
                try {
                    r.setDataSource(ctx, uri);
                    String rot = r.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
                    if (rot != null) rotation = Math.round(Float.parseFloat(rot));
                    if (dur <= 0) {
                        String d = r.extractMetadata(
                                MediaMetadataRetriever.METADATA_KEY_DURATION);
                        if (d != null) dur = Long.parseLong(d) / 1000.0;
                    }
                } catch (Exception ignored) {
                } finally {
                    try { r.release(); } catch (Exception ignored) {}
                }
                rotation = ((rotation % 360) + 360) % 360;

                // El decodificador entrega el fotograma ya rotado, así que el
                // tamaño "de pantalla" intercambia ancho y alto con 90/270.
                if (rotation == 90 || rotation == 270) {
                    int t = w;
                    w = h;
                    h = t;
                }
                return new VideoSource(uri, m, w, h, rotation, dur);
            }
        } catch (Exception ignored) {
        } finally {
            try { ex.release(); } catch (Exception ignored) {}
        }
        return null;
    }

    /**
     * Miniaturas repartidas por todo el vídeo. Devuelve el array y deja en
     * 'stepOut[0]' los segundos que representa cada miniatura.
     */
    public static Bitmap[] thumbs(Context ctx, Uri uri, double durationSec,
                                 int thumbW, int thumbH, int max, double[] stepOut) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        double step = 1;
        try {
            if (durationSec <= 0) return null;
            step = Math.max(0.4, durationSec / Math.max(1, max));
            int n = Math.max(1, (int) Math.ceil(durationSec / step));
            Bitmap[] out = new Bitmap[n];
            r.setDataSource(ctx, uri);
            for (int i = 0; i < n; i++) {
                long us = (long) ((i + 0.5) * step * 1000000L);
                Bitmap b = frameAt(r, us, thumbW, thumbH);
                out[i] = b;
            }
            if (stepOut != null && stepOut.length > 0) stepOut[0] = step;
            return out;
        } catch (Exception e) {
            return null;
        } finally {
            try { r.release(); } catch (Exception ignored) {}
        }
    }

    private static Bitmap frameAt(MediaMetadataRetriever r, long us, int w, int h) {
        Bitmap b = null;
        if (Build.VERSION.SDK_INT >= 27) {
            try {
                b = r.getScaledFrameAtTime(us,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC, w, h);
            } catch (Exception ignored) {}
        }
        if (b == null) {
            try {
                b = r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            } catch (Exception ignored) {}
        }
        if (b == null) return null;
        if (b.getWidth() != w || b.getHeight() != h) {
            try {
                Bitmap s = Bitmap.createScaledBitmap(b, w, h, true);
                if (s != b) b.recycle();
                b = s;
            } catch (Exception ignored) {}
        }
        return b;
    }
}
