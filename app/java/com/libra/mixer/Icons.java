package com.libra.mixer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * Juego de iconos de línea dibujados con Canvas (sin recursos externos).
 * Todos se definen en una rejilla de 24×24 y se escalan al tamaño pedido,
 * así que quedan nítidos a cualquier densidad.
 */
public final class Icons {

    public static final String PLAY = "play";
    public static final String PAUSE = "pause";
    public static final String RECORD = "record";
    public static final String UNDO = "undo";
    public static final String REDO = "redo";
    public static final String PLUS = "plus";
    public static final String CLOSE = "close";
    public static final String MORE = "more";
    public static final String GRID = "grid";
    public static final String EXPORT = "export";
    public static final String IMPORT = "import";
    public static final String MIC = "mic";
    public static final String MUSIC = "music";
    public static final String TEXT = "text";
    public static final String VIDEO = "video";
    public static final String FILM = "film";
    public static final String IMAGE = "image";
    public static final String VOLUME = "volume";
    public static final String MUTE = "mute";
    public static final String LOCK = "lock";
    public static final String UNLOCK = "unlock";
    public static final String SPLIT = "split";
    public static final String TRASH = "trash";
    public static final String COPY = "copy";
    public static final String FULLSCREEN = "fullscreen";
    public static final String EXIT_FULLSCREEN = "exit_fullscreen";
    public static final String SEARCH = "search";
    public static final String FOLDER = "folder";
    public static final String SAVE = "save";
    public static final String MAGNET = "magnet";
    public static final String ZOOM_IN = "zoom_in";
    public static final String ZOOM_OUT = "zoom_out";
    public static final String CHEVRON_LEFT = "chevron_left";
    public static final String CHEVRON_RIGHT = "chevron_right";
    public static final String CHECK = "check";
    public static final String SETTINGS = "settings";
    public static final String WAVE = "wave";
    public static final String LOOP = "loop";
    public static final String NORMALIZE = "normalize";
    public static final String PALETTE = "palette";
    public static final String FIT = "fit";
    public static final String INFO = "info";
    public static final String HEADPHONES = "headphones";
    public static final String CLOCK = "clock";
    public static final String RANGE = "range";

    private Icons() {}

    /** Dibuja el icono en el cuadrado (left, top, size, size). */
    public static void draw(Canvas c, String name, float left, float top, float size,
                            int color, float strokeDp) {
        if (name == null || size <= 0) return;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStyle(Paint.Style.STROKE);

        float s = size / 24f;
        // El lienzo se escala 24 -> size. El grosor debe darse en unidades del
        // lienzo (no en píxeles) o los trazos saldrían muchísimo más gordos.
        float eff = strokeDp * 0.65f;
        float min = size * 0.040f;
        float max = size * 0.075f;
        if (eff < min) eff = min;
        if (eff > max) eff = max;
        p.setStrokeWidth(Math.max(0.65f, eff / Math.max(0.01f, s)));

        int save = c.save();
        c.translate(left, top);
        c.scale(s, s);

        try {
            draw24(c, name, p);
        } finally {
            c.restoreToCount(save);
        }
    }

    private static void fill(Paint p) {
        p.setStyle(Paint.Style.FILL);
        p.setStrokeWidth(0);
    }

    private static void stroke(Paint p) {
        p.setStyle(Paint.Style.STROKE);
    }

