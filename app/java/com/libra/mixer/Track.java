package com.libra.mixer;

import android.graphics.Bitmap;
import android.net.Uri;

/**
 * Una pista de la mezcla: audio y, opcionalmente, el vídeo del que procede.
 * Si {@link #videoUri} no es null, la pista aporta imagen además de sonido.
 */
public class Track {

    public static final int PEAKS_PER_SEC = 200;

    public String name = "Audio";
    /** De dónde salió la pista (para guardar el proyecto y volver a cargarla). */
    public Uri sourceUri;
    /** PCM intercalado estéreo a Mixer.SR, 16 bits. */
    public short[] pcm = new short[0];
    public int frames = 0;

    /** Posición en la línea de tiempo (segundos). */
    public double start = 0;
    /** Recorte dentro del audio original (frames). */
    public int trimStart = 0;
    public int trimEnd = 0;

    public float gain = 1f;
    public boolean mute = false;
    /** Si hay alguna pista en solo, las demás se silencian. */
    public boolean solo = false;
    /** Pista bloqueada: se puede seleccionar pero no mover ni recortar. */
    public boolean lock = false;
    /** Repite el audio recortado varias veces seguidas. */
    public boolean loop = false;
    /** Número de repeticiones del bucle (1 = sin repetición). */
    public int loopCount = 1;
    public float fadeIn = 0f;   // segundos
    public float fadeOut = 0f;  // segundos
    public int color = 0xFF22D3EE;

    // ----- efectos de entrada y salida de la imagen -----
    public static final int FX_FADE = 0;
    public static final int FX_SLIDE_LEFT = 1;
    public static final int FX_SLIDE_RIGHT = 2;
    public static final int FX_SLIDE_UP = 3;
    public static final int FX_ZOOM = 4;
    public static final String[] FX_LABELS = {
            "Fundido", "Deslizar ←", "Deslizar →", "Deslizar ↑", "Zoom"};
    /** Efecto aplicado durante el fundido de entrada. */
    public int enterFx = FX_FADE;
    /** Efecto aplicado durante el fundido de salida. */
    public int exitFx = FX_FADE;

    public float[] peakMin = new float[0];
    public float[] peakMax = new float[0];

    // ----- vídeo (opcional) -----
    /** Archivo original del vídeo; null si la pista es solo audio. */
    public Uri videoUri;
    public int videoW = 0;
    public int videoH = 0;
    /** Grados de rotación del vídeo (0/90/180/270). */
    public int videoRotation = 0;
    /** Duración del archivo de vídeo en segundos. */
    public double videoDurationSec = 0;
    /** Miniaturas para dibujar la pista de vídeo (null si no hay). */
    public Bitmap[] thumbs;
    /** Segundos entre miniaturas. */
    public double thumbStep = 1;

    // ----- imagen fija (opcional) -----
    /** Archivo original de la foto (PNG, JPEG, SVG…), si la pista es una imagen. */
    public Uri imageUri;
    /** Imagen ya decodificada, lista para dibujar. */
    public Bitmap imageBmp;
    /** Miniatura pequeña para la línea de tiempo. */
    public Bitmap imageThumb;
    public int imageW = 0;
    public int imageH = 0;
    /**
     * Colocación de la imagen sobre el lienzo: centro normalizado (0..1) y
     * escala sobre el encaje original (1 = ocupa el lienzo entero).
     */
    public float imgX = 0.5f;
    public float imgY = 0.5f;
    public float imgScale = 1f;
    /** Opacidad de la foto (0..1). */
    public float imgAlpha = 1f;

    // ----- estilo de la foto -----
    public static final int SHAPE_RECT = 0;
    public static final int SHAPE_ROUND = 1;
    public static final int SHAPE_CIRCLE = 2;
    public static final String[] SHAPES = {"Rectángulo", "Redondeado", "Elipse"};
    /** Forma de la foto: rectángulo, esquinas redondeadas o círculo. */
    public int imgShape = SHAPE_RECT;
    /** Grosor del borde en milésimas del lado menor (0 = sin borde). */
    public int imgBorder = 0;
    public int imgBorderColor = 0xFFFFFFFF;
    public static final int SHADOW_NONE = 0;
    public static final int SHADOW_SOFT = 1;
    public static final int SHADOW_HARD = 2;
    /** Sombra de la foto: ninguna, suave (difuminada) o dura. */
    public int imgShadow = SHADOW_NONE;
    /** Relieve 3D: silueta extruida hacia abajo-derecha. */
    public boolean img3d = false;

