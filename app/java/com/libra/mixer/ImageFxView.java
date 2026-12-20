package com.libra.mixer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.View;

/**
 * Capa de la foto en la vista previa. Dibuja con el mismo código que la
 * exportación (ImageRenderer), así que se ve igual lo que se coloca aquí.
 */
public class ImageFxView extends View {

    private Track track;
    private float fxAlpha = 1f, fxDx = 0f, fxDy = 0f, fxScale = 1f;

    public ImageFxView(Context c) {
        super(c);
        setLayerType(LAYER_TYPE_SOFTWARE, null);   // sombras difuminadas
        setClickable(false);
        setFocusable(false);
    }

    /** Fija la foto y el efecto de entrada/salida del instante actual. */
    public void setFrame(Track t, float alpha, float dx, float dy, float scale) {
        track = t;
        fxAlpha = alpha;
        fxDx = dx;
        fxDy = dy;
        fxScale = scale;
        invalidate();
    }

    public void clear() {
        track = null;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        Track t = track;
        if (t == null) return;
        Bitmap b = t.imageBmp;
        if (b == null || b.isRecycled()) return;
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        double fit = Math.min(w / (double) b.getWidth(), h / (double) b.getHeight());
        float bw = (float) (b.getWidth() * fit);
        float bh = (float) (b.getHeight() * fit);
        float s = t.imgScale * fxScale;
        float cx = w * t.imgX + fxDx * w;
        float cy = h * t.imgY + fxDy * h;
        RectF r = new RectF(cx - bw * s / 2f, cy - bh * s / 2f,
                cx + bw * s / 2f, cy + bh * s / 2f);
        ImageRenderer.draw(c, b, r, t, fxAlpha);
    }
}