    private static void draw24(Canvas c, String n, Paint p) {
        switch (n) {
            case PLAY: {
                fill(p);
                Path t = new Path();
                t.moveTo(8.4f, 5.2f);
                t.lineTo(19.2f, 12f);
                t.lineTo(8.4f, 18.8f);
                t.close();
                c.drawPath(t, p);
                break;
            }
            case PAUSE: {
                fill(p);
                c.drawRoundRect(new RectF(7f, 5f, 10.6f, 19f), 1.6f, 1.6f, p);
                c.drawRoundRect(new RectF(13.4f, 5f, 17f, 19f), 1.6f, 1.6f, p);
                break;
            }
            case RECORD: {
                stroke(p);
                c.drawCircle(12f, 12f, 8.2f, p);
                fill(p);
                c.drawCircle(12f, 12f, 4.1f, p);
                break;
            }
            case UNDO: {
                stroke(p);
                Path a = new Path();
                a.moveTo(9f, 5.5f);
                a.lineTo(3.8f, 10.7f);
                a.lineTo(9f, 15.9f);
                c.drawPath(a, p);
                Path b = new Path();
                b.moveTo(3.8f, 10.7f);
                b.lineTo(13.6f, 10.7f);
                b.cubicTo(16.8f, 10.7f, 19.2f, 13.1f, 19.2f, 16.3f);
                b.cubicTo(19.2f, 17.6f, 18.8f, 18.8f, 18.2f, 19.8f);
                c.drawPath(b, p);
                break;
            }
            case REDO: {
                stroke(p);
                Path a = new Path();
                a.moveTo(15f, 5.5f);
                a.lineTo(20.2f, 10.7f);
                a.lineTo(15f, 15.9f);
                c.drawPath(a, p);
                Path b = new Path();
                b.moveTo(20.2f, 10.7f);
                b.lineTo(10.4f, 10.7f);
                b.cubicTo(7.2f, 10.7f, 4.8f, 13.1f, 4.8f, 16.3f);
                b.cubicTo(4.8f, 17.6f, 5.2f, 18.8f, 5.8f, 19.8f);
                c.drawPath(b, p);
                break;
            }
            case PLUS: {
                stroke(p);
                c.drawLine(12f, 5f, 12f, 19f, p);
                c.drawLine(5f, 12f, 19f, 12f, p);
                break;
            }
            case CLOSE: {
                stroke(p);
                c.drawLine(6.5f, 6.5f, 17.5f, 17.5f, p);
                c.drawLine(17.5f, 6.5f, 6.5f, 17.5f, p);
                break;
            }
            case MORE: {
                fill(p);
                c.drawCircle(6f, 12f, 1.7f, p);
                c.drawCircle(12f, 12f, 1.7f, p);
                c.drawCircle(18f, 12f, 1.7f, p);
                break;
            }
            case GRID: {
                stroke(p);
                c.drawRoundRect(new RectF(4f, 4f, 10.5f, 10.5f), 2f, 2f, p);
                c.drawRoundRect(new RectF(13.5f, 4f, 20f, 10.5f), 2f, 2f, p);
                c.drawRoundRect(new RectF(4f, 13.5f, 10.5f, 20f), 2f, 2f, p);
                c.drawRoundRect(new RectF(13.5f, 13.5f, 20f, 20f), 2f, 2f, p);
                break;
            }
            case EXPORT:
            case IMPORT: {
                stroke(p);
                boolean up = EXPORT.equals(n);
                Path t = new Path();
                t.moveTo(5f, 15.5f);
                t.lineTo(5f, 19f);
                t.lineTo(19f, 19f);
                t.lineTo(19f, 15.5f);
                c.drawPath(t, p);
                if (up) {
                    c.drawLine(12f, 4.5f, 12f, 14.5f, p);
                    c.drawLine(8f, 8.5f, 12f, 4.5f, p);
                    c.drawLine(16f, 8.5f, 12f, 4.5f, p);
                } else {
                    c.drawLine(12f, 4.5f, 12f, 14.5f, p);
                    c.drawLine(8f, 10.5f, 12f, 14.5f, p);
                    c.drawLine(16f, 10.5f, 12f, 14.5f, p);
                }
                break;
            }
            case MIC: {
                stroke(p);
                c.drawRoundRect(new RectF(9f, 3f, 15f, 14f), 3f, 3f, p);
                Path a = new Path();
                a.moveTo(6f, 11f);
                a.cubicTo(6f, 14.4f, 8.7f, 17.1f, 12f, 17.1f);
                a.cubicTo(15.3f, 17.1f, 18f, 14.4f, 18f, 11f);
                c.drawPath(a, p);
                c.drawLine(12f, 17.2f, 12f, 21f, p);
                c.drawLine(9f, 21f, 15f, 21f, p);
                break;
            }
            case MUSIC: {
                stroke(p);
                c.drawCircle(7f, 17.5f, 2.6f, p);
                c.drawCircle(18f, 15.5f, 2.6f, p);
                c.drawLine(9.6f, 17.5f, 9.6f, 6.2f, p);
                c.drawLine(20.6f, 15.5f, 20.6f, 4.2f, p);
                Path beam = new Path();
                beam.moveTo(9.6f, 6.2f);
                beam.lineTo(20.6f, 4.2f);
                beam.lineTo(20.6f, 7.6f);
                beam.lineTo(9.6f, 9.6f);
                beam.close();
                fill(p);
                c.drawPath(beam, p);
                break;
            }
            case TEXT: {
                stroke(p);
                c.drawLine(5f, 6f, 19f, 6f, p);
                c.drawLine(12f, 6f, 12f, 19.5f, p);
                c.drawLine(9f, 19.5f, 15f, 19.5f, p);
                break;
            }
            case VIDEO: {
                stroke(p);
                c.drawRoundRect(new RectF(3f, 6f, 21f, 18f), 3f, 3f, p);
                fill(p);
                Path t = new Path();
                t.moveTo(10f, 9f);
                t.lineTo(16f, 12f);
                t.lineTo(10f, 15f);
                t.close();
                c.drawPath(t, p);
                break;
            }
            case FILM: {
                stroke(p);
                c.drawRoundRect(new RectF(3f, 4.5f, 21f, 19.5f), 2.5f, 2.5f, p);
                c.drawLine(7.5f, 4.5f, 7.5f, 19.5f, p);
                c.drawLine(16.5f, 4.5f, 16.5f, 19.5f, p);
                c.drawLine(3f, 8.4f, 7.5f, 8.4f, p);
                c.drawLine(3f, 15.6f, 7.5f, 15.6f, p);
                c.drawLine(16.5f, 8.4f, 21f, 8.4f, p);
                c.drawLine(16.5f, 15.6f, 21f, 15.6f, p);
                break;
            }
            case IMAGE: {
                stroke(p);
                c.drawRoundRect(new RectF(3f, 4.5f, 21f, 19.5f), 2.5f, 2.5f, p);
                fill(p);
                Path mtn = new Path();
                mtn.moveTo(5f, 17f);
                mtn.lineTo(9.6f, 11.2f);
                mtn.lineTo(12.8f, 14.8f);
                mtn.lineTo(15.4f, 11.6f);
                mtn.lineTo(19f, 17f);
                mtn.close();
                c.drawPath(mtn, p);
                c.drawCircle(7.6f, 7.9f, 1.4f, p);
                break;
            }
            case VOLUME: {
                stroke(p);
                Path sp = new Path();
                sp.moveTo(4f, 9.2f);
                sp.lineTo(7.6f, 9.2f);
                sp.lineTo(12f, 5f);
                sp.lineTo(12f, 19f);
                sp.lineTo(7.6f, 14.8f);
                sp.lineTo(4f, 14.8f);
                sp.close();
                c.drawPath(sp, p);
                Path a1 = new Path();
                a1.moveTo(15f, 9f);
                a1.cubicTo(16.6f, 10.4f, 16.6f, 13.6f, 15f, 15f);
                c.drawPath(a1, p);
                Path a2 = new Path();
                a2.moveTo(17.6f, 6.6f);
                a2.cubicTo(20.6f, 9.2f, 20.6f, 14.8f, 17.6f, 17.4f);
                c.drawPath(a2, p);
                break;
            }
            case MUTE: {
                stroke(p);
                Path sp = new Path();
                sp.moveTo(3f, 9.2f);
                sp.lineTo(6.6f, 9.2f);
                sp.lineTo(11f, 5f);
                sp.lineTo(11f, 19f);
                sp.lineTo(6.6f, 14.8f);
                sp.lineTo(3f, 14.8f);
                sp.close();
                c.drawPath(sp, p);
                c.drawLine(15f, 9.5f, 20.5f, 15f, p);
                c.drawLine(20.5f, 9.5f, 15f, 15f, p);
                break;
            }
            case LOCK:
            case UNLOCK: {
                stroke(p);
                c.drawRoundRect(new RectF(4.5f, 10.5f, 19.5f, 20.5f), 3f, 3f, p);
                Path arc = new Path();
                if (LOCK.equals(n)) {
                    arc.moveTo(8f, 10.5f);
                    arc.lineTo(8f, 7.5f);
                    arc.cubicTo(8f, 3.9f, 16f, 3.9f, 16f, 7.5f);
                    arc.lineTo(16f, 10.5f);
                } else {
                    arc.moveTo(8f, 10.5f);
                    arc.lineTo(8f, 7.5f);
                    arc.cubicTo(8f, 3.9f, 16f, 3.9f, 16f, 7.5f);
                }
                c.drawPath(arc, p);
                fill(p);
                c.drawCircle(12f, 15.3f, 1.3f, p);
                break;
            }
            case SPLIT: {
                stroke(p);
                c.drawLine(12f, 2.5f, 12f, 21.5f, p);
                c.drawRoundRect(new RectF(3f, 5.5f, 9.5f, 10.5f), 2f, 2f, p);
                c.drawRoundRect(new RectF(3f, 13.5f, 9.5f, 18.5f), 2f, 2f, p);
                c.drawRoundRect(new RectF(14.5f, 5.5f, 21f, 10.5f), 2f, 2f, p);
                c.drawRoundRect(new RectF(14.5f, 13.5f, 21f, 18.5f), 2f, 2f, p);
                break;
            }
            case TRASH: {
                stroke(p);
                c.drawLine(3.8f, 6.8f, 20.2f, 6.8f, p);
                c.drawLine(9.2f, 3.8f, 14.8f, 3.8f, p);
                Path b = new Path();
                b.moveTo(6f, 6.8f);
                b.lineTo(7.1f, 19.5f);
                b.lineTo(16.9f, 19.5f);
                b.lineTo(18f, 6.8f);
                c.drawPath(b, p);
                c.drawLine(10.2f, 10.2f, 10.6f, 16.2f, p);
                c.drawLine(13.8f, 10.2f, 13.4f, 16.2f, p);
                break;
            }
            case COPY: {
                stroke(p);
                c.drawRoundRect(new RectF(8.5f, 8.5f, 20f, 20f), 3f, 3f, p);
                Path b = new Path();
                b.moveTo(15.5f, 8.5f);
                b.lineTo(15.5f, 6f);
                b.cubicTo(15.5f, 4.6f, 14.4f, 3.5f, 13f, 3.5f);
                b.lineTo(6f, 3.5f);
                b.cubicTo(4.6f, 3.5f, 3.5f, 4.6f, 3.5f, 6f);
                b.lineTo(3.5f, 13f);
                b.cubicTo(3.5f, 14.4f, 4.6f, 15.5f, 6f, 15.5f);
                b.lineTo(8.5f, 15.5f);
                c.drawPath(b, p);
                break;
            }
            case FULLSCREEN:
            case EXIT_FULLSCREEN: {
                stroke(p);
                boolean in = EXIT_FULLSCREEN.equals(n);
                if (!in) {
                    c.drawLine(4f, 9f, 4f, 4f, p);
                    c.drawLine(4f, 4f, 9f, 4f, p);
                    c.drawLine(20f, 9f, 20f, 4f, p);
                    c.drawLine(20f, 4f, 15f, 4f, p);
                    c.drawLine(4f, 15f, 4f, 20f, p);
                    c.drawLine(4f, 20f, 9f, 20f, p);
                    c.drawLine(20f, 15f, 20f, 20f, p);
                    c.drawLine(20f, 20f, 15f, 20f, p);
                } else {
                    c.drawLine(4f, 9f, 9f, 9f, p);
                    c.drawLine(9f, 9f, 9f, 4f, p);
                    c.drawLine(20f, 9f, 15f, 9f, p);
                    c.drawLine(15f, 9f, 15f, 4f, p);
                    c.drawLine(4f, 15f, 9f, 15f, p);
                    c.drawLine(9f, 15f, 9f, 20f, p);
                    c.drawLine(20f, 15f, 15f, 15f, p);
                    c.drawLine(15f, 15f, 15f, 20f, p);
                }
                break;
            }
            case SEARCH: {
                stroke(p);
                c.drawCircle(10.5f, 10.5f, 6.2f, p);
                c.drawLine(15f, 15f, 20.5f, 20.5f, p);
                break;
            }
            case FOLDER: {
                stroke(p);
                Path f = new Path();
                f.moveTo(3.5f, 7f);
                f.lineTo(3.5f, 18.2f);
                f.cubicTo(3.5f, 19.2f, 4.3f, 20f, 5.3f, 20f);
                f.lineTo(18.7f, 20f);
                f.cubicTo(19.7f, 20f, 20.5f, 19.2f, 20.5f, 18.2f);
                f.lineTo(20.5f, 9f);
                f.cubicTo(20.5f, 8f, 19.7f, 7.2f, 18.7f, 7.2f);
                f.lineTo(11.5f, 7.2f);
                f.lineTo(9.4f, 4.2f);
                f.lineTo(5.3f, 4.2f);
                f.cubicTo(4.3f, 4.2f, 3.5f, 5f, 3.5f, 6f);
                f.close();
                c.drawPath(f, p);
                break;
            }
            case SAVE: {
                stroke(p);
                Path f = new Path();
                f.moveTo(4.5f, 6.2f);
                f.cubicTo(4.5f, 5.3f, 5.3f, 4.5f, 6.2f, 4.5f);
                f.lineTo(16.2f, 4.5f);
                f.lineTo(19.5f, 7.8f);
                f.lineTo(19.5f, 17.8f);
                f.cubicTo(19.5f, 18.7f, 18.7f, 19.5f, 17.8f, 19.5f);
                f.lineTo(6.2f, 19.5f);
                f.cubicTo(5.3f, 19.5f, 4.5f, 18.7f, 4.5f, 17.8f);
                f.close();
                c.drawPath(f, p);
                c.drawRoundRect(new RectF(8f, 4.5f, 15.5f, 9.5f), 1f, 1f, p);
                c.drawRoundRect(new RectF(7.3f, 13f, 16.7f, 19.5f), 1.5f, 1.5f, p);
                break;
            }
            case MAGNET: {
                stroke(p);
                Path m = new Path();
                m.moveTo(5.5f, 4f);
                m.lineTo(5.5f, 11.5f);
                m.cubicTo(5.5f, 15.1f, 8.4f, 18f, 12f, 18f);
                m.cubicTo(15.6f, 18f, 18.5f, 15.1f, 18.5f, 11.5f);
                m.lineTo(18.5f, 4f);
                c.drawPath(m, p);
                fill(p);
                c.drawRoundRect(new RectF(4.2f, 3.2f, 7.2f, 7.2f), 1f, 1f, p);
                c.drawRoundRect(new RectF(16.8f, 3.2f, 19.8f, 7.2f), 1f, 1f, p);
                break;
            }
            case ZOOM_IN:
            case ZOOM_OUT: {
                stroke(p);
                c.drawCircle(10.5f, 10.5f, 6.3f, p);
                c.drawLine(15.1f, 15.1f, 20.5f, 20.5f, p);
                c.drawLine(7.8f, 10.5f, 13.2f, 10.5f, p);
                if (ZOOM_IN.equals(n)) c.drawLine(10.5f, 7.8f, 10.5f, 13.2f, p);
                break;
            }
            case CHEVRON_LEFT: {
                stroke(p);
                Path a = new Path();
                a.moveTo(14.5f, 5.5f);
                a.lineTo(8f, 12f);
                a.lineTo(14.5f, 18.5f);
                c.drawPath(a, p);
                break;
            }
            case CHEVRON_RIGHT: {
                stroke(p);
                Path a = new Path();
                a.moveTo(9.5f, 5.5f);
                a.lineTo(16f, 12f);
                a.lineTo(9.5f, 18.5f);
                c.drawPath(a, p);
                break;
            }
            case CHECK: {
                stroke(p);
                Path a = new Path();
                a.moveTo(4.8f, 12.5f);
                a.lineTo(9.8f, 17.5f);
                a.lineTo(19.2f, 6.5f);
                c.drawPath(a, p);
                break;
            }
            case SETTINGS: {
                stroke(p);
                c.drawLine(4f, 7f, 20f, 7f, p);
                c.drawLine(4f, 12f, 20f, 12f, p);
                c.drawLine(4f, 17f, 20f, 17f, p);
                fill(p);
                c.drawCircle(9f, 7f, 2.1f, p);
                c.drawCircle(15f, 12f, 2.1f, p);
                c.drawCircle(7.5f, 17f, 2.1f, p);
                break;
            }
            case WAVE: {
                fill(p);
                float[] h = {7f, 12f, 18f, 10f, 15f, 20f, 9f, 13f, 6f};
                for (int i = 0; i < h.length; i++) {
                    float x = 4f + i * 2.05f;
                    float half = h[i] / 2f;
                    c.drawRoundRect(new RectF(x, 12f - half, x + 1.25f, 12f + half),
                            0.6f, 0.6f, p);
                }
                break;
            }
            case LOOP: {
                stroke(p);
                Path a = new Path();
                a.moveTo(6f, 8.5f);
                a.lineTo(17.5f, 8.5f);
                a.cubicTo(19.4f, 8.5f, 21f, 10.1f, 21f, 12f);
                a.cubicTo(21f, 13.9f, 19.4f, 15.5f, 17.5f, 15.5f);
                a.lineTo(6.5f, 15.5f);
                c.drawPath(a, p);
                Path b = new Path();
                b.moveTo(9f, 5.5f);
                b.lineTo(6f, 8.5f);
                b.lineTo(9f, 11.5f);
                c.drawPath(b, p);
                Path d = new Path();
                d.moveTo(15f, 12.5f);
                d.lineTo(18f, 15.5f);
                d.lineTo(15f, 18.5f);
                c.drawPath(d, p);
                break;
            }
            case NORMALIZE: {
                stroke(p);
                c.drawLine(5f, 18f, 5f, 12f, p);
                c.drawLine(9.5f, 18f, 9.5f, 7f, p);
                c.drawLine(14f, 18f, 14f, 10f, p);
                c.drawLine(18.5f, 18f, 18.5f, 4.5f, p);
                fill(p);
                Path t = new Path();
                t.moveTo(12.5f, 4.2f);
                t.lineTo(15.6f, 7.3f);
                t.lineTo(9.4f, 7.3f);
                t.close();
                c.drawPath(t, p);
                break;
            }
            case PALETTE: {
                stroke(p);
                c.drawCircle(12f, 12f, 8.3f, p);
                fill(p);
                c.drawCircle(9f, 9.2f, 1.5f, p);
                c.drawCircle(15f, 9.2f, 1.5f, p);
                c.drawCircle(8.2f, 14.2f, 1.5f, p);
                c.drawCircle(15.8f, 14.2f, 1.5f, p);
                c.drawCircle(12f, 16.6f, 1.5f, p);
                break;
            }
            case FIT: {
                stroke(p);
                c.drawLine(4f, 9f, 4f, 4f, p);
                c.drawLine(4f, 4f, 9f, 4f, p);
                c.drawLine(20f, 9f, 20f, 4f, p);
                c.drawLine(20f, 4f, 15f, 4f, p);
                c.drawLine(4f, 15f, 4f, 20f, p);
                c.drawLine(4f, 20f, 9f, 20f, p);
                c.drawLine(20f, 15f, 20f, 20f, p);
                c.drawLine(20f, 20f, 15f, 20f, p);
                c.drawLine(9f, 12f, 15f, 12f, p);
                break;
            }
            case INFO: {
                stroke(p);
                c.drawCircle(12f, 12f, 8.6f, p);
                c.drawLine(12f, 11f, 12f, 16.5f, p);
                fill(p);
                c.drawCircle(12f, 7.8f, 1.15f, p);
                break;
            }
            case RANGE: {
                stroke(p);
                c.drawLine(5f, 4.5f, 5f, 19.5f, p);
                c.drawLine(19f, 4.5f, 19f, 19.5f, p);
                c.drawLine(5f, 4.5f, 9f, 4.5f, p);
                c.drawLine(5f, 19.5f, 9f, 19.5f, p);
                c.drawLine(19f, 4.5f, 15f, 4.5f, p);
                c.drawLine(19f, 19.5f, 15f, 19.5f, p);
                c.drawLine(9f, 12f, 15f, 12f, p);
                break;
            }
            case CLOCK: {
                stroke(p);
                c.drawCircle(12f, 12f, 8.4f, p);
                Path a = new Path();
                a.moveTo(12f, 6.8f);
                a.lineTo(12f, 12.2f);
                a.lineTo(16f, 14.4f);
                c.drawPath(a, p);
                break;
            }
            case HEADPHONES: {
                stroke(p);
                Path a = new Path();
                a.moveTo(4.5f, 14f);
                a.lineTo(4.5f, 12f);
                a.cubicTo(4.5f, 7.9f, 7.9f, 4.5f, 12f, 4.5f);
                a.cubicTo(16.1f, 4.5f, 19.5f, 7.9f, 19.5f, 12f);
                a.lineTo(19.5f, 14f);
                c.drawPath(a, p);
                c.drawRoundRect(new RectF(3.2f, 13f, 7.2f, 20f), 2f, 2f, p);
                c.drawRoundRect(new RectF(16.8f, 13f, 20.8f, 20f), 2f, 2f, p);
                break;
            }
            default:
                break;
        }
    }

    /** Vista que muestra uno de los iconos, con tinte y tamaño configurables. */
    public static class IconView extends View {
        private String icon;
        private int tint;
        private float size;
        private float stroke;

        public IconView(Context c, String icon, float sizeDp, int tint) {
            super(c);
            this.icon = icon;
            this.tint = tint;
            this.size = Ui.dp(c, sizeDp);
            this.stroke = Ui.dp(c, 1.9f);
            setWillNotDraw(false);
        }

        public void setIcon(String icon) {
            this.icon = icon;
            invalidate();
        }

        public void setTint(int tint) {
            this.tint = tint;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float s = Math.min(size, Math.min(getWidth(), getHeight()));
            if (s <= 0) s = size;
            float l = (getWidth() - s) / 2f;
            float t = (getHeight() - s) / 2f;
            Icons.draw(canvas, icon, l, t, s, tint, stroke);
        }
    }
}
