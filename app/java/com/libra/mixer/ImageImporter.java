package com.libra.mixer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;

import java.io.InputStream;
import java.util.Locale;

/**
 * Importa una foto (PNG, JPEG, WebP, GIF, BMP, HEIC/HEIF, SVG…) como una pista
 * de imagen fija. La pista no tiene sonido: se rellena con silencio para que se
 * pueda recortar, mover y estirar igual que un vídeo, y dura 5 segundos por
 * defecto (se alarga o acorta con las asas de la línea de tiempo).
 */
public final class ImageImporter {

    private ImageImporter() {}

    /** Duración inicial de una foto al añadirla. */
    public static final double DEFAULT_SEC = 5.0;
    /** Lado máximo al decodificar (más que eso no aporta nada al exportar). */
    private static final int MAX_SIDE = 1920;
    private static final int THUMB_H = 96;

    private static final String[] EXTENSIONS = {
            ".png", ".jpg", ".jpeg", ".jfif", ".webp", ".gif", ".bmp",
            ".heic", ".heif", ".avif", ".svg", ".svgz"};

    /** ¿El archivo es una imagen que podamos convertir en pista? */
    public static boolean isImageUri(Context ctx, Uri uri) {
        if (uri == null) return false;
        String mime = null;
        try {
            mime = ctx.getContentResolver().getType(uri);
        } catch (Exception ignored) {}
        if (mime != null) {
            String m = mime.toLowerCase(Locale.US);
            if (m.startsWith("image/")) return true;
        }
        String name = rawName(ctx, uri);
        if (name == null) return false;
        String n = name.toLowerCase(Locale.US);
        for (String ext : EXTENSIONS) {
            if (n.endsWith(ext)) return true;
        }
        return false;
    }

    private static String rawName(Context ctx, Uri uri) {
        android.database.Cursor cur = null;
        try {
            cur = ctx.getContentResolver().query(uri, null, null, null, null);
            if (cur != null && cur.moveToFirst()) {
                int idx = cur.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    String n = cur.getString(idx);
                    if (n != null && !n.isEmpty()) return n;
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (cur != null) cur.close();
        }
        return uri.getLastPathSegment();
    }

    private static boolean looksLikeSvg(Context ctx, Uri uri) {
        try {
            String mime = ctx.getContentResolver().getType(uri);
            if (mime != null && mime.toLowerCase(Locale.US).contains("svg")) return true;
        } catch (Exception ignored) {}
        String name = rawName(ctx, uri);
        if (name == null) return false;
        String n = name.toLowerCase(Locale.US);
        return n.endsWith(".svg") || n.endsWith(".svgz");
    }

    /** Crea la pista de imagen a partir de un archivo. */
    public static Track importImage(Context ctx, Uri uri, String defaultName) throws Exception {
        Bitmap bmp = load(ctx, uri);
        if (bmp == null || bmp.getWidth() <= 0 || bmp.getHeight() <= 0) {
            throw new Exception("No se pudo leer la imagen");
        }

        Track t = new Track();
        t.sourceUri = uri;
        t.imageUri = uri;
        t.imageBmp = bmp;
        t.imageW = bmp.getWidth();
        t.imageH = bmp.getHeight();
        // Se reutilizan los campos de tamaño del vídeo para la previsualización.
        t.videoW = t.imageW;
        t.videoH = t.imageH;

        String name = defaultName;
        if (name == null || name.trim().isEmpty()) {
            name = Utils.fileName(ctx, uri);
            if (name == null || name.trim().isEmpty()) name = "Imagen";
        }
        t.name = name;

        int frames = (int) Math.round(DEFAULT_SEC * Mixer.SR);
        // Sin PCM: el mezclador trata el hueco como silencio (igual que un vídeo
        // mudo) y no gastamos memoria por cada foto.
        t.pcm = new short[0];
        t.frames = frames;
        t.trimStart = 0;
        t.trimEnd = frames;
        t.computePeaks();

        t.imageThumb = makeThumb(bmp);
        return t;
    }

    private static Bitmap makeThumb(Bitmap src) {
        try {
            int w = src.getWidth(), h = src.getHeight();
            if (w <= 0 || h <= 0) return null;
            int tw = Math.max(1, Math.round(THUMB_H * (w / (float) h)));
            if (tw > 260) tw = 260;
            Bitmap b = Bitmap.createScaledBitmap(src, tw, THUMB_H, true);
            return b == src ? src : b;
        } catch (Exception e) {
            return null;
        }
    }

    private static Bitmap load(Context ctx, Uri uri) throws Exception {
        Bitmap bmp = null;
        if (looksLikeSvg(ctx, uri)) {
            bmp = SvgRenderer.render(ctx, uri, MAX_SIDE);
        }
        if (bmp == null) bmp = decodeRaster(ctx, uri);
        if (bmp == null && Build.VERSION.SDK_INT >= 28) {
            bmp = decodeWithImageDecoder(ctx, uri);
        }
        if (bmp == null) return null;

        int w = bmp.getWidth(), h = bmp.getHeight();
        int max = Math.max(w, h);
        if (max > MAX_SIDE) {
            double s = MAX_SIDE / (double) max;
            int nw = Math.max(1, (int) Math.round(w * s));
            int nh = Math.max(1, (int) Math.round(h * s));
            Bitmap small = Bitmap.createScaledBitmap(bmp, nw, nh, true);
            if (small != bmp) bmp.recycle();
            bmp = small;
        }
        return bmp;
    }

    private static Bitmap decodeRaster(Context ctx, Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            InputStream in = ctx.getContentResolver().openInputStream(uri);
            try {
                BitmapFactory.decodeStream(in, null, bounds);
            } finally {
                in.close();
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

            int sample = 1;
            int max = Math.max(bounds.outWidth, bounds.outHeight);
            while (max / (sample * 2) >= MAX_SIDE) sample *= 2;

            BitmapFactory.Options opt = new BitmapFactory.Options();
            opt.inSampleSize = sample;
            opt.inPreferredConfig = Bitmap.Config.ARGB_8888;
            in = ctx.getContentResolver().openInputStream(uri);
            try {
                Bitmap b = BitmapFactory.decodeStream(in, null, opt);
                return b;
            } finally {
                in.close();
            }
        } catch (Exception e) {
            return null;
        }
    }

    private static Bitmap decodeWithImageDecoder(Context ctx, Uri uri) {
        if (Build.VERSION.SDK_INT < 28) return null;
        try {
            ImageDecoder.Source source = ImageDecoder.createSource(
                    ctx.getContentResolver(), uri);
            return ImageDecoder.decodeBitmap(source, new ImageDecoder.OnHeaderDecodedListener() {
                @Override public void onHeaderDecoded(ImageDecoder decoder,
                                                      ImageDecoder.ImageInfo info,
                                                      ImageDecoder.Source src) {
                    int w = info.getSize().getWidth();
                    int h = info.getSize().getHeight();
                    int max = Math.max(w, h);
                    if (max > MAX_SIDE) {
                        double s = MAX_SIDE / (double) max;
                        decoder.setTargetSize(Math.max(1, (int) Math.round(w * s)),
                                Math.max(1, (int) Math.round(h * s)));
                    }
                    if (Build.VERSION.SDK_INT >= 28) {
                        try { decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE); }
                        catch (Exception ignored) {}
                    }
                }
            });
        } catch (Throwable e) {
            return null;
        }
    }
}
