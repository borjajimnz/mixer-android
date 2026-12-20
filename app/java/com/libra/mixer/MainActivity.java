package com.libra.mixer;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.StrictMode;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.SurfaceView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int REQ_PICK = 2001;
    private static final int REQ_MIC = 2002;

    private static final int C_BG = Ui.BG;
    private static final int C_BG2 = Ui.BG2;
    private static final int C_PANEL = Ui.PANEL;
    private static final int C_PANEL2 = Ui.PANEL2;
    private static final int C_LINE = Ui.LINE;
    private static final int C_TXT = Ui.TXT;
    private static final int C_TXT_SOFT = Ui.TXT_SOFT;
    private static final int C_MUTED = Ui.MUTED;
    private static final int C_DIM = Ui.DIM;
    private static final int C_ACCENT = Ui.ACCENT;
    private static final int C_ACCENT2 = Ui.ACCENT2;
    private static final int C_VIOLET = Ui.VIOLET;
    private static final int C_DANGER = Ui.DANGER;
    private static final int C_REC = Ui.DANGER;

    private static final int[] PALETTE = {
            0xFF00E5C0, 0xFFFF5C93, 0xFFFFC857, 0xFF34D399,
            0xFF8B6BFF, 0xFFFF8A4C, 0xFF3FA9FF, 0xFFFF6B6B
    };
    private static final int[] TEXT_COLORS = {
            0xFFFFFFFF, 0xFFFFE082, 0xFF00E5C0, 0xFFFF5C93,
            0xFF8B6BFF, 0xFF3FA9FF, 0xFFFF8A4C, 0xFF111827
    };

    private final List<Track> tracks = new ArrayList<>();
    private Mixer mixer;
    private int colorIdx = 0;

    private TimelineView timeline;
    private TextView timeText, timelineTime, projectSub, trackSelName, videoCaption;
    private TextView rangeText;
    private View emptyView, actionBar, snapBtn, placeholderView, rangeBar;
    private double rangeStart = -1;
    private double rangeEnd = -1;
    private FrameLayout playBtn, loopBtn, fsBtn;
    private Icons.IconView playIcon, loopIcon, fsIcon, snapIcon;

    private LinearLayout rootLayout;
    private FrameLayout videoPanel, previewStage;
    private SurfaceView videoSurface;
    private ImageFxView imagePreview;
    private View fadeOverlay;
    private boolean previewFullscreen;
    private int[] fsPrevVisibility;
    private LinearLayout.LayoutParams previewLpNormal;
    private TextOverlayView overlay;
    private PreviewEditView previewEdit;
    private GuideOverlayView guideView;
    /** Objeto que se está moviendo/redimensionando con el dedo en la vista previa. */
    private Track editImage;
    private TextItem editText;
    private float editStartX, editStartY, editStartScale;
    private float editDownNx, editDownNy;
    /** Si el gesto movió algo (para distinguir un toque de un arrastre). */
    private boolean editMoved;
    private Track videoShown;
    private final List<TextItem> texts = new ArrayList<>();
    private VideoPreview preview;
    private boolean loopPlayback = false;
    private boolean dirty = false;
    private int playToken = 0;

    private AlertDialog busyDialog;
    private ProgressBar busyBar;
    private TextView busyText;

    private Recorder recorder;
    private Dialog recDialog;
    private LevelView levelView;
    private TextView recTimer;
    private TextView recToggle;
    private TextView recStatus;
    private double recStartSec = 0;
    /** Elección de la hoja de grabación: 0 = escuchar la mezcla, 1 = solo micro. */
    private final int[] recMonitorChoice = {1};
    /** true si al empezar a grabar se puso en marcha la reproducción. */
    private boolean recMonitorPlaying = false;
    private LinearLayout recMonitorRow;
    private boolean wantRecordAfterPermission = false;

    private String lastProjectName = "Proyecto";
    private final History history = new History();
    private View undoBtn, redoBtn;
    private boolean restoring = false;
    private final android.os.Handler uiHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable nameCommit = new Runnable() {
        @Override public void run() { commitHistory(); }
    };

    private Uri lastExportUri;
    private String lastExportPath;
    private String lastExportMime = "audio/wav";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT < 29) {
            // Permite compartir ficheros por file:// en versiones antiguas
            StrictMode.setVmPolicy(new StrictMode.VmPolicy.Builder().build());
        }
        mixer = new Mixer(this, tracks);
        mixer.setListener(new Mixer.Listener() {
            @Override public void onPosition(final double seconds, final boolean finished) {
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        timeline.setPlayhead(seconds);
                        if (overlay != null) overlay.setTime(seconds);
                        updateTime(seconds);
                        if (!finished && rangeActive() && mixer.isPlaying()
                                && seconds >= rangeEnd - 0.015) {
                            stopAtRangeEnd();
                            return;
                        }
                        if (seconds < 0.001 || videoAt(seconds) != videoShown) refreshVideoPanel();
                        if (finished) {
                            if (loopPlayback && mixer.totalDuration() > 0.15) {
                                final int token = playToken;
                                final double restart = rangeActive() ? rangeStart : 0;
                                uiHandler.postDelayed(new Runnable() {
                                    @Override public void run() {
                                        if (!loopPlayback || token != playToken) return;
                                        startPlayback(restart);
                                    }
                                }, 120);
                            } else {
                                setPlayingUi(false);
                                refreshVideoPanel();
                            }
                        }
                    }
                });
            }
        });

        buildUi();
        requestPermissionsIfNeeded();
        history.reset(tracks, texts, -1, 0);
        updateUndoButtons();
        handleIntent(getIntent());
    }

    // ================= UI =================

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        rootLayout = root;
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(C_BG);

        root.addView(buildTopBar(), lpMatchWrap());
        root.addView(buildVideoPanel(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, previewHeight()));
        root.addView(buildTimelineHeader(), lpMatchWrap());
        rangeBar = buildRangeBar();
        rangeBar.setVisibility(View.GONE);
        root.addView(rangeBar, lpMatchWrap());

        FrameLayout timelineWrap = new FrameLayout(this);
        timeline = new TimelineView(this);
        timeline.setTracks(tracks);
        timeline.setTexts(texts);
        timeline.setListener(new TimelineView.Listener() {
            @Override public void onSelect(int index) { showInspector(index); }
            @Override public void onSeek(double seconds) {
                if (mixer.isPlaying()) { playToken++; mixer.pause(); setPlayingUi(false); }
                mixer.setPlayhead(seconds);
                updateTime(seconds);
                preview.showAt(seconds);
                if (overlay != null) overlay.setTime(seconds);
                if (videoAt(seconds) != videoShown) refreshVideoPanel();
            }
            @Override public void onEdit() {
                updateTime(timeline.getPlayhead());
                preview.showAt(timeline.getPlayhead());
                if (overlay != null) {
                    overlay.setTime(timeline.getPlayhead());
                    overlay.invalidate();
                }
                if (videoAt(timeline.getPlayhead()) != videoShown) refreshVideoPanel();
            }
            @Override public void onOrder() {
                preview.setTracks(tracks);
                if (timeline.getSelected() >= 0) showInspector(timeline.getSelected());
                refreshVideoPanel();
            }
            @Override public void onCommit() { commitHistory(); }
            @Override public void onTextSelect(int index) {
                if (index >= 0 && index < texts.size()) showTextDialog(texts.get(index));
            }
            @Override public void onLongSelect(int index) {
                showInspector(index);
                openTrackSheet(index);
            }
            @Override public void onRangeChanged(double start, double end) {
                rangeStart = start;
                rangeEnd = end;
                updateRangeUi();
                dirty = true;
                refreshProjectSub();
            }
        });
        timelineWrap.addView(timeline, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        emptyView = buildEmptyState();
        timelineWrap.addView(emptyView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        root.addView(timelineWrap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        actionBar = buildActionBar();
        actionBar.setVisibility(View.GONE);
        root.addView(actionBar, lpMatchWrap());

        root.addView(buildDock(), lpMatchWrap());

        // Android 15 (target 35) dibuja a pantalla completa: respetamos las barras del sistema.
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int top = insets.getSystemWindowInsetTop();
                int bottom = insets.getSystemWindowInsetBottom();
                v.setPadding(v.getPaddingLeft(), top, v.getPaddingRight(), bottom);
                return insets;
            }
        });

        setContentView(root);
        refreshEmpty();
        refreshProjectSub();
        updateRangeUi();
        updateTime();
        videoPanel.post(new Runnable() {
            @Override public void run() { refreshVideoPanel(); }
        });
    }

    /** Estado vacío: tarjeta compacta con accesos directos. */
    private View buildEmptyState() {
        android.widget.ScrollView sc = new android.widget.ScrollView(this);
        sc.setFillViewport(true);
        sc.setBackgroundColor(C_BG2);
        sc.setVerticalScrollBarEnabled(false);

        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        wrap.setPadding(dp(18), dp(12), dp(18), dp(18));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.roundStroke(this, C_PANEL, 20, C_LINE, 1));
        card.setPadding(dp(18), dp(18), dp(18), dp(18));

        FrameLayout icon = new FrameLayout(this);
        icon.setBackground(Ui.gradient(this, C_ACCENT, C_ACCENT2, 15));
        Icons.IconView iv = new Icons.IconView(this, Icons.WAVE, 24, 0xFF04130F);
        icon.addView(iv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(48), dp(48));
        ilp.bottomMargin = dp(12);
        card.addView(icon, ilp);

        TextView h = Ui.title(this, "Crea tu primera mezcla", 18f);
        card.addView(h);

        TextView p = Ui.text(this, "Importa audios de WhatsApp, música, vídeos o fotos "
                + "(PNG, JPEG, SVG…), añade sonidos libres o graba con el micrófono. "
                + "Todo se edita en la línea de tiempo con precisión de estudio.",
                12f, C_MUTED);
        p.setLineSpacing(dp(2), 1f);
        p.setPadding(0, dp(6), 0, dp(14));
        card.addView(p);

        LinearLayout primary = Ui.primaryButton(this, Icons.IMPORT, "Importar medios",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { pickMedia(); }
                });
        card.addView(primary, lpMatchWrap());

        LinearLayout row = Ui.row(this);
        LinearLayout.LayoutParams rlp = lpMatchWrap();
        rlp.topMargin = dp(10);
        TextView sounds = Ui.softButton(this, "♪  Sonidos libres", C_TXT,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showSoundLibrary(); }
                });
        TextView rec = Ui.softButton(this, "●  Grabar", 0xFFFF93A8,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { openRecorder(); }
                });
        row.addView(sounds, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp2.leftMargin = dp(8);
        row.addView(rec, lp2);
        card.addView(row, rlp);

        wrap.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        sc.addView(wrap, new android.widget.ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return sc;
    }

    private LinearLayout buildTimelineHeader() {
        LinearLayout bar = Ui.row(this);
        bar.setPadding(dp(12), dp(4), dp(12), dp(4));

        TextView t = Ui.text(this, "Línea de tiempo", 12f, C_TXT_SOFT);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        bar.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        timelineTime = Ui.text(this, "0:00.0", 11f, C_TXT);
        timelineTime.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        timelineTime.setPadding(dp(9), dp(5), dp(9), dp(5));
        timelineTime.setBackground(Ui.round(this, C_PANEL2, 9));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.rightMargin = dp(6);
        bar.addView(timelineTime, tlp);

        bar.addView(Ui.iconButton(this, Icons.RANGE, 15, C_TXT_SOFT, C_PANEL2, 9,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Ui.haptic(v);
                        showRangeSheet();
                    }
                }), smallBtnLp());

        snapBtn = Ui.iconButton(this, Icons.MAGNET, 15, C_ACCENT, C_PANEL2, 9,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Ui.haptic(v);
                        timeline.setSnapEnabled(!timeline.isSnapEnabled());
                        refreshSnapBtn();
                        toast(timeline.isSnapEnabled() ? "Imán activado" : "Imán desactivado");
                    }
                });
        snapIcon = (Icons.IconView) ((FrameLayout) snapBtn).getChildAt(0);
        bar.addView(snapBtn, smallBtnLp());

        bar.addView(Ui.iconButton(this, Icons.ZOOM_OUT, 15, C_TXT_SOFT, C_PANEL2, 9,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Ui.haptic(v); timeline.zoomStep(1 / 1.35f);
                    }
                }), smallBtnLp());
        bar.addView(Ui.iconButton(this, Icons.ZOOM_IN, 15, C_TXT_SOFT, C_PANEL2, 9,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Ui.haptic(v); timeline.zoomStep(1.35f);
                    }
                }), smallBtnLp());
        bar.addView(Ui.iconButton(this, Icons.FIT, 15, C_TXT_SOFT, C_PANEL2, 9,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Ui.haptic(v); timeline.fitToContent();
                    }
                }), smallBtnLp());

        refreshSnapBtn();
        return bar;
    }

    private LinearLayout.LayoutParams smallBtnLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(29), dp(29));
        lp.leftMargin = dp(5);
        return lp;
    }

    private void refreshSnapBtn() {
        if (snapIcon == null) return;
        boolean on = timeline != null && timeline.isSnapEnabled();
        snapIcon.setTint(on ? C_ACCENT : C_DIM);
        snapBtn.setBackground(Ui.round(this, on ? 0xFF14342F : C_PANEL2, 9));
    }

    // ================= rango de exportación (marcas A/B) =================

    private boolean rangeActive() {
        return rangeStart >= 0 && rangeEnd > rangeStart + 0.05;
    }

    private String rangeLabel() {
        if (!rangeActive()) return "Sin rango · se exporta todo el proyecto";
        return "A  " + Utils.time(rangeStart) + "   ·   B  " + Utils.time(rangeEnd)
                + "   ·   " + Utils.time(rangeEnd - rangeStart);
    }

    private View buildRangeBar() {
        LinearLayout bar = Ui.row(this);
        bar.setPadding(dp(11), dp(4), dp(8), dp(4));
        GradientDrawable bg = Ui.round(this, 0xFF0E2A25, 10);
        bg.setStroke(dp(0.8f), 0xFF1D5A50);
        bar.setBackground(bg);
        bar.setClickable(true);
        bar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showRangeSheet(); }
        });

        Icons.IconView iv = new Icons.IconView(this, Icons.RANGE, 13, C_ACCENT);
        bar.addView(iv, new LinearLayout.LayoutParams(dp(15), dp(15)));

        rangeText = Ui.text(this, "", 10.5f, C_ACCENT);
        rangeText.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(7);
        bar.addView(rangeText, tlp);

        bar.addView(Ui.iconButton(this, Icons.CLOSE, 12, C_ACCENT, 0, 8,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        applyRange(-1, -1, true);
                        toast("Rango desactivado");
                    }
                }), new LinearLayout.LayoutParams(dp(23), dp(23)));
        return bar;
    }

    private void updateRangeUi() {
        if (rangeBar == null) return;
        if (rangeActive()) {
            rangeText.setText(rangeLabel());
            rangeBar.setVisibility(View.VISIBLE);
        } else {
            rangeBar.setVisibility(View.GONE);
        }
    }

    private void syncRangeFromTimeline() {
        if (timeline == null) return;
        double a = timeline.getRangeStart();
        double b = timeline.getRangeEnd();
        if (a != rangeStart || b != rangeEnd) {
            rangeStart = a;
            rangeEnd = b;
            updateRangeUi();
        }
    }

    private void applyRange(double start, double end, boolean markDirty) {
        double total = mixer == null ? 0 : mixer.totalDuration();
        if (total <= 0.05 || end <= start + 0.05) {
            rangeStart = -1;
            rangeEnd = -1;
        } else {
            rangeStart = Math.max(0, Math.min(start, total - 0.05));
            rangeEnd = Math.min(total, Math.max(end, rangeStart + 0.05));
            if (rangeEnd <= rangeStart + 0.05) {
                rangeStart = -1;
                rangeEnd = -1;
            }
        }
        if (timeline != null) timeline.setRange(rangeStart, rangeEnd);
        updateRangeUi();
        if (markDirty) {
            dirty = true;
            refreshProjectSub();
        }
    }

    private void showRangeSheet() {
        if (tracks.isEmpty()) { toast("Añade alguna pista primero"); return; }
        final Dialog[] holder = new Dialog[1];
        final LinearLayout content = Ui.column(this);
        content.addView(Ui.sheetHeader(this, "Rango del resultado",
                new Runnable() {
                    @Override public void run() {
                        if (holder[0] != null) holder[0].dismiss();
                    }
                }));

        TextView hint = Ui.text(this, "Marca dónde empieza y termina el vídeo o el audio "
                + "exportado. Después puedes arrastrar las marcas A y B desde la regla "
                + "de la línea de tiempo.", 11f, C_MUTED);
        hint.setLineSpacing(dp(2), 1f);
        content.addView(hint, lpMatchWrap());

        final TextView summary = Ui.text(this, rangeLabel(), 13f, C_ACCENT);
        summary.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        summary.setPadding(dp(12), dp(10), dp(12), dp(10));
        summary.setBackground(Ui.roundStroke(this, C_BG2, 12, 0xFF1D5A50, 1));
        LinearLayout.LayoutParams slp = lpMatchWrap();
        slp.topMargin = dp(12);
        content.addView(summary, slp);

        Runnable refresh = new Runnable() {
            @Override public void run() { summary.setText(rangeLabel()); }
        };

        TextView aHere = Ui.softButton(this, "A en el cursor", C_TXT_SOFT,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        double s = timeline.getPlayhead();
                        double e = rangeEnd;
                        if (e <= s + 0.05) e = Math.min(mixer.totalDuration(), s + 5);
                        if (e <= s + 0.05) e = mixer.totalDuration();
                        applyRange(s, e, true);
                        refresh.run();
                    }
                });
        TextView bHere = Ui.softButton(this, "B en el cursor", C_TXT_SOFT,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        double e = timeline.getPlayhead();
                        double s = rangeStart;
                        if (s < 0 || s >= e - 0.05) s = Math.max(0, e - 5);
                        applyRange(s, e, true);
                        refresh.run();
                    }
                });
        LinearLayout row1 = Ui.row(this);
        LinearLayout.LayoutParams rlp = lpMatchWrap();
        rlp.topMargin = dp(10);
        row1.addView(aHere, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        blp.leftMargin = dp(8);
        row1.addView(bHere, blp);
        content.addView(row1, rlp);

        TextView aZero = Ui.softButton(this, "A = 0:00", C_TXT_SOFT,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        applyRange(0, rangeActive() ? rangeEnd : mixer.totalDuration(), true);
                        refresh.run();
                    }
                });
        TextView bEnd = Ui.softButton(this, "B = final", C_TXT_SOFT,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        applyRange(rangeStart < 0 ? 0 : rangeStart, mixer.totalDuration(), true);
                        refresh.run();
                    }
                });
        LinearLayout row2 = Ui.row(this);
        LinearLayout.LayoutParams r2lp = lpMatchWrap();
        r2lp.topMargin = dp(8);
        row2.addView(aZero, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams b2lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b2lp.leftMargin = dp(8);
        row2.addView(bEnd, b2lp);
        content.addView(row2, r2lp);

        TextView full = Ui.softButton(this, "Todo el proyecto", C_TXT_SOFT,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        applyRange(0, mixer.totalDuration(), true);
                        refresh.run();
                    }
                });
        LinearLayout.LayoutParams flp = lpMatchWrap();
        flp.topMargin = dp(8);
        content.addView(full, flp);

        TextView clear = Ui.softButton(this, "Quitar rango", 0xFFFF8DA2,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        applyRange(-1, -1, true);
                        refresh.run();
                        toast("Rango desactivado");
                    }
                });
        clear.setBackground(Ui.roundStroke(this, 0xFF2A111A, 12, 0xFF4A2030, 1));
        LinearLayout.LayoutParams clp = lpMatchWrap();
        clp.topMargin = dp(8);
        content.addView(clear, clp);

        final Dialog d = Ui.sheet(this, content);
        holder[0] = d;
        d.show();
    }

    /** Barra contextual que aparece al seleccionar una pista. */
    private View buildActionBar() {
        LinearLayout bar = Ui.row(this);
        bar.setBackgroundColor(C_PANEL);
        bar.setPadding(dp(12), dp(3), dp(8), dp(3));

        View dot = new View(this);
        dot.setBackground(Ui.round(this, C_ACCENT, 99));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(8), dp(8));
        dlp.rightMargin = dp(8);
        bar.addView(dot, dlp);

        trackSelName = Ui.text(this, "Pista", 12f, C_TXT);
        trackSelName.setSingleLine(true);
        trackSelName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        trackSelName.setTag(dot);
        bar.addView(trackSelName, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        bar.addView(Ui.iconButton(this, Icons.SETTINGS, 15, C_ACCENT, 0, 9,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { openSelectedSheet(); }
                }), smallBtnLp());
        bar.addView(Ui.iconButton(this, Icons.SPLIT, 15, C_TXT_SOFT, 0, 9,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { splitSelectedAtPlayhead(); }
                }), smallBtnLp());
        bar.addView(Ui.iconButton(this, Icons.COPY, 15, C_TXT_SOFT, 0, 9,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { duplicateSelected(); }
                }), smallBtnLp());
        bar.addView(Ui.iconButton(this, Icons.TRASH, 15, 0xFFFF8DA2, 0, 9,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { deleteSelected(); }
                }), smallBtnLp());
        bar.addView(Ui.iconButton(this, Icons.CLOSE, 15, C_MUTED, 0, 9,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showInspector(-1); }
                }), smallBtnLp());
        return bar;
    }

    /** Barra inferior de herramientas, al estilo de los editores móviles. */
    private View buildDock() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setBackgroundColor(C_PANEL);

        View line = new View(this);
        line.setBackgroundColor(C_LINE);
        wrap.addView(line, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.7f))));

        LinearLayout bar = Ui.row(this);
        bar.setPadding(dp(4), dp(5), dp(4), dp(5));

        bar.addView(dockItem(Icons.IMPORT, "Medios", C_ACCENT, new View.OnClickListener() {
            @Override public void onClick(View v) { pickMedia(); }
        }), weight());
        bar.addView(dockItem(Icons.MUSIC, "Sonidos", C_TXT_SOFT, new View.OnClickListener() {
            @Override public void onClick(View v) { showSoundLibrary(); }
        }), weight());
        bar.addView(dockItem(Icons.TEXT, "Texto", C_TXT_SOFT, new View.OnClickListener() {
            @Override public void onClick(View v) { showTextDialog(null); }
        }), weight());
        bar.addView(dockItem(Icons.RECORD, "Grabar", 0xFFFF8DA2, new View.OnClickListener() {
            @Override public void onClick(View v) { openRecorder(); }
        }), weight());
        bar.addView(dockItem(Icons.GRID, "Más", C_TXT_SOFT, new View.OnClickListener() {
            @Override public void onClick(View v) { showOverflow(v); }
        }), weight());

        wrap.addView(bar, lpMatchWrap());
        return wrap;
    }

    private LinearLayout dockItem(String icon, String label, int tint,
                                  View.OnClickListener l) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setPadding(0, dp(4), 0, dp(2));
        item.setClickable(true);
        item.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v);
                l.onClick(v);
            }
        });
        Ui.ripple(item);

        FrameLayout iconBox = new FrameLayout(this);
        Icons.IconView iv = new Icons.IconView(this, icon, 20, tint);
        iconBox.addView(iv, new FrameLayout.LayoutParams(dp(21), dp(21),
                Gravity.CENTER));
        item.addView(iconBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(23)));
        TextView t = Ui.text(this, label, 10f, tint == C_ACCENT ? C_ACCENT : C_MUTED);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(2), 0, 0);
        item.addView(t, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return item;
    }


    private LinearLayout buildTopBar() {
        LinearLayout bar = Ui.row(this);
        bar.setBackgroundColor(C_BG);
        bar.setPadding(dp(10), dp(7), dp(8), dp(7));

        FrameLayout brand = new FrameLayout(this);
        brand.setBackground(Ui.gradient(this, C_ACCENT, C_ACCENT2, 11));
        Icons.IconView brandIcon = new Icons.IconView(this, Icons.WAVE, 20, 0xFF04130F);
        brand.addView(brandIcon, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(33), dp(33));
        blp.rightMargin = dp(9);
        bar.addView(brand, blp);

        LinearLayout titles = Ui.column(this);
        TextView name = Ui.title(this, "Mezclador", 14.5f);
        titles.addView(name);
        projectSub = Ui.text(this, "Proyecto · 0 pistas", 9.5f, C_MUTED);
        projectSub.setSingleLine(true);
        projectSub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        projectSub.setPadding(0, dp(1), 0, 0);
        titles.addView(projectSub);
        bar.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        undoBtn = Ui.iconButton(this, Icons.UNDO, 16, C_TXT_SOFT, 0, 9,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { undo(); }
                });
        redoBtn = Ui.iconButton(this, Icons.REDO, 16, C_TXT_SOFT, 0, 9,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { redo(); }
                });
        bar.addView(undoBtn, new LinearLayout.LayoutParams(dp(29), dp(29)));
        bar.addView(redoBtn, new LinearLayout.LayoutParams(dp(29), dp(29)));

        LinearLayout exp = Ui.primaryButton(this, Icons.EXPORT, "Exportar",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showExportOptions(); }
                });
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(33));
        elp.leftMargin = dp(4);
        bar.addView(exp, elp);

        FrameLayout more = Ui.iconButton(this, Icons.MORE, 17, C_TXT_SOFT, 0, 9,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showOverflow(v); }
                });
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(dp(28), dp(28));
        mlp.leftMargin = dp(1);
        bar.addView(more, mlp);
        return bar;
    }

    private int previewHeight() {
        int h = getResources().getDisplayMetrics().heightPixels;
        int v = Math.round(h * 0.315f);
        return Math.max(dp(168), Math.min(dp(248), v));
    }

    /** Panel con la previsualización del vídeo y los controles de reproducción. */
    private View buildVideoPanel() {
        videoPanel = new FrameLayout(this);
        videoPanel.setBackgroundColor(C_BG);
        videoPanel.setPadding(dp(10), dp(3), dp(10), dp(6));
        videoPanel.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, previewHeight()));

        previewStage = new FrameLayout(this);
        previewStage.setBackground(Ui.gradientStroke(this, 0xFF05050A, 0xFF0C0C14,
                16, C_LINE, 1));
        videoPanel.addView(previewStage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        videoSurface = new SurfaceView(this);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(dp(200), dp(112));
        slp.gravity = Gravity.CENTER;
        previewStage.addView(videoSurface, slp);

        // Capa para fotos (se le aplican los efectos de entrada/salida).
        imagePreview = new ImageFxView(this);
        imagePreview.setVisibility(View.GONE);
        FrameLayout.LayoutParams ilp2 = new FrameLayout.LayoutParams(dp(200), dp(112));
        ilp2.gravity = Gravity.CENTER;
        previewStage.addView(imagePreview, ilp2);

        // Capa negra para el fundido del vídeo (el Surface no siempre admite alfa).
        fadeOverlay = new View(this);
        fadeOverlay.setBackgroundColor(Color.BLACK);
        fadeOverlay.setVisibility(View.GONE);
        FrameLayout.LayoutParams folp = new FrameLayout.LayoutParams(dp(200), dp(112));
        folp.gravity = Gravity.CENTER;
        previewStage.addView(fadeOverlay, folp);

        overlay = new TextOverlayView(this);
        FrameLayout.LayoutParams olp = new FrameLayout.LayoutParams(dp(200), dp(112));
        olp.gravity = Gravity.CENTER;
        previewStage.addView(overlay, olp);

        // Capa táctil para colocar la foto o el texto (arrastrar/pellizcar).
        previewEdit = new PreviewEditView(this);
        FrameLayout.LayoutParams pelp = new FrameLayout.LayoutParams(dp(200), dp(112));
        pelp.gravity = Gravity.CENTER;
        previewStage.addView(previewEdit, pelp);
        guideView = new GuideOverlayView(this);
        FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams(dp(200), dp(112));
        glp.gravity = Gravity.CENTER;
        previewStage.addView(guideView, glp);
        previewEdit.setListener(new PreviewEditView.Listener() {
            @Override public boolean onEditDown(float nx, float ny) {
                return beginPreviewEdit(nx, ny);
            }
            @Override public void onEditMove(float nx, float ny) {
                movePreviewEdit(nx, ny);
            }
            @Override public void onEditScale(float factor, float nx, float ny) {
                scalePreviewEdit(factor, nx, ny);
            }
            @Override public void onEditUp() {
                endPreviewEdit();
            }
        });

        // Marcador de posición (audio solo / sin vídeo)
        LinearLayout ph = new LinearLayout(this);
        ph.setOrientation(LinearLayout.VERTICAL);
        ph.setGravity(Gravity.CENTER);
        FrameLayout iconBox = new FrameLayout(this);
        iconBox.setBackground(Ui.round(this, 0xFF161622, 15));
        Icons.IconView phIcon = new Icons.IconView(this, Icons.VIDEO, 24, C_MUTED);
        iconBox.addView(phIcon, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ph.addView(iconBox, new LinearLayout.LayoutParams(dp(50), dp(50)));
        TextView phTitle = Ui.text(this, "Sin vista previa", 12.5f, C_TXT_SOFT);
        phTitle.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        phTitle.setPadding(0, dp(9), 0, 0);
        ph.addView(phTitle);
        TextView phSub = Ui.text(this, "Añade un vídeo o una foto para verlos aquí",
                10.5f, C_MUTED);
        phSub.setPadding(0, dp(2), 0, 0);
        ph.addView(phSub);
        placeholderView = ph;
        FrameLayout.LayoutParams phlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        phlp.gravity = Gravity.CENTER;
        previewStage.addView(ph, phlp);

        // degradado inferior para que los controles se lean siempre
        View scrim = new View(this);
        android.graphics.drawable.GradientDrawable sg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0xCC05050A, 0x0005050A});
        sg.setCornerRadii(new float[]{0, 0, 0, 0, dp(16), dp(16), dp(16), dp(16)});
        scrim.setBackground(sg);
        FrameLayout.LayoutParams sclp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(62));
        sclp.gravity = Gravity.BOTTOM;
        previewStage.addView(scrim, sclp);

        // fila de controles inferior
        LinearLayout controls = Ui.row(this);
        controls.setPadding(dp(10), 0, dp(10), dp(8));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.BOTTOM;
        previewStage.addView(controls, clp);

        playBtn = Ui.circleButton(this, Icons.PLAY, 38, 17, 0xFF04130F,
                C_ACCENT, new View.OnClickListener() {
                    @Override public void onClick(View v) { togglePlay(); }
                });
        playBtn.setBackground(Ui.gradient(this, C_ACCENT, C_ACCENT2, 99));
        playIcon = (Icons.IconView) playBtn.getChildAt(0);
        controls.addView(playBtn);

        timeText = Ui.text(this, "0:00.0 / 0:00.0", 11f, 0xFFFFFFFF);
        timeText.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        timeText.setShadowLayer(dp(3), 0, dp(1), 0xCC000000);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = dp(10);
        controls.addView(timeText, tlp);

        View spacer = new View(this);
        controls.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        loopBtn = Ui.iconButton(this, Icons.LOOP, 15, C_MUTED, 0x66000000, 9,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Ui.haptic(v);
                        loopPlayback = !loopPlayback;
                        refreshLoopBtn();
                        toast(loopPlayback ? "Repetición activada" : "Repetición desactivada");
                    }
                });
        loopIcon = (Icons.IconView) loopBtn.getChildAt(0);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(29), dp(29));
        llp.rightMargin = dp(4);
        controls.addView(loopBtn, llp);

        fsBtn = Ui.iconButton(this, Icons.FULLSCREEN, 15, 0xFFFFFFFF, 0x66000000, 9,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { togglePreviewFullscreen(); }
                });
        fsIcon = (Icons.IconView) fsBtn.getChildAt(0);
        controls.addView(fsBtn, new LinearLayout.LayoutParams(dp(29), dp(29)));

        // cabecera flotante: etiqueta + nombre del vídeo
        LinearLayout flags = Ui.column(this);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.gravity = Gravity.TOP | Gravity.START;
        flp.topMargin = dp(9);
        flp.leftMargin = dp(10);
        flp.rightMargin = dp(10);
        previewStage.addView(flags, flp);

        TextView badge = Ui.text(this, "VISTA PREVIA", 8f, C_ACCENT);
        badge.setLetterSpacing(0.12f);
        badge.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        badge.setPadding(dp(8), dp(3), dp(8), dp(3));
        badge.setBackground(Ui.round(this, 0x3300E5C0, 99));
        flags.addView(badge);

        videoCaption = Ui.text(this, "Solo audio", 9.5f, 0xFFDDE3EF);
        videoCaption.setShadowLayer(dp(3), 0, dp(1), 0xCC000000);
        videoCaption.setPadding(dp(1), dp(4), 0, 0);
        videoCaption.setSingleLine(true);
        videoCaption.setEllipsize(android.text.TextUtils.TruncateAt.END);
        flags.addView(videoCaption);

        preview = new VideoPreview(this, videoSurface, imagePreview, fadeOverlay, mixer);
        refreshLoopBtn();
        return videoPanel;
    }

    private void refreshLoopBtn() {
        if (loopIcon == null) return;
        loopIcon.setTint(loopPlayback ? C_ACCENT : C_MUTED);
        loopBtn.setBackground(Ui.round(this, loopPlayback ? 0x5500E5C0 : 0x66000000, 9));
    }

    /** Primera pista con imagen (vídeo o foto) para el panel de vista previa. */
    private Track videoTrack() {
        for (Track t : tracks) if (t.hasVisual()) return t;
        return null;
    }

    /** Pista con imagen de mayor tamaño: fija el tamaño del vídeo exportado. */
    private Track largestVisual() {
        Track best = null;
        long bestArea = -1;
        for (Track t : tracks) {
            if (!t.hasVisual()) continue;
            long area = (long) Math.max(1, t.visualWidth())
                    * Math.max(1, t.visualHeight());
            if (area > bestArea) {
                bestArea = area;
                best = t;
            }
        }
        return best;
    }

    /** Imagen que toca verse en 'sec': la última activa (la de más abajo manda). */
    private Track videoAt(double sec) {
        Track best = null;
        for (int i = 0; i < tracks.size(); i++) {
            Track t = tracks.get(i);
            if (t.hasVisual() && sec >= t.start - 0.001 && sec < t.end()) best = t;
        }
        return best;
    }

    /** Ajusta la previsualización a la pista actual. */
    private void refreshVideoPanel() {
        if (preview == null) return;
        boolean any = videoTrack() != null;
        preview.setTracks(tracks);
        if (!any) {
            videoShown = null;
            videoSurface.setVisibility(View.GONE);
            if (imagePreview != null) imagePreview.setVisibility(View.GONE);
            if (fadeOverlay != null) fadeOverlay.setVisibility(View.GONE);
            if (previewEdit != null) previewEdit.setVisibility(View.GONE);
            if (guideView != null) {
                guideView.show(false);
                guideView.setVisibility(View.GONE);
            }
            overlay.setVisibility(View.GONE);
            placeholderView.setVisibility(View.VISIBLE);
            videoCaption.setText("Solo audio · la mezcla se reproduce aquí");
            preview.showAt(timeline == null ? 0 : timeline.getPlayhead());
            return;
        }

        double t = timeline.getPlayhead();
        Track v = videoAt(t);
        videoShown = v;

        // El lienzo de la vista previa es el mismo que el del MP4 (la pista con
        // imagen más grande), para que mover/redimensionar aquí coincida al exportar.
        Track canvasRef = largestVisual();
        if (canvasRef == null) canvasRef = videoTrack();
        Track active = v != null ? v : canvasRef;
        int vw = active == null || active.visualWidth() <= 0 ? 16 : active.visualWidth();
        int vh = active == null || active.visualHeight() <= 0 ? 9 : active.visualHeight();

        boolean showingImage = videoShown != null && videoShown.hasImage();
        videoSurface.setVisibility(showingImage ? View.GONE : View.VISIBLE);
        if (imagePreview != null) {
            imagePreview.setVisibility(showingImage ? View.VISIBLE : View.GONE);
            if (showingImage) imagePreview.invalidate();
        }
        if (fadeOverlay != null && (showingImage || videoShown == null)) {
            fadeOverlay.setVisibility(View.GONE);
        }
        if (previewEdit != null) previewEdit.setVisibility(View.VISIBLE);
        if (guideView != null) guideView.setVisibility(View.VISIBLE);
        overlay.setVisibility(View.VISIBLE);
        placeholderView.setVisibility(View.GONE);

        int availW = previewStage.getWidth();
        int availH = previewStage.getHeight();
        if (availW <= 0) availW = getResources().getDisplayMetrics().widthPixels - dp(20);
        if (availH <= 0) availH = previewHeight() - dp(9);
        int cw = canvasRef == null || canvasRef.visualWidth() <= 0
                ? 16 : canvasRef.visualWidth();
        int ch = canvasRef == null || canvasRef.visualHeight() <= 0
                ? 9 : canvasRef.visualHeight();
        double aspect = cw / (double) ch;
        int sw = availW, sh = (int) Math.round(availW / aspect);
        if (sh > availH) { sh = availH; sw = (int) Math.round(availH * aspect); }
        if (sw < 1) sw = 1;
        if (sh < 1) sh = 1;

        // El Surface del vídeo se encaja dentro del lienzo (como en el MP4).
        int ssw = sw, ssh = sh;
        if (v != null && !v.hasImage() && vw > 0 && vh > 0) {
            double va = vw / (double) vh;
            ssh = (int) Math.round(sw / va);
            if (ssh > sh) {
                ssh = sh;
                ssw = (int) Math.round(sh * va);
            }
            if (ssw < 1) ssw = 1;
            if (ssh < 1) ssh = 1;
        }
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(ssw, ssh);
        slp.gravity = Gravity.CENTER;
        videoSurface.setLayoutParams(slp);
        if (preview != null) preview.setCanvasSize(sw, sh);
        FrameLayout.LayoutParams olp = new FrameLayout.LayoutParams(sw, sh);
        olp.gravity = Gravity.CENTER;
        overlay.setLayoutParams(olp);
        if (imagePreview != null) {
            FrameLayout.LayoutParams ivlp = new FrameLayout.LayoutParams(sw, sh);
            ivlp.gravity = Gravity.CENTER;
            imagePreview.setLayoutParams(ivlp);
        }
        if (fadeOverlay != null) {
            FrameLayout.LayoutParams fvlp = new FrameLayout.LayoutParams(sw, sh);
            fvlp.gravity = Gravity.CENTER;
            fadeOverlay.setLayoutParams(fvlp);
        }
        if (previewEdit != null) {
            FrameLayout.LayoutParams pelp = new FrameLayout.LayoutParams(sw, sh);
            pelp.gravity = Gravity.CENTER;
            previewEdit.setLayoutParams(pelp);
        }
        if (guideView != null) {
            FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams(sw, sh);
            glp.gravity = Gravity.CENTER;
            guideView.setLayoutParams(glp);
        }

        if (videoShown != null) {
            videoCaption.setText(videoShown.name + "  ·  " + vw + "×" + vh
                    + (videoShown.hasImage() ? "  ·  foto" : "")
                    + (videoShown.mute ? "  ·  silenciado" : ""));
        } else {
            videoCaption.setText("Sin imagen en este punto  ·  " + vw + "×" + vh);
        }
        overlay.setItems(texts);
        overlay.setTime(t);
        if (preview != null) preview.invalidateFx();
        preview.showAt(t);
    }

    // ================= mover/redimensionar en la vista previa =================

    /** Decide qué se mueve al tocar la vista previa: el texto de encima o la foto. */
    private boolean beginPreviewEdit(float nx, float ny) {
        editImage = null;
        editText = null;
        if (timeline == null || previewEdit == null) return false;
        int w = previewEdit.getWidth();
        int h = previewEdit.getHeight();
        if (w <= 0 || h <= 0) return false;
        double t = timeline.getPlayhead();
        float px = nx * w;
        float py = ny * h;

        // 1) Texto justo bajo el dedo (se dibuja en orden, gana el último).
        for (int i = texts.size() - 1; i >= 0; i--) {
            TextItem it = texts.get(i);
            if (!it.activeAt(t)) continue;
            RectF b = it.bounds(w, h, t);
            if (b != null && b.contains(px, py)) { editText = it; break; }
        }
        if (editText == null) {
            // 2) La foto activa: la pista seleccionada o la que se está viendo.
            Track img = null;
            int sel = timeline.getSelected();
            if (sel >= 0 && sel < tracks.size()) {
                Track st = tracks.get(sel);
                if (st.hasImage() && st.contains(t)) img = st;
            }
            if (img == null && videoShown != null && videoShown.hasImage()
                    && videoShown.contains(t)) {
                img = videoShown;
            }
            if (img != null) {
                editImage = img;
                int idx = tracks.indexOf(img);
                if (idx >= 0 && idx != timeline.getSelected()) showInspector(idx);
            } else {
                // 3) Sin foto: se puede agarrar el texto activo aunque no des encima.
                for (int i = texts.size() - 1; i >= 0; i--) {
                    if (texts.get(i).activeAt(t)) { editText = texts.get(i); break; }
                }
            }
        }
        if (editText == null && editImage == null) return false;
        if (editText != null) {
            editStartX = editText.hasFreePos() ? editText.x : 0.5f;
            editStartY = editText.hasFreePos() ? editText.y
                    : TextItem.presetY(editText.pos);
            editStartScale = editText.sizePct;
        } else {
            editStartX = editImage.imgX;
            editStartY = editImage.imgY;
            editStartScale = editImage.imgScale;
        }
        editDownNx = nx;
        editDownNy = ny;
        editMoved = false;
        if (guideView != null) {
            guideView.show(true);
            guideView.setSnap(-1f, -1f);
        }
        return true;
    }

    private void movePreviewEdit(float nx, float ny) {
        float dx = nx - editDownNx;
        float dy = ny - editDownNy;
        editDownNx = nx;
        editDownNy = ny;
        if (Math.abs(dx) > 0.0005f || Math.abs(dy) > 0.0005f) editMoved = true;

        // Imán al centro y a los tercios.
        float tx = editStartX + dx;
        float ty = editStartY + dy;
        float gx = -1f, gy = -1f;
        float thr = 0.022f;
        for (float g : new float[]{0f, 1f / 3f, 0.5f, 2f / 3f, 1f}) {
            if (Math.abs(tx - g) <= thr) { tx = g; gx = g; break; }
        }
        for (float g : new float[]{0f, 1f / 3f, 0.5f, 2f / 3f, 1f}) {
            if (Math.abs(ty - g) <= thr) { ty = g; gy = g; break; }
        }
        if (guideView != null) guideView.setSnap(gx, gy);

        editStartX = clamp01(tx);
        editStartY = clamp01(ty);
        if (editText != null) {
            editText.x = editStartX;
            editText.y = editStartY;
            if (overlay != null) overlay.invalidate();
        } else if (editImage != null) {
            editImage.imgX = editStartX;
            editImage.imgY = editStartY;
            invalidateImagePreview();
        }
    }

    private void scalePreviewEdit(float factor, float nx, float ny) {
        if (factor <= 0f) return;
        // Al pellizcar también se recoloca el punto de referencia del arrastre.
        editDownNx = nx;
        editDownNy = ny;
        editMoved = true;
        if (guideView != null) guideView.setSnap(-1f, -1f);
        editStartScale *= factor;
        if (editText != null) {
            editStartScale = Utils.clamp(editStartScale, 0.035f, 0.4f);
            editText.sizePct = editStartScale;
            if (overlay != null) overlay.invalidate();
        } else if (editImage != null) {
            editStartScale = Utils.clamp(editStartScale, 0.1f, 4f);
            editImage.imgScale = editStartScale;
            invalidateImagePreview();
        }
    }

    private void endPreviewEdit() {
        if (editText == null && editImage == null) return;
        final TextItem doneText = editText;
        final Track doneImage = editImage;
        editText = null;
        editImage = null;
        if (guideView != null) guideView.show(false);
        if (timeline != null) timeline.invalidate();
        if (editMoved) {
            commitHistory();
        } else if (doneText != null) {
            // Un toque abre el editor del texto.
            showTextDialog(doneText);
        } else if (doneImage != null) {
            // Un toque abre los ajustes de la foto (tamaño y posición).
            int idx = tracks.indexOf(doneImage);
            if (idx >= 0) openTrackSheet(idx);
        }
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    /** Repinta la foto con los cambios de colocación/estilo al instante. */
    private void invalidateImagePreview() {
        if (imagePreview != null) imagePreview.invalidate();
        if (preview != null) preview.invalidateFx();
    }

    /** Selecciona una pista y muestra su barra de acciones. */
    private void showInspector(int index) {
        if (index < 0 || index >= tracks.size()) {
            if (timeline != null) timeline.setSelected(-1);
            if (actionBar != null && actionBar.getVisibility() == View.VISIBLE) {
                actionBar.animate().alpha(0f).translationY(dp(10)).setDuration(140)
                        .withEndAction(new Runnable() {
                            @Override public void run() {
                                actionBar.setVisibility(View.GONE);
                                actionBar.setAlpha(1f);
                                actionBar.setTranslationY(0f);
                            }
                        }).start();
            }
            return;
        }
        timeline.setSelected(index);
        if (actionBar.getVisibility() != View.VISIBLE) {
            actionBar.setVisibility(View.VISIBLE);
            actionBar.setAlpha(0f);
            actionBar.setTranslationY(dp(10));
            actionBar.animate().alpha(1f).translationY(0f).setDuration(180).start();
        }
        Track t = tracks.get(index);
        trackSelName.setText(t.name);
        View dot = (View) trackSelName.getTag();
        if (dot != null) dot.setBackground(Ui.round(this, t.color, 99));
    }

    private void openSelectedSheet() {
        int i = timeline == null ? -1 : timeline.getSelected();
        if (i >= 0 && i < tracks.size()) openTrackSheet(i);
    }

    /** Hoja de ajustes de una pista: volumen, fades, color, bloqueo… */
    private void openTrackSheet(final int index) {
        if (index < 0 || index >= tracks.size()) return;
        final Track t = tracks.get(index);
        final LinearLayout content = Ui.column(this);
        final Dialog d = Ui.sheet(this, content);
        content.addView(Ui.sheetHeader(this, "Ajustes de pista", d));

        final LinearLayout head = Ui.row(this);
        final View dot = new View(this);
        dot.setBackground(Ui.round(this, t.color, 99));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(11), dp(11));
        dlp.rightMargin = dp(9);
        head.addView(dot, dlp);

        final EditText name = Ui.field(this, "Nombre de la pista", t.name, false);
        head.addView(name, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        content.addView(head, lpMatchWrap());

        final TextView meta = Ui.text(this, "", 10.5f, C_MUTED);
        meta.setPadding(dp(1), dp(6), 0, 0);
        content.addView(meta);

        final Runnable refreshMeta = new Runnable() {
            @Override public void run() {
                String type = t.typeLabel();
                String extra = t.hasVisual() && t.visualWidth() > 0
                        ? "  ·  " + t.visualWidth() + "×" + t.visualHeight() : "";
                meta.setText(type + extra + "  ·  " + Utils.time(t.duration())
                        + "  ·  empieza en " + Utils.timeShort(t.start));
            }
        };
        refreshMeta.run();

        name.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (s.toString().equals(t.name)) return;
                t.name = s.toString();
                showInspector(index);
                timeline.invalidate();
                uiHandler.removeCallbacks(nameCommit);
                uiHandler.postDelayed(nameCommit, 700);
            }
        });

        content.addView(Ui.divider(this));

        // --- estado: mudo, solo, bloqueo ---
        content.addView(Ui.section(this, "Reproducción"));
        final LinearLayout toggles = Ui.row(this);
        toggles.setPadding(0, dp(7), 0, dp(2));
        final TextView mute = toggleChip("Silencio", t.mute, C_DANGER);
        final TextView solo = toggleChip("Solo", t.solo, C_ACCENT);
        final TextView lock = toggleChip("Bloquear", t.lock, C_VIOLET);
        final TextView loop = toggleChip("Bucle", t.loop, C_ACCENT);
        toggles.addView(mute, Ui.chipLp(this, false));
        toggles.addView(solo, Ui.chipLp(this, true));
        toggles.addView(lock, Ui.chipLp(this, true));
        toggles.addView(loop, Ui.chipLp(this, true));
        content.addView(toggles);

        // --- opciones del bucle (solo audio) ---
        final LinearLayout loopBox = Ui.column(this);
        loopBox.setPadding(dp(2), dp(8), dp(2), dp(2));
        final TextView loopVal = Ui.value(this, "×" + Math.max(1, t.loopCount));
        final TextView loopTotal = Ui.label(this, "");
        final TextView loopLabel = Ui.label(this, "Repeticiones");
        loopLabel.setPadding(0, dp(6), 0, 0);
        loopBox.addView(loopLabel);
        LinearLayout loopHead = Ui.row(this);
        loopTotal.setText("Duración total: " + Utils.time(t.baseDuration() * Math.max(1, t.loopCount)));
        loopHead.addView(loopTotal, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        loopHead.addView(loopVal);
        loopBox.addView(loopHead);
        final SeekBar loopBar = Ui.seekBar(this, 32, Math.max(1, t.loopCount),
                new SeekBar.OnSeekBarChangeListener() {
                    @Override public void onProgressChanged(SeekBar sb, int p, boolean u) {
                        int n = Math.max(2, p);
                        t.loopCount = n;
                        loopVal.setText("×" + n);
                        loopTotal.setText("Duración total: "
                                + Utils.time(t.baseDuration() * n));
                        timeline.invalidate();
                        updateTime();
                        refreshMeta.run();
                    }
                    @Override public void onStartTrackingTouch(SeekBar sb) {}
                    @Override public void onStopTrackingTouch(SeekBar sb) { commitHistory(); }
                });
        loopBar.setEnabled(t.loop);
        loopBox.addView(loopBar, lpMatchWrap());
        LinearLayout loopPresets = Ui.row(this);
        for (final int reps : new int[]{2, 4, 8}) {
            TextView chip = Ui.chip(this, "×" + reps, t.loopCount == reps);
            chip.setEnabled(t.loop);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    int target = reps;
                    t.loopCount = target;
                    loopBar.setProgress(target);
                    timeline.invalidate();
                    updateTime();
                    refreshMeta.run();
                    commitHistory();
                }
            });
            loopPresets.addView(chip, Ui.chipLp(this, reps != 2));
        }
        loopBox.addView(loopPresets);
        loopBox.setVisibility(t.loop ? View.VISIBLE : View.GONE);
        content.addView(loopBox);

        mute.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v);
                t.mute = !t.mute;
                styleToggle(mute, t.mute, C_DANGER);
                timeline.invalidate();
                commitHistory();
            }
        });
        solo.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v);
                t.solo = !t.solo;
                styleToggle(solo, t.solo, C_ACCENT);
                timeline.invalidate();
                commitHistory();
            }
        });
        lock.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v);
                t.lock = !t.lock;
                styleToggle(lock, t.lock, C_VIOLET);
                timeline.invalidate();
                commitHistory();
            }
        });
        loop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v);
                if (!t.loop && t.hasVisual()) {
                    toast("El bucle es solo para pistas de audio");
                    return;
                }
                t.loop = !t.loop;
                if (t.loop && t.loopCount < 2) t.loopCount = 2;
                styleToggle(loop, t.loop, C_ACCENT);
                loopBox.setVisibility(t.loop ? View.VISIBLE : View.GONE);
                loopBar.setEnabled(t.loop);
                loopBar.setProgress(t.loopCount);
                loopVal.setText("×" + Math.max(1, t.loopCount));
                loopTotal.setText("Duración total: "
                        + Utils.time(t.baseDuration() * Math.max(1, t.loopCount)));
                timeline.invalidate();
                updateTime();
                refreshMeta.run();
                commitHistory();
            }
        });

        content.addView(Ui.divider(this));

        // --- volumen ---
        content.addView(Ui.section(this, "Volumen"));
        final TextView volVal = Ui.value(this, Math.round(t.gain * 100) + "%");
        content.addView(Ui.valueRow(this, "Nivel", volVal));
        final SeekBar vol = Ui.seekBar(this, 200, Math.round(t.gain * 100),
                new SeekBar.OnSeekBarChangeListener() {
                    @Override public void onProgressChanged(SeekBar sb, int p, boolean u) {
                        volVal.setText(p + "%");
                        t.gain = p / 100f;
                        timeline.invalidate();
                    }
                    @Override public void onStartTrackingTouch(SeekBar sb) {}
                    @Override public void onStopTrackingTouch(SeekBar sb) { commitHistory(); }
                });
        content.addView(vol, lpMatchWrap());
        TextView volHint = Ui.label(this, "0 %  ·  refuerzo hasta 200 %");
        volHint.setPadding(dp(2), 0, 0, dp(4));
        content.addView(volHint);

        // --- fundidos ---
        content.addView(Ui.divider(this));
        content.addView(Ui.section(this, "Fundidos"));
        final TextView fiVal = Ui.value(this, String.format(Locale.US, "%.1fs", t.fadeIn));
        final TextView foVal = Ui.value(this, String.format(Locale.US, "%.1fs", t.fadeOut));

        content.addView(Ui.valueRow(this, "Entrada", fiVal));
        final SeekBar fi = Ui.seekBar(this, 100, Math.round(t.fadeIn * 10),
                new SeekBar.OnSeekBarChangeListener() {
                    @Override public void onProgressChanged(SeekBar sb, int p, boolean u) {
                        fiVal.setText(String.format(Locale.US, "%.1fs", p / 10f));
                        t.fadeIn = Math.min(p / 10f, (float) t.duration());
                        timeline.invalidate();
                    }
                    @Override public void onStartTrackingTouch(SeekBar sb) {}
                    @Override public void onStopTrackingTouch(SeekBar sb) { commitHistory(); }
                });
        content.addView(fi, lpMatchWrap());

        content.addView(Ui.valueRow(this, "Salida", foVal));
        final SeekBar fo = Ui.seekBar(this, 100, Math.round(t.fadeOut * 10),
                new SeekBar.OnSeekBarChangeListener() {
                    @Override public void onProgressChanged(SeekBar sb, int p, boolean u) {
                        foVal.setText(String.format(Locale.US, "%.1fs", p / 10f));
                        t.fadeOut = Math.min(p / 10f, (float) t.duration());
                        timeline.invalidate();
                    }
                    @Override public void onStartTrackingTouch(SeekBar sb) {}
                    @Override public void onStopTrackingTouch(SeekBar sb) { commitHistory(); }
                });
        content.addView(fo, lpMatchWrap());

        LinearLayout presets = Ui.row(this);
        presets.setPadding(0, dp(8), 0, 0);
        presets.addView(fadePreset("Sin fundido", fi, fo), Ui.chipLp(this, false));
        presets.addView(fadePreset("0,5 s", fi, fo), Ui.chipLp(this, true));
        presets.addView(fadePreset("1 s", fi, fo), Ui.chipLp(this, true));
        content.addView(presets);

        // Efecto que acompaña al fundido de la imagen (vídeo o foto).
        if (t.hasVisual()) {
            TextView fxIn = Ui.label(this, "Efecto de entrada de la imagen");
            fxIn.setPadding(0, dp(10), 0, dp(5));
            content.addView(fxIn);
            content.addView(effectRow(t, true));
            TextView fxOut = Ui.label(this, "Efecto de salida de la imagen");
            fxOut.setPadding(0, dp(8), 0, dp(5));
            content.addView(fxOut);
            content.addView(effectRow(t, false));
            TextView fxHint = Ui.label(this,
                    "Se aplica durante el fundido de cada lado · «Desl.» = deslizar.");
            fxHint.setPadding(dp(1), dp(6), 0, 0);
            content.addView(fxHint);
        }

        if (t.hasImage()) {
            content.addView(Ui.divider(this));
            content.addView(Ui.section(this, "Tamaño y posición de la foto"));
            TextView ph = Ui.label(this,
                    "Arrastra y pellizca en la vista previa: se imanta al centro y a "
                            + "los tercios. O ajústalo aquí.");
            ph.setPadding(dp(1), dp(6), 0, dp(8));
            content.addView(ph);

            final TextView szVal = Ui.value(this, Math.round(t.imgScale * 100) + " %");
            content.addView(Ui.valueRow(this, "Tamaño", szVal));
            final SeekBar sz = Ui.seekBar(this, 300,
                    Math.min(300, Math.max(10, Math.round(t.imgScale * 100))),
                    new SeekBar.OnSeekBarChangeListener() {
                        @Override public void onProgressChanged(SeekBar sb, int p, boolean u) {
                            float v = Math.max(10, p) / 100f;
                            t.imgScale = v;
                            szVal.setText(Math.round(v * 100) + " %");
                            invalidateImagePreview();
                        }
                        @Override public void onStartTrackingTouch(SeekBar sb) {}
                        @Override public void onStopTrackingTouch(SeekBar sb) { commitHistory(); }
                    });
            content.addView(sz, lpMatchWrap());

            final TextView xVal = Ui.value(this, Math.round(t.imgX * 100) + " %");
            content.addView(Ui.valueRow(this, "Horizontal", xVal));
            final SeekBar sx = Ui.seekBar(this, 100, Math.round(t.imgX * 100),
                    new SeekBar.OnSeekBarChangeListener() {
                        @Override public void onProgressChanged(SeekBar sb, int p, boolean u) {
                            t.imgX = p / 100f;
                            xVal.setText(p + " %");
                            invalidateImagePreview();
                        }
                        @Override public void onStartTrackingTouch(SeekBar sb) {}
                        @Override public void onStopTrackingTouch(SeekBar sb) { commitHistory(); }
                    });
            content.addView(sx, lpMatchWrap());

            final TextView yVal = Ui.value(this, Math.round(t.imgY * 100) + " %");
            content.addView(Ui.valueRow(this, "Vertical", yVal));
            final SeekBar sy = Ui.seekBar(this, 100, Math.round(t.imgY * 100),
                    new SeekBar.OnSeekBarChangeListener() {
                        @Override public void onProgressChanged(SeekBar sb, int p, boolean u) {
                            t.imgY = p / 100f;
                            yVal.setText(p + " %");
                            invalidateImagePreview();
                        }
                        @Override public void onStartTrackingTouch(SeekBar sb) {}
                        @Override public void onStopTrackingTouch(SeekBar sb) { commitHistory(); }
                    });
            content.addView(sy, lpMatchWrap());

            TextView reset = Ui.softButton(this, "Centrar y tamaño original",
                    C_TXT_SOFT, new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            t.imgX = 0.5f;
                            t.imgY = 0.5f;
                            t.imgScale = 1f;
                            sz.setProgress(100);
                            sx.setProgress(50);
                            sy.setProgress(50);
                            invalidateImagePreview();
                            commitHistory();
                        }
                    });
            LinearLayout.LayoutParams rlp = lpMatchWrap();
            rlp.topMargin = dp(8);
            content.addView(reset, rlp);

            content.addView(Ui.divider(this));
            content.addView(Ui.section(this, "Estilo de la foto"));

            final TextView opVal = Ui.value(this, Math.round(t.imgAlpha * 100) + " %");
            content.addView(Ui.valueRow(this, "Opacidad", opVal));
            SeekBar op = Ui.seekBar(this, 100,
                    Math.max(10, Math.min(100, Math.round(t.imgAlpha * 100))),
                    new SeekBar.OnSeekBarChangeListener() {
                        @Override public void onProgressChanged(SeekBar sb, int p, boolean u) {
                            float v = Math.max(10, p) / 100f;
                            t.imgAlpha = v;
                            opVal.setText(Math.round(v * 100) + " %");
                            invalidateImagePreview();
                        }
                        @Override public void onStartTrackingTouch(SeekBar sb) {}
                        @Override public void onStopTrackingTouch(SeekBar sb) { commitHistory(); }
                    });
            content.addView(op, lpMatchWrap());

            TextView shapeLbl = Ui.label(this, "Forma");
            shapeLbl.setPadding(0, dp(10), 0, dp(5));
            content.addView(shapeLbl);
            final int[] shape = {t.imgShape};
            content.addView(chipSelector(Track.SHAPES, shape,
                    new Runnable() {
                        @Override public void run() {
                            t.imgShape = shape[0];
                            invalidateImagePreview();
                            commitHistory();
                        }
                    }), lpMatchWrap());

            TextView shadowLbl = Ui.label(this, "Sombra");
            shadowLbl.setPadding(0, dp(10), 0, dp(5));
            content.addView(shadowLbl);
            final int[] shadow = {t.imgShadow};
            content.addView(chipSelector(new String[]{"Sin sombra", "Suave", "Dura"},
                    shadow, new Runnable() {
                        @Override public void run() {
                            t.imgShadow = shadow[0];
                            invalidateImagePreview();
                            commitHistory();
                        }
                    }), lpMatchWrap());

            final TextView relief = Ui.chip(this, "Relieve 3D", t.img3d);
            relief.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    t.img3d = !t.img3d;
                    relief.setTextColor(t.img3d ? 0xFF07110E : C_TXT_SOFT);
                    relief.setBackground(t.img3d
                            ? Ui.gradientStroke(MainActivity.this, C_ACCENT, C_ACCENT2,
                                    11, C_ACCENT, 1)
                            : Ui.roundStroke(MainActivity.this, C_PANEL2, 11, C_LINE, 1));
                    invalidateImagePreview();
                    commitHistory();
                }
            });
            LinearLayout reliefRow = Ui.row(this);
            reliefRow.setPadding(0, dp(10), 0, 0);
            reliefRow.addView(relief);
            content.addView(reliefRow);

            final TextView borderVal = Ui.value(this, t.imgBorder + " ‰");
            content.addView(Ui.valueRow(this, "Borde", borderVal));
            SeekBar border = Ui.seekBar(this, 40,
                    Math.max(0, Math.min(40, t.imgBorder)),
                    new SeekBar.OnSeekBarChangeListener() {
                        @Override public void onProgressChanged(SeekBar sb, int p, boolean u) {
                            t.imgBorder = p;
                            borderVal.setText(p + " ‰");
                            invalidateImagePreview();
                        }
                        @Override public void onStartTrackingTouch(SeekBar sb) {}
                        @Override public void onStopTrackingTouch(SeekBar sb) { commitHistory(); }
                    });
            content.addView(border, lpMatchWrap());

            TextView bcolLbl = Ui.label(this, "Color del borde");
            bcolLbl.setPadding(0, dp(9), 0, dp(6));
            content.addView(bcolLbl);
            final int[] borderColors = {0xFFFFFFFF, 0xFF101018, Ui.ACCENT, Ui.WARN,
                    Ui.VIOLET, Ui.DANGER};
            final LinearLayout bcols = Ui.row(this);
            for (int i = 0; i < borderColors.length; i++) {
                final int col = borderColors[i];
                final View sw = new View(this);
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(col);
                g.setStroke(dp(2), col == t.imgBorderColor ? C_ACCENT : 0x55FFFFFF);
                sw.setBackground(g);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(26), dp(26));
                slp.rightMargin = dp(8);
                sw.setLayoutParams(slp);
                sw.setClickable(true);
                sw.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        t.imgBorderColor = col;
                        for (int k = 0; k < bcols.getChildCount(); k++) {
                            View c = bcols.getChildAt(k);
                            GradientDrawable gg = (GradientDrawable) c.getBackground();
                            gg.setColor(borderColors[k]);
                            gg.setStroke(dp(2), borderColors[k] == col
                                    ? C_ACCENT : 0x55FFFFFF);
                        }
                        invalidateImagePreview();
                        commitHistory();
                    }
                });
                bcols.addView(sw);
            }
            content.addView(bcols);
        }

        content.addView(Ui.divider(this));

        // --- color ---
        content.addView(Ui.section(this, "Color de la pista"));
        final LinearLayout colors = Ui.row(this);
        colors.setPadding(0, dp(8), 0, 0);
        for (int i = 0; i < PALETTE.length; i++) {
            final int col = PALETTE[i];
            final View sw = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(col);
            g.setStroke(dp(2), col == t.color ? 0xFFFFFFFF : 0x00000000);
            sw.setBackground(g);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(25), dp(25));
            slp.rightMargin = dp(7);
            sw.setLayoutParams(slp);
            sw.setClickable(true);
            sw.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Ui.haptic(v);
                    t.color = col;
                    for (int k = 0; k < colors.getChildCount(); k++) {
                        View c = colors.getChildAt(k);
                        GradientDrawable gg = (GradientDrawable) c.getBackground();
                        gg.setColor(PALETTE[k]);
                        gg.setStroke(dp(2), PALETTE[k] == col ? 0xFFFFFFFF : 0x00000000);
                    }
                    dot.setBackground(Ui.round(MainActivity.this, col, 99));
                    timeline.invalidate();
                    commitHistory();
                }
            });
            colors.addView(sw);
        }
        content.addView(colors);

        content.addView(Ui.divider(this));

        // --- posición en la línea de tiempo ---
        content.addView(Ui.section(this, "Posición"));
        LinearLayout pos = Ui.row(this);
        pos.setPadding(0, dp(8), 0, 0);
        TextView start = Ui.softButton(this, "Inicio = 0", C_TXT_SOFT, new View.OnClickListener() {
            @Override public void onClick(View v) {
                t.start = 0;
                timeline.invalidate(); updateTime(); refreshMeta.run(); commitHistory();
            }
        });
        TextView cursor = Ui.softButton(this, "Al cursor", C_TXT_SOFT, new View.OnClickListener() {
            @Override public void onClick(View v) {
                t.start = Math.max(0, timeline.getPlayhead());
                timeline.invalidate(); updateTime(); refreshMeta.run(); commitHistory();
            }
        });
        pos.addView(start, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams clp2 = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp2.leftMargin = dp(8);
        pos.addView(cursor, clp2);
        content.addView(pos);

        TextView split = Ui.softButton(this, "✂  Dividir en el cursor", C_TXT_SOFT,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        d.dismiss();
                        splitSelectedAtPlayhead();
                    }
                });
        LinearLayout.LayoutParams splp = lpMatchWrap();
        splp.topMargin = dp(8);
        content.addView(split, splp);

        content.addView(Ui.divider(this));

        // --- herramientas ---
        TextView norm = Ui.softButton(this, "⇧  Normalizar volumen", C_TXT_SOFT,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        float peak = 0f;
                        for (float p : t.peakMax) peak = Math.max(peak, p);
                        if (peak < 0.005f) { toast("Esta pista no tiene audio"); return; }
                        float g = Math.min(2.0f, 0.94f / peak);
                        t.gain = Math.max(0.05f, g);
                        vol.setProgress(Math.round(t.gain * 100));
                        volVal.setText(Math.round(t.gain * 100) + "%");
                        timeline.invalidate();
                        commitHistory();
                        toast("Volumen normalizado");
                    }
                });
        content.addView(norm, lpMatchWrap());

        LinearLayout tools = Ui.row(this);
        tools.setPadding(0, dp(8), 0, 0);
        TextView dup = Ui.softButton(this, "Duplicar", C_TXT_SOFT, new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); duplicateSelected(); }
        });
        TextView del = Ui.softButton(this, "Eliminar", 0xFFFF8DA2, new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); deleteSelected(); }
        });
        del.setBackground(Ui.roundStroke(this, 0xFF2A111A, 12, 0xFF4A2030, 1));
        tools.addView(dup, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams tlp2 = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp2.leftMargin = dp(8);
        tools.addView(del, tlp2);
        content.addView(tools);

        d.show();
    }

    private TextView toggleChip(String label, boolean active, int color) {
        TextView t = Ui.chip(this, label, active);
        if (active) t.setTextColor(0xFF07110E);
        return t;
    }

    private void styleToggle(TextView t, boolean active, int color) {
        t.setTextColor(active ? 0xFF07110E : C_TXT_SOFT);
        t.setBackground(active
                ? Ui.roundStroke(this, color, 11, color, 1)
                : Ui.roundStroke(this, C_PANEL2, 11, C_LINE, 1));
    }

    /** Fila de chips para elegir el efecto de entrada o de salida de una pista. */
    private LinearLayout effectRow(final Track t, final boolean enter) {
        final LinearLayout row = Ui.row(this);
        String[] labels = {"Fundido", "Desl. ←", "Desl. →", "Desl. ↑", "Zoom"};
        int current = enter ? t.enterFx : t.exitFx;
        for (int i = 0; i < labels.length; i++) {
            final int fx = i;
            final TextView chip = Ui.chip(this, labels[i], i == current);
            chip.setTextSize(10.5f);
            chip.setPadding(dp(6), dp(7), dp(6), dp(7));
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Ui.haptic(v);
                    if (enter) t.enterFx = fx;
                    else t.exitFx = fx;
                    for (int k = 0; k < row.getChildCount(); k++) {
                        TextView c = (TextView) row.getChildAt(k);
                        boolean on = k == fx;
                        c.setTextColor(on ? 0xFF04130F : C_TXT_SOFT);
                        c.setBackground(on
                                ? Ui.gradientStroke(MainActivity.this, C_ACCENT, C_ACCENT2,
                                        11, C_ACCENT, 1)
                                : Ui.roundStroke(MainActivity.this, C_PANEL2, 11, C_LINE, 1));
                    }
                    timeline.invalidate();
                    refreshVideoPanel();
                    commitHistory();
                }
            });
            row.addView(chip, Ui.chipLp(this, i > 0));
        }
        return row;
    }

    private TextView fadePreset(final String label, final SeekBar fi, final SeekBar fo) {
        TextView t = Ui.chip(this, label, false);
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int v2;
                if (label.equals("0,5 s")) v2 = 5;
                else if (label.equals("1 s")) v2 = 10;
                else v2 = 0;
                fi.setProgress(v2);
                fo.setProgress(v2);
                commitHistory();
            }
        });
        return t;
    }

    // ---------- helpers de vistas ----------

    private LinearLayout.LayoutParams lpMatchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    private int dp(int v) {
        return Utils.dp(this, v);
    }

    private int dp(float v) {
        return Utils.dp(this, v);
    }

    // ================= selección y acciones =================

    /** Divide la pista seleccionada en el cursor (como «Dividir» de CapCut). */
    private void splitSelectedAtPlayhead() {
        int i = timeline.getSelected();
        if (i < 0 || i >= tracks.size()) { toast("Selecciona una pista"); return; }
        Track t = tracks.get(i);
        if (t.lock) { toast("La pista está bloqueada"); return; }
        if (t.loop) { toast("Desactiva el bucle para dividir la pista"); return; }
        double ph = timeline.getPlayhead();
        double local = ph - t.start;
        if (local < 0.06 || local > t.duration() - 0.06) {
            toast("Coloca el cursor dentro de la pista");
            return;
        }
        if (t.frames <= 0) {
            toast("Este vídeo no tiene audio que dividir");
            return;
        }
        int splitFrame = t.trimStart + (int) Math.round(local * Mixer.SR);
        if (splitFrame <= t.trimStart + 1 || splitFrame >= t.trimEnd - 1) {
            toast("El corte es demasiado pequeño");
            return;
        }
        Track right = t.snapshot();
        right.trimStart = splitFrame;
        right.trimEnd = t.trimEnd;
        right.start = t.start + local;
        right.fadeIn = 0f;
        right.fadeOut = t.fadeOut;
        t.trimEnd = splitFrame;
        t.fadeIn = t.fadeIn;
        t.fadeOut = 0f;
        tracks.add(i + 1, right);
        timeline.setTracks(tracks);
        refreshVideoPanel();
        timeline.invalidate();
        showInspector(i + 1);
        updateTime();
        commitHistory();
        toast("Pista dividida");
    }

    private void duplicateSelected() {
        int i = timeline.getSelected();
        if (i < 0 || i >= tracks.size()) return;
        Track c = tracks.get(i).copy();
        c.lock = false;
        c.solo = false;
        c.start = tracks.get(i).end();
        c.color = PALETTE[colorIdx++ % PALETTE.length];
        tracks.add(c);
        timeline.setTracks(tracks);
        showInspector(tracks.size() - 1);
        timeline.invalidate();
        refreshEmpty();
        refreshVideoPanel();
        updateTime();
        commitHistory();
    }

    private void deleteSelected() {
        int i = timeline.getSelected();
        if (i < 0 || i >= tracks.size()) return;
        tracks.remove(i);
        showInspector(-1);
        timeline.setTracks(tracks);
        timeline.invalidate();
        refreshEmpty();
        refreshVideoPanel();
        updateTime();
        commitHistory();
    }

    private void refreshEmpty() {
        emptyView.setVisibility(tracks.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void updateTime() {
        updateTime(timeline == null ? 0 : timeline.getPlayhead());
    }

    private void updateTime(double sec) {
        if (timeText != null) {
            timeText.setText(Utils.time(sec) + " / " + Utils.time(mixer.totalDuration()));
        }
        if (timelineTime != null) {
            timelineTime.setText(Utils.time(sec));
        }
        syncRangeFromTimeline();
    }

    private void refreshProjectSub() {
        if (projectSub == null) return;
        int n = tracks.size();
        String s = lastProjectName + "  ·  " + n + (n == 1 ? " pista" : " pistas");
        if (dirty) s = "● " + s;
        projectSub.setText(s);
        projectSub.setTextColor(dirty ? 0xFFFFC857 : C_MUTED);
    }

    private void setPlayingUi(boolean playing) {
        if (playIcon != null) playIcon.setIcon(playing ? Icons.PAUSE : Icons.PLAY);
        if (timeline != null) timeline.setPlaying(playing);
        try {
            if (playing) {
                getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            } else {
                getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            }
        } catch (Exception ignored) {}
    }

    // ================= biblioteca de sonidos libres =================

    private void showSoundLibrary() {
        SoundLibraryDialog.show(this, new SoundLibraryDialog.Listener() {
            @Override public void onPick(SoundLibrary.Item item) {
                addSoundFromLibrary(item);
            }
        });
    }

    private void addSoundFromLibrary(final SoundLibrary.Item item) {
        mixer.pause();
        setPlayingUi(false);
        timeline.setPlaying(false);
        showBusy("Descargando «" + item.title + "»…", false);
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    File f = SoundLibrary.download(MainActivity.this, item);
                    final Track t = AudioDecoder.decode(MainActivity.this,
                            Uri.fromFile(f), item.title);
                    t.name = item.title;
                    runOnUiThread(new Runnable() {
                        @Override public void run() { hideBusy(); addTrack(t); }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            hideBusy();
                            toast("No se pudo añadir: " + e.getMessage());
                        }
                    });
                }
            }
        }, "sound-add").start();
    }

    private void addTestTone() {
        new Thread(new Runnable() {
            @Override public void run() {
                int frames = (int) (2.0 * Mixer.SR);
                short[] pcm = new short[frames * 2];
                for (int i = 0; i < frames; i++) {
                    short v = (short) (Math.sin(2 * Math.PI * 440 * i / (double) Mixer.SR)
                            * 0.35 * 32767);
                    pcm[i * 2] = v;
                    pcm[i * 2 + 1] = v;
                }
                final Track t = new Track();
                t.name = "Tono 440 Hz";
                t.pcm = pcm;
                t.frames = frames;
                t.trimEnd = frames;
                t.computePeaks();
                runOnUiThread(new Runnable() {
                    @Override public void run() { addTrack(t); }
                });
            }
        }, "tone").start();
    }

    private void clearAll() {
        if (tracks.isEmpty()) { toast("No hay pistas"); return; }
        mixer.pause();
        setPlayingUi(false);
        timeline.setPlaying(false);
        tracks.clear();
        showInspector(-1);
        timeline.setTracks(tracks);
        applyRange(-1, -1, false);
        refreshVideoPanel();
        timeline.setPlayhead(0);
        mixer.setPlayhead(0);
        timeline.invalidate();
        refreshEmpty();
        updateTime();
        commitHistory();
    }

    private void showOverflow(View anchor) {
        final LinearLayout content = Ui.column(this);
        final Dialog d = Ui.sheet(this, content);
        content.addView(Ui.sheetHeader(this, "Más herramientas", d));

        content.addView(Ui.menuRow(this, Icons.MUSIC, "Biblioteca de sonidos",
                "Loops y efectos CC0 de Openverse", C_ACCENT, false,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { d.dismiss(); showSoundLibrary(); }
                }));
        content.addView(Ui.menuRow(this, Icons.WAVE, "Añadir tono de prueba",
                "Un pitido de 440 Hz para probar la mezcla", C_TXT_SOFT, false,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { d.dismiss(); addTestTone(); }
                }));
        content.addView(Ui.menuRow(this, Icons.VOLUME, "Volumen general",
                "Nivel de salida de toda la mezcla", C_TXT_SOFT, false,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { d.dismiss(); showMasterVolume(); }
                }));
        content.addView(Ui.menuRow(this, Icons.RANGE, "Rango del resultado",
                rangeActive() ? rangeLabel() : "Marca A y B para exportar solo un tramo",
                C_ACCENT, false, new View.OnClickListener() {
                    @Override public void onClick(View v) { d.dismiss(); showRangeSheet(); }
                }));
        content.addView(Ui.menuRow(this, Icons.SAVE, "Guardar proyecto",
                "Guarda pistas, recortes y textos", C_TXT_SOFT, false,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { d.dismiss(); saveProject(); }
                }));
        content.addView(Ui.menuRow(this, Icons.FOLDER, "Abrir proyecto",
                "Continúa donde lo dejaste", C_TXT_SOFT, false,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { d.dismiss(); openProject(); }
                }));
        content.addView(Ui.menuRow(this, Icons.TEXT, "Gestionar textos",
                texts.isEmpty() ? "Añade rótulos sobre el vídeo"
                        : texts.size() + " rótulo(s) en la línea de tiempo",
                C_TXT_SOFT, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        d.dismiss();
                        if (texts.isEmpty()) showTextDialog(null); else showTextList();
                    }
                }));
        content.addView(Ui.menuRow(this, Icons.TRASH, "Limpiar línea de tiempo",
                "Elimina todas las pistas (se puede deshacer)", C_DANGER, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { d.dismiss(); clearAll(); }
                }));
        content.addView(Ui.menuRow(this, Icons.INFO, "Acerca de Mezclador",
                "Versión, privacidad y licencias", C_TXT_SOFT, false,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { d.dismiss(); showAbout(); }
                }));

        d.show();
    }

    private void showMasterVolume() {
        final LinearLayout content = Ui.column(this);
        final Dialog d = Ui.sheet(this, content);
        content.addView(Ui.sheetHeader(this, "Volumen general", d));
        final TextView val = Ui.value(this, Math.round(mixer.getMaster() * 100) + "%");
        content.addView(Ui.valueRow(this, "Nivel de salida", val));
        final SeekBar bar = Ui.seekBar(this, 150, Math.round(mixer.getMaster() * 100),
                new SeekBar.OnSeekBarChangeListener() {
                    @Override public void onProgressChanged(SeekBar s, int p, boolean u) {
                        mixer.setMaster(p / 100f);
                        val.setText(p + "%");
                    }
                    @Override public void onStartTrackingTouch(SeekBar s) {}
                    @Override public void onStopTrackingTouch(SeekBar s) {}
                });
        content.addView(bar, lpMatchWrap());
        TextView hint = Ui.text(this, "Afecta solo a la reproducción y a la exportación; "
                + "no cambia el volumen de cada pista.", 10.5f, C_MUTED);
        hint.setPadding(0, dp(6), 0, dp(10));
        content.addView(hint);
        d.show();
    }

    private void showAbout() {
        new AlertDialog.Builder(this)
                .setTitle("Acerca de Mezclador")
                .setMessage("Editor multipista de audio y vídeo · versión 1.7\n\n"
                        + "Importa audios de WhatsApp, vídeos, música o fotos "
                        + "(PNG, JPEG, SVG…), graba con el micrófono, divide y recorta "
                        + "pistas, aplica fundidos y efectos de entrada/salida, añade "
                        + "rótulos y exporta a MP4 o WAV.\n\n"
                        + "La «Biblioteca de sonidos» usa la API pública de Openverse "
                        + "(openverse.org) y trabaja con audio con licencia CC0 "
                        + "(dominio público, uso libre).\n\n"
                        + "Tu audio y tus vídeos no salen del teléfono.")
                .setPositiveButton("Cerrar", null)
                .show();
    }

    // ================= deshacer / rehacer =================

    private void commitHistory() {
        if (restoring) return;
        history.commit(tracks, texts, timeline == null ? -1 : timeline.getSelected(),
                timeline == null ? 0 : timeline.getPlayhead());
        dirty = true;
        refreshProjectSub();
        updateUndoButtons();
    }

    private void undo() {
        uiHandler.removeCallbacks(nameCommit);
        History.State s = history.undo();
        if (s == null) { toast("Nada que deshacer"); return; }
        applyHistory(s);
    }

    private void redo() {
        uiHandler.removeCallbacks(nameCommit);
        History.State s = history.redo();
        if (s == null) { toast("Nada que rehacer"); return; }
        applyHistory(s);
    }

    private void applyHistory(History.State s) {
        restoring = true;
        try {
            mixer.pause();
            setPlayingUi(false);
            timeline.setPlaying(false);
            tracks.clear();
            for (int i = 0; i < s.tracks.size(); i++) tracks.add(s.tracks.get(i).snapshot());
            texts.clear();
            for (int i = 0; i < s.texts.size(); i++) texts.add(s.texts.get(i).copy());
            timeline.setTracks(tracks);
            int sel = (s.selected >= 0 && s.selected < tracks.size()) ? s.selected : -1;
            timeline.setSelected(sel);
            timeline.setPlayhead(s.playhead);
            mixer.setPlayhead(s.playhead);
            overlay.setItems(texts);
            overlay.setTime(s.playhead);
            timeline.setTexts(texts);
            showInspector(sel);
            refreshEmpty();
            refreshVideoPanel();
            timeline.invalidate();
            updateTime();
            dirty = true;
            refreshProjectSub();
        } finally {
            restoring = false;
        }
        updateUndoButtons();
    }

    private void updateUndoButtons() {
        if (undoBtn != null) {
            boolean on = history.canUndo();
            undoBtn.setEnabled(on);
            undoBtn.setAlpha(on ? 1f : 0.35f);
        }
        if (redoBtn != null) {
            boolean on = history.canRedo();
            redoBtn.setEnabled(on);
            redoBtn.setAlpha(on ? 1f : 0.35f);
        }
    }

    // ================= reproducción =================

    private void togglePlay() {
        if (mixer.isPlaying()) {
            playToken++;
            mixer.pause();
            setPlayingUi(false);
            timeline.setPlaying(false);
            refreshVideoPanel();
            return;
        }
        if (tracks.isEmpty()) {
            toast("Añade algún audio primero");
            return;
        }
        double from = timeline.getPlayhead();
        if (rangeActive()) {
            if (from < rangeStart - 0.01 || from >= rangeEnd - 0.02) from = rangeStart;
        } else if (from >= mixer.totalDuration() - 0.02) {
            from = 0;
        }
        startPlayback(from);
    }

    /** Arranca la reproducción en 'from' y actualiza toda la UI. */
    private void startPlayback(double from) {
        playToken++;
        mixer.setPlayhead(from);
        timeline.setPlayhead(from);
        mixer.play(from);
        setPlayingUi(true);
        refreshVideoPanel();
    }

    /** Detiene la reproducción al llegar a la marca B. */
    private void stopAtRangeEnd() {
        playToken++;
        mixer.pause();
        setPlayingUi(false);
        mixer.setPlayhead(rangeEnd);
        timeline.setPlayhead(rangeEnd);
        updateTime(rangeEnd);
        refreshVideoPanel();
        if (loopPlayback) {
            final int token = playToken;
            final double restart = rangeStart;
            uiHandler.postDelayed(new Runnable() {
                @Override public void run() {
                    if (!loopPlayback || token != playToken) return;
                    startPlayback(restart);
                }
            }, 150);
        }
    }

    // ================= importar =================

    private void pickMedia() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "audio/*", "video/*", "image/*", "application/ogg",
                "application/octet-stream", "image/svg+xml"});
        // Sin chooser: el permiso del URI se concede a quien lanza el selector.
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQ_PICK);
        } catch (ActivityNotFoundException e) {
            // Algunos lanzadores solo aparecen a través del chooser.
            try {
                startActivityForResult(Intent.createChooser(intent, "Elegir audio, vídeo o foto"), REQ_PICK);
            } catch (ActivityNotFoundException e2) {
                toast("No hay app de archivos");
            }
        }
    }

    private void importUris(final List<Uri> uris) {
        if (uris == null || uris.isEmpty()) return;
        mixer.pause();
        setPlayingUi(false);
        timeline.setPlaying(false);
        showBusy("Importando…", false);
        new Thread(new Runnable() {
            @Override public void run() {
                for (int i = 0; i < uris.size(); i++) {
                    final int n = i + 1;
                    final int total = uris.size();
                    runOnUiThread(new Runnable() {
                        @Override public void run() { busyText.setText("Importando " + n + "/" + total + "…"); }
                    });
                    try {
                        Track t;
                        try {
                            t = MediaImporter.importUri(MainActivity.this, uris.get(i));
                        } catch (Exception e) {
                            // Si el contenedor no se deja sondear, probamos foto y audio.
                            try {
                                t = ImageImporter.importImage(MainActivity.this,
                                        uris.get(i), null);
                            } catch (Exception e2) {
                                t = AudioDecoder.decode(MainActivity.this,
                                        uris.get(i), "Audio");
                            }
                        }
                        final Track ft = t;
                        runOnUiThread(new Runnable() {
                            @Override public void run() { addTrack(ft); }
                        });
                    } catch (final Throwable e) {
                        final String msg = (e instanceof OutOfMemoryError)
                                ? "demasiado largo, el móvil se queda sin memoria"
                                : (e.getMessage() != null ? e.getMessage()
                                        : e.getClass().getSimpleName());
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                toast("No se pudo importar: " + msg);
                            }
                        });
                    }
                }
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        hideBusy();
                        timeline.invalidate();
                        refreshEmpty();
                        updateTime();

                    }
                });
            }
        }, "import").start();
    }

    private void addTrack(Track t) {
        t.color = PALETTE[colorIdx++ % PALETTE.length];
        tracks.add(t);
        timeline.setTracks(tracks);
        showInspector(tracks.size() - 1);
        timeline.invalidate();
        refreshEmpty();
        refreshVideoPanel();
        updateTime();
        commitHistory();
        toast("Añadida: " + t.name);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK || resultCode != RESULT_OK || data == null) return;
        List<Uri> uris = new ArrayList<>();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                uris.add(data.getClipData().getItemAt(i).getUri());
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        // Mantener el acceso si el sistema recrea la app con el selector abierto.
        for (Uri u : uris) {
            try {
                getContentResolver().takePersistableUriPermission(u,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {}
        }
        importUris(uris);
    }

    // ================= audios compartidos =================

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        List<Uri> uris = new ArrayList<>();
        if (Intent.ACTION_SEND.equals(action)) {
            Uri u = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (u != null) uris.add(u);
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(action)) {
            ArrayList<Uri> list = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (list != null) uris.addAll(list);
        } else if (Intent.ACTION_VIEW.equals(action)) {
            Uri u = intent.getData();
            if (u != null) uris.add(u);
        }
        if (!uris.isEmpty()) {
            importUris(uris);
        }
    }

    // ================= grabar =================

    private void openRecorder() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            wantRecordAfterPermission = true;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }

        final Dialog[] holder = new Dialog[1];
        final LinearLayout content = Ui.column(this);
        content.addView(Ui.sheetHeader(this, "Grabar audio", new Runnable() {
            @Override public void run() {
                if (holder[0] != null) holder[0].dismiss();
            }
        }));

        LinearLayout statusCard = Ui.row(this);
        statusCard.setBackground(Ui.roundStroke(this, C_BG2, 14, C_LINE, 1));
        statusCard.setPadding(dp(12), dp(10), dp(12), dp(10));
        FrameLayout micIcon = new FrameLayout(this);
        micIcon.setBackground(Ui.round(this, 0x33FF4D6D, 11));
        micIcon.addView(new Icons.IconView(this, Icons.MIC, 18, 0xFFFF8DA2),
                new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
        statusCard.addView(micIcon, new LinearLayout.LayoutParams(dp(36), dp(36)));
        LinearLayout statusCol = Ui.column(this);
        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sclp.leftMargin = dp(10);
        TextView st = Ui.text(this, "Micrófono listo", 12.5f, C_TXT);
        st.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        statusCol.addView(st);
        recStatus = Ui.text(this, "Empieza en " + Utils.time(timeline.getPlayhead()),
                10.5f, C_ACCENT);
        recStatus.setPadding(0, dp(2), 0, 0);
        statusCol.addView(recStatus);
        statusCard.addView(statusCol, sclp);
        content.addView(statusCard, lpMatchWrap());

        levelView = new LevelView(this);
        levelView.setBackground(Ui.round(this, C_BG2, 12));
        LinearLayout.LayoutParams lvlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(100));
        lvlp.topMargin = dp(12);
        content.addView(levelView, lvlp);

        recTimer = new TextView(this);
        recTimer.setText("0:00.0");
        recTimer.setTextColor(C_TXT);
        recTimer.setTextSize(38);
        recTimer.setTypeface(android.graphics.Typeface.create("sans-serif-light",
                android.graphics.Typeface.NORMAL));
        recTimer.setGravity(Gravity.CENTER);
        recTimer.setPadding(0, dp(10), 0, dp(2));
        content.addView(recTimer, lpMatchWrap());

        TextView hint = Ui.text(this, "La grabación empieza en la posición del cursor.",
                10.5f, C_MUTED);
        hint.setGravity(Gravity.CENTER);
        hint.setLineSpacing(dp(2), 1f);
        hint.setPadding(dp(6), dp(4), dp(6), dp(8));
        content.addView(hint, lpMatchWrap());

        // Elegir si, mientras grabas, suena lo que ya hay en la línea de tiempo.
        content.addView(Ui.section(this, "Mientras grabas"));
        android.content.SharedPreferences prefs =
                getSharedPreferences("mezclador", MODE_PRIVATE);
        boolean headset = hasHeadphones();
        int def = prefs.contains("recMonitor")
                ? (prefs.getBoolean("recMonitor", true) ? 0 : 1)
                : (headset ? 0 : 1);
        recMonitorChoice[0] = def;
        recMonitorRow = segmented(new String[]{"Escuchar la mezcla", "Solo micrófono"},
                recMonitorChoice);
        LinearLayout.LayoutParams mlp = lpMatchWrap();
        mlp.topMargin = dp(7);
        content.addView(recMonitorRow, mlp);
        TextView monHint = Ui.text(this, "Para cantar o tocar encima. Con altavoz "
                + "puede colarse el sonido en la toma: mejor con auriculares.",
                10f, C_MUTED);
        monHint.setLineSpacing(dp(2), 1f);
        monHint.setPadding(dp(2), dp(7), dp(2), 0);
        content.addView(monHint);

        LinearLayout footer = Ui.row(this);
        TextView cancel = Ui.softButton(this, "Cancelar", C_TXT_SOFT,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { cancelRecording(); }
                });
        recToggle = Ui.softButton(this, "●  Grabar", 0xFFFF93A8,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { toggleRecording(); }
                });
        recToggle.setTextSize(15f);
        recToggle.setBackground(Ui.roundStroke(this, 0xFF3A1220, 12, 0xFF6B2236, 1));
        footer.addView(cancel, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams rtlp = new LinearLayout.LayoutParams(0,
                dp(40), 1f);
        rtlp.leftMargin = dp(8);
        footer.addView(recToggle, rtlp);

        recDialog = Ui.sheet(this, content, footer);
        holder[0] = recDialog;
        recDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface d) {
                if (recorder != null) {
                    recorder.cancel();
                    recorder = null;
                }
                stopMonitorPlayback();
            }
        });
        recDialog.show();
    }

    private void toggleRecording() {
        if (recorder != null && recorder.isRecording()) {
            Recorder r = recorder;
            int recRate = r.getSampleRate();
            short[] mono = r.stop();
            recorder = null;
            stopMonitorPlayback();
            recDialog.dismiss();
            if (mono.length < 500) {
                toast("Grabación demasiado corta");
                return;
            }
            Track t = Recorder.toTrack("Grabación " + (tracks.size() + 1), mono,
                    recRate, PALETTE[colorIdx++ % PALETTE.length]);
            // Alinea la toma con el punto de la línea de tiempo donde empezó.
            t.start = Math.max(0, recStartSec);
            addTrack(t);
        } else {
            try {
                // Grabar desde el cursor. La mezcla puede sonar o no, a elección.
                if (mixer.isPlaying()) mixer.pause();
                setPlayingUi(false);
                timeline.setPlaying(false);
                recStartSec = Math.max(0, timeline.getPlayhead());
                final boolean monitor = recMonitorChoice[0] == 0;
                getSharedPreferences("mezclador", MODE_PRIVATE).edit()
                        .putBoolean("recMonitor", monitor).apply();
                if (recStatus != null) {
                    recStatus.setText("Empieza en " + Utils.time(recStartSec));
                }
                if (recMonitorRow != null) {
                    for (int i = 0; i < recMonitorRow.getChildCount(); i++) {
                        recMonitorRow.getChildAt(i).setEnabled(false);
                    }
                }
                recorder = new Recorder();
                recorder.setLevelListener(new Recorder.Level() {
                    @Override public void onLevel(final float peak, final double seconds) {
                        if (levelView == null) return;
                        levelView.post(new Runnable() {
                            @Override public void run() {
                                levelView.push(peak);
                                recTimer.setText(Utils.time(seconds));
                                recTimer.setTextColor(C_REC);
                            }
                        });
                    }
                });
                recorder.start();
                if (monitor) startMonitorPlayback(recStartSec);
                if (recStatus != null) {
                    recStatus.setText("Captura " + (recorder.getSampleRate() / 1000)
                            + " kHz · desde " + Utils.time(recStartSec)
                            + (recMonitorPlaying ? " · escuchando la mezcla" : ""));
                }
                recToggle.setText("■  Detener");
                recToggle.setTextColor(0xFFFFFFFF);
                recToggle.setBackground(Ui.round(this, C_REC, 12));
            } catch (Exception e) {
                recorder = null;
                if (recToggle != null) recToggle.setText("●  Grabar");
                toast("Error al grabar: " + e.getMessage());
            }
        }
    }

    private void cancelRecording() {
        if (recorder != null) {
            recorder.cancel();
            recorder = null;
        }
        stopMonitorPlayback();
        if (recDialog != null) recDialog.dismiss();
    }

    /** Arranca la reproducción de la mezcla para escucharla mientras se graba. */
    private void startMonitorPlayback(double from) {
        try {
            mixer.setPreferHeadset(true);
            recMonitorPlaying = true;
            startPlayback(from);
        } catch (Exception e) {
            recMonitorPlaying = false;
            mixer.setPreferHeadset(false);
            toast("Grabando, pero no se pudo reproducir la mezcla");
        }
    }

    /** Detiene la reproducción de monitorización si la puso la grabación. */
    private void stopMonitorPlayback() {
        if (!recMonitorPlaying) return;
        recMonitorPlaying = false;
        try {
            if (mixer.isPlaying()) mixer.pause();
        } catch (Exception ignored) {}
        setPlayingUi(false);
        mixer.setPreferHeadset(false);
    }

    /** ¿Hay auriculares (cable, USB o Bluetooth) conectados? */
    private boolean hasHeadphones() {
        try {
            android.media.AudioManager am = (android.media.AudioManager)
                    getSystemService(AUDIO_SERVICE);
            if (am == null) return false;
            for (android.media.AudioDeviceInfo d
                    : am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)) {
                switch (d.getType()) {
                    case android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
                    case android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET:
                    case android.media.AudioDeviceInfo.TYPE_USB_HEADSET:
                    case android.media.AudioDeviceInfo.TYPE_USB_DEVICE:
                    case android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
                        return true;
                    default:
                        break;
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (videoPanel != null && !previewFullscreen) {
            videoPanel.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, previewHeight()));
        }
        if (previewStage != null) {
            previewStage.post(new Runnable() {
                @Override public void run() { refreshVideoPanel(); }
            });
        }
    }

    @Override
    public void onBackPressed() {
        if (previewFullscreen) { togglePreviewFullscreen(); return; }
        if (dirty && !tracks.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("Cambios sin guardar")
                    .setMessage("Si sales ahora se perderán los cambios de esta sesión. "
                            + "Puedes guardar el proyecto desde el menú «Más».")
                    .setPositiveButton("Salir", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            MainActivity.super.onBackPressed();
                        }
                    })
                    .setNegativeButton("Cancelar", null)
                    .show();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (recorder != null) cancelRecording();
        if (mixer != null && mixer.isPlaying()) {
            playToken++;
            mixer.pause();
            setPlayingUi(false);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try {
            if (preview != null) preview.release();
            if (mixer != null) mixer.pause();
        } catch (Exception ignored) {}
    }

    // ================= exportar =================

    /** Vídeo a pantalla completa sobre la app (para verlo al reproducir). */
    private void togglePreviewFullscreen() {
        if (videoTrack() == null) { toast("No hay imagen en la mezcla"); return; }
        previewFullscreen = !previewFullscreen;
        if (previewFullscreen) {
            previewLpNormal = (LinearLayout.LayoutParams) videoPanel.getLayoutParams();
            fsPrevVisibility = new int[rootLayout.getChildCount()];
            for (int i = 0; i < rootLayout.getChildCount(); i++) {
                View c = rootLayout.getChildAt(i);
                fsPrevVisibility[i] = c.getVisibility();
                if (c != videoPanel) c.setVisibility(View.GONE);
            }
            videoPanel.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            videoPanel.setPadding(0, 0, 0, 0);
            if (fsIcon != null) fsIcon.setIcon(Icons.EXIT_FULLSCREEN);
            try {
                getWindow().getDecorView().setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
            } catch (Exception ignored) {}
        } else {
            for (int i = 0; i < rootLayout.getChildCount(); i++) {
                View c = rootLayout.getChildAt(i);
                if (c == videoPanel) continue;
                c.setVisibility(fsPrevVisibility != null && i < fsPrevVisibility.length
                        ? fsPrevVisibility[i] : View.VISIBLE);
            }
            if (previewLpNormal != null) videoPanel.setLayoutParams(previewLpNormal);
            videoPanel.setPadding(dp(10), dp(3), dp(10), dp(6));
            if (fsIcon != null) fsIcon.setIcon(Icons.FULLSCREEN);
            try {
                getWindow().getDecorView().setSystemUiVisibility(0);
            } catch (Exception ignored) {}
        }
        previewStage.post(new Runnable() {
            @Override public void run() { refreshVideoPanel(); }
        });
    }

    // ================= textos =================

    private void afterTextsChanged() {
        overlay.setItems(texts);
        overlay.setTime(timeline.getPlayhead());
        timeline.setTexts(texts);
        timeline.invalidate();
        if (videoTrack() != null) refreshVideoPanel();
    }

    private void showTextDialog(final TextItem edit) {
        final boolean creating = edit == null;
        final Dialog[] holder = new Dialog[1];
        final LinearLayout content = Ui.column(this);
        content.addView(Ui.sheetHeader(this, creating ? "Texto en el vídeo" : "Editar texto",
                new Runnable() {
                    @Override public void run() {
                        if (holder[0] != null) holder[0].dismiss();
                    }
                }));

        final EditText text = Ui.field(this, "Lo que se lee sobre el vídeo",
                creating ? "" : edit.text, true);
        content.addView(text, lpMatchWrap());

        content.addView(Ui.section(this, "Entrada"));
        TextView efLabel = Ui.label(this, "Efecto");
        efLabel.setPadding(0, dp(10), 0, dp(5));
        content.addView(efLabel);
        final int[] effect = {creating ? 1 : edit.effect};
        content.addView(chipSelector(new String[]{"Ninguno", "Fundido", "Deslizar",
                "Zoom", "Escribir"}, effect), lpMatchWrap());

        TextView pLabel = Ui.label(this, "Posición");
        pLabel.setPadding(0, dp(9), 0, dp(5));
        content.addView(pLabel);
        final int[] pos = {creating ? 2 : edit.pos};
        final boolean[] posTouched = {false};
        final LinearLayout posRow = Ui.row(this);
        for (int i = 0; i < TextItem.POSITIONS.length; i++) {
            final int idx = i;
            TextView chip = Ui.chip(this, TextItem.POSITIONS[i], pos[0] == i);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    pos[0] = idx;
                    posTouched[0] = true;
                    for (int k = 0; k < posRow.getChildCount(); k++) {
                        TextView c = (TextView) posRow.getChildAt(k);
                        boolean on = k == idx;
                        c.setTextColor(on ? 0xFF04130F : C_TXT_SOFT);
                        c.setBackground(on
                                ? Ui.gradientStroke(MainActivity.this, C_ACCENT, C_ACCENT2,
                                        11, C_ACCENT, 1)
                                : Ui.roundStroke(MainActivity.this, C_PANEL2, 11, C_LINE, 1));
                    }
                }
            });
            posRow.addView(chip, Ui.chipLp(this, i > 0));
        }
        content.addView(posRow, lpMatchWrap());
        TextView posHint = Ui.label(this,
                "O arrástralo y pellizca en la vista previa para colocarlo libremente.");
        posHint.setPadding(dp(1), dp(6), 0, 0);
        content.addView(posHint);

        content.addView(Ui.divider(this));
        content.addView(Ui.section(this, "Tiempo"));
        LinearLayout r1 = Ui.row(this);
        r1.setPadding(0, dp(7), 0, 0);
        final EditText from = numericField(String.format(Locale.US, "%.1f",
                creating ? timeline.getPlayhead() : edit.start));
        final EditText dur = numericField(String.format(Locale.US, "%.1f",
                creating ? 3 : Math.max(0.3, edit.duration())));
        r1.addView(fieldCol("Desde (s)", from), new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams r1lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        r1lp.leftMargin = dp(10);
        r1.addView(fieldCol("Duración (s)", dur), r1lp);
        content.addView(r1);

        LinearLayout r2 = Ui.row(this);
        r2.setPadding(0, dp(8), 0, 0);
        final EditText fin = numericField(String.format(Locale.US, "%.1f",
                creating ? 0.3 : edit.fadeIn));
        final EditText fout = numericField(String.format(Locale.US, "%.1f",
                creating ? 0.3 : edit.fadeOut));
        r2.addView(fieldCol("Difuminar entrada (s)", fin), new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        r2lp.leftMargin = dp(10);
        r2.addView(fieldCol("Difuminar salida (s)", fout), r2lp);
        content.addView(r2);

        content.addView(Ui.divider(this));
        content.addView(Ui.section(this, "Estilo"));

        final int[] color = {creating ? 0xFFFFFFFF : edit.color};
        TextView cLabel = Ui.label(this, "Color");
        cLabel.setPadding(0, dp(9), 0, dp(6));
        content.addView(cLabel);
        final LinearLayout colors = Ui.row(this);
        for (int i = 0; i < TEXT_COLORS.length; i++) {
            final int col = TEXT_COLORS[i];
            final View sw = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(col);
            g.setStroke(dp(2), col == color[0] ? C_ACCENT : 0x55FFFFFF);
            sw.setBackground(g);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(26), dp(26));
            slp.rightMargin = dp(8);
            sw.setLayoutParams(slp);
            sw.setClickable(true);
            sw.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    color[0] = col;
                    for (int k = 0; k < colors.getChildCount(); k++) {
                        View c = colors.getChildAt(k);
                        GradientDrawable gg = (GradientDrawable) c.getBackground();
                        gg.setColor(TEXT_COLORS[k]);
                        gg.setStroke(dp(2), TEXT_COLORS[k] == col ? C_ACCENT : 0x55FFFFFF);
                    }
                }
            });
            colors.addView(sw);
        }
        content.addView(colors);

        final int[] size = {Math.min(400,
                Math.round((creating ? 0.075f : edit.sizePct) * 1000))};
        final TextView sizeVal = Ui.value(this, String.format(Locale.US, "%.1f%%", size[0] / 10f));
        LinearLayout sizeRow = Ui.valueRow(this, "Tamaño", sizeVal);
        sizeRow.setPadding(0, dp(11), 0, 0);
        content.addView(sizeRow);
        SeekBar sizeBar = Ui.seekBar(this, 400, size[0], new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) {
                size[0] = Math.max(35, p);
                sizeVal.setText(String.format(Locale.US, "%.1f%%", size[0] / 10f));
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        content.addView(sizeBar, lpMatchWrap());

        content.addView(Ui.divider(this));
        content.addView(Ui.section(this, "Tipografía y efectos"));

        final int[] font = {creating ? 0 : edit.font};
        TextView fontLbl = Ui.label(this, "Tipo de letra");
        fontLbl.setPadding(0, dp(8), 0, dp(5));
        content.addView(fontLbl);
        content.addView(chipSelector(TextItem.FONTS, font), lpMatchWrap());

        final int[] tfx = {creating ? 0 : edit.textFx};
        TextView tfxLbl = Ui.label(this, "Efecto de letra");
        tfxLbl.setPadding(0, dp(10), 0, dp(5));
        content.addView(tfxLbl);
        content.addView(chipSelector(TextItem.FX, tfx), lpMatchWrap());

        final int[] alignSel = {creating ? 1 : edit.align};
        TextView alLbl = Ui.label(this, "Alineación");
        alLbl.setPadding(0, dp(10), 0, dp(5));
        content.addView(alLbl);
        content.addView(chipSelector(TextItem.ALIGNS, alignSel), lpMatchWrap());

        final boolean[] upper = {creating ? false : edit.upper};
        final TextView upperChip = Ui.chip(this, "MAYÚSCULAS", upper[0]);
        upperChip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                upper[0] = !upper[0];
                upperChip.setTextColor(upper[0] ? 0xFF07110E : C_TXT_SOFT);
                upperChip.setBackground(upper[0]
                        ? Ui.gradientStroke(MainActivity.this, C_ACCENT, C_ACCENT2,
                                11, C_ACCENT, 1)
                        : Ui.roundStroke(MainActivity.this, C_PANEL2, 11, C_LINE, 1));
            }
        });
        LinearLayout upperRow = Ui.row(this);
        upperRow.setPadding(0, dp(10), 0, 0);
        upperRow.addView(upperChip);
        content.addView(upperRow);

        final int[] spacing = {Math.min(30,
                Math.round((creating ? 0f : edit.letterSpacing) * 100f))};
        final TextView spVal = Ui.value(this,
                String.format(Locale.US, "%.2f", spacing[0] / 100f));
        content.addView(Ui.valueRow(this, "Espaciado", spVal));
        SeekBar spBar = Ui.seekBar(this, 30, spacing[0],
                new SeekBar.OnSeekBarChangeListener() {
                    @Override public void onProgressChanged(SeekBar s, int p, boolean u) {
                        spacing[0] = p;
                        spVal.setText(String.format(Locale.US, "%.2f", p / 100f));
                    }
                    @Override public void onStartTrackingTouch(SeekBar s) {}
                    @Override public void onStopTrackingTouch(SeekBar s) {}
                });
        content.addView(spBar, lpMatchWrap());

        final int[] boxStyle = {creating ? 1 : edit.boxStyle};
        TextView boxLbl = Ui.label(this, "Fondo");
        boxLbl.setPadding(0, dp(10), 0, dp(5));
        content.addView(boxLbl);
        content.addView(chipSelector(TextItem.BOXES, boxStyle), lpMatchWrap());

        final int[] opacity = {Math.max(10, Math.min(100,
                Math.round((creating ? 1f : edit.opacity) * 100f)))};
        final TextView opVal = Ui.value(this, opacity[0] + " %");
        content.addView(Ui.valueRow(this, "Opacidad", opVal));
        SeekBar opBar = Ui.seekBar(this, 100, opacity[0],
                new SeekBar.OnSeekBarChangeListener() {
                    @Override public void onProgressChanged(SeekBar s, int p, boolean u) {
                        opacity[0] = Math.max(10, p);
                        opVal.setText(opacity[0] + " %");
                    }
                    @Override public void onStartTrackingTouch(SeekBar s) {}
                    @Override public void onStopTrackingTouch(SeekBar s) {}
                });
        content.addView(opBar, lpMatchWrap());

        content.addView(Ui.divider(this));

        LinearLayout buttons = Ui.row(this);
        TextView cancel = Ui.softButton(this, "Cancelar", C_TXT_SOFT, new View.OnClickListener() {
            @Override public void onClick(View v) { holder[0].dismiss(); }
        });
        buttons.addView(cancel, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (!creating) {
            TextView del = Ui.softButton(this, "Borrar", 0xFFFF8DA2, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    for (int i = 0; i < texts.size(); i++) {
                        if (texts.get(i) == edit) { texts.remove(i); break; }
                    }
                    afterTextsChanged();
                    commitHistory();
                    holder[0].dismiss();
                    toast("Texto borrado");
                }
            });
            del.setBackground(Ui.roundStroke(this, 0xFF2A111A, 12, 0xFF4A2030, 1));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            dlp.leftMargin = dp(8);
            buttons.addView(del, dlp);
        }

        LinearLayout save = Ui.primaryButton(this, Icons.CHECK,
                creating ? "Añadir" : "Guardar", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        String msg = text.getText().toString().trim();
                        if (msg.isEmpty()) { toast("Escribe algo"); return; }
                        TextItem it = creating ? new TextItem() : edit;
                        it.text = msg;
                        it.effect = effect[0];
                        it.pos = pos[0];
                        // Elegir un sitio de la lista quita la posición libre.
                        if (creating || posTouched[0]) {
                            it.x = -1f;
                            it.y = -1f;
                        }
                        it.start = Math.max(0, parseDouble(from.getText().toString(), 0));
                        it.end = it.start + Math.max(0.3,
                                parseDouble(dur.getText().toString(), 3));
                        it.fadeIn = Math.max(0, parseDouble(fin.getText().toString(), 0));
                        it.fadeOut = Math.max(0, parseDouble(fout.getText().toString(), 0));
                        it.color = color[0];
                        it.sizePct = size[0] / 1000f;
                        it.font = font[0];
                        it.textFx = tfx[0];
                        it.align = alignSel[0];
                        it.upper = upper[0];
                        it.letterSpacing = spacing[0] / 100f;
                        it.boxStyle = boxStyle[0];
                        it.opacity = opacity[0] / 100f;
                        if (creating) texts.add(it);
                        afterTextsChanged();
                        commitHistory();
                        holder[0].dismiss();
                        toast(creating ? "Texto añadido" : "Texto actualizado");
                    }
                });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, dp(36), 1f);
        slp.leftMargin = dp(8);
        buttons.addView(save, slp);
        final Dialog d = Ui.sheet(this, content, buttons);
        holder[0] = d;
        d.show();
    }

    private EditText numericField(String value) {
        EditText e = Ui.field(this, "", value, false);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        return e;
    }

    private LinearLayout fieldCol(String label, View field) {
        LinearLayout c = Ui.column(this);
        TextView t = Ui.label(this, label);
        t.setPadding(0, 0, 0, dp(4));
        c.addView(t);
        c.addView(field, lpMatchWrap());
        return c;
    }

    /** Fila de chips de selección única con desplazamiento horizontal. */
    private android.widget.HorizontalScrollView chipSelector(final String[] options,
                                                             final int[] state) {
        return chipSelector(options, state, null);
    }

    /** Igual, pero avisa al cambiar para aplicar el ajuste al momento. */
    private android.widget.HorizontalScrollView chipSelector(final String[] options,
                                                             final int[] state,
                                                             final Runnable onChange) {
        android.widget.HorizontalScrollView sc = new android.widget.HorizontalScrollView(this);
        sc.setHorizontalScrollBarEnabled(false);
        sc.setOverScrollMode(View.OVER_SCROLL_NEVER);
        final LinearLayout row = Ui.row(this);
        for (int i = 0; i < options.length; i++) {
            final int idx = i;
            TextView chip = Ui.chip(this, options[i], state[0] == i);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(6);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    state[0] = idx;
                    for (int k = 0; k < row.getChildCount(); k++) {
                        TextView c = (TextView) row.getChildAt(k);
                        styleChip(c, k == idx);
                    }
                    if (onChange != null) onChange.run();
                }
            });
            row.addView(chip);
        }
        sc.addView(row, new android.widget.HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return sc;
    }

    /** Segmentos de igual ancho para opciones cortas (formato, resolución…). */
    private LinearLayout segmented(final String[] options, final int[] state) {
        final LinearLayout row = Ui.row(this);
        for (int i = 0; i < options.length; i++) {
            final int idx = i;
            TextView chip = Ui.chip(this, options[i], state[0] == i);
            LinearLayout.LayoutParams lp = Ui.chipLp(this, i > 0);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    state[0] = idx;
                    for (int k = 0; k < row.getChildCount(); k++) {
                        styleChip((TextView) row.getChildAt(k), k == idx);
                    }
                }
            });
            row.addView(chip);
        }
        return row;
    }

    private void styleChip(TextView t, boolean selected) {
        t.setTextColor(selected ? 0xFF07110E : C_TXT_SOFT);
        t.setBackground(selected
                ? Ui.gradientStroke(this, C_ACCENT, C_ACCENT2, 11, C_ACCENT, 1)
                : Ui.roundStroke(this, C_PANEL2, 11, C_LINE, 1));
    }

    private void showTextList() {
        if (texts.isEmpty()) { toast("No hay textos"); return; }
        final LinearLayout content = Ui.column(this);
        final Dialog d = Ui.sheet(this, content);
        content.addView(Ui.sheetHeader(this, "Textos del proyecto", d));

        for (int i = 0; i < texts.size(); i++) {
            final TextItem it = texts.get(i);
            LinearLayout row = Ui.row(this);
            row.setPadding(dp(2), dp(8), dp(2), dp(8));
            row.setClickable(true);
            Ui.ripple(row);

            FrameLayout box = new FrameLayout(this);
            box.setBackground(Ui.round(this, withAlphaLocal(Ui.WARN, 30), 10));
            box.setLayoutParams(new LinearLayout.LayoutParams(dp(32), dp(32)));
            Icons.IconView iv = new Icons.IconView(this, Icons.TEXT, 16, Ui.WARN);
            box.addView(iv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            row.addView(box);

            LinearLayout col = Ui.column(this);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            clp.leftMargin = dp(10);
            String msg = it.text == null ? "" : it.text;
            if (msg.length() > 40) msg = msg.substring(0, 40) + "…";
            TextView title = Ui.text(this, msg, 13f, C_TXT);
            title.setSingleLine(true);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            col.addView(title);
            TextView sub = Ui.text(this, Utils.time(it.start) + "  ·  "
                    + Utils.time(it.duration()) + "  ·  " + TextItem.EFFECTS[it.effect],
                    10.5f, C_MUTED);
            sub.setPadding(0, dp(2), 0, 0);
            col.addView(sub);
            row.addView(col, clp);

            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    d.dismiss();
                    showTextDialog(it);
                }
            });
            FrameLayout del = Ui.iconButton(this, Icons.TRASH, 14, 0xFFFF8DA2, 0, 9,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            texts.remove(it);
                            afterTextsChanged();
                            commitHistory();
                            d.dismiss();
                            if (!texts.isEmpty()) {
                                uiHandler.postDelayed(new Runnable() {
                                    @Override public void run() { showTextList(); }
                                }, 250);
                            }
                        }
                    });
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(30), dp(30));
            dlp.leftMargin = dp(6);
            row.addView(del, dlp);
            content.addView(row, lpMatchWrap());
        }

        content.addView(Ui.divider(this));
        LinearLayout add = Ui.primaryButton(this, Icons.PLUS, "Añadir otro texto",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        d.dismiss();
                        showTextDialog(null);
                    }
                });
        content.addView(add, lpMatchWrap());
        d.show();
    }

    private static int withAlphaLocal(int color, int a) {
        return (color & 0x00FFFFFF) | (a << 24);
    }

    private static double parseDouble(String s, double fallback) {
        try { return Double.parseDouble(s.trim().replace(',', '.')); }
        catch (Exception e) { return fallback; }
    }

    // ================= proyectos =================

    private void saveProject() {
        if (tracks.isEmpty()) { toast("No hay pistas que guardar"); return; }
        final EditText name = Ui.field(this, "Nombre del proyecto", lastProjectName, false);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(4), dp(20), dp(4));
        box.addView(name, lpMatchWrap());
        new AlertDialog.Builder(this)
                .setTitle("Guardar proyecto")
                .setView(box)
                .setPositiveButton("Guardar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        final String n = name.getText().toString().trim();
                        if (n.isEmpty()) { toast("Pon un nombre"); return; }
                        showBusy("Guardando…", false);
                        new Thread(new Runnable() {
                            @Override public void run() {
                                try {
                                    ProjectStore.save(MainActivity.this, n, tracks, texts, rangeStart, rangeEnd);
                                    lastProjectName = n;
                                    runOnUiThread(new Runnable() {
                                        @Override public void run() {
                                            hideBusy();
                                            dirty = false;
                                            refreshProjectSub();
                                            toast("Proyecto guardado: " + n);
                                        }
                                    });
                                } catch (final Exception e) {
                                    runOnUiThread(new Runnable() {
                                        @Override public void run() {
                                            hideBusy();
                                            toast("No se pudo guardar: " + e.getMessage());
                                        }
                                    });
                                }
                            }
                        }, "project-save").start();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void openProject() {
        final List<File> files = ProjectStore.list(this);
        if (files.isEmpty()) { toast("No hay proyectos guardados"); return; }
        final SimpleDateFormat df = new SimpleDateFormat("dd/MM HH:mm", Locale.US);
        String[] names = new String[files.size()];
        for (int i = 0; i < files.size(); i++) {
            File f = files.get(i);
            names[i] = ProjectStore.displayName(f) + "  ·  " + df.format(new Date(f.lastModified()));
        }
        new AlertDialog.Builder(this)
                .setTitle("Abrir proyecto")
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        loadProject(files.get(which));
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void loadProject(final File f) {
        showBusy("Abriendo «" + ProjectStore.displayName(f) + "»…", false);
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final ProjectStore.Loaded l = ProjectStore.open(MainActivity.this, f);
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            hideBusy();
                            lastProjectName = ProjectStore.displayName(f);
                            dirty = false;
                            refreshProjectSub();
                            applyLoaded(l);
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            hideBusy();
                            toast("No se pudo abrir: " + e.getMessage());
                        }
                    });
                }
            }
        }, "project-open").start();
    }

    private void applyLoaded(ProjectStore.Loaded l) {
        mixer.pause();
        setPlayingUi(false);
        timeline.setPlaying(false);
        tracks.clear();
        tracks.addAll(l.tracks);
        texts.clear();
        texts.addAll(l.texts);
        colorIdx = tracks.size();
        showInspector(-1);
        timeline.setTracks(tracks);
        timeline.setRange(l.rangeStart, l.rangeEnd);
        rangeStart = timeline.getRangeStart();
        rangeEnd = timeline.getRangeEnd();
        updateRangeUi();
        timeline.setPlayhead(0);
        mixer.setPlayhead(0);
        timeline.invalidate();
        refreshEmpty();
        refreshVideoPanel();
        overlay.setItems(texts);
        timeline.setTexts(texts);
        updateTime();
        history.reset(tracks, texts, timeline.getSelected(), timeline.getPlayhead());
        updateUndoButtons();
        toast("Proyecto abierto · " + tracks.size() + " pistas");
        if (!l.warnings.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (String w : l.warnings) sb.append("· ").append(w).append("\n");
            new AlertDialog.Builder(this)
                    .setTitle("Algunas pistas no se pudieron cargar")
                    .setMessage(sb.toString())
                    .setPositiveButton("Cerrar", null)
                    .show();
        }
    }

    // ================= exportar: opciones =================

    private void showExportOptions() {
        if (tracks.isEmpty()) { toast("Añade alguna pista primero"); return; }
        final boolean hasVideo = videoTrack() != null;

        final Dialog[] holder = new Dialog[1];
        final LinearLayout content = Ui.column(this);
        content.addView(Ui.sheetHeader(this, "Exportar mezcla", new Runnable() {
            @Override public void run() {
                if (holder[0] != null) holder[0].dismiss();
            }
        }));

        String stamp = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date());
        final EditText nameField = Ui.field(this, "Nombre del archivo",
                "Mezcla_" + stamp, false);
        content.addView(nameField, lpMatchWrap());

        if (rangeActive()) {
            TextView r = Ui.text(this, "Solo se exportará el rango  A "
                    + Utils.time(rangeStart) + "  –  B " + Utils.time(rangeEnd),
                    11f, C_ACCENT);
            r.setPadding(dp(11), dp(8), dp(11), dp(8));
            r.setBackground(Ui.roundStroke(this, 0xFF0E2A25, 11, 0xFF1D5A50, 1));
            LinearLayout.LayoutParams rlp = lpMatchWrap();
            rlp.topMargin = dp(8);
            content.addView(r, rlp);
        }

        content.addView(Ui.section(this, "Formato"));
        final int[] format = {0};
        LinearLayout fmtRow = hasVideo
                ? segmented(new String[]{"MP4 · vídeo", "WAV · audio"}, format)
                : segmented(new String[]{"WAV · audio"}, format);
        content.addView(fmtRow, lpMatchWrap());

        final int[] res = {0};
        final LinearLayout resBox = Ui.column(this);
        TextView resLabel = Ui.section(this, "Resolución del vídeo");
        resLabel.setPadding(0, dp(12), 0, dp(6));
        resBox.addView(resLabel);
        resBox.addView(segmented(new String[]{"Original", "1080p", "720p", "480p"}, res));
        if (hasVideo) content.addView(resBox, lpMatchWrap());

        content.addView(Ui.section(this, "Calidad del audio"));
        final int[] qual = {2};
        content.addView(segmented(new String[]{"96", "128", "160", "192 kbps"}, qual),
                lpMatchWrap());

        TextView hint = Ui.text(this, "Se guardará en Descargas/Mezclador. "
                + "El MP4 incluye la imagen y la mezcla de audio; el WAV es sin pérdida.",
                10.5f, C_MUTED);
        hint.setLineSpacing(dp(2), 1f);
        hint.setPadding(0, dp(12), 0, dp(12));
        content.addView(hint);

        LinearLayout buttons = Ui.row(this);
        TextView cancel = Ui.softButton(this, "Cancelar", C_TXT_SOFT, new View.OnClickListener() {
            @Override public void onClick(View v) { holder[0].dismiss(); }
        });
        buttons.addView(cancel, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout go = Ui.primaryButton(this, Icons.EXPORT, "Exportar",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        boolean mp4 = hasVideo && format[0] == 0;
                        int minSide = 0;
                        switch (res[0]) {
                            case 1: minSide = 1080; break;
                            case 2: minSide = 720; break;
                            case 3: minSide = 480; break;
                        }
                        int outW = 0, outH = 0;
                        if (mp4 && minSide > 0) {
                            Track vt = largestVisual();
                            int vw = vt != null && vt.visualWidth() > 0
                                    ? vt.visualWidth() : 1920;
                            int vh = vt != null && vt.visualHeight() > 0
                                    ? vt.visualHeight() : 1080;
                            double sc = minSide / (double) Math.min(vw, vh);
                            if (sc > 1) sc = 1;
                            outW = ((int) Math.round(vw * sc)) & ~1;
                            outH = ((int) Math.round(vh * sc)) & ~1;
                        }
                        int br = new int[]{96000, 128000, 160000, 192000}[qual[0]];
                        String base = nameField.getText().toString().trim()
                                .replaceAll("[\\\\/:*?\"<>|]", "_");
                        if (base.toLowerCase(Locale.US).endsWith(".mp4"))
                            base = base.substring(0, base.length() - 4);
                        if (base.toLowerCase(Locale.US).endsWith(".wav"))
                            base = base.substring(0, base.length() - 4);
                        if (base.isEmpty()) base = "Mezcla";
                        holder[0].dismiss();
                        exportMix(mp4, outW, outH, br, base);
                    }
                });
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(0, dp(36), 1f);
        glp.leftMargin = dp(8);
        buttons.addView(go, glp);
        final Dialog d = Ui.sheet(this, content, buttons);
        holder[0] = d;
        d.show();
    }

    private void exportMix(final boolean mp4, final int outW, final int outH,
                           final int audioBitrate, final String baseName) {
        if (tracks.isEmpty()) {
            toast("Añade algún audio primero");
            return;
        }
        mixer.pause();
        setPlayingUi(false);

        final boolean withVideo = mp4 && videoTrack() != null;
        final boolean ranged = rangeActive();
        final double fromSec = ranged ? rangeStart : 0;
        final double toSec = ranged ? rangeEnd : mixer.totalDuration();
        if (toSec <= fromSec + 0.02) {
            toast("El rango de exportación está vacío");
            return;
        }
        final String name = baseName + (withVideo ? ".mp4" : ".wav");
        final String mime = withVideo ? "video/mp4" : "audio/wav";

        showBusy(ranged ? "Preparando el rango…" : "Preparando exportación…", true);
        new Thread(new Runnable() {
            @Override public void run() {
                OutputStream os = null;
                Uri uri = null;
                String path = null;
                try {
                    if (Build.VERSION.SDK_INT >= 29) {
                        ContentValues cv = new ContentValues();
                        cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                        cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                        cv.put(MediaStore.MediaColumns.RELATIVE_PATH,
                                Environment.DIRECTORY_DOWNLOADS + "/Mezclador");
                        cv.put(MediaStore.MediaColumns.IS_PENDING, 1);
                        uri = getContentResolver().insert(
                                MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                        if (uri != null) os = getContentResolver().openOutputStream(uri);
                        path = "Descargas/Mezclador/" + name;
                    }
                    if (os == null) {
                        File dir = new File(Environment.getExternalStoragePublicDirectory(
                                Environment.DIRECTORY_DOWNLOADS), "Mezclador");
                        if (!dir.exists()) dir.mkdirs();
                        File f = new File(dir, name);
                        os = new FileOutputStream(f);
                        path = f.getAbsolutePath();
                    }

                    final OutputStream fos = os;
                    if (withVideo) {
                        Mp4Exporter.export(MainActivity.this, mixer, tracks, texts,
                                outW, outH, 30, audioBitrate, fromSec, toSec, fos,
                                new Mp4Exporter.Progress() {
                                    @Override public void onProgress(final float fraction) {
                                        runOnUiThread(new Runnable() {
                                            @Override public void run() {
                                                showExportProgress(fraction);
                                            }
                                        });
                                    }
                                });
                    } else {
                        mixer.renderRangeToWav(fos, fromSec, toSec, new Mixer.Progress() {
                            @Override public void onProgress(final float fraction) {
                                runOnUiThread(new Runnable() {
                                    @Override public void run() {
                                        showExportProgress(fraction);
                                    }
                                });
                            }
                        });
                    }
                    os.flush();
                    os.close();

                    if (Build.VERSION.SDK_INT >= 29 && uri != null) {
                        ContentValues cv = new ContentValues();
                        cv.put(MediaStore.MediaColumns.IS_PENDING, 0);
                        getContentResolver().update(uri, cv, null, null);
                    } else if (path != null) {
                        MediaScannerConnection.scanFile(MainActivity.this,
                                new String[]{path}, new String[]{mime}, null);
                    }

                    lastExportUri = uri;
                    lastExportPath = path;
                    lastExportMime = mime;
                    final String fp = path;
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            hideBusy();
                            showExportDone(fp);
                        }
                    });
                } catch (final Exception e) {
                    try { if (os != null) os.close(); } catch (Exception ignored) {}
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            hideBusy();
                            toast("Error al exportar: " + e.getMessage());
                        }
                    });
                }
            }
        }, "export").start();
    }

    private void showExportProgress(float fraction) {
        if (busyText == null) return;
        int pct = Math.max(0, Math.min(100, Math.round(fraction * 100f)));
        busyText.setText("Exportando… " + pct + "%");
        if (busyBar != null) busyBar.setProgress((int) (fraction * 1000));
    }

    private void showExportDone(final String path) {
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle("Mezcla guardada")
                .setMessage("Archivo: " + path + "\n\nYa puedes compartirlo o abrirlo "
                        + "desde tu galería o reproductor.")
                .setPositiveButton("Compartir", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { shareExport(); }
                })
                .setNeutralButton("Abrir", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { openExport(); }
                })
                .setNegativeButton("Cerrar", null);
        b.show();
    }

    private void openExport() {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setType(lastExportMime);
            if (lastExportUri != null) {
                i.setDataAndType(lastExportUri, lastExportMime);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } else if (lastExportPath != null) {
                i.setDataAndType(Uri.fromFile(new File(lastExportPath)), lastExportMime);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } else {
                toast("No hay archivo para abrir");
                return;
            }
            startActivity(i);
        } catch (Exception e) {
            toast("No hay app para abrir este formato");
        }
    }

    private void shareExport() {
        try {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType(lastExportMime);
            if (lastExportUri != null) {
                i.putExtra(Intent.EXTRA_STREAM, lastExportUri);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } else if (lastExportPath != null) {
                i.putExtra(Intent.EXTRA_STREAM, Uri.fromFile(new File(lastExportPath)));
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } else {
                toast("No hay archivo para compartir");
                return;
            }
            startActivity(Intent.createChooser(i, "Compartir mezcla"));
        } catch (Exception e) {
            toast("No se pudo compartir");
        }
    }

    // ================= busy / permisos =================

    private void showBusy(String text, boolean determinate) {
        if (busyDialog != null && busyDialog.isShowing()) {
            busyText.setText(text);
            busyBar.setVisibility(determinate ? View.VISIBLE : View.GONE);
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(16), dp(20), dp(10));
        busyText = new TextView(this);
        busyText.setText(text);
        busyText.setTextColor(C_TXT);
        busyText.setTextSize(14);
        box.addView(busyText, lpMatchWrap());
        busyBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        busyBar.setMax(1000);
        busyBar.setProgress(0);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(14);
        busyBar.setVisibility(determinate ? View.VISIBLE : View.GONE);
        try { busyBar.getProgressDrawable().setTint(C_ACCENT); } catch (Exception ignored) {}
        box.addView(busyBar, plp);
        busyDialog = new AlertDialog.Builder(this).setView(box).setCancelable(false).create();
        busyDialog.show();
    }

    private void hideBusy() {
        if (busyDialog != null && busyDialog.isShowing()) busyDialog.dismiss();
        busyDialog = null;
    }

    private void requestPermissionsIfNeeded() {
        // El micrófono se pide solo al pulsar Grabar; en Android moderno no hace
        // falta ningún permiso de almacenamiento.
        if (Build.VERSION.SDK_INT < 29
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_MIC);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_MIC) return;
        boolean ok = grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (wantRecordAfterPermission) {
            wantRecordAfterPermission = false;
            if (ok) openRecorder();
            else toast("Sin micrófono no se puede grabar");
        }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    // ================= medidor de nivel =================

    /** Vista sencilla que dibuja un medidor de barras para la grabación. */
    public static class LevelView extends View {
        private final float[] bars = new float[64];
        private int head = 0;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        public LevelView(Context c) {
            super(c);
            p.setColor(0xFFF43F5E);
        }

        public void push(float peak) {
            bars[head] = Math.min(1f, peak * 1.6f);
            head = (head + 1) % bars.length;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth(), h = getHeight();
            p.setColor(0xFF0A0C11);
            canvas.drawRect(0, 0, w, h, p);
            int n = bars.length;
            float bw = w / (float) n;
            for (int i = 0; i < n; i++) {
                float v = bars[(head + i) % n];
                float bh = v * (h - 8);
                p.setColor(Color.HSVToColor(new float[]{((1 - v) * 120f), 0.75f, 0.95f}));
                canvas.drawRect(i * bw + 1, h - 4 - bh, (i + 1) * bw - 1, h - 4, p);
            }
        }
    }
}
