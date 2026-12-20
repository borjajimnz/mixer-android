package com.libra.mixer;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

/**
 * Un rótulo de texto sobre el vídeo: posición (libre o presets), tipografía,
 * tamaño, alineación, colores, fondo, opacidad y efectos (sombra, 3D, neón,
 * contorno), además del efecto de entrada animado.
 */
public class TextItem {

    public static final String[] EFFECTS = {
            "Ninguno", "Fundido", "Deslizar", "Zoom", "Máquina de escribir"};
    public static final String[] POSITIONS = {"Arriba", "Centro", "Abajo"};
    public static final String[] FONTS = {
            "Clásica", "Fina", "Cursiva", "Serif", "Mono", "Condensada"};
    public static final String[] FX = {
            "Normal", "Sombra", "Sombra dura", "3D", "Neón", "Contorno"};
    public static final String[] ALIGNS = {"Izq.", "Centro", "Der."};
    public static final String[] BOXES = {"Sin fondo", "Oscuro", "Claro", "Acento"};

    public String text = "";
    /** Segundos en la línea de tiempo. */
    public double start = 0;
    public double end = 3;
    /** 0 arriba, 1 centro, 2 abajo (si no hay posición libre). */
    public int pos = 2;
    /**
     * Centro libre normalizado (0..1) sobre el vídeo. Si x < 0 se usan los
     * presets de {@link #pos}.
     */
    public float x = -1f;
    public float y = -1f;
    /** Índice en {@link #EFFECTS} (animación de entrada). */
    public int effect = 1;
    /** Índice en {@link #FONTS}. */
    public int font = 0;
    /** Índice en {@link #FX} (sombra/3D/neón/contorno). */
    public int textFx = 0;
    /** Índice en {@link #ALIGNS}. */
    public int align = 1;
    /** Separación entre letras en em (0 = normal). */
    public float letterSpacing = 0f;
    /** Texto en mayúsculas. */
    public boolean upper = false;
    /** Índice en {@link #BOXES}. */
    public int boxStyle = 1;
    /** Opacidad global del rótulo (0..1). */
    public float opacity = 1f;
    public int color = Color.WHITE;
    /** Tamaño de letra relativo a la altura del vídeo. */
    public float sizePct = 0.075f;
    /** Difuminado (segundos) al aparecer y al desaparecer. */
    public double fadeIn = 0.3;
    public double fadeOut = 0.3;

    public boolean activeAt(double t) {
        return t >= start && t < end;
    }

    public double duration() {
        return Math.max(0, end - start);
    }

    public boolean hasFreePos() {
        return x >= 0f && y >= 0f;
    }

    /** Altura del preset vertical (0..1) para los tres sitios de siempre. */
    public static float presetY(int pos) {
        if (pos == 0) return 0.17f;
        if (pos == 1) return 0.5f;
        return 0.84f;
    }

    /** Dibuja todos los rótulos activos en 't'. */
    public static void drawAll(Canvas c, int w, int h, double t, List<TextItem> items) {
        if (items == null || items.isEmpty() || w <= 0 || h <= 0) return;
        for (int i = 0; i < items.size(); i++) {
            TextItem it = items.get(i);
            if (it.activeAt(t)) it.draw(c, w, h, t);
        }
    }

    /** Rectángulo que ocupa el texto (para tocarlo y arrastrarlo en la vista previa). */
    public RectF bounds(int w, int h, double t) {
        Block b = layout(w, h, t);
        if (b == null) return null;
        float margin = b.paint.getTextSize() * 0.25f;
        float cy = b.cy + b.ty;
        return new RectF(b.cx - b.maxLineW / 2f - b.padX - margin,
                cy - b.blockH / 2f - b.padY - margin,
                b.cx + b.maxLineW / 2f + b.padX + margin,
                cy + b.blockH / 2f + b.padY + margin);
    }

    private static final class Block {
        Paint paint;
        List<String> lines;
        Paint.FontMetrics fm;
        float lh;
        float blockH;
        float maxLineW;
        float padX;
        float padY;
        float cx;
        float cy;
        float ty;
        float scale;
        float alpha;
    }

