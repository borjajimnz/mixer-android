package com.libra.mixer;

import android.content.Context;
import android.util.TypedValue;

/** Utilidades varias del mezclador. */
public final class Utils {

    private Utils() {}

    public static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }

    public static String time(double sec) {
        if (sec < 0) sec = 0;
        int m = (int) (sec / 60);
        double s = sec - m * 60;
        return String.format(java.util.Locale.US, "%d:%04.1f", m, s);
    }

    public static String timeShort(double sec) {
        if (sec < 0) sec = 0;
        int m = (int) (sec / 60);
        int s = (int) Math.round(sec - m * 60);
        if (s == 60) { m++; s = 0; }
        return String.format(java.util.Locale.US, "%d:%02d", m, s);
    }

    public static String sanitize(String name) {
        if (name == null || name.trim().isEmpty()) name = "mezcla.wav";
        if (!name.toLowerCase(java.util.Locale.US).endsWith(".wav")
                && !name.toLowerCase(java.util.Locale.US).endsWith(".m4a")) {
            name = name + ".wav";
        }
        return name.replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    public static String cleanName(String name) {
        if (name == null) return "audio";
        int dot = name.lastIndexOf('.');
        if (dot > 0) name = name.substring(0, dot);
        return name;
    }

    /** Nombre visible del archivo (sin la extensión), a partir de su Uri. */
    public static String fileName(Context c, android.net.Uri uri) {
        android.database.Cursor cur = null;
        try {
            cur = c.getContentResolver().query(uri, null, null, null, null);
            if (cur != null && cur.moveToFirst()) {
                int idx = cur.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    String n = cur.getString(idx);
                    if (n != null && !n.isEmpty()) return cleanName(n);
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (cur != null) cur.close();
        }
        String last = uri.getLastPathSegment();
        return cleanName(last == null ? "audio" : last);
    }

    public static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    /** Array de short que crece solo. */
    public static final class ShortBuilder {
        private short[] data;
        private int size;

        public ShortBuilder() { this(1 << 16); }

        public ShortBuilder(int cap) { data = new short[Math.max(16, cap)]; }

        public void add(short v) {
            if (size == data.length) grow(1);
            data[size++] = v;
        }

        public void add(short[] src, int off, int len) {
            ensure(size + len);
            System.arraycopy(src, off, data, size, len);
            size += len;
        }

        public void addSilence(int n) {
            ensure(size + n);
            size += n;
        }

        public short get(int i) { return data[i]; }

        public int size() { return size; }

        public short[] toArray() {
            short[] out = new short[size];
            System.arraycopy(data, 0, out, 0, size);
            return out;
        }

        public void clear() { size = 0; }

        private void grow(int extra) {
            ensure(size + extra);
        }

        private void ensure(int needed) {
            if (needed <= data.length) return;
            int cap = data.length;
            while (cap < needed) cap = cap + (cap >> 1) + 1024;
            short[] nd = new short[cap];
            System.arraycopy(data, 0, nd, 0, size);
            data = nd;
        }
    }
}
