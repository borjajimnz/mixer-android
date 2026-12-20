package com.libra.mixer;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * Sistema de diseño de la app: colores, tipografía, espaciados y fábricas de
 * vistas. Todo el aspecto visual se define aquí para que sea coherente.
 */
public final class Ui {

    // ----- paleta (estilo editor profesional, tipo CapCut) -----
    public static final int BG       = 0xFF07070B;
    public static final int BG2      = 0xFF0B0B11;
    public static final int PANEL    = 0xFF14141C;
    public static final int PANEL2   = 0xFF1C1C26;
    public static final int PANEL3   = 0xFF262634;
    public static final int LINE     = 0xFF2B2B3A;
    public static final int LINE_SOFT= 0xFF1F1F2B;
    public static final int TXT      = 0xFFF3F5FA;
    public static final int TXT_SOFT = 0xFFC6CBD8;
    public static final int MUTED    = 0xFF8C93A8;
    public static final int DIM      = 0xFF5B6178;
    public static final int ACCENT   = 0xFF00E5C0;
    public static final int ACCENT2  = 0xFF19A7FF;
    public static final int ACCENT_D = 0xFF009E86;
    public static final int VIOLET   = 0xFF8B6BFF;
    public static final int PINK     = 0xFFFF5C93;
    public static final int WARN     = 0xFFFFC857;
    public static final int DANGER   = 0xFFFF4D6D;

    public static final int R_CARD = 18;
    public static final int R_PILL = 14;

    private Ui() {}

    // ----- medidas -----