    private static Typeface typeface(int font) {
        switch (font) {
            case 1: return Typeface.create("sans-serif", Typeface.NORMAL);
            case 2: return Typeface.create("sans-serif", Typeface.ITALIC);
            case 3: return Typeface.create("serif", Typeface.BOLD);
            case 4: return Typeface.create("monospace", Typeface.NORMAL);
            case 5: return Typeface.create("sans-serif-condensed", Typeface.BOLD);
            default: return Typeface.create("sans-serif", Typeface.BOLD);
        }
    }

    /** Calcula líneas, tamaño y sitio del rótulo en 't'. */
    private Block layout(int w, int h, double t) {
        if (text == null || text.trim().isEmpty() || w <= 0 || h <= 0) return null;
        double dur = Math.max(0.01, end - start);
        double p = Math.max(0, Math.min(1, (t - start) / dur));

        String base = upper ? text.toUpperCase(Locale.getDefault()) : text;
        float alpha = 1f;
        float ty = 0f;
        float scale = 1f;
        String shown = base;
        switch (effect) {
            case 1: // fundido
                alpha = (float) Math.min(1, Math.min(p / 0.15, (1 - p) / 0.15));
                break;
            case 2: { // deslizar desde abajo
                double in = Math.min(1, p / 0.22);
                alpha = (float) in;
                ty = (float) ((1 - ease(in)) * h * 0.10);
                break;
            }
            case 3: { // zoom
                double in = Math.min(1, p / 0.28);
                alpha = (float) Math.min(1, p / 0.12);
                scale = (float) (0.75 + 0.25 * ease(in));
                break;
            }
            case 4: { // máquina de escribir
                int n = (int) Math.ceil(base.length() * Math.min(1, p / 0.85));
                shown = base.substring(0, Math.max(0, Math.min(base.length(), n)));
                break;
            }
            default:
                break;
        }
        if (fadeIn > 0) alpha *= (float) Math.max(0, Math.min(1, (t - start) / fadeIn));
        if (fadeOut > 0) alpha *= (float) Math.max(0, Math.min(1, (end - t) / fadeOut));
        alpha *= clamp01(opacity);
        if (alpha <= 0.01f || shown.isEmpty()) return null;

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(typeface(font));
        paint.setTextSize(Math.max(8f, sizePct * h));
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setColor(color);
        paint.setLetterSpacing(Math.max(0f, letterSpacing));

        float maxW = w * 0.88f;
        String[] raw = shown.split("\n", -1);
        java.util.ArrayList<String> lines = new java.util.ArrayList<String>();
        for (String r : raw) lines.addAll(wrap(paint, r, maxW));
        if (lines.isEmpty()) return null;

        Paint.FontMetrics fm = paint.getFontMetrics();
        float lh = (fm.descent - fm.ascent) * 1.12f;
        float blockH = lines.size() * lh;
        float maxLineW = 0f;
        for (String l : lines) maxLineW = Math.max(maxLineW, paint.measureText(l));

        float cx, cy;
        if (hasFreePos()) {
            cx = clamp01(x) * w;
            cy = clamp01(y) * h;
        } else {
            cx = w / 2f;
            cy = presetY(pos) * h;
        }

        Block b = new Block();
        b.paint = paint;
        b.lines = lines;
        b.fm = fm;
        b.lh = lh;
        b.blockH = blockH;
        b.maxLineW = maxLineW;
        b.padX = paint.getTextSize() * 0.45f;
        b.padY = paint.getTextSize() * 0.28f;
        b.cx = cx;
        b.cy = cy;
        b.ty = ty;
        b.scale = scale;
        b.alpha = alpha;
        return b;
    }

