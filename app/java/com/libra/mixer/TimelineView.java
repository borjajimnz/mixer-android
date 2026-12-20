package com.libra.mixer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.util.List;

/**
 * Línea de tiempo multipista: forma de onda, miniaturas de vídeo, recorte,
 * arrastre, reordenación, bloqueo, imán y zoom. La columna izquierda muestra
 * el tipo de cada carril, como en un editor profesional.
 */
public class TimelineView extends View {

    public interface Listener {
        void onSelect(int index);
        void onSeek(double seconds);
        void onEdit();
        void onOrder();
        void onTextSelect(int index);
        /** Pulsación larga sobre una pista (abre sus ajustes). */
        void onLongSelect(int index);
        /** Cambio del rango de exportación (marcas A y B). */
        void onRangeChanged(double start, double end);
        /** Fin de un gesto que cambió algo (para el historial). */
        void onCommit();
    }

    private static final int MODE_NONE = 0;
    private static final int MODE_UNDECIDED = 1;
    private static final int MODE_SEEK = 2;
    private static final int MODE_MOVE = 3;
    private static final int MODE_TRIM_L = 4;
    private static final int MODE_TRIM_R = 5;
    private static final int MODE_SCROLL_Y = 6;
    private static final int MODE_PAN_X = 7;
    private static final int MODE_REORDER = 8;
    private static final int MODE_TEXT_MOVE = 9;
    private static final int MODE_TEXT_TRIM_L = 10;
    private static final int MODE_TEXT_TRIM_R = 11;
    private static final int MODE_RANGE_A = 12;
    private static final int MODE_RANGE_B = 13;

    private List<Track> tracks;
    private List<TextItem> texts;
    private int selected = -1;
    private int selectedText = -1;
    private int textCandidate = -1;
    private double downTextStart, downTextEnd;
    private Listener listener;

    private float pps = 70f;      // píxeles por segundo
    private float scrollX = 0f;
    private float scrollY = 0f;
    private double playhead = 0;
    private boolean playing = false;
    private boolean snapEnabled = true;
    private double rangeStart = -1;
    private double rangeEnd = -1;

    private float density;
    private int rulerH;
    private int rowH;
    private int textRowH;
    private int gutterW;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint blockPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect srcRect = new Rect();
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rulerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Path clipPath = new Path();
    private final RectF rect = new RectF();

    private float[] lineBuf = new float[0];

    // estado del gesto de un dedo
    private int mode = MODE_NONE;
    private int candidateMode = MODE_NONE;
    private int candidateTrack = -1;
    private float downX, downY, downScrollX, downScrollY;
    private double downStart;
    private int downTrimStart, downTrimEnd;
    private float touchSlop;
    private long downAt;
    private int downTrack = -1;
    /** Índice resaltado mientras se arrastra una pista arriba/abajo. */
    private int dropIndex = -1;
    private boolean gestureChanged = false;
    private double snapLine = -1;

    // gesto de dos dedos (mover + zoom a la vez)
    private boolean multiTouch = false;
    private boolean suppressTap = false;
    private float pinchDist0 = 0f;
    private float pinchPps0 = 70f;
    private double pinchTime0 = 0;

    public TimelineView(Context c, AttributeSet a) {
        super(c, a);
        init(c);
    }

    public TimelineView(Context c) {
        super(c);
        init(c);
    }

    private void init(Context c) {
        density = c.getResources().getDisplayMetrics().density;
        pps = dp(56);
        rulerH = dp(34);
        rowH = dp(66);
        textRowH = dp(36);
        gutterW = dp(46);
        setBackgroundColor(Ui.BG);
        setFocusable(true);

        textPaint.setTextSize(dp(10.5f));
        textPaint.setFakeBoldText(true);
        textPaint.setShadowLayer(Math.max(1f, dp(2)), 0, Math.max(1, dp(1)), 0xCC000000);

        rulerPaint.setTextSize(dp(9.5f));

        wavePaint.setStyle(Paint.Style.STROKE);
        wavePaint.setStrokeWidth(Math.max(1f, dp(1.7f)));
        wavePaint.setStrokeCap(Paint.Cap.ROUND);

        thumbPaint.setFilterBitmap(true);

        touchSlop = dp(6);
    }

    private int dp(float v) {
        return Math.round(v * density);
    }

    public void setTracks(List<Track> t) {
        this.tracks = t;
        clampRange();
        clampScroll();
        invalidate();
    }

    public void setTexts(List<TextItem> t) {
        this.texts = t;
        clampScroll();
        invalidate();
    }

    public void setListener(Listener l) { this.listener = l; }

    public void setSelected(int index) {
        selected = index;
        invalidate();
    }

    public int getSelected() { return selected; }

    public void setPlaying(boolean p) { this.playing = p; }

    public void setPlayhead(double sec) {
        playhead = Math.max(0, sec);
        if (playing) ensurePlayheadVisible();
        invalidate();
    }

    public double getPlayhead() { return playhead; }

    public float getPps() { return pps; }

    public void setSnapEnabled(boolean b) {
        snapEnabled = b;
        invalidate();
    }

    public boolean isSnapEnabled() { return snapEnabled; }

    public boolean hasRange() { return rangeStart >= 0 && rangeEnd > rangeStart + 0.05; }

    public double getRangeStart() { return rangeStart; }

    public double getRangeEnd() { return rangeEnd; }

    public void setRange(double start, double end) {
        double total = totalDuration();
        if (total <= 0.05 || end <= start + 0.05) {
            rangeStart = -1;
            rangeEnd = -1;
        } else {
            rangeStart = Math.max(0, Math.min(start, total - 0.05));
            rangeEnd = Math.min(total, Math.max(end, rangeStart + 0.05));
            if (rangeEnd - rangeStart < 0.05) { rangeStart = -1; rangeEnd = -1; }
        }
        invalidate();
    }

    public void clearRange() {
        rangeStart = -1;
        rangeEnd = -1;
        invalidate();
    }

    private void clampRange() {
        if (rangeStart < 0) return;
        double total = totalDuration();
        if (total <= 0.05) { clearRange(); return; }
        rangeStart = Math.max(0, Math.min(rangeStart, total - 0.05));
        rangeEnd = Math.min(total, Math.max(rangeEnd, rangeStart + 0.05));
        if (rangeEnd <= rangeStart + 0.05) clearRange();
    }

