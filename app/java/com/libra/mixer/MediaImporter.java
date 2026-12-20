package com.libra.mixer;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;

/**
 * Importa un archivo de la galería a una pista: saca su audio y, si tiene
 * imagen, la deja asociada a la pista como vídeo. Las fotos (PNG, JPEG, SVG…)
 * se convierten en una pista de imagen fija con silencio para poder moverlas,
 * recortarlas y aplicarles entrada y salida como a cualquier otra pista.
 */
public final class MediaImporter {

    private MediaImporter() {}

    /** Nº máximo de miniaturas por pista de vídeo. */
    private static final int MAX_THUMBS = 14;
    private static final int THUMB_H = 96;

    public static Track importUri(Context ctx, Uri uri) throws Exception {
        // Las fotos no se sondean como vídeo: se cargan directamente.
        if (ImageImporter.isImageUri(ctx, uri)) {
            return ImageImporter.importImage(ctx, uri, null);
        }
        try {
            return importAudioOrVideo(ctx, uri);
        } catch (Exception e) {
            // Algún proveedor no declara el tipo: si se puede leer como imagen,
            // se importa como foto en lugar de fallar.
            try {
                return ImageImporter.importImage(ctx, uri, null);
            } catch (Exception e2) {
                throw e;
            }
        }
    }

    private static Track importAudioOrVideo(Context ctx, Uri uri) throws Exception {
        VideoSource video = VideoSource.probe(ctx, uri);

        Track t;
        try {
            t = AudioDecoder.decode(ctx, uri, video != null ? "Vídeo" : "Audio");
        } catch (Exception e) {
            // Un vídeo puede no tener sonido: entonces la pista es solo imagen.
            if (video == null) throw e;
            t = new Track();
            t.sourceUri = uri;
            t.name = Utils.cleanName(Utils.fileName(ctx, uri));
            t.pcm = new short[0];
            t.frames = 0;
            t.trimStart = 0;
            t.trimEnd = 0;
        }

        if (video != null) {
            t.videoUri = video.uri;
            t.videoW = video.width;
            t.videoH = video.height;
            t.videoRotation = video.rotation;
            t.videoDurationSec = video.durationSec;
            if (t.frames <= 0) {
                // Pista sin audio: la duración y el recorte los marca la imagen.
                int f = (int) Math.max(1, Math.round(video.durationSec * Mixer.SR));
                t.frames = f;
                t.trimStart = 0;
                t.trimEnd = f;
            }
            int aspect = (video.width > 0 && video.height > 0)
                    ? video.width : 16;
            int ratioH = (video.width > 0 && video.height > 0) ? video.height : 9;
            int tw = Math.max(48, Math.min(220, Math.round(THUMB_H * aspect / (float) ratioH)));
            double[] step = new double[]{1};
            Bitmap[] th = VideoSource.thumbs(ctx, uri, video.durationSec, tw, THUMB_H,
                    MAX_THUMBS, step);
            t.thumbs = th;
            t.thumbStep = step[0];
        }
        return t;
    }
}