    public boolean hasVideo() {
        return videoUri != null;
    }

    public boolean hasImage() {
        return imageBmp != null || imageUri != null;
    }

    /** La pista aporta imagen, sea vídeo o foto. */
    public boolean hasVisual() {
        return hasVideo() || hasImage();
    }

    /** Tamaño de la imagen que aporta la pista (0 si es solo audio). */
    public int visualWidth() {
        if (hasImage() && imageW > 0) return imageW;
        return videoW;
    }

    public int visualHeight() {
        if (hasImage() && imageH > 0) return imageH;
        return videoH;
    }

    /** Tipo legible para la interfaz. */
    public String typeLabel() {
        if (hasImage()) return "Imagen";
        if (hasVideo()) return "Vídeo";
        return "Audio";
    }

    private static float clamp01(double v) {
        if (v <= 0) return 0f;
        if (v >= 1) return 1f;
        return (float) v;
    }

    /** 0..1 durante el fundido de entrada (1 si no hay fundido). */
    public float enterProgressAt(double localSec) {
        if (fadeIn <= 0f) return 1f;
        return clamp01(localSec / fadeIn);
    }

    /** 0..1 durante el fundido de salida (1 si no hay fundido). */
    public float exitProgressAt(double localSec) {
        double d = duration();
        if (fadeOut <= 0f || d <= 0) return 1f;
        return clamp01((d - localSec) / fadeOut);
    }

    /** Opacidad de la imagen (fundido), de 0 a 1. */
    public float visAlphaAt(double localSec) {
        return Math.min(enterProgressAt(localSec), exitProgressAt(localSec));
    }

    /**
     * Efecto visual en un instante local a la pista. Rellena 'out' con
     * {opacidad, desplazamiento X, desplazamiento Y, escala}. Los desplazamientos
     * son una fracción del tamaño del lienzo; la escala se aplica sobre el centro.
     */
    public void visualAt(double localSec, float[] out) {
        float ein = enterProgressAt(localSec);
        float eout = exitProgressAt(localSec);
        float alpha = Math.min(ein, eout);
        float dx = 0f, dy = 0f, scale = 1f;
        if (ein < 1f && enterFx != FX_FADE) {
            float q = 1f - smooth(ein);
            switch (enterFx) {
                case FX_SLIDE_LEFT: dx = -q; break;
                case FX_SLIDE_RIGHT: dx = q; break;
                case FX_SLIDE_UP: dy = -q; break;
                case FX_ZOOM: scale = 1f - 0.28f * q; break;
                default: break;
            }
        } else if (eout < 1f && exitFx != FX_FADE) {
            float q = 1f - smooth(eout);
            switch (exitFx) {
                case FX_SLIDE_LEFT: dx = -q; break;
                case FX_SLIDE_RIGHT: dx = q; break;
                case FX_SLIDE_UP: dy = -q; break;
                case FX_ZOOM: scale = 1f + 0.28f * q; break;
                default: break;
            }
        }
        out[0] = alpha < 0f ? 0f : (alpha > 1f ? 1f : alpha);
        out[1] = dx;
        out[2] = dy;
        out[3] = scale;
    }

    private static float smooth(float p) {
        if (p <= 0f) return 0f;
        if (p >= 1f) return 1f;
        return p * p * (3f - 2f * p);
    }

    /** Duración del audio recortado, sin contar las repeticiones del bucle. */
    public double baseDuration() {
        double a = (trimEnd - trimStart) / (double) Mixer.SR;
        if (a > 0) return a;
        // Vídeo sin pista de audio: la duración la marca la imagen.
        if (hasVideo() && videoDurationSec > 0) return videoDurationSec;
        return 0;
    }

    public double duration() {
        double base = baseDuration();
        if (loop && loopCount > 1 && !hasVisual()) return base * loopCount;
        return base;
    }

    public double end() {
        return start + duration();
    }

    public boolean contains(double sec) {
        return sec >= start && sec < end();
    }

