package com.libra.mixer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.net.Uri;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rasterizador SVG mínimo pero suficiente para iconos e ilustraciones: formas
 * básicas (rect, circle, ellipse, line, polyline, polygon y path), grupos con
 * transformaciones, herencia de estilos y opacidades. No necesita librerías
 * externas, así que los SVG se pueden importar como cualquier otra foto.
 *
 * Lo que no se soporta (degradados, filtros, texto, <use>…) se ignora sin
 * romper el dibujo del resto.
 */
final class SvgRenderer {

    private SvgRenderer() {}

    /** Lado mínimo al rasterizar para que los iconos pequeños no salgan borrosos. */
    private static final int MIN_SIDE = 512;

    private static final Pattern TRANSFORM = Pattern.compile(
            "(matrix|translate|scale|rotate|skewX|skewY)\\s*\\(([^)]*)\\)");
    private static final Pattern CSS_PART = Pattern.compile("([\\w-]+)\\s*:\\s*([^;]+)");
    private static final Pattern CSS_BLOCK = Pattern.compile(
            "<style[^>]*>(.*?)</style>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern CSS_RULE = Pattern.compile("([^{}]+)\\{([^}]*)\\}");

    static Bitmap render(Context ctx, Uri uri, int maxSide) throws Exception {
        String svg;
        InputStream in = ctx.getContentResolver().openInputStream(uri);
        if (in == null) throw new Exception("No se pudo abrir el SVG");
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            svg = new String(bos.toByteArray(), "UTF-8");
        } finally {
            in.close();
        }
        return render(svg, maxSide);
    }

    static Bitmap render(String svg, int maxSide) throws Exception {
        if (svg == null || svg.trim().isEmpty()) throw new Exception("El SVG está vacío");
        if (maxSide <= 0) maxSide = 2048;

        // ---- raíz: tamaño y viewBox ----
        XmlPullParser p = parser(svg);
        float vbX = 0, vbY = 0, vbW = 0, vbH = 0;
        float wAttr = 0, hAttr = 0;
        boolean found = false;
        int ev = p.getEventType();
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG && "svg".equals(p.getName())) {
                String vb = attr(p, "viewBox");
                if (vb == null) vb = attr(p, "viewbox");
                float[] nums = numbers(vb);
                if (nums.length >= 4 && nums[2] > 0 && nums[3] > 0) {
                    vbX = nums[0];
                    vbY = nums[1];
                    vbW = nums[2];
                    vbH = nums[3];
                }
                wAttr = length(attr(p, "width"), 0);
                hAttr = length(attr(p, "height"), 0);
                found = true;
                break;
            }
            ev = p.next();
        }
        if (!found) throw new Exception("El archivo no parece un SVG");

        float userW, userH;
        if (vbW > 0 && vbH > 0) {
            userW = vbW;
            userH = vbH;
        } else {
            userW = wAttr > 0 ? wAttr : 300f;
            userH = hAttr > 0 ? hAttr : 150f;
            vbX = 0;
            vbY = 0;
        }
        if (userW <= 0 || userH <= 0) throw new Exception("El SVG no tiene tamaño");

        double target = Math.max(MIN_SIDE, Math.min(maxSide, Math.max(userW, userH)));
        double scale = target / Math.max(userW, userH);
        int outW = Math.max(1, (int) Math.round(userW * scale));
        int outH = Math.max(1, (int) Math.round(userH * scale));

        Bitmap bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        canvas.translate((float) (-vbX * scale), (float) (-vbY * scale));
        canvas.scale((float) scale, (float) scale);

        // ---- segunda pasada: dibujar ----
        Map<String, String> css = parseCss(svg);
        XmlPullParser q = parser(svg);
        ArrayList<Style> styles = new ArrayList<Style>();
        Style cur = new Style();
        int skipDepth = 0;
        int saved = 0;

        ev = q.getEventType();
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                String tag = q.getName() == null ? "" : q.getName().toLowerCase(Locale.US);
                if (skipDepth > 0) {
                    skipDepth++;
                    ev = q.next();
                    continue;
                }
                if (isSkippedContainer(tag)) {
                    skipDepth = 1;
                    ev = q.next();
                    continue;
                }
                if (isContainer(tag)) {
                    styles.add(cur);
                    cur = readStyle(q, cur, css, tag);
                    canvas.save();
                    saved++;
                    Matrix own = parseTransform(attr(q, "transform"));
                    if (own != null) canvas.concat(own);
                } else if (isShape(tag)) {
                    Style st = readStyle(q, cur, css, tag);
                    Matrix own = parseTransform(attr(q, "transform"));
                    canvas.save();
                    if (own != null) canvas.concat(own);
                    drawShape(canvas, q, tag, st);
                    canvas.restore();
                }
            } else if (ev == XmlPullParser.END_TAG) {
                String tag = q.getName() == null ? "" : q.getName().toLowerCase(Locale.US);
                if (skipDepth > 0) {
                    skipDepth--;
                } else if (isContainer(tag)) {
                    if (!styles.isEmpty()) cur = styles.remove(styles.size() - 1);
                    if (saved > 0) { canvas.restore(); saved--; }
                }
            }
            ev = q.next();
        }
        return bmp;
    }

    // ==================== estilos ====================

    private static final class Style {
        Integer fill = 0xFF000000;
        Integer stroke = null;
        float strokeWidth = 1f;
        float opacity = 1f;
        float fillOpacity = 1f;
        float strokeOpacity = 1f;
        boolean evenOdd = false;

        Style copy() {
            Style s = new Style();
            s.fill = fill;
            s.stroke = stroke;
            s.strokeWidth = strokeWidth;
            s.opacity = opacity;
            s.fillOpacity = fillOpacity;
            s.strokeOpacity = strokeOpacity;
            s.evenOdd = evenOdd;
            return s;
        }
    }

    private static Style readStyle(XmlPullParser p, Style parent,
                                   Map<String, String> css, String tag) {
        Style st = parent.copy();
        // 1) CSS de <style> (por etiqueta y por clase, como en Illustrator).
        if (css != null) {
            String tagCss = css.get(tag);
            if (tagCss != null) applyCss(st, tagCss);
            String cls = attr(p, "class");
            if (cls != null) {
                for (String c : cls.trim().split("\\s+")) {
                    if (c.isEmpty()) continue;
                    String rule = css.get("." + c);
                    if (rule != null) applyCss(st, rule);
                }
            }
        }
        // 2) atributos de presentación y 3) style="" en línea (gana siempre).
        applyAttr(st, "fill", attr(p, "fill"));
        applyAttr(st, "stroke", attr(p, "stroke"));
        applyAttr(st, "stroke-width", attr(p, "stroke-width"));
        applyAttr(st, "opacity", attr(p, "opacity"));
        applyAttr(st, "fill-opacity", attr(p, "fill-opacity"));
        applyAttr(st, "stroke-opacity", attr(p, "stroke-opacity"));
        applyAttr(st, "fill-rule", attr(p, "fill-rule"));
        String styleAttr = attr(p, "style");
        if (styleAttr != null) applyCss(st, styleAttr);
        return st;
    }

    private static void applyCss(Style st, String declarations) {
        if (declarations == null) return;
        Matcher m = CSS_PART.matcher(declarations);
        while (m.find()) applyAttr(st, m.group(1), m.group(2));
    }

    /** Extrae las reglas CSS simples de los bloques <style> del SVG. */
    private static Map<String, String> parseCss(String svg) {
        Map<String, String> map = new HashMap<String, String>();
        Matcher block = CSS_BLOCK.matcher(svg);
        while (block.find()) {
            String css = block.group(1).replaceAll("/\\*.*?\\*/", "");
            Matcher rule = CSS_RULE.matcher(css);
            while (rule.find()) {
                String decls = rule.group(2).trim();
                if (decls.isEmpty()) continue;
                for (String sel : rule.group(1).split(",")) {
                    sel = sel.trim();
                    if (sel.isEmpty()) continue;
                    // Solo selectores simples: .clase o etiqueta.
                    if (!sel.startsWith(".") && !sel.matches("[a-zA-Z][\\w-]*")) continue;
                    String prev = map.get(sel);
                    map.put(sel, prev == null ? decls : prev + ";" + decls);
                }
            }
        }
        return map;
    }

    private static void applyAttr(Style st, String key, String value) {
        if (key == null || value == null) return;
        value = value.replace("!important", "").trim();
        if (value.isEmpty()) return;
        String k = key.trim().toLowerCase(Locale.US);
        if ("fill".equals(k)) {
            Integer c = parseColor(value);
            // «none» también devuelve null: se distingue de «no definido»
            st.fill = "none".equalsIgnoreCase(value) ? null : c;
        } else if ("stroke".equals(k)) {
            st.stroke = "none".equalsIgnoreCase(value) ? null : parseColor(value);
        } else if ("stroke-width".equals(k)) {
            float v = length(value, 0);
            if (v > 0) st.strokeWidth = v;
        } else if ("opacity".equals(k)) {
            st.opacity = clamp01(length(value, 1));
        } else if ("fill-opacity".equals(k)) {
            st.fillOpacity = clamp01(length(value, 1));
        } else if ("stroke-opacity".equals(k)) {
            st.strokeOpacity = clamp01(length(value, 1));
        } else if ("fill-rule".equals(k)) {
            st.evenOdd = "evenodd".equalsIgnoreCase(value);
        }
    }

    private static float clamp01(float v) {
        return v < 0 ? 0 : (v > 1 ? 1 : v);
    }

    // ==================== formas ====================

    private static boolean isContainer(String tag) {
        return "g".equals(tag) || "a".equals(tag) || "svg".equals(tag)
                || "switch".equals(tag);
    }

    private static boolean isShape(String tag) {
        return "rect".equals(tag) || "circle".equals(tag) || "ellipse".equals(tag)
                || "line".equals(tag) || "polyline".equals(tag) || "polygon".equals(tag)
                || "path".equals(tag);
    }

    private static boolean isSkippedContainer(String tag) {
        return "defs".equals(tag) || "clippath".equals(tag) || "clipPath".equals(tag)
                || "mask".equals(tag) || "pattern".equals(tag)
                || "lineargradient".equals(tag) || "radialgradient".equals(tag)
                || "filter".equals(tag) || "style".equals(tag)
                || "symbol".equals(tag) || "marker".equals(tag);
    }

    private static void drawShape(Canvas c, XmlPullParser p, String tag, Style st) {
        if (st.opacity <= 0.001f) return;

        Paint fill = null;
        if (st.fill != null && st.fillOpacity > 0.001f) {
            fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(st.fill);
            fill.setAlpha(Math.round(255f * st.fillOpacity * st.opacity));
        }
        Paint stroke = null;
        if (st.stroke != null && st.strokeWidth > 0 && st.strokeOpacity > 0.001f) {
            stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(st.strokeWidth);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            stroke.setColor(st.stroke);
            stroke.setAlpha(Math.round(255f * st.strokeOpacity * st.opacity));
        }
        if (fill == null && stroke == null) return;

        Path path = new Path();
        if ("rect".equals(tag)) {
            float x = length(attr(p, "x"), 0);
            float y = length(attr(p, "y"), 0);
            float w = length(attr(p, "width"), 0);
            float h = length(attr(p, "height"), 0);
            if (w <= 0 || h <= 0) return;
            float rx = length(attr(p, "rx"), 0);
            float ry = length(attr(p, "ry"), 0);
            if (rx <= 0) rx = ry;
            if (ry <= 0) ry = rx;
            if (rx > 0 || ry > 0) {
                path.addRoundRect(new RectF(x, y, x + w, y + h), rx, ry,
                        Path.Direction.CW);
            } else {
                path.addRect(x, y, x + w, y + h, Path.Direction.CW);
            }
        } else if ("circle".equals(tag)) {
            float cx = length(attr(p, "cx"), 0);
            float cy = length(attr(p, "cy"), 0);
            float r = length(attr(p, "r"), 0);
            if (r <= 0) return;
            path.addCircle(cx, cy, r, Path.Direction.CW);
        } else if ("ellipse".equals(tag)) {
            float cx = length(attr(p, "cx"), 0);
            float cy = length(attr(p, "cy"), 0);
            float rx = length(attr(p, "rx"), 0);
            float ry = length(attr(p, "ry"), 0);
            if (rx <= 0 || ry <= 0) return;
            path.addOval(new RectF(cx - rx, cy - ry, cx + rx, cy + ry),
                    Path.Direction.CW);
        } else if ("line".equals(tag)) {
            float x1 = length(attr(p, "x1"), 0);
            float y1 = length(attr(p, "y1"), 0);
            float x2 = length(attr(p, "x2"), 0);
            float y2 = length(attr(p, "y2"), 0);
            path.moveTo(x1, y1);
            path.lineTo(x2, y2);
            // Una línea no tiene relleno.
            fill = null;
        } else if ("polyline".equals(tag) || "polygon".equals(tag)) {
            float[] pts = numbers(attr(p, "points"));
            if (pts.length < 4) return;
            path.moveTo(pts[0], pts[1]);
            for (int i = 2; i + 1 < pts.length; i += 2) path.lineTo(pts[i], pts[i + 1]);
            if ("polygon".equals(tag)) path.close();
            if ("polyline".equals(tag)) fill = null;
        } else if ("path".equals(tag)) {
            String d = attr(p, "d");
            if (d == null || d.trim().isEmpty()) return;
            parsePath(d, path);
        }

        if (st.evenOdd) path.setFillType(Path.FillType.EVEN_ODD);
        if (fill != null) {
            fill.setStyle(Paint.Style.FILL);
            c.drawPath(path, fill);
        }
        if (stroke != null) {
            c.drawPath(path, stroke);
        }
    }

    // ==================== transformaciones ====================

    private static Matrix parseTransform(String s) {
        if (s == null || s.trim().isEmpty()) return null;
        Matrix m = new Matrix();
        Matcher mt = TRANSFORM.matcher(s);
        while (mt.find()) {
            String kind = mt.group(1).toLowerCase(Locale.US);
            float[] a = numbers(mt.group(2));
            Matrix t = new Matrix();
            try {
                if ("matrix".equals(kind) && a.length >= 6) {
                    t.setValues(new float[]{a[0], a[2], a[4], a[1], a[3], a[5], 0, 0, 1});
                } else if ("translate".equals(kind) && a.length >= 1) {
                    t.setTranslate(a[0], a.length > 1 ? a[1] : 0);
                } else if ("scale".equals(kind) && a.length >= 1) {
                    t.setScale(a[0], a.length > 1 ? a[1] : a[0]);
                } else if ("rotate".equals(kind) && a.length >= 1) {
                    if (a.length >= 3) t.setRotate(a[0], a[1], a[2]);
                    else t.setRotate(a[0]);
                } else if ("skewx".equals(kind) && a.length >= 1) {
                    t.setSkew((float) Math.tan(Math.toRadians(a[0])), 0);
                } else if ("skewy".equals(kind) && a.length >= 1) {
                    t.setSkew(0, (float) Math.tan(Math.toRadians(a[0])));
                } else {
                    continue;
                }
            } catch (Exception ignored) {
                continue;
            }
            m.postConcat(t);
        }
        return m;
    }

    // ==================== path ====================

    /** Parsea el atributo «d» de un path SVG a un android.graphics.Path. */
    static void parsePath(String d, Path path) {
        PathData r = new PathData(d);
        float cx = 0, cy = 0;       // punto actual
        float sx = 0, sy = 0;       // inicio del subcamino
        float lastCx = 0, lastCy = 0; // último punto de control (S/T)
        char prev = 0;

        while (true) {
            char raw = r.nextCommand();
            if (raw == 0) break;
            boolean rel = Character.isLowerCase(raw);
            char cmd = Character.toUpperCase(raw);
            if (cmd == 'M') {
                float x = r.number(), y = r.number();
                if (rel) { x += cx; y += cy; }
                path.moveTo(x, y);
                cx = sx = x;
                cy = sy = y;
                // Pares siguientes = lineto
                while (r.hasNumber()) {
                    float lx = r.number(), ly = r.number();
                    if (rel) { lx += cx; ly += cy; }
                    path.lineTo(lx, ly);
                    cx = lx;
                    cy = ly;
                }
            } else if (cmd == 'L') {
                while (r.hasNumber()) {
                    float x = r.number(), y = r.number();
                    if (rel) { x += cx; y += cy; }
                    path.lineTo(x, y);
                    cx = x;
                    cy = y;
                }
            } else if (cmd == 'H') {
                while (r.hasNumber()) {
                    float x = r.number();
                    if (rel) x += cx;
                    path.lineTo(x, cy);
                    cx = x;
                }
            } else if (cmd == 'V') {
                while (r.hasNumber()) {
                    float y = r.number();
                    if (rel) y += cy;
                    path.lineTo(cx, y);
                    cy = y;
                }
            } else if (cmd == 'C') {
                while (r.hasNumber()) {
                    float x1 = r.number(), y1 = r.number();
                    float x2 = r.number(), y2 = r.number();
                    float x = r.number(), y = r.number();
                    if (rel) {
                        x1 += cx; y1 += cy; x2 += cx; y2 += cy; x += cx; y += cy;
                    }
                    path.cubicTo(x1, y1, x2, y2, x, y);
                    lastCx = x2;
                    lastCy = y2;
                    cx = x;
                    cy = y;
                }
            } else if (cmd == 'S') {
                while (r.hasNumber()) {
                    float x2 = r.number(), y2 = r.number();
                    float x = r.number(), y = r.number();
                    if (rel) { x2 += cx; y2 += cy; x += cx; y += cy; }
                    float x1 = cx, y1 = cy;
                    char pc = Character.toUpperCase(prev);
                    if (pc == 'C' || pc == 'S') {
                        x1 = 2 * cx - lastCx;
                        y1 = 2 * cy - lastCy;
                    }
                    path.cubicTo(x1, y1, x2, y2, x, y);
                    lastCx = x2;
                    lastCy = y2;
                    cx = x;
                    cy = y;
                }
            } else if (cmd == 'Q') {
                while (r.hasNumber()) {
                    float x1 = r.number(), y1 = r.number();
                    float x = r.number(), y = r.number();
                    if (rel) { x1 += cx; y1 += cy; x += cx; y += cy; }
                    path.quadTo(x1, y1, x, y);
                    lastCx = x1;
                    lastCy = y1;
                    cx = x;
                    cy = y;
                }
            } else if (cmd == 'T') {
                while (r.hasNumber()) {
                    float x = r.number(), y = r.number();
                    if (rel) { x += cx; y += cy; }
                    float x1 = cx, y1 = cy;
                    char pc = Character.toUpperCase(prev);
                    if (pc == 'Q' || pc == 'T') {
                        x1 = 2 * cx - lastCx;
                        y1 = 2 * cy - lastCy;
                    }
                    path.quadTo(x1, y1, x, y);
                    lastCx = x1;
                    lastCy = y1;
                    cx = x;
                    cy = y;
                }
            } else if (cmd == 'A') {
                while (r.hasNumber()) {
                    float rx = r.number(), ry = r.number(), rot = r.number();
                    int large = r.flag();
                    int sweep = r.flag();
                    float x = r.number(), y = r.number();
                    if (rel) { x += cx; y += cy; }
                    arcTo(path, cx, cy, rx, ry, rot, large != 0, sweep != 0, x, y);
                    cx = x;
                    cy = y;
                }
            } else if (cmd == 'Z') {
                path.close();
                cx = sx;
                cy = sy;
            } else {
                // Comando desconocido: se avanza para no quedarse en bucle.
                if (!r.skipGarbage()) break;
            }
            prev = cmd;
        }
    }

    private static void arcTo(Path path, float x1, float y1, float rx, float ry,
                              float rotation, boolean largeArc, boolean sweep,
                              float x2, float y2) {
        if (rx == 0 || ry == 0) {
            path.lineTo(x2, y2);
            return;
        }
        rx = Math.abs(rx);
        ry = Math.abs(ry);
        if (x1 == x2 && y1 == y2) return;

        double phi = Math.toRadians(rotation % 360);
        double dx2 = (x1 - x2) / 2.0;
        double dy2 = (y1 - y2) / 2.0;
        double cosPhi = Math.cos(phi);
        double sinPhi = Math.sin(phi);
        double x1p = cosPhi * dx2 + sinPhi * dy2;
        double y1p = -sinPhi * dx2 + cosPhi * dy2;
        double rx2 = rx * rx, ry2 = ry * ry;
        double lambda = (x1p * x1p) / rx2 + (y1p * y1p) / ry2;
        if (lambda > 1) {
            double sq = Math.sqrt(lambda);
            rx = (float) (rx * sq);
            ry = (float) (ry * sq);
            rx2 = rx * rx;
            ry2 = ry * ry;
        }
        double num = rx2 * ry2 - rx2 * y1p * y1p - ry2 * x1p * x1p;
        double den = rx2 * y1p * y1p + ry2 * x1p * x1p;
        double coef = (den == 0) ? 0 : Math.sqrt(Math.max(0, num / den));
        if (largeArc == sweep) coef = -coef;
        double cxp = coef * (rx * y1p / ry);
        double cyp = coef * (-ry * x1p / rx);
        double cx = cosPhi * cxp - sinPhi * cyp + (x1 + x2) / 2.0;
        double cy = sinPhi * cxp + cosPhi * cyp + (y1 + y2) / 2.0;

        double ux = (x1p - cxp) / rx, uy = (y1p - cyp) / ry;
        double vx = (-x1p - cxp) / rx, vy = (-y1p - cyp) / ry;
        double theta1 = Math.atan2(uy, ux);
        double dTheta = Math.atan2(ux * vy - uy * vx, ux * vx + uy * vy);
        if (!sweep && dTheta > 0) dTheta -= 2 * Math.PI;
        else if (sweep && dTheta < 0) dTheta += 2 * Math.PI;

        int steps = Math.max(4, (int) Math.ceil(Math.abs(dTheta) / (Math.PI / 16)));
        for (int i = 1; i <= steps; i++) {
            double th = theta1 + dTheta * i / steps;
            double px = cx + rx * Math.cos(th) * cosPhi - ry * Math.sin(th) * sinPhi;
            double py = cy + rx * Math.cos(th) * sinPhi + ry * Math.sin(th) * cosPhi;
            path.lineTo((float) px, (float) py);
        }
    }

    private static final class PathData {
        private final String s;
        private int i = 0;

        PathData(String s) { this.s = s == null ? "" : s; }

        private void skip() {
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == ' ' || c == ',' || c == '\t' || c == '\n' || c == '\r') i++;
                else break;
            }
        }

        char nextCommand() {
            skip();
            if (i >= s.length()) return 0;
            char c = s.charAt(i);
            if (Character.isLetter(c)) {
                i++;
                return c;
            }
            return 0;
        }

        boolean hasNumber() {
            int save = i;
            skip();
            boolean ok = false;
            if (i < s.length()) {
                char c = s.charAt(i);
                ok = c == '-' || c == '+' || c == '.' || (c >= '0' && c <= '9');
            }
            i = save;
            return ok;
        }

        float number() {
            skip();
            int start = i;
            if (i < s.length() && (s.charAt(i) == '-' || s.charAt(i) == '+')) i++;
            boolean dot = false;
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c >= '0' && c <= '9') { i++; continue; }
                if (c == '.' && !dot) { dot = true; i++; continue; }
                if ((c == 'e' || c == 'E') && i + 1 < s.length()) {
                    int j = i + 1;
                    if (s.charAt(j) == '-' || s.charAt(j) == '+') j++;
                    while (j < s.length() && Character.isDigit(s.charAt(j))) j++;
                    if (j > i + 1) { i = j; }
                    break;
                }
                break;
            }
            try {
                return Float.parseFloat(s.substring(start, i));
            } catch (Exception e) {
                return 0;
            }
        }

        /** Bandera de arco: «0» o «1», incluso pegada al siguiente número. */
        int flag() {
            skip();
            if (i >= s.length()) return 0;
            char c = s.charAt(i);
            if (c == '0' || c == '1') {
                i++;
                return c - '0';
            }
            return number() != 0 ? 1 : 0;
        }

        boolean skipGarbage() {
            while (i < s.length()) {
                char c = s.charAt(i);
                if (Character.isLetter(c)) return true;
                i++;
            }
            return false;
        }
    }

    // ==================== utilidades ====================

    private static XmlPullParser parser(String svg) throws Exception {
        XmlPullParser p = XmlPullParserFactory.newInstance().newPullParser();
        p.setInput(new StringReader(svg));
        return p;
    }

    private static String attr(XmlPullParser p, String name) {
        String v = p.getAttributeValue(null, name);
        if (v == null) v = p.getAttributeValue("http://www.w3.org/2000/svg", name);
        return v;
    }

    private static float[] numbers(String s) {
        if (s == null) return new float[0];
        ArrayList<Float> list = new ArrayList<Float>();
        Matcher m = Pattern.compile("[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?")
                .matcher(s);
        while (m.find()) {
            try { list.add(Float.parseFloat(m.group())); } catch (Exception ignored) {}
        }
        float[] out = new float[list.size()];
        for (int i = 0; i < out.length; i++) out[i] = list.get(i);
        return out;
    }

    /** Longitud CSS: «12», «12px», «1.5em», «50%» (con referencia opcional). */
    private static float length(String s, float percentRef) {
        if (s == null) return 0;
        s = s.trim();
        if (s.isEmpty()) return 0;
        boolean percent = s.endsWith("%");
        float v;
        try {
            v = Float.parseFloat(percent ? s.substring(0, s.length() - 1) : s
                    .replaceAll("[a-zA-Z]+$", "").trim());
        } catch (Exception e) {
            return 0;
        }
        if (percent) return percentRef > 0 ? v / 100f * percentRef : 0;
        return v;
    }

    /** Colores SVG: #rgb, #rgba, #rrggbb, rgb(), rgba() y nombres habituales. */
    static Integer parseColor(String s) {
        if (s == null) return null;
        s = s.trim().toLowerCase(Locale.US);
        if (s.isEmpty() || "none".equals(s) || "transparent".equals(s)) return null;
        if (s.startsWith("#")) {
            String h = s.substring(1);
            try {
                if (h.length() == 3 || h.length() == 4) {
                    int r = Integer.parseInt(h.substring(0, 1) + h.substring(0, 1), 16);
                    int g = Integer.parseInt(h.substring(1, 2) + h.substring(1, 2), 16);
                    int b = Integer.parseInt(h.substring(2, 3) + h.substring(2, 3), 16);
                    int a = h.length() == 4
                            ? Integer.parseInt(h.substring(3, 4) + h.substring(3, 4), 16)
                            : 255;
                    return Color.argb(a, r, g, b);
                }
                if (h.length() == 6) {
                    return 0xFF000000 | Integer.parseInt(h, 16);
                }
                if (h.length() == 8) {
                    long v = Long.parseLong(h, 16);
                    int a = (int) ((v >> 24) & 0xFF);
                    int r = (int) ((v >> 16) & 0xFF);
                    int g = (int) ((v >> 8) & 0xFF);
                    int b = (int) (v & 0xFF);
                    return Color.argb(a, r, g, b);
                }
            } catch (Exception ignored) {}
            return null;
        }
        if (s.startsWith("rgb")) {
            float[] n = numbers(s);
            if (n.length >= 3) {
                int a = n.length >= 4 ? Math.round(clamp01(n[3] > 1 ? n[3] / 255f : n[3]) * 255f) : 255;
                return Color.argb(a, (int) clamp255(n[0]), (int) clamp255(n[1]),
                        (int) clamp255(n[2]));
            }
            return null;
        }
        if ("currentcolor".equals(s)) return 0xFF000000;
        String name = s.replace(" ", "");
        switch (name) {
            case "black": return 0xFF000000;
            case "white": return 0xFFFFFFFF;
            case "red": return 0xFFFF0000;
            case "green": return 0xFF008000;
            case "lime": return 0xFF00FF00;
            case "blue": return 0xFF0000FF;
            case "yellow": return 0xFFFFFF00;
            case "cyan": case "aqua": return 0xFF00FFFF;
            case "magenta": case "fuchsia": return 0xFFFF00FF;
            case "gray": case "grey": return 0xFF808080;
            case "silver": return 0xFFC0C0C0;
            case "maroon": return 0xFF800000;
            case "olive": return 0xFF808000;
            case "teal": return 0xFF008080;
            case "navy": return 0xFF000080;
            case "purple": return 0xFF800080;
            case "orange": return 0xFFFFA500;
            case "pink": return 0xFFFFC0CB;
            case "brown": return 0xFFA52A2A;
            case "gold": return 0xFFFFD700;
            case "darkgray": case "darkgrey": return 0xFFA9A9A9;
            case "lightgray": case "lightgrey": return 0xFFD3D3D3;
            case "whitesmoke": return 0xFFF5F5F5;
            case "greenyellow": return 0xFFADFF2F;
            case "dodgerblue": return 0xFF1E90FF;
            case "deepskyblue": return 0xFF00BFFF;
            case "royalblue": return 0xFF4169E1;
            case "darkblue": return 0xFF00008B;
            case "darkred": return 0xFF8B0000;
            case "darkgreen": return 0xFF006400;
            case "crimson": return 0xFFDC143C;
            case "tomato": return 0xFFFF6347;
            case "coral": return 0xFFFF7F50;
            case "violet": return 0xFFEE82EE;
            case "indigo": return 0xFF4B0082;
            case "beige": return 0xFFF5F5DC;
            case "ivory": return 0xFFFFFFF0;
            default: return null;
        }
    }

    private static float clamp255(float v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }
}
