package com.libra.mixer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.view.View;

/**
 * Guías de composición sobre la vista previa: centro, tercios y margen seguro.
 * Se muestran mientras se arrastra o redimensiona algo y resaltan la línea a la
 * que se ha imantado el elemento.
 */
public class GuideOverlayView extends View {

    private static final int ACCENT = 0xFF00E5C0;

    private boolean visible;
    private float snapX = -1f;
    private float snapY = -1f;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final DashPathEffect dash = new DashPathEffect(new float[]{10f, 8f}, 0f);

    public GuideOverlayView(Context c) {
        super(c);
        setClickable(false);
        setFocusable(false);
    }

    public void show(boolean v) {
        if (visible == v) return;
        visible = v;
        snapX = -1f;
        snapY = -1f;
        invalidate();
    }

    public boolean isShowing() {
        return visible;
    }

    /** Líneas (0..1) a las que está imantado el elemento; -1 = ninguna. */
    public void setSnap(float x, float y) {
        if (Math.abs(x - snapX) < 0.0001f && Math.abs(y - snapY) < 0.0001f) return;
        snapX = x;
        snapY = y;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        if (!visible) return;
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        // Margen seguro.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.5f);
        paint.setColor(0x33FFFFFF);
        paint.setPathEffect(null);
        float mx = w * 0.06f;
        float my = h * 0.06f;
        c.drawRect(mx, my, w - mx, h - my, paint);

        // Tercios (discontinuos).
        paint.setPathEffect(dash);
        paint.setColor(0x3DFFFFFF);
        paint.setStrokeWidth(1.2f);
        c.drawLine(w / 3f, 0, w / 3f, h, paint);
        c.drawLine(2 * w / 3f, 0, 2 * w / 3f, h, paint);
        c.drawLine(0, h / 3f, w, h / 3f, paint);
        c.drawLine(0, 2 * h / 3f, w, 2 * h / 3f, paint);
        paint.setPathEffect(null);

        // Centro.
        paint.setColor(0x66FFFFFF);
        paint.setStrokeWidth(1.4f);
        c.drawLine(w / 2f, 0, w / 2f, h, paint);
        c.drawLine(0, h / 2f, w, h / 2f, paint);

        // Líneas imantadas.
        paint.setStrokeWidth(3f);
        paint.setColor(ACCENT);
        paint.setShadowLayer(6f, 0, 0, 0xAA00E5C0);
        if (snapX >= 0f) c.drawLine(w * snapX, 0, w * snapX, h, paint);
        if (snapY >= 0f) c.drawLine(0, h * snapY, w, h * snapY, paint);
        paint.clearShadowLayer();

        // Punto central.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xCCFFFFFF);
        c.drawCircle(w / 2f, h / 2f, 4f, paint);
        paint.setColor(ACCENT);
        c.drawCircle(w / 2f, h / 2f, 2f, paint);

        // Marco exterior.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1f);
        paint.setColor(0x22FFFFFF);
        c.drawRect(0.5f, 0.5f, w - 0.5f, h - 0.5f, paint);
        paint.setStyle(Paint.Style.FILL);
    }
}