    /** Ganancia efectiva (volumen + fades + mute) en un instante local a la pista. */
    public float gainAt(double localSec) {
        if (mute) return 0f;
        if (duration() <= 0) return 0f;
        return gain * visAlphaAt(localSec);
    }

    /** Calcula la forma de onda (picos) para dibujarla. */
    public void computePeaks() {
        if (pcm == null || pcm.length < frames * 2 || frames <= 0) {
            peakMin = new float[0];
            peakMax = new float[0];
            return;
        }
        int step = Math.max(1, Mixer.SR / PEAKS_PER_SEC);
        int n = Math.max(1, (frames + step - 1) / step);
        peakMin = new float[n];
        peakMax = new float[n];
        for (int i = 0; i < n; i++) {
            int s = i * step;
            int e = Math.min(frames, (i + 1) * step);
            float mn = 1f, mx = -1f;
            for (int j = s; j < e; j++) {
                float l = Math.abs(pcm[j * 2] / 32768f);
                float r = Math.abs(pcm[j * 2 + 1] / 32768f);
                float v = Math.max(l, r);
                if (-v < mn) mn = -v;
                if (v > mx) mx = v;
            }
            if (s >= e) { mn = 0f; mx = 0f; }
            peakMin[i] = mn;
            peakMax[i] = mx;
        }
    }

    /**
     * Copia para las instantáneas de deshacer: mismos datos de audio y vídeo
     * (no se duplica el PCM), pero ajustes independientes.
     */
    public Track snapshot() {
        Track t = new Track();
        t.name = name;
        t.sourceUri = sourceUri;
        t.pcm = pcm;
        t.frames = frames;
        t.start = start;
        t.trimStart = trimStart;
        t.trimEnd = trimEnd;
        t.gain = gain;
        t.mute = mute;
        t.solo = solo;
        t.lock = lock;
        t.loop = loop;
        t.loopCount = loopCount;
        t.fadeIn = fadeIn;
        t.fadeOut = fadeOut;
        t.color = color;
        t.peakMin = peakMin;
        t.peakMax = peakMax;
        t.videoUri = videoUri;
        t.videoW = videoW;
        t.videoH = videoH;
        t.videoRotation = videoRotation;
        t.videoDurationSec = videoDurationSec;
        t.thumbs = thumbs;
        t.thumbStep = thumbStep;
        t.imageUri = imageUri;
        t.imageBmp = imageBmp;
        t.imageThumb = imageThumb;
        t.imageW = imageW;
        t.imageH = imageH;
        t.imgX = imgX;
        t.imgY = imgY;
        t.imgScale = imgScale;
        t.imgAlpha = imgAlpha;
        t.imgShape = imgShape;
        t.imgBorder = imgBorder;
        t.imgBorderColor = imgBorderColor;
        t.imgShadow = imgShadow;
        t.img3d = img3d;
        t.enterFx = enterFx;
        t.exitFx = exitFx;
        return t;
    }

    /** Copia superficial lista para duplicar. */
    public Track copy() {
        Track t = new Track();
        t.name = name;
        t.sourceUri = sourceUri;
        t.pcm = pcm;
        t.frames = frames;
        t.start = start;
        t.trimStart = trimStart;
        t.trimEnd = trimEnd;
        t.gain = gain;
        t.mute = mute;
        t.solo = solo;
        t.lock = lock;
        t.loop = loop;
        t.loopCount = loopCount;
        t.fadeIn = fadeIn;
        t.fadeOut = fadeOut;
        t.color = color;
        t.peakMin = peakMin;
        t.peakMax = peakMax;
        // El duplicado no repite el vídeo (solo se usa la imagen de una pista
        // de vídeo), pero una foto sí se conserva.
        t.imageUri = imageUri;
        t.imageBmp = imageBmp;
        t.imageThumb = imageThumb;
        t.imageW = imageW;
        t.imageH = imageH;
        t.imgX = imgX;
        t.imgY = imgY;
        t.imgScale = imgScale;
        t.imgAlpha = imgAlpha;
        t.imgShape = imgShape;
        t.imgBorder = imgBorder;
        t.imgBorderColor = imgBorderColor;
        t.imgShadow = imgShadow;
        t.img3d = img3d;
        t.enterFx = enterFx;
        t.exitFx = exitFx;
        return t;
    }
}