    public void zoomBy(float factor, float focusX) {
        float oldPps = pps;
        double focusTime = (focusX - gutterW + scrollX) / oldPps;
        pps = Utils.clamp(oldPps * factor, dp(8), dp(1600));
        scrollX = (float) (focusTime * pps - (focusX - gutterW));
        clampScroll();
        invalidate();
    }

    public void zoomStep(float factor) {
        zoomBy(factor, gutterW + (getWidth() - gutterW) / 2f);
    }

    /** Desplaza la línea de tiempo 'screens' pantallas (negativo = izquierda). */
    public void panByFraction(float screens) {
        scrollX += screens * lanesWidth();
        clampScroll();
        invalidate();
    }

    public void scrollToStart() {
        scrollX = 0;
        invalidate();
    }

    /** Ajusta el zoom para ver todo el proyecto de una vez. */
    public void fitToContent() {
        if (getWidth() <= 0) return;
        double d = Math.max(totalDuration(), 4);
        float avail = Math.max(dp(60), lanesWidth() - dp(28));
        pps = Utils.clamp((float) (avail / d), dp(8), dp(1600));
        scrollX = 0;
        scrollY = 0;
        clampScroll();
        invalidate();
    }

    private float lanesWidth() {
        return Math.max(1, getWidth() - gutterW);
    }

    private double totalDuration() {
        double d = 0;
        if (tracks != null) {
            for (Track t : tracks) d = Math.max(d, t.end());
        }
        if (texts != null) {
            for (TextItem t : texts) d = Math.max(d, t.end);
        }
        return d;
    }

    private boolean hasTexts() {
        return texts != null && !texts.isEmpty();
    }

    /** Y del primer carril de pistas (debajo de la franja de textos). */
    private int laneTop() {
        return rulerH + (hasTexts() ? textRowH : 0);
    }

    private float contentWidth() {
        return (float) (Math.max(totalDuration(), 12) * pps) + dp(90);
    }

    private float contentHeight() {
        int n = tracks == null ? 0 : tracks.size();
        return (hasTexts() ? textRowH : 0) + n * rowH;
    }

    private float xForTime(double t) {
        return gutterW + (float) (t * pps - scrollX);
    }

    private double timeForX(float x) {
        return Math.max(0, (x - gutterW + scrollX) / (double) pps);
    }

    private void clampScroll() {
        float maxX = Math.max(0, contentWidth() - lanesWidth());
        if (scrollX < 0) scrollX = 0;
        if (scrollX > maxX) scrollX = maxX;
        float laneArea = getHeight() - rulerH;
        float maxY = Math.max(0, contentHeight() - laneArea);
        if (scrollY < 0) scrollY = 0;
        if (scrollY > maxY) scrollY = maxY;
    }

    private void ensurePlayheadVisible() {
        float x = gutterW + (float) (playhead * pps - scrollX);
        float w = getWidth();
        if (x > gutterW + lanesWidth() * 0.82f) {
            scrollX = (float) (playhead * pps - lanesWidth() * 0.5f);
        } else if (x < gutterW) {
            scrollX = (float) (playhead * pps - lanesWidth() * 0.2f);
        }
        clampScroll();
    }

    // ---------------- dibujo ----------------

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (tracks == null) tracks = new java.util.ArrayList<Track>();
        clampScroll();

        int save = canvas.save();
        canvas.clipRect(0, rulerH, getWidth(), getHeight());
        drawLanes(canvas);
        drawRangeLanes(canvas);
        drawPlayheadLine(canvas);
        canvas.restore();