    public static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }

    public static int sp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v,
                c.getResources().getDisplayMetrics()));
    }

    // ----- fondos -----

    public static GradientDrawable round(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    public static GradientDrawable roundStroke(Context c, int color, float radiusDp,
                                               int strokeColor, float strokeDp) {
        GradientDrawable g = round(c, color, radiusDp);
        g.setStroke(dp(c, strokeDp), strokeColor);
        return g;
    }

    public static GradientDrawable roundTop(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        float r = dp(c, radiusDp);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return g;
    }

    public static GradientDrawable gradient(Context c, int a, int b, float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{a, b});
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    /** Fondo con degradado + borde, muy usado en botones principales. */
    public static GradientDrawable gradientStroke(Context c, int a, int b,
                                                  float radiusDp, int stroke, float w) {
        GradientDrawable g = gradient(c, a, b, radiusDp);
        g.setStroke(dp(c, w), stroke);
        return g;
    }

    public static void ripple(View v) {
        if (Build.VERSION.SDK_INT >= 21) {
            v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22FFFFFF), null, null));
        }
    }

    /** Añade un fondo de ripple encima de un fondo existente no trivial. */
    public static void rippleOver(View v, android.graphics.drawable.Drawable bg) {
        if (Build.VERSION.SDK_INT >= 21) {
            v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x24FFFFFF), bg, null));
        }
    }

    // ----- textos -----

    public static TextView text(Context c, String s, float sizeSp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sizeSp);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    public static TextView title(Context c, String s, float sizeSp) {
        TextView t = text(c, s, sizeSp, TXT);
        t.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
        return t;
    }

    public static TextView label(Context c, String s) {
        TextView t = text(c, s, 11f, MUTED);
        t.setLetterSpacing(0.04f);
        return t;
    }

    public static TextView section(Context c, String s) {
        TextView t = text(c, s, 11f, MUTED);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        t.setLetterSpacing(0.08f);
        t.setAllCaps(true);
        return t;
    }

    public static TextView value(Context c, String s) {
        TextView t = text(c, s, 12f, TXT);
        t.setGravity(Gravity.END);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        return t;
    }

    // ----- botones -----

    /** Botón de icono cuadrado con fondo redondeado. */
    public static FrameLayout iconButton(Context c, String icon, float sizeDp,
                                         int tint, int bg, float radiusDp,
                                         View.OnClickListener l) {
        FrameLayout f = new FrameLayout(c);
        int pad = dp(c, 7);
        f.setPadding(pad, pad, pad, pad);
        if (bg == 0) {
            f.setBackground(null);
        } else {
            f.setBackground(round(c, bg, radiusDp));
        }
        Icons.IconView iv = new Icons.IconView(c, icon, sizeDp, tint);
        f.addView(iv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        int size = dp(c, sizeDp) + pad * 2;
        f.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        f.setClickable(true);
        f.setFocusable(true);
        if (l != null) {
            f.setOnClickListener(l);
            rippleOver(f, f.getBackground());
        }
        return f;
    }

    /** Botón circular (play, grabar…). */
    public static FrameLayout circleButton(Context c, String icon, float diameterDp,
                                           float iconDp, int tint, int bg,
                                           View.OnClickListener l) {
        FrameLayout f = new FrameLayout(c);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(bg);
        f.setBackground(g);
        Icons.IconView iv = new Icons.IconView(c, icon, iconDp, tint);
        f.addView(iv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        int d = dp(c, diameterDp);
        f.setLayoutParams(new LinearLayout.LayoutParams(d, d));
        f.setClickable(true);
        if (l != null) {
            f.setOnClickListener(l);
            rippleOver(f, f.getBackground());
        }
        return f;
    }

    /** Botón principal con degradado, icono y texto. */
    public static LinearLayout primaryButton(Context c, String icon, String text,
                                             View.OnClickListener l) {
        LinearLayout b = new LinearLayout(c);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(c, 15), dp(c, 9), dp(c, 17), dp(c, 9));
        GradientDrawable g = gradient(c, ACCENT, ACCENT2, 999);
        b.setBackground(g);
        Icons.IconView iv = new Icons.IconView(c, icon, 16, 0xFF04130F);
        b.addView(iv, new LinearLayout.LayoutParams(dp(c, 17), dp(c, 17)));
        TextView t = text(c, text, 12.5f, 0xFF04130F);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(c, 7);
        b.addView(t, lp);
        b.setClickable(true);
        if (l != null) {
            b.setOnClickListener(l);
            rippleOver(b, g);
        }
        return b;
    }

    /** Botón secundario redondeado. */
    public static TextView softButton(Context c, String text, int fg,
                                      View.OnClickListener l) {
        TextView t = text(c, text, 12f, fg);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        t.setPadding(dp(c, 14), dp(c, 9), dp(c, 14), dp(c, 9));
        GradientDrawable g = roundStroke(c, PANEL2, 12, LINE, 1);
        t.setBackground(g);
        t.setClickable(true);
        t.setOnClickListener(l);
        rippleOver(t, g);
        return t;
    }

    /** Chip seleccionable (usado en segmentos y filtros). */
    public static TextView chip(Context c, String text, boolean selected) {
        TextView t = text(c, text, 11.5f, selected ? 0xFF04130F : TXT_SOFT);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        t.setPadding(dp(c, 12), dp(c, 8), dp(c, 12), dp(c, 8));
        GradientDrawable g = selected
                ? gradientStroke(c, ACCENT, ACCENT2, 11, ACCENT, 1)
                : roundStroke(c, PANEL2, 11, LINE, 1);
        t.setBackground(g);
        t.setClickable(true);
        rippleOver(t, g);
        return t;
    }

    public static LinearLayout.LayoutParams chipLp(Context c, boolean space) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (space) lp.leftMargin = dp(c, 6);
        return lp;
    }

    // ----- listas y filas -----

    public static LinearLayout row(Context c) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    public static LinearLayout column(Context c) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.VERTICAL);
        return r;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(LINE_SOFT);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 0.7f)));
        lp.topMargin = dp(c, 12);
        lp.bottomMargin = dp(c, 12);
        v.setLayoutParams(lp);
        return v;
    }

    public static View handle(Context c) {
        View v = new View(c);
        v.setBackground(round(c, 0xFF3A3A4A, 99));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(c, 38), dp(c, 4));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = dp(c, 4);
        lp.bottomMargin = dp(c, 6);
        v.setLayoutParams(lp);
        return v;
    }

    public static void tintSeekBar(SeekBar s, int color) {
        try {
            s.getProgressDrawable().setTint(color);
            s.getThumb().setTint(color);
        } catch (Exception ignored) {}
    }

    public static SeekBar seekBar(Context c, int max, int value,
                                  SeekBar.OnSeekBarChangeListener l) {
        SeekBar s = new SeekBar(c);
        s.setMax(max);
        s.setProgress(value);
        tintSeekBar(s, ACCENT);
        if (l != null) s.setOnSeekBarChangeListener(l);
        return s;
    }

    /** Fila etiqueta + valor. */
    public static LinearLayout valueRow(Context c, String name, TextView value) {
        LinearLayout r = row(c);
        r.addView(label(c, name), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.addView(value);
        return r;
    }

    // ----- hojas inferiores -----

    /**
     * Hoja inferior con esquinas redondeadas, tirador y fondo oscuro.
     * Devuelve el diálogo; el contenido se añade dentro de un scroll.
     */
    public static Dialog sheet(Activity a, View content) {
        return sheet(a, content, null);
    }

    /** Hoja inferior con una barra de acciones fija al pie. */
    public static Dialog sheet(Activity a, View content, View footer) {
        Dialog d = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        int nav = 0;
        try {
            int id = a.getResources().getIdentifier("navigation_bar_height", "dimen", "android");
            if (id > 0) nav = a.getResources().getDimensionPixelSize(id);
        } catch (Exception ignored) {}

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundTop(a, PANEL, 22));
        card.setPadding(dp(a, 16), 0, dp(a, 16), dp(a, 16) + nav);
        card.setElevation(dp(a, 20));
        card.addView(handle(a));

        ScrollView sc = new MaxScrollView(a,
                (int) (a.getResources().getDisplayMetrics().heightPixels * (footer == null ? 0.70f : 0.62f)));
        sc.setFillViewport(true);
        sc.setVerticalScrollBarEnabled(true);
        sc.setScrollbarFadingEnabled(false);
        sc.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        sc.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        card.addView(sc, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (footer != null) {
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            flp.topMargin = dp(a, 10);
            card.addView(footer, flp);
        }

        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(0x00000000);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.BOTTOM;
        root.addView(card, clp);
        root.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        card.setOnClickListener(null);
        card.setClickable(true);

        d.setContentView(root);
        d.setCanceledOnTouchOutside(true);

        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(0.62f);
            w.setWindowAnimations(R.style.SheetAnim);
        }
        return d;
    }

    /** ScrollView que nunca crece más de lo indicado (para hojas inferiores). */
    public static class MaxScrollView extends ScrollView {
        private final int maxHeight;

        public MaxScrollView(Context c, int maxHeight) {
            super(c);
            this.maxHeight = Math.max(1, maxHeight);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            super.onMeasure(widthSpec, heightSpec);
            int h = getMeasuredHeight();
            if (h > maxHeight) {
                super.onMeasure(widthSpec,
                        MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.EXACTLY));
            }
        }
    }

    /** Cabecera de hoja: título y botón de cerrar. */
    public static LinearLayout sheetHeader(Activity a, String title, final Dialog d) {
        return sheetHeader(a, title, d == null ? null : new Runnable() {
            @Override public void run() { d.dismiss(); }
        });
    }

    public static LinearLayout sheetHeader(Activity a, String title, final Runnable onClose) {
        LinearLayout r = row(a);
        r.setPadding(0, dp(a, 2), 0, dp(a, 10));
        TextView t = Ui.title(a, title, 16f);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (onClose != null) {
            FrameLayout close = iconButton(a, Icons.CLOSE, 17, MUTED, PANEL2, 11,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) { onClose.run(); }
                    });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(a, 32), dp(a, 32));
            lp.leftMargin = dp(a, 8);
            r.addView(close, lp);
        }
        return r;
    }

    /** Fila de menú con icono, título y subtítulo. */
    public static LinearLayout menuRow(Context c, String icon, String title,
                                       String subtitle, int tint, boolean danger,
                                       View.OnClickListener l) {
        LinearLayout r = row(c);
        r.setPadding(dp(c, 4), dp(c, 9), dp(c, 4), dp(c, 9));
        r.setClickable(true);
        r.setOnClickListener(l);
        ripple(r);

        FrameLayout box = new FrameLayout(c);
        box.setBackground(round(c, danger ? 0xFF2A111A : PANEL2, 11));
        box.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 34), dp(c, 34)));
        Icons.IconView iv = new Icons.IconView(c, icon, 17,
                danger ? DANGER : (tint == 0 ? TXT_SOFT : tint));
        box.addView(iv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        r.addView(box);

        LinearLayout col = column(c);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.leftMargin = dp(c, 11);
        TextView t = text(c, title, 13.5f, danger ? 0xFFFF8DA2 : TXT);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        col.addView(t);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView s = text(c, subtitle, 10.5f, MUTED);
            s.setPadding(0, dp(c, 2), 0, 0);
            col.addView(s);
        }
        r.addView(col, clp);

        Icons.IconView chev = new Icons.IconView(c, Icons.CHEVRON_RIGHT, 15,
                danger ? DANGER : DIM);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(dp(c, 16), dp(c, 16));
        vlp.leftMargin = dp(c, 6);
        r.addView(chev, vlp);
        return r;
    }

    /** Caja de texto con el estilo de la app. */
    public static android.widget.EditText field(Context c, String hint, String value,
                                                boolean multiline) {
        android.widget.EditText e = new android.widget.EditText(c);
        e.setTextColor(TXT);
        e.setHintTextColor(DIM);
        e.setTextSize(13.5f);
        e.setHint(hint);
        if (multiline) {
            e.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            e.setMinLines(2);
            e.setGravity(Gravity.TOP | Gravity.START);
        } else {
            e.setSingleLine(true);
        }
        if (value != null) e.setText(value);
        GradientDrawable g = roundStroke(c, BG2, 11, LINE, 1);
        e.setBackground(g);
        e.setPadding(dp(c, 11), dp(c, 9), dp(c, 11), dp(c, 9));
        return e;
    }

    public static LinearLayout.LayoutParams matchWrap(Context c) {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams wrapWrap(Context c) {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static void haptic(View v) {
        try {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY,
                    android.view.HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        } catch (Exception ignored) {}
    }
}
