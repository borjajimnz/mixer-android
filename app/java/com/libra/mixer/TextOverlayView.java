package com.libra.mixer;

import android.content.Context;
import android.graphics.Canvas;
import android.view.MotionEvent;
import android.view.View;

import java.util.List;

/** Capa transparente encima del vídeo que dibuja los rótulos de texto. */
public class TextOverlayView extends View {

    private List<TextItem> items;
    private double time = 0;

    public TextOverlayView(Context c) {
        super(c);
        setLayerType(LAYER_TYPE_SOFTWARE, null);   // sombra y alfa finos
        setClickable(false);
        setFocusable(false);
    }

    public void setItems(List<TextItem> items) {
        this.items = items;
        invalidate();
    }

    public void setTime(double seconds) {
        if (Math.abs(seconds - time) < 0.004) return;
        time = seconds;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (items == null || items.isEmpty()) return;
        TextItem.drawAll(canvas, getWidth(), getHeight(), time, items);
    }

    @Override public boolean onTouchEvent(MotionEvent ev) {
        return false;   // el panel de vídeo recibe los toques, no esta capa
    }
}