        drawRuler(canvas);
        drawPlayheadKnob(canvas);
        drawScrollBar(canvas);
    }

    private void drawLanes(Canvas canvas) {
        int w = getWidth();
        float base = laneTop();
        int n = tracks.size();

        // fondo general del área de carriles
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Ui.BG2);
        canvas.drawRect(gutterW, rulerH, w, getHeight(), paint);

        // rejilla temporal suave
        drawGrid(canvas);

        if (hasTexts()) drawTextLane(canvas, w);

        for (int i = 0; i < n; i++) {
            float top = base + i * rowH - scrollY;
            if (top > getHeight() || top + rowH < rulerH) continue;
            Track t = tracks.get(i);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor((i % 2 == 0) ? 0xFF0B0B11 : 0xFF0E0E15);
            canvas.drawRect(gutterW, Math.max(rulerH, top), w,
                    Math.min(getHeight(), top + rowH), paint);

            if (i == selected) {
                paint.setColor(withAlpha(t.color, 20));
                canvas.drawRect(gutterW, Math.max(rulerH, top), w,
                        Math.min(getHeight(), top + rowH), paint);
                paint.setColor(Ui.ACCENT);
                canvas.drawRect(gutterW - dp(2), Math.max(rulerH, top),
                        gutterW, Math.min(getHeight(), top + rowH), paint);
            }

            paint.setColor(Ui.LINE_SOFT);
            canvas.drawRect(gutterW, top + rowH - 1, w, top + rowH, paint);

            drawGutterTile(canvas, i, t, top);
            if (dropIndex == i) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(2));
                paint.setColor(Ui.ACCENT);
                rect.set(gutterW + dp(2), top + dp(2), w - dp(2), top + rowH - dp(2));
                canvas.drawRoundRect(rect, dp(8), dp(8), paint);
                paint.setStyle(Paint.Style.FILL);
            }
            drawTrack(canvas, i, t, top);
        }

        // columna izquierda por encima de todo
        paint.setColor(0xFF101018);
        canvas.drawRect(0, rulerH, gutterW, getHeight(), paint);
        paint.setColor(Ui.LINE);
        canvas.drawRect(gutterW - 1, rulerH, gutterW, getHeight(), paint);
        if (hasTexts()) drawTextGutter(canvas);
        for (int i = 0; i < n; i++) {
            float top = base + i * rowH - scrollY;
            if (top > getHeight() || top + rowH < rulerH) continue;
            drawGutterTile(canvas, i, tracks.get(i), top);
        }

        if (n == 0 && !hasTexts()) {
            rulerPaint.setColor(Ui.DIM);
            rulerPaint.setTextSize(dp(11));
            rulerPaint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("La línea de tiempo está vacía", w / 2f,
                    rulerH + (getHeight() - rulerH) / 2f, rulerPaint);
            rulerPaint.setTextAlign(Paint.Align.LEFT);
            rulerPaint.setTextSize(dp(9.5f));
        }
    }

    /** Oscurece lo que queda fuera del rango de exportación y marca sus límites. */
    private void drawRangeLanes(Canvas canvas) {
        if (!hasRange()) return;
        int w = getWidth();
        float a = xForTime(rangeStart);
        float b = xForTime(rangeEnd);
        float top = rulerH;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x66000000);
        if (a > gutterW) {
            canvas.drawRect(gutterW, top, Math.min(a, w), getHeight(), paint);
        }
        if (b < w) {
            canvas.drawRect(Math.max(b, gutterW), top, w, getHeight(), paint);
        }
        paint.setColor(withAlpha(Ui.ACCENT, 210));
        if (a >= gutterW && a <= w) canvas.drawRect(a - dp(0.8f), top, a + dp(0.8f), getHeight(), paint);
        paint.setColor(withAlpha(Ui.DANGER, 210));
        if (b >= gutterW && b <= w) canvas.drawRect(b - dp(0.8f), top, b + dp(0.8f), getHeight(), paint);
    }

    private void drawGrid(Canvas canvas) {
        double step = niceStep(pps, dp(58));
        double t0 = scrollX / (double) pps;
        double first = Math.ceil(t0 / step) * step;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x0EFFFFFF);
        for (double t = first; ; t += step) {
            float x = xForTime(t);
            if (x > getWidth()) break;
            if (x < gutterW) continue;
            canvas.drawRect(x, rulerH, x + Math.max(1, dp(0.7f)), getHeight(), paint);
        }
    }

    private void drawTextGutter(Canvas canvas) {
        float top = rulerH - scrollY;
        if (top > getHeight() || top + textRowH < rulerH) return;
        float cy = top + textRowH / 2f;
        float tile = dp(28);
        rect.set((gutterW - tile) / 2f, cy - tile / 2f,
                (gutterW + tile) / 2f, cy + tile / 2f);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withAlpha(Ui.WARN, 42));
        canvas.drawRoundRect(rect, dp(8), dp(8), paint);
        Icons.draw(canvas, Icons.TEXT, rect.left + dp(6), rect.top + dp(6),
                tile - dp(12), Ui.WARN, dp(1.8f));
    }

    private void drawGutterTile(Canvas canvas, int i, Track t, float top) {
        float cy = top + rowH / 2f;
        float tile = dp(30);
        rect.set((gutterW - tile) / 2f, cy - tile / 2f,
                (gutterW + tile) / 2f, cy + tile / 2f);
        int typeColor = t.hasImage() ? Ui.ACCENT : (t.hasVideo() ? Ui.VIOLET : t.color);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(i == selected ? withAlpha(typeColor, 55) : withAlpha(typeColor, 28));
        canvas.drawRoundRect(rect, dp(9), dp(9), paint);

        String icon = t.hasImage() ? Icons.IMAGE
                : (t.hasVideo() ? Icons.FILM : Icons.WAVE);
        float isz = tile - dp(14);
        Icons.draw(canvas, icon, rect.left + dp(7), rect.top + dp(7), isz,
                i == selected ? typeColor : withAlpha(typeColor, 220), dp(1.7f));

        // indicadores de estado
        float bx = rect.right - dp(7);
        float by = rect.bottom - dp(7);
        if (t.lock) {
            Icons.draw(canvas, Icons.LOCK, bx - dp(7), by - dp(7), dp(10),
                    Ui.MUTED, dp(1.7f));
        } else if (t.mute) {
            Icons.draw(canvas, Icons.MUTE, bx - dp(7), by - dp(7), dp(10),
                    Ui.DANGER, dp(1.7f));
        } else if (t.solo) {
            Icons.draw(canvas, Icons.HEADPHONES, bx - dp(7), by - dp(7), dp(10),
                    Ui.ACCENT, dp(1.7f));
        }
    }

    private void drawTextLane(Canvas canvas, int w) {
        float top = rulerH - scrollY;
        if (top > getHeight() || top + textRowH < rulerH) return;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF151126);
        canvas.drawRect(gutterW, Math.max(rulerH, top), w, top + textRowH, paint);
        paint.setColor(0xFF241B3D);
        canvas.drawRect(gutterW, top + textRowH - 1, w, top + textRowH, paint);

        float bt = top + dp(5);
        float bb = top + textRowH - dp(6);
        for (int i = 0; i < texts.size(); i++) {
            TextItem it = texts.get(i);
            float l = xForTime(it.start);
            float r = xForTime(it.end);
            if (r < gutterW - dp(8) || l > w + dp(8)) continue;
            float rr = Math.max(l + dp(12), r);
            boolean sel = (i == selectedText);

            if (sel) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(3));
                paint.setColor(withAlpha(Ui.WARN, 55));
                rect.set(l - dp(1), bt - dp(1), rr + dp(1), bb + dp(1));
                canvas.drawRoundRect(rect, dp(8), dp(8), paint);
            }

            paint.setStyle(Paint.Style.FILL);
            blockPaint.setShader(new LinearGradient(l, bt, rr, bb,
                    sel ? 0xFFFFD27A : 0xFFE7B44F, 0xFFB57A1E, Shader.TileMode.CLAMP));
            rect.set(l, bt, rr, bb);
            canvas.drawRoundRect(rect, dp(7), dp(7), blockPaint);
            blockPaint.setShader(null);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            paint.setColor(sel ? 0xFFFFF1CC : 0xCCFFC857);
            canvas.drawRoundRect(rect, dp(7), dp(7), paint);
            paint.setStyle(Paint.Style.FILL);

            canvas.save();
            canvas.clipRect(l + dp(2), bt, rr - dp(2), bb);
            textPaint.setColor(0xFF221604);
            textPaint.setTextSize(dp(10));
            canvas.drawText(it.text == null ? "" : it.text, l + dp(7),
                    bb - dp(6), textPaint);
            canvas.restore();

            // difuminados
            paint.setColor(0x66000000);
            if (it.fadeIn > 0) {
                float f = (float) Math.min(rr - l, it.fadeIn * pps);
                path.reset();
                path.moveTo(l, bb);
                path.lineTo(l + f, bb);
                path.lineTo(l, bt);
                path.close();
                canvas.drawPath(path, paint);
            }
            if (it.fadeOut > 0) {
                float f = (float) Math.min(rr - l, it.fadeOut * pps);
                path.reset();
                path.moveTo(rr, bb);
                path.lineTo(rr - f, bb);
                path.lineTo(rr, bt);
                path.close();
                canvas.drawPath(path, paint);
            }
        }
    }

    private void drawTrack(Canvas canvas, int index, Track t, float rowTop) {
        int w = getWidth();
        float left = xForTime(t.start);
        float right = xForTime(t.end());
        if (right < gutterW || left > w) return;
        if (t.duration() <= 0) return;

        float bt = rowTop + dp(6);
        float bb = rowTop + rowH - dp(7);
        float rad = dp(9);
        boolean sel = (index == selected);

        // halo de selección
        if (sel) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(4));
            paint.setColor(withAlpha(t.color, 45));
            rect.set(left, bt, right, bb);
            canvas.drawRoundRect(rect, rad, rad, paint);
        }

        // cuerpo con degradado
        blockPaint.setShader(new LinearGradient(Math.max(gutterW, left), bt,
                Math.max(Math.max(gutterW, left) + 1f, Math.min(w, right)), bb,
                withAlpha(t.color, t.mute ? 45 : 105),
                withAlpha(t.color, t.mute ? 18 : 34), Shader.TileMode.CLAMP));
        rect.set(left, bt, right, bb);
        canvas.drawRoundRect(rect, rad, rad, blockPaint);
        blockPaint.setShader(null);

        // miniaturas de vídeo, tira de fotos o forma de onda
        boolean film = t.hasVideo() && t.thumbs != null && t.thumbs.length > 0;
        boolean photo = t.hasImage() && t.imageThumb != null
                && !t.imageThumb.isRecycled();
        clipPath.reset();
        clipPath.addRoundRect(rect, rad, rad, Path.Direction.CW);
        int save = canvas.save();
        canvas.clipPath(clipPath);
        if (photo) {
            Bitmap b = t.imageThumb;
            float th = bb - bt;
            float tw = Math.max(dp(6), th * b.getWidth() / (float) b.getHeight());
            double trimOff = t.trimStart / (double) Mixer.SR;
            float anchor = left - (float) (((trimOff * pps) % tw));
            srcRect.set(0, 0, b.getWidth(), b.getHeight());
            for (float x0 = anchor; x0 < right; x0 += tw) {
                if (x0 + tw < left) continue;
                rect.set(x0, bt, x0 + tw, bb);
                canvas.drawBitmap(b, srcRect, rect, thumbPaint);
            }
            paint.setColor(0x22000000);
            rect.set(left, bt, right, bb);
            canvas.drawRect(rect, paint);
        } else if (film) {
            float tw = (float) (t.thumbStep * pps);
            if (tw < 2f) tw = 2f;
            double trimOff = t.trimStart / (double) Mixer.SR;
            for (int i = 0; i < t.thumbs.length; i++) {
                Bitmap b = t.thumbs[i];
                if (b == null || b.isRecycled()) continue;
                float x0 = (float) (left + ((i + 0.5) * t.thumbStep - trimOff) * pps - tw / 2f);
                if (x0 > right) break;
                if (x0 + tw < left) continue;
                srcRect.set(0, 0, b.getWidth(), b.getHeight());
                rect.set(x0, bt, x0 + tw + 1, bb);
                canvas.drawBitmap(b, srcRect, rect, thumbPaint);
            }
            paint.setColor(0x22000000);
            rect.set(left, bt, right, bb);
            canvas.drawRect(rect, paint);
        } else if (t.peakMin.length > 0) {
            drawWave(canvas, t, left, right, (bt + bb) / 2f, (bb - bt) / 2f - dp(3), index);
        } else if (t.hasImage()) {
            Icons.draw(canvas, Icons.IMAGE, left + dp(10), (bt + bb) / 2f - dp(8),
                    dp(16), withAlpha(0xFFFFFFFF, 170), dp(1.7f));
        } else if (t.hasVideo()) {
            Icons.draw(canvas, Icons.FILM, left + dp(10), (bt + bb) / 2f - dp(8),
                    dp(16), withAlpha(0xFFFFFFFF, 160), dp(1.7f));
        }
        canvas.restoreToCount(save);

        // separadores de cada repetición del bucle
        if (t.loop && !t.hasVisual()) {
            double base = t.baseDuration();
            if (base > 0.05) {
                for (int k = 1; k < t.loopCount; k++) {
                    float lx = xForTime(t.start + k * base);
                    if (lx <= gutterW || lx >= w) continue;
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(0x66FFFFFF);
                    canvas.drawRect(lx - dp(0.5f), bt + dp(2), lx + dp(0.5f), bb - dp(2), paint);
                }
            }
        }

        // difuminados
        drawFades(canvas, t, left, right, bt, bb);

        // borde
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(sel ? dp(2) : dp(1.1f));
        paint.setColor(sel ? 0xFFFFFFFF : withAlpha(t.color, t.mute ? 90 : 190));
        rect.set(left, bt, right, bb);
        canvas.drawRoundRect(rect, rad, rad, paint);
        paint.setStyle(Paint.Style.FILL);

        // nombre
        float bw = right - left;
        if (bw > dp(30)) {
            canvas.save();
            canvas.clipRect(Math.max(gutterW, left) + dp(7), bt, right - dp(6), bb);
            textPaint.setColor(t.mute ? 0xFFB9BFCF : 0xFFF8FAFF);
            textPaint.setTextSize(dp(10.5f));
            String title = t.name == null ? "" : t.name;
            if (t.lock) title = "🔒 " + title;
            if (t.loop && !t.hasVisual()) title = title + "   ↻×" + Math.max(2, t.loopCount);
            canvas.drawText(title, left + dp(9), bt + dp(14), textPaint);
            if (bw > dp(96)) {
                textPaint.setColor(0xCCFFFFFF);
                textPaint.setTextSize(dp(9));
                textPaint.setFakeBoldText(false);
                canvas.drawText(Utils.time(t.duration()), left + dp(9),
                        bb - dp(5), textPaint);
                textPaint.setFakeBoldText(true);
            }
            canvas.restore();
        }

        drawBadges(canvas, t, right, bt);

        // asas de recorte
        if (sel && !t.lock && bw > dp(26)) {
            drawHandle(canvas, left, (bt + bb) / 2f);
            float trimRight = (t.loop && !t.hasVisual())
                    ? xForTime(t.start + t.baseDuration()) : right;
            drawHandle(canvas, trimRight, (bt + bb) / 2f);
        }
    }

    private void drawWave(Canvas canvas, Track t, float left, float right,
                          float center, float half, int index) {
        int w = getWidth();
        int x0 = (int) Math.max(gutterW, Math.floor(left));
        int x1 = (int) Math.min(w - 1, Math.ceil(right));
        int count = Math.max(0, x1 - x0 + 1);
        if (count <= 0) return;
        if (lineBuf.length < count * 4) lineBuf = new float[Math.max(2048, count * 4)];
        int n = 0;
        double trimOffSec = t.trimStart / (double) Mixer.SR;
        for (int x = x0; x <= x1; x++) {
            double time = timeForX(x);
            double local = time - t.start;
            if (local < 0 || local >= t.duration()) continue;
            if (t.loop && !t.hasVisual() && t.baseDuration() > 0.001) {
                local = local % t.baseDuration();
            }
            int pi = (int) ((trimOffSec + local) * Track.PEAKS_PER_SEC);
            if (pi < 0) pi = 0;
            if (pi >= t.peakMin.length) continue;
            float mn = t.peakMin[pi];
            float mx = t.peakMax[pi];
            float y1 = center - mx * half;
            float y2 = center - mn * half;
            if (y2 - y1 < dp(1)) y2 = y1 + dp(1);
            lineBuf[n++] = x;
            lineBuf[n++] = y1 - dp(2.5f);
            lineBuf[n++] = x;
            lineBuf[n++] = y2 + dp(2.5f);
        }
        if (n > 0) {
            wavePaint.setColor(t.mute ? 0xFF6B7285 : withAlpha(t.color, 255));
            canvas.drawLines(lineBuf, 0, n, wavePaint);
        }
    }

    private void drawFades(Canvas canvas, Track t, float left, float right,
                           float bt, float bb) {
        paint.setStyle(Paint.Style.FILL);
        if (t.fadeIn > 0) {
            float fw = (float) (t.fadeIn * pps);
            if (fw > 1) {
                paint.setColor(0x66000000);
                path.reset();
                path.moveTo(left, bb);
                path.lineTo(Math.min(right, left + fw), bb);
                path.lineTo(left, bt);
                path.close();
                canvas.drawPath(path, paint);
                paint.setColor(0x99FFFFFF);
                canvas.drawLine(left, bb, Math.min(right, left + fw), bt, paint);
            }
        }
        if (t.fadeOut > 0) {
            float fw = (float) (t.fadeOut * pps);
            if (fw > 1) {
                paint.setColor(0x66000000);
                path.reset();
                path.moveTo(right, bb);
                path.lineTo(Math.max(left, right - fw), bb);
                path.lineTo(right, bt);
                path.close();
                canvas.drawPath(path, paint);
                paint.setColor(0x99FFFFFF);
                canvas.drawLine(right, bb, Math.max(left, right - fw), bt, paint);
            }
        }
    }

    private void drawBadges(Canvas canvas, Track t, float right, float bt) {
        float x = right - dp(7);
        float y = bt + dp(6);
        if (t.lock) {
            x -= dp(13);
            Icons.draw(canvas, Icons.LOCK, x, y, dp(10), 0xFFFFFFFF, dp(1.6f));
        }
        if (t.mute) {
            x -= dp(13);
            Icons.draw(canvas, Icons.MUTE, x, y, dp(10), Ui.DANGER, dp(1.6f));
        }
        if (t.solo) {
            x -= dp(13);
            Icons.draw(canvas, Icons.HEADPHONES, x, y, dp(10), Ui.ACCENT, dp(1.6f));
        }
        if (t.loop && !t.hasVisual()) {
            x -= dp(13);
            Icons.draw(canvas, Icons.LOOP, x, y, dp(10), Ui.ACCENT, dp(1.6f));
        }
    }

    private void drawHandle(Canvas canvas, float x, float cy) {
        float hw = dp(3.5f);
        float hh = dp(11);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFFFFFF);
        rect.set(x - hw, cy - hh, x + hw, cy + hh);
        canvas.drawRoundRect(rect, dp(4), dp(4), paint);
        paint.setColor(0xFF1A1A24);
        canvas.drawLine(x, cy - dp(5), x, cy + dp(5), paint);
    }

    private void drawRuler(Canvas canvas) {
        int w = getWidth();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Ui.BG);
        canvas.drawRect(0, 0, w, rulerH, paint);
        // zona del gutter
        paint.setColor(Ui.PANEL);
        canvas.drawRect(0, 0, gutterW, rulerH, paint);
        paint.setColor(Ui.LINE);
        canvas.drawRect(gutterW - 1, 0, gutterW, rulerH, paint);
        Icons.draw(canvas, Icons.CLOCK, dp(15), dp(10), dp(15), Ui.MUTED, dp(1.6f));

        double step = niceStep(pps, dp(58));
        double t0 = scrollX / (double) pps;
        double first = Math.ceil(t0 / step) * step;

        for (double t = first; ; t += step) {
            float x = xForTime(t);
            if (x > w) break;
            if (x < gutterW) continue;
            paint.setColor(0xFF3A3A4C);
            canvas.drawRect(x, rulerH - dp(6), x + Math.max(1, dp(0.7f)), rulerH, paint);
            rulerPaint.setColor(Ui.MUTED);
            canvas.drawText(Utils.timeShort(t), x + dp(3), rulerH - dp(9), rulerPaint);
        }

        paint.setColor(Ui.LINE_SOFT);
        canvas.drawRect(0, rulerH - 1, w, rulerH, paint);
    }

    /** Barra de desplazamiento horizontal (indica y permite mover la línea de tiempo). */
    private void drawScrollBar(Canvas canvas) {
        float content = contentWidth();
        if (content <= lanesWidth() + 1) return;
        float barY = getHeight() - dp(6);
        float trackL = gutterW + dp(6), trackR = getWidth() - dp(6);
        float trackW = trackR - trackL;
        if (trackW <= 0) return;
        float frac = lanesWidth() / content;
        float thumbW = Math.max(dp(36), trackW * frac);
        float maxScroll = content - lanesWidth();
        float pos = (maxScroll <= 0) ? 0 : scrollX / maxScroll;
        float thumbL = trackL + (trackW - thumbW) * pos;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x22000000);
        rect.set(trackL, barY - dp(2), trackR, barY + dp(2));
        canvas.drawRoundRect(rect, dp(3), dp(3), paint);
        paint.setColor(0x77FFFFFF);
        rect.set(thumbL, barY - dp(2.5f), thumbL + thumbW, barY + dp(1.5f));
        canvas.drawRoundRect(rect, dp(3), dp(3), paint);
    }

    private static double niceStep(float pps, float minPx) {
        double[] steps = {0.1, 0.25, 0.5, 1, 2, 5, 10, 15, 30, 60, 120, 300, 600};
        for (double s : steps) {
            if (s * pps >= minPx) return s;
        }
        return 900;
    }

    private void drawPlayheadLine(Canvas canvas) {
        float x = xForTime(playhead);
        if (x < gutterW - dp(4) || x > getWidth() + dp(4)) return;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x33FF4D6D);
        canvas.drawRect(x - dp(2.5f), rulerH, x + dp(2.5f), getHeight(), paint);
        paint.setColor(Ui.DANGER);
        canvas.drawRect(x - dp(0.9f), rulerH, x + dp(0.9f), getHeight(), paint);
        if (snapLine >= 0) {
            float sx = xForTime(snapLine);
            paint.setColor(0xAA00E5C0);
            canvas.drawRect(sx - dp(0.7f), rulerH, sx + dp(0.7f), getHeight(), paint);
        }
    }

    /** Cabeza del cursor, para poder agarrarlo y moverlo con el dedo. */
    private void drawPlayheadKnob(Canvas canvas) {
        float x = xForTime(playhead);
        if (x < gutterW - dp(12) || x > getWidth() + dp(12)) return;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x44FF4D6D);
        rect.set(x - dp(7), dp(1), x + dp(7), rulerH - dp(1));
        canvas.drawRoundRect(rect, dp(6), dp(6), paint);
        paint.setColor(Ui.DANGER);
        rect.set(x - dp(4.5f), dp(2.5f), x + dp(4.5f), rulerH - dp(2.5f));
        canvas.drawRoundRect(rect, dp(4), dp(4), paint);
        paint.setColor(0xFFFFFFFF);
        canvas.drawRect(x - dp(0.7f), dp(6), x + dp(0.7f), rulerH - dp(6), paint);
    }

    private static int withAlpha(int color, int a) {
        return (color & 0x00FFFFFF) | (a << 24);
    }

    // ---------------- interacción ----------------

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                downScrollX = scrollX;
                downScrollY = scrollY;
                downAt = System.currentTimeMillis();
                mode = MODE_UNDECIDED;
                multiTouch = false;
                suppressTap = false;
                gestureChanged = false;
                snapLine = -1;
                pickCandidate(downX, downY);
                if (downY < rulerH
                        && candidateMode != MODE_RANGE_A
                        && candidateMode != MODE_RANGE_B) {
                    candidateMode = MODE_SEEK;
                    doSeek(downX);
                }
                return true;

            case MotionEvent.ACTION_POINTER_DOWN:
                if (ev.getPointerCount() >= 2) {
                    beginMulti(ev);
                    suppressTap = true;
                    mode = MODE_NONE;
                }
                return true;

            case MotionEvent.ACTION_MOVE:
                if (multiTouch || ev.getPointerCount() >= 2) {
                    handleMulti(ev);
                    return true;
                }
                {
                    float dx = ev.getX() - downX;
                    float dy = ev.getY() - downY;
                    if (mode == MODE_UNDECIDED) {
                        if (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop) {
                            if (Math.abs(dy) > Math.abs(dx) && candidateTrack >= 0) {
                                mode = MODE_REORDER;      // arrastrar pista arriba/abajo
                            } else {
                                mode = (Math.abs(dx) >= Math.abs(dy)) ? candidateMode : MODE_SCROLL_Y;
                            }
                        } else {
                            return true;
                        }
                    }
                    applyGesture(ev, dx, dy);
                }
                return true;

            case MotionEvent.ACTION_POINTER_UP:
                if (ev.getPointerCount() == 2) {
                    // queda un dedo: seguir moviendo la línea de tiempo
                    multiTouch = false;
                    int lifted = ev.getActionIndex();
                    int remain = (lifted == 0) ? 1 : 0;
                    if (remain < ev.getPointerCount()) {
                        downX = ev.getX(remain);
                        downY = ev.getY(remain);
                    }
                    downScrollX = scrollX;
                    downScrollY = scrollY;
                    candidateTrack = -1;
                    candidateMode = MODE_PAN_X;
                    mode = MODE_UNDECIDED;
                }
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!suppressTap && mode == MODE_UNDECIDED) {
                    if (System.currentTimeMillis() - downAt > 450 && downTrack >= 0) {
                        selected = downTrack;
                        selectedText = -1;
                        invalidate();
                        if (listener != null) listener.onLongSelect(downTrack);
                    } else {
                        handleTap(ev.getX(), ev.getY());
                    }
                }
                if (mode == MODE_REORDER && listener != null) listener.onOrder();
                if (gestureChanged && listener != null) listener.onCommit();
                dropIndex = -1;
                snapLine = -1;
                mode = MODE_NONE;
                multiTouch = false;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private void beginMulti(MotionEvent ev) {
        multiTouch = true;
        float x0 = ev.getX(0);
        float x1 = ev.getX(1);
        pinchDist0 = Math.abs(x0 - x1);
        pinchPps0 = pps;
        float avgX = (x0 + x1) / 2f;
        pinchTime0 = (avgX - gutterW + scrollX) / (double) pps;
    }

    private void handleMulti(MotionEvent ev) {
        if (!multiTouch) beginMulti(ev);
        float x0 = ev.getX(0);
        float x1 = ev.getX(1);
        float avgX = (x0 + x1) / 2f;
        float dist = Math.abs(x0 - x1);
        if (pinchDist0 < 1f) pinchDist0 = Math.max(1f, dist);
        float f = dist / pinchDist0;
        pps = Utils.clamp(pinchPps0 * f, dp(8), dp(1600));
        scrollX = (float) (pinchTime0 * pps - (avgX - gutterW));
        clampScroll();
        invalidate();
    }

    private void pickCandidate(float x, float y) {
        candidateTrack = -1;
        downTrack = -1;
        candidateMode = MODE_PAN_X;
        if (tracks == null || tracks.isEmpty()) return;
        if (y < rulerH) {
            int handle = rangeHandleAt(x);
            candidateMode = handle != MODE_NONE ? handle : MODE_SEEK;
            return;
        }

        float textTop = rulerH - scrollY;
        if (hasTexts() && y >= textTop && y < textTop + textRowH) {
            pickTextCandidate(x);
            return;
        }

        int idx = (int) ((y - laneTop() + scrollY) / rowH);
        if (idx < 0 || idx >= tracks.size()) return;
        downTrack = idx;
        if (x < gutterW) {
            candidateTrack = -1;
            candidateMode = MODE_PAN_X;
            return;
        }
        Track t = tracks.get(idx);
        if (t.lock) {
            candidateTrack = -1;
            candidateMode = MODE_PAN_X;
            return;
        }
        candidateTrack = idx;
        float left = xForTime(t.start);
        float right = xForTime(t.end());
        float trimRight = (t.loop && !t.hasVisual())
                ? xForTime(t.start + t.baseDuration()) : right;
        float bw = Math.max(0f, right - left);
        // Zona de recorte estrecha en los extremos: el centro queda libre para MOVER.
        float hx = Math.min(dp(18), Math.max(dp(6), (bw - dp(28)) / 2f));
        boolean tooShort = bw < dp(40);
        if (!tooShort && Math.abs(x - left) <= hx && left > gutterW - dp(4)) {
            candidateMode = MODE_TRIM_L;
        } else if (!tooShort && Math.abs(x - trimRight) <= hx
                && trimRight < getWidth() + dp(4)) {
            candidateMode = MODE_TRIM_R;
        } else if (x > left && x < right) {
            candidateMode = MODE_MOVE;
        } else {
            candidateMode = MODE_PAN_X;
        }
        downStart = t.start;
        downTrimStart = t.trimStart;
        downTrimEnd = t.trimEnd;
    }

    private int rangeHandleAt(float x) {
        if (!hasRange()) return MODE_NONE;
        float a = xForTime(rangeStart);
        float b = xForTime(rangeEnd);
        float da = Math.abs(x - a);
        float db = Math.abs(x - b);
        float thr = dp(17);
        if (da <= thr && da <= db) return MODE_RANGE_A;
        if (db <= thr) return MODE_RANGE_B;
        return MODE_NONE;
    }

    private void pickTextCandidate(float x) {
        textCandidate = -1;
        if (!hasTexts()) return;
        for (int i = texts.size() - 1; i >= 0; i--) {
            TextItem it = texts.get(i);
            float l = xForTime(it.start);
            float r = xForTime(it.end);
            float rr = Math.max(l + dp(8), r);
            if (x < l - dp(8) || x > rr + dp(8)) continue;
            textCandidate = i;
            downTextStart = it.start;
            downTextEnd = it.end;
            float hx = Math.min(dp(16), Math.max(dp(6), (rr - l) / 3f));
            if (x <= l + hx) candidateMode = MODE_TEXT_TRIM_L;
            else if (x >= rr - hx) candidateMode = MODE_TEXT_TRIM_R;
            else candidateMode = MODE_TEXT_MOVE;
            candidateTrack = -1;
            return;
        }
    }

    private void applyGesture(MotionEvent ev, float dx, float dy) {
        if (mode == MODE_RANGE_A || mode == MODE_RANGE_B) {
            double total = totalDuration();
            double sec = Math.max(0, Math.min(total, timeForX(ev.getX())));
            if (mode == MODE_RANGE_A) {
                rangeStart = Math.min(sec, rangeEnd - 0.05);
                if (rangeStart < 0) rangeStart = 0;
            } else {
                rangeEnd = Math.max(sec, rangeStart + 0.05);
                if (rangeEnd > total) rangeEnd = total;
            }
            gestureChanged = true;
            if (listener != null) listener.onRangeChanged(rangeStart, rangeEnd);
            invalidate();
            return;
        }
        if (mode >= MODE_TEXT_MOVE && mode <= MODE_TEXT_TRIM_R) {
            if (textCandidate < 0 || textCandidate >= texts.size()) return;
            TextItem it = texts.get(textCandidate);
            double dSec = dx / (double) pps;
            switch (mode) {
                case MODE_TEXT_MOVE: {
                    double dur = Math.max(0.2, downTextEnd - downTextStart);
                    double ns = Math.max(0, snap(downTextStart + dSec));
                    it.start = ns;
                    it.end = ns + dur;
                    break;
                }
                case MODE_TEXT_TRIM_L: {
                    double ns = Math.max(0, snap(downTextStart + dSec));
                    if (ns > downTextEnd - 0.3) ns = downTextEnd - 0.3;
                    it.start = ns;
                    break;
                }
                case MODE_TEXT_TRIM_R: {
                    it.end = Math.max(downTextStart + 0.3, snap(downTextEnd + dSec));
                    break;
                }
            }
            gestureChanged = true;
            if (listener != null) listener.onEdit();
            invalidate();
            return;
        }
        if (candidateTrack < 0 || candidateTrack >= tracks.size()) {
            if (mode == MODE_SCROLL_Y) {
                scrollY = Utils.clamp(downScrollY - dy, 0,
                        Math.max(0, contentHeight() - (getHeight() - rulerH)));
            } else if (mode == MODE_SEEK) {
                doSeek(ev.getX());
            } else if (mode == MODE_PAN_X) {
                scrollX = Utils.clamp(downScrollX - dx, 0,
                        Math.max(0, contentWidth() - lanesWidth()));
            }
            invalidate();
            return;
        }
        Track t = tracks.get(candidateTrack);
        double dSec = dx / (double) pps;

        switch (mode) {
            case MODE_MOVE: {
                double ns = snap(downStart + dSec);
                if (ns < 0) ns = 0;
                if (ns != t.start) gestureChanged = true;
                t.start = ns;
                if (listener != null) listener.onEdit();
                break;
            }
            case MODE_TRIM_L: {
                int nt = (int) (downTrimStart + dSec * Mixer.SR);
                int maxT = downTrimEnd - 1;
                if (nt < 0) nt = 0;
                if (nt > maxT) nt = maxT;
                double ns = downStart + (nt - downTrimStart) / (double) Mixer.SR;
                if (ns < 0) {
                    nt += (int) (-ns * Mixer.SR);
                    ns = 0;
                    if (nt > maxT) nt = maxT;
                }
                t.trimStart = nt;
                if (ns != t.start) gestureChanged = true;
                t.start = ns;
                if (listener != null) listener.onEdit();
                break;
            }
            case MODE_TRIM_R: {
                int nt = (int) (downTrimEnd + dSec * Mixer.SR);
                if (nt < downTrimStart + 1) nt = downTrimStart + 1;
                // Una foto se puede alargar libremente: su audio es silencio.
                if (!t.hasImage() && nt > t.frames) nt = t.frames;
                if (nt != t.trimEnd) gestureChanged = true;
                t.trimEnd = nt;
                if (listener != null) listener.onEdit();
                break;
            }
            case MODE_PAN_X:
                scrollX = Utils.clamp(downScrollX - dx, 0,
                        Math.max(0, contentWidth() - lanesWidth()));
                break;
            case MODE_SEEK:
                doSeek(ev.getX());
                break;
            case MODE_SCROLL_Y:
                scrollY = Utils.clamp(downScrollY - dy, 0,
                        Math.max(0, contentHeight() - (getHeight() - rulerH)));
                break;
            case MODE_REORDER: {
                if (tracks.size() > 1) {
                    int to = (int) ((ev.getY() - laneTop() + scrollY) / rowH);
                    to = (int) Utils.clamp(to, 0, tracks.size() - 1);
                    dropIndex = to;
                    if (to != candidateTrack) moveTrack(candidateTrack, to);
                }
                break;
            }
        }
        invalidate();
    }

    /** Mueve la pista 'from' a la posición 'to' (reordenar carriles). */
    private void moveTrack(int from, int to) {
        if (from < 0 || from >= tracks.size() || to < 0 || to >= tracks.size() || from == to) return;
        Track t = tracks.remove(from);
        tracks.add(to, t);
        if (selected == from) selected = to;
        else if (from < selected && to >= selected) selected--;
        else if (from > selected && to <= selected) selected++;
        candidateTrack = to;
        gestureChanged = true;
        downStart = t.start;
        downTrimStart = t.trimStart;
        downTrimEnd = t.trimEnd;
        if (listener != null) listener.onOrder();
    }

    private double snap(double sec) {
        snapLine = -1;
        if (!snapEnabled) return sec;
        double thr = dp(9) / (double) pps;
        double best = sec;
        double bestDist = thr;
        best = consider(0, sec, best, bestDist);
        bestDist = Math.abs(best - sec);
        double ph = consider(playhead, sec, best, bestDist);
        if (ph != best) { best = ph; bestDist = Math.abs(best - sec); }

        if (tracks != null) {
            for (int i = 0; i < tracks.size(); i++) {
                if (i == candidateTrack) continue;
                Track t = tracks.get(i);
                double cand = consider(t.start, sec, best, bestDist);
                if (cand != best) { best = cand; bestDist = Math.abs(best - sec); }
                cand = consider(t.end(), sec, best, bestDist);
                if (cand != best) { best = cand; bestDist = Math.abs(best - sec); }
            }
        }
        if (texts != null) {
            for (int i = 0; i < texts.size(); i++) {
                if (i == textCandidate) continue;
                TextItem it = texts.get(i);
                double cand = consider(it.start, sec, best, bestDist);
                if (cand != best) { best = cand; bestDist = Math.abs(best - sec); }
                cand = consider(it.end, sec, best, bestDist);
                if (cand != best) { best = cand; bestDist = Math.abs(best - sec); }
            }
        }
        if (best != sec) snapLine = best;
        return best;
    }

    private static double consider(double candidate, double sec, double best, double bestDist) {
        double d = Math.abs(sec - candidate);
        return (d < bestDist) ? candidate : best;
    }

    private void handleTap(float x, float y) {
        if (y < rulerH) {
            doSeek(x);
            return;
        }
        if (x < gutterW) {
            if (tracks == null || tracks.isEmpty()) {
                if (listener != null) listener.onSelect(-1);
                return;
            }
            float textTop = rulerH - scrollY;
            if (hasTexts() && y >= textTop && y < textTop + textRowH) return;
            int idx = (int) ((y - laneTop() + scrollY) / rowH);
            if (idx < 0 || idx >= tracks.size()) {
                if (listener != null) listener.onSelect(-1);
                return;
            }
            selected = idx;
            selectedText = -1;
            invalidate();
            if (listener != null) listener.onSelect(idx);
            return;
        }
        float textTop = rulerH - scrollY;
        if (hasTexts() && y >= textTop && y < textTop + textRowH) {
            pickTextCandidate(x);
            if (textCandidate >= 0) {
                selectedText = textCandidate;
                selected = -1;
                invalidate();
                if (listener != null) listener.onTextSelect(textCandidate);
                return;
            }
            return;
        }
        selectedText = -1;
        if (tracks == null || tracks.isEmpty()) {
            if (listener != null) listener.onSelect(-1);
            return;
        }
        int idx = (int) ((y - laneTop() + scrollY) / rowH);
        if (idx < 0 || idx >= tracks.size()) {
            if (listener != null) listener.onSelect(-1);
            return;
        }
        selected = idx;
        if (listener != null) listener.onSelect(idx);
        invalidate();
    }

    private void doSeek(float x) {
        double sec = timeForX(x);
        playhead = sec;
        if (listener != null) listener.onSeek(sec);
        invalidate();
    }
}
