package com.libra.mixer;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/**
 * Ventana de búsqueda de sonidos libres (Openverse / CC0).
 * Al pulsar "Añadir" devuelve el elemento elegido al listener.
 */
public final class SoundLibraryDialog {

    public interface Listener {
        void onPick(SoundLibrary.Item item);
    }

    private static final int C_PANEL = Ui.PANEL;
    private static final int C_PANEL2 = Ui.PANEL2;
    private static final int C_LINE = Ui.LINE;
    private static final int C_TXT = Ui.TXT;
    private static final int C_MUTED = Ui.MUTED;
    private static final int C_ACCENT = Ui.ACCENT;

    private static final String[] CHIPS = {
            "loop", "aplausos", "risa", "whoosh", "batería", "guitarra",
            "lluvia", "pájaros", "ambiente", "campana", "explosión", "pasos"
    };

    private SoundLibraryDialog() {}

    public static void show(final Activity act, final Listener listener) {
        final Ctrl c = new Ctrl(act, listener);
        c.build();
    }

    private static class Ctrl {
        final Activity act;
        final Listener listener;
        final Handler ui = new Handler(Looper.getMainLooper());

        AlertDialog dialog;
        EditText query;
        TextView status;
        LinearLayout results;
        Button more;

        int page = 1;
        String lastQuery = "";
        boolean busy = false;

        Ctrl(Activity a, Listener l) { this.act = a; this.listener = l; }

        int dp(int v) { return Utils.dp(act, v); }

        void build() {
            LinearLayout root = new LinearLayout(act);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setBackgroundColor(C_PANEL);
            root.setPadding(dp(14), dp(12), dp(14), dp(12));

            // Título
            LinearLayout head = new LinearLayout(act);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = new TextView(act);
            title.setText("Sonidos libres (CC0)");
            title.setTextColor(C_TXT);
            title.setTextSize(17);
            title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
            head.addView(title, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Button close = smallButton("✕", C_PANEL2, C_TXT);
            close.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { dialog.dismiss(); }
            });
            head.addView(close, wrap());
            root.addView(head, match());

            // Buscador
            LinearLayout searchRow = new LinearLayout(act);
            searchRow.setOrientation(LinearLayout.HORIZONTAL);
            searchRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams srLp = match();
            srLp.topMargin = dp(10);
            root.addView(searchRow, srLp);

