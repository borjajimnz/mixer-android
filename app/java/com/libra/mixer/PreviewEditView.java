package com.libra.mixer;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;

/**
 * Capa transparente sobre la vista previa para colocar la imagen o el texto:
 * arrastrar con un dedo y pellizcar con dos para cambiar el tamaño.
 */
public class PreviewEditView extends View {

    public interface Listener {
        /** Devuelve true si hay algo editable bajo el dedo. */
        boolean onEditDown(float nx, float ny);
        void onEditMove(float nx, float ny);
        /** factor > 1 = agrandar, < 1 = reducir; nx/ny = dedo que queda. */
        void onEditScale(float factor, float nx, float ny);
        void onEditUp();
    }

    private Listener listener;
    private boolean active;
    private boolean pinch;
    private float lastSpan;
    private float lastX, lastY;

    public PreviewEditView(Context c) {
        super(c);
        setFocusable(false);
    }

    public void setListener(Listener l) {
        listener = l;
    }

    @Override public boolean onTouchEvent(MotionEvent ev) {
        if (listener == null) return false;
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                active = listener.onEditDown(nx(ev.getX()), ny(ev.getY()));
                pinch = false;
                lastX = ev.getX();
                lastY = ev.getY();
                if (active && getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                return active;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (!active) return false;
                if (ev.getPointerCount() >= 2) {
                    pinch = true;
                    lastSpan = span(ev);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!active) return false;
                if (pinch) {
                    float s = span(ev);
                    if (lastSpan > 1f && s > 1f) {
                        listener.onEditScale(s / lastSpan,
                                nx(ev.getX(0)), ny(ev.getY(0)));
                    }
                    lastSpan = s;
                } else {
                    listener.onEditMove(nx(ev.getX()), ny(ev.getY()));
                    lastX = ev.getX();
                    lastY = ev.getY();
                }
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                if (active && ev.getPointerCount() <= 2) pinch = false;
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (active) {
                    active = false;
                    listener.onEditUp();
                }
                return true;
            default:
                return active;
        }
    }

    private float nx(float px) {
        int w = getWidth();
        return w <= 0 ? 0.5f : px / w;
    }

    private float ny(float py) {
        int h = getHeight();
        return h <= 0 ? 0.5f : py / h;
    }

    private float span(MotionEvent ev) {
        if (ev.getPointerCount() < 2) return 0f;
        float dx = ev.getX(0) - ev.getX(1);
        float dy = ev.getY(0) - ev.getY(1);
        return (float) Math.hypot(dx, dy);
    }
}