    private void draw(Canvas c, int w, int h, double t) {
        Block b = layout(w, h, t);
        if (b == null) return;

        c.save();
        c.translate(b.cx, b.cy + b.ty);
        c.scale(b.scale, b.scale);

        if (boxStyle != 0) {
            int bc = boxStyle == 2 ? 0xFFFFFFFF
                    : (boxStyle == 3 ? Ui.ACCENT : 0x000000);
            float ba = boxStyle == 2 ? 0.82f : (boxStyle == 3 ? 0.72f : 0.42f);
            Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            bg.setColor(bc);
            bg.setAlpha(Math.round(b.alpha * ba * 255f));
            RectF r = new RectF(-b.maxLineW / 2f - b.padX, -b.blockH / 2f - b.padY,
                    b.maxLineW / 2f + b.padX, b.blockH / 2f + b.padY);
            c.drawRoundRect(r, b.padY * 2f, b.padY * 2f, bg);
        }

        Paint p = b.paint;
        if (align == 0) p.setTextAlign(Paint.Align.LEFT);
        else if (align == 2) p.setTextAlign(Paint.Align.RIGHT);
        else p.setTextAlign(Paint.Align.CENTER);
        float x = align == 0 ? -b.maxLineW / 2f
                : (align == 2 ? b.maxLineW / 2f : 0f);

        for (int i = 0; i < b.lines.size(); i++) {
            float baseline = -b.blockH / 2f + i * b.lh
                    + (b.lh - (b.fm.descent - b.fm.ascent)) / 2f - b.fm.ascent;
            drawFxLine(c, b.lines.get(i), x, baseline, p, b.alpha);
        }
        c.restore();
    }