            query = new EditText(act);
            query.setHint("Busca: loop, aplausos, risa…");
            query.setHintTextColor(C_MUTED);
            query.setTextColor(C_TXT);
            query.setTextSize(14);
            query.setSingleLine(true);
            query.setInputType(InputType.TYPE_CLASS_TEXT);
            GradientDrawable qbg = new GradientDrawable();
            qbg.setColor(0xFF0E1117);
            qbg.setCornerRadius(dp(10));
            qbg.setStroke(dp(1), C_LINE);
            query.setBackground(qbg);
            query.setPadding(dp(12), dp(8), dp(12), dp(8));
            query.setOnEditorActionListener(new TextView.OnEditorActionListener() {
                @Override public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent e) {
                    if (actionId == EditorInfo.IME_ACTION_SEARCH
                            || (e != null && e.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER)) {
                        search(false);
                        return true;
                    }
                    return false;
                }
            });
            searchRow.addView(query, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            Button go = smallButton("Buscar", C_ACCENT, 0xFF04222B);
            LinearLayout.LayoutParams goLp = wrap();
            goLp.leftMargin = dp(8);
            go.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { search(false); }
            });
            searchRow.addView(go, goLp);

            // Chips rápidos
            HorizontalScrollView hs = new HorizontalScrollView(act);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout chips = new LinearLayout(act);
            chips.setOrientation(LinearLayout.HORIZONTAL);
            for (final String chip : CHIPS) {
                Button b = smallButton(chip, C_PANEL2, C_TXT);
                LinearLayout.LayoutParams lp = wrap();
                lp.rightMargin = dp(6);
                b.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        query.setText(chip);
                        search(false);
                    }
                });
                chips.addView(b, lp);
            }
            hs.addView(chips);
            LinearLayout.LayoutParams hsLp = match();
            hsLp.topMargin = dp(8);
            root.addView(hs, hsLp);

            status = new TextView(act);
            status.setTextColor(C_MUTED);
            status.setTextSize(12);
            status.setPadding(dp(2), dp(8), dp(2), dp(4));
            status.setText("Escribe algo o toca una etiqueta. Sonidos con licencia CC0 (uso libre).");
            root.addView(status, match());

            // Resultados
            ScrollView sc = new ScrollView(act);
            results = new LinearLayout(act);
            results.setOrientation(LinearLayout.VERTICAL);
            sc.addView(results);
            root.addView(sc, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

            more = smallButton("Cargar más resultados", C_PANEL2, C_TXT);
            more.setVisibility(View.GONE);
            more.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { search(true); }
            });
            LinearLayout.LayoutParams moreLp = match();
            moreLp.topMargin = dp(8);
            root.addView(more, moreLp);

            dialog = new AlertDialog.Builder(act)
                    .setView(root)
                    .setCancelable(true)
                    .create();
            dialog.setOnShowListener(new android.content.DialogInterface.OnShowListener() {
                @Override public void onShow(android.content.DialogInterface d) {
                    Window w = dialog.getWindow();
                    if (w != null) {
                        DisplayMetrics m = act.getResources().getDisplayMetrics();
                        w.setLayout((int) (m.widthPixels * 0.96), (int) (m.heightPixels * 0.86));
                    }
                }
            });
            dialog.show();
            search(false);
        }

        void search(final boolean append) {
            if (busy) return;
            final String q = query.getText().toString().trim();
            if (q.isEmpty()) {
                status.setText("Escribe algo o toca una etiqueta.");
                return;
            }
            busy = true;
            if (!append) {
                page = 1;
                results.removeAllViews();
                lastQuery = q;
            } else {
                page++;
            }
            status.setText("Buscando \"" + q + "\"…");
            more.setEnabled(false);
            final int reqPage = page;
            new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        final List<SoundLibrary.Item> items =
                                SoundLibrary.search(q, reqPage, 20);
                        ui.post(new Runnable() {
                            @Override public void run() {
                                busy = false;
                                more.setEnabled(true);
                                for (SoundLibrary.Item it : items) addRow(it);
                                if (items.isEmpty() && !append) {
                                    status.setText("Sin resultados para \"" + q + "\".");
                                } else {
                                    status.setText(SoundLibrary.lastResultCount
                                            + " resultados · mostrando página " + reqPage
                                            + " de " + Math.max(1, SoundLibrary.lastPageCount));
                                }
                                more.setVisibility(reqPage < SoundLibrary.lastPageCount
                                        ? View.VISIBLE : View.GONE);
                            }
                        });
                    } catch (final Exception e) {
                        ui.post(new Runnable() {
                            @Override public void run() {
                                busy = false;
                                more.setEnabled(true);
                                status.setText("Error de red: " + e.getMessage());
                            }
                        });
                    }
                }
            }, "sound-search").start();
        }

        void addRow(final SoundLibrary.Item it) {
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(C_PANEL2);
            bg.setCornerRadius(dp(12));
            bg.setStroke(dp(1), C_LINE);
            row.setBackground(bg);
            row.setPadding(dp(12), dp(10), dp(10), dp(10));
            LinearLayout.LayoutParams rowLp = match();
            rowLp.bottomMargin = dp(8);
            row.setLayoutParams(rowLp);

            LinearLayout col = new LinearLayout(act);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView title = new TextView(act);
            title.setText(it.title);
            title.setTextColor(C_TXT);
            title.setTextSize(14);
            title.setMaxLines(2);
            col.addView(title);
            TextView sub = new TextView(act);
            sub.setText(it.subtitle());
            sub.setTextColor(C_MUTED);
            sub.setTextSize(12);
            col.addView(sub);
            TextView lic = new TextView(act);
            lic.setText("CC0 · dominio público · uso libre");
            lic.setTextColor(C_ACCENT);
            lic.setTextSize(11);
            col.addView(lic);
            row.addView(col, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            Button add = smallButton("＋ Añadir", C_ACCENT, 0xFF04222B);
            add.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (listener != null) listener.onPick(it);
                    dialog.dismiss();
                }
            });
            LinearLayout.LayoutParams addLp = wrap();
            addLp.leftMargin = dp(8);
            row.addView(add, addLp);

            results.addView(row);
        }

        Button smallButton(String text, int bg, int fg) {
            Button b = new Button(act);
            b.setText(text);
            b.setAllCaps(false);
            b.setTextColor(fg);
            b.setTextSize(13);
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setMinimumHeight(0);
            b.setPadding(dp(12), dp(7), dp(12), dp(7));
            GradientDrawable g = new GradientDrawable();
            g.setColor(bg);
            g.setCornerRadius(dp(10));
            if (bg == C_PANEL2) g.setStroke(dp(1), C_LINE);
            b.setBackground(g);
            b.setStateListAnimator(null);
            return b;
        }

        LinearLayout.LayoutParams match() {
            return new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        LinearLayout.LayoutParams wrap() {
            return new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }
}