    /** Dibuja una línea con el efecto de estilo elegido. */
    private void drawFxLine(Canvas c, String line, float x, float y, Paint p, float a) {
        float size = p.getTextSize();
        int alpha = Math.round(a * 255f);
        p.setStyle(Paint.Style.FILL);
        p.clearShadowLayer();
        p.setColor(color);
        p.setAlpha(alpha);

        switch (textFx) {
            case 1: { // sombra suave
                p.setShadowLayer(Math.max(2f, size * 0.16f), 0f, size * 0.06f,
                        Color.argb(Math.round(alpha * 0.8f), 0, 0, 0));
                c.drawText(line, x, y, p);
                p.clearShadowLayer();
                return;
            }
            case 2: { // sombra dura
                float off = size * 0.06f;
                p.setColor(0xFF000000);
                p.setAlpha(Math.round(alpha * 0.8f));
                c.drawText(line, x + off, y + off, p);
                p.setColor(color);
                p.setAlpha(alpha);
                c.drawText(line, x, y, p);
                return;
            }
            case 3: { // relieve 3D
                float step = Math.max(1f, size * 0.032f);
                for (int i = 6; i >= 1; i--) {
                    p.setColor(darker(color, 0.38f + 0.075f * (6 - i)));
                    p.setAlpha(alpha);
                    c.drawText(line, x + step * i, y + step * i, p);
                }
                p.setColor(color);
                p.setAlpha(alpha);
                c.drawText(line, x, y, p);
                return;
            }
            case 4: { // neón
                p.setColor(color);
                p.setAlpha(alpha);
                int glow = Color.argb(alpha, Color.red(color),
                        Color.green(color), Color.blue(color));
                p.setShadowLayer(Math.max(3f, size * 0.5f), 0f, 0f, glow);
                c.drawText(line, x, y, p);
                c.drawText(line, x, y, p);
                p.clearShadowLayer();
                p.setColor(lighter(color, 0.55f));
                p.setAlpha(alpha);
                c.drawText(line, x, y, p);
                return;
            }
            case 5: { // contorno
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1.5f, size * 0.13f));
                p.setColor(0xFF000000);
                p.setAlpha(alpha);
                c.drawText(line, x, y, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(color);
                p.setAlpha(alpha);
                c.drawText(line, x, y, p);
                return;
            }
            default: {
                p.setShadowLayer(Math.max(1f, size * 0.12f), 0f, size * 0.025f,
                        0x99000000);
                c.drawText(line, x, y, p);
                p.clearShadowLayer();
            }
        }
    }

    private static int darker(int col, float f) {
        if (f < 0f) f = 0f;
        if (f > 1f) f = 1f;
        return Color.argb(Color.alpha(col),
                Math.round(Color.red(col) * f),
                Math.round(Color.green(col) * f),
                Math.round(Color.blue(col) * f));
    }

    private static int lighter(int col, float f) {
        if (f < 0f) f = 0f;
        if (f > 1f) f = 1f;
        return Color.argb(Color.alpha(col),
                Math.round(Color.red(col) + (255 - Color.red(col)) * f),
                Math.round(Color.green(col) + (255 - Color.green(col)) * f),
                Math.round(Color.blue(col) + (255 - Color.blue(col)) * f));
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private static double ease(double x) {
        return 1 - Math.pow(1 - x, 3);
    }

    /** Parte una línea por palabras para que no se salga del vídeo. */
    private static List<String> wrap(Paint p, String line, float maxW) {
        java.util.ArrayList<String> out = new java.util.ArrayList<String>();
        if (line.isEmpty()) { out.add(""); return out; }
        String[] words = line.split(" ");
        StringBuilder cur = new StringBuilder();
        for (String w : words) {
            String probe = cur.length() == 0 ? w : cur + " " + w;
            if (p.measureText(probe) <= maxW || cur.length() == 0) {
                cur.setLength(0);
                cur.append(probe);
            } else {
                out.add(cur.toString());
                cur.setLength(0);
                cur.append(w);
            }
        }
        out.add(cur.toString());
        return out;
    }

    // ---------------- persistencia ----------------

    public JSONObject toJson() throws Exception {
        JSONObject o = new JSONObject();
        o.put("text", text);
        o.put("start", start);
        o.put("end", end);
        o.put("pos", pos);
        o.put("x", x);
        o.put("y", y);
        o.put("effect", effect);
        o.put("font", font);
        o.put("textFx", textFx);
        o.put("align", align);
        o.put("spacing", letterSpacing);
        o.put("upper", upper);
        o.put("boxStyle", boxStyle);
        o.put("opacity", opacity);
        o.put("color", color);
        o.put("size", sizePct);
        o.put("fadeIn", fadeIn);
        o.put("fadeOut", fadeOut);
        return o;
    }

    public static TextItem fromJson(JSONObject o) {
        TextItem t = new TextItem();
        t.text = o.optString("text", "");
        t.start = o.optDouble("start", 0);
        t.end = o.optDouble("end", 3);
        t.pos = o.optInt("pos", 2);
        t.x = (float) o.optDouble("x", -1);
        t.y = (float) o.optDouble("y", -1);
        t.effect = o.optInt("effect", 1);
        t.font = o.optInt("font", 0);
        t.textFx = o.optInt("textFx", 0);
        t.align = o.optInt("align", 1);
        t.letterSpacing = (float) o.optDouble("spacing", 0);
        t.upper = o.optBoolean("upper", false);
        // Proyectos antiguos: "box" era un booleano.
        t.boxStyle = o.optInt("boxStyle", o.optBoolean("box", true) ? 1 : 0);
        t.opacity = (float) o.optDouble("opacity", 1);
        t.color = o.optInt("color", Color.WHITE);
        t.sizePct = (float) o.optDouble("size", 0.075);
        t.fadeIn = o.optDouble("fadeIn", 0.3);
        t.fadeOut = o.optDouble("fadeOut", 0.3);
        return t;
    }

    /** Copia para editar sin tocar el original hasta confirmar. */
    public TextItem copy() {
        TextItem t = new TextItem();
        t.text = text;
        t.start = start;
        t.end = end;
        t.pos = pos;
        t.x = x;
        t.y = y;
        t.effect = effect;
        t.font = font;
        t.textFx = textFx;
        t.align = align;
        t.letterSpacing = letterSpacing;
        t.upper = upper;
        t.boxStyle = boxStyle;
        t.opacity = opacity;
        t.color = color;
        t.sizePct = sizePct;
        t.fadeIn = fadeIn;
        t.fadeOut = fadeOut;
        return t;
    }
}
