package com.libra.mixer;

import android.content.Context;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Guarda y abre proyectos: las pistas (con su fichero de origen), los ajustes
 * y los rótulos de texto. El audio grabado o generado se guarda como WAV.
 */
public final class ProjectStore {

    public static final class Loaded {
        public final List<Track> tracks = new ArrayList<Track>();
        public final List<TextItem> texts = new ArrayList<TextItem>();
        public final List<String> warnings = new ArrayList<String>();
        public double rangeStart = -1;
        public double rangeEnd = -1;
    }

    private ProjectStore() {}

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), "proyectos");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static File mediaDir(Context c) {
        File d = new File(c.getFilesDir(), "medios");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** Proyectos guardados, el más reciente primero. */
    public static List<File> list(Context c) {
        File[] all = dir(c).listFiles();
        ArrayList<File> out = new ArrayList<File>();
        if (all != null) {
            for (File f : all) if (f.getName().endsWith(".json")) out.add(f);
        }
        out.sort(new Comparator<File>() {
            @Override public int compare(File a, File b) {
                return Long.compare(b.lastModified(), a.lastModified());
            }
        });
        return out;
    }

    public static String displayName(File f) {
        String n = f.getName();
        return n.endsWith(".json") ? n.substring(0, n.length() - 5) : n;
    }

    public static File save(Context c, String name, List<Track> tracks,
                            List<TextItem> texts) throws Exception {
        return save(c, name, tracks, texts, -1, -1);
    }

    public static File save(Context c, String name, List<Track> tracks,
                            List<TextItem> texts, double rangeStart, double rangeEnd)
            throws Exception {
        String base = sanitize(name);
        if (base.isEmpty()) base = "proyecto";
        File f = new File(dir(c), base + ".json");

        JSONObject root = new JSONObject();
        root.put("version", 1);
        root.put("savedAt", System.currentTimeMillis());
        if (rangeEnd > rangeStart + 0.05 && rangeStart >= 0) {
            root.put("rangeStart", rangeStart);
            root.put("rangeEnd", rangeEnd);
        }

        JSONArray ta = new JSONArray();
        for (int i = 0; i < tracks.size(); i++) {
            Track t = tracks.get(i);
            JSONObject o = new JSONObject();
            o.put("name", t.name);
            o.put("start", t.start);
            o.put("trimStart", t.trimStart);
            o.put("trimEnd", t.trimEnd);
            o.put("gain", t.gain);
            o.put("mute", t.mute);
            o.put("solo", t.solo);
            o.put("lock", t.lock);
            o.put("loop", t.loop);
            o.put("loopCount", t.loopCount);
            o.put("fadeIn", t.fadeIn);
            o.put("fadeOut", t.fadeOut);
            o.put("enterFx", t.enterFx);
            o.put("exitFx", t.exitFx);
            o.put("image", t.hasImage());
            o.put("imgX", t.imgX);
            o.put("imgY", t.imgY);
            o.put("imgScale", t.imgScale);
            o.put("imgAlpha", t.imgAlpha);
            o.put("imgShape", t.imgShape);
            o.put("imgBorder", t.imgBorder);
            o.put("imgBorderColor", t.imgBorderColor);
            o.put("imgShadow", t.imgShadow);
            o.put("img3d", t.img3d);
            o.put("color", t.color);

            Uri src = t.sourceUri;
            if (src == null && t.pcm != null && t.frames > 0) {
                File w = new File(mediaDir(c), base + "_" + i + ".wav");
                writeWav(w, t.pcm, t.frames);
                src = Uri.fromFile(w);
                t.sourceUri = src;
            }
            if (src != null) o.put("source", src.toString());
            ta.put(o);
        }
        root.put("tracks", ta);

        JSONArray xa = new JSONArray();
        for (TextItem x : texts) xa.put(x.toJson());
        root.put("texts", xa);

        FileOutputStream fo = new FileOutputStream(f);
        try {
            fo.write(root.toString(2).getBytes("UTF-8"));
        } finally {
            fo.close();
        }
        return f;
    }

    public static Loaded open(Context c, File f) throws Exception {
        String json = readAll(f);
        JSONObject root = new JSONObject(json);
        Loaded out = new Loaded();

        JSONArray ta = root.optJSONArray("tracks");
        if (ta != null) {
            for (int i = 0; i < ta.length(); i++) {
                JSONObject o = ta.getJSONObject(i);
                String src = o.optString("source", null);
                Track t = null;
                if (src != null && !src.isEmpty()) {
                    try {
                        t = MediaImporter.importUri(c, Uri.parse(src));
                    } catch (Exception e) {
                        out.warnings.add(o.optString("name", "Pista " + (i + 1)) + ": "
                                + (e.getMessage() != null ? e.getMessage() : "no se pudo leer"));
                    }
                }
                if (t == null) continue;

                t.name = o.optString("name", t.name);
                t.start = o.optDouble("start", 0);
                t.gain = (float) o.optDouble("gain", 1);
                t.mute = o.optBoolean("mute", false);
                t.solo = o.optBoolean("solo", false);
                t.lock = o.optBoolean("lock", false);
                t.loop = o.optBoolean("loop", false);
                t.loopCount = Math.max(1, o.optInt("loopCount", 1));
                if (t.loop && t.loopCount < 2) t.loopCount = 2;
                t.fadeIn = (float) o.optDouble("fadeIn", 0);
                t.fadeOut = (float) o.optDouble("fadeOut", 0);
                t.enterFx = o.optInt("enterFx", Track.FX_FADE);
                t.exitFx = o.optInt("exitFx", Track.FX_FADE);
                t.imgX = (float) o.optDouble("imgX", 0.5);
                t.imgY = (float) o.optDouble("imgY", 0.5);
                t.imgScale = (float) o.optDouble("imgScale", 1);
                t.imgAlpha = (float) o.optDouble("imgAlpha", 1);
                t.imgShape = o.optInt("imgShape", Track.SHAPE_RECT);
                t.imgBorder = o.optInt("imgBorder", 0);
                t.imgBorderColor = o.optInt("imgBorderColor", 0xFFFFFFFF);
                t.imgShadow = o.optInt("imgShadow", Track.SHADOW_NONE);
                t.img3d = o.optBoolean("img3d", false);
                t.color = o.optInt("color", t.color);
                int ts = o.optInt("trimStart", 0);
                int te = o.optInt("trimEnd", t.frames);
                // Una foto se puede alargar todo lo que se quiera: su "audio"
                // es silencio, así que el recorte no está limitado por el PCM.
                if (t.hasImage() || o.optBoolean("image", false)) {
                    int need = Math.max(ts + 1, te);
                    if (need > t.frames) t.frames = need;
                }
                int max = t.frames;
                if (max <= 0) max = te;
                t.trimStart = Math.max(0, Math.min(ts, Math.max(0, max - 1)));
                t.trimEnd = Math.max(t.trimStart + 1, Math.min(te, max));
                t.computePeaks();
                out.tracks.add(t);
            }
        }

        JSONArray xa = root.optJSONArray("texts");
        if (xa != null) {
            for (int i = 0; i < xa.length(); i++) {
                out.texts.add(TextItem.fromJson(xa.getJSONObject(i)));
            }
        }
        out.rangeStart = root.optDouble("rangeStart", -1);
        out.rangeEnd = root.optDouble("rangeEnd", -1);
        return out;
    }

    private static void writeWav(File f, short[] pcm, int frames) throws IOException {
        FileOutputStream os = new FileOutputStream(f);
        try {
            WavWriter w = new WavWriter(os, Mixer.SR, 2, frames);
            w.writeHeader();
            int block = 4096;
            for (int pos = 0; pos < frames; pos += block) {
                int n = Math.min(block, frames - pos);
                w.writeShorts(pcm, pos * 2, n * 2);
            }
        } finally {
            os.close();
        }
    }

    private static String readAll(File f) throws IOException {
        InputStream in = new FileInputStream(f);
        try {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) bos.write(b, 0, n);
            return new String(bos.toByteArray(), "UTF-8");
        } finally {
            in.close();
        }
    }

    private static String sanitize(String name) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < name.length() && sb.length() < 40; i++) {
            char ch = name.charAt(i);
            if (Character.isLetterOrDigit(ch) || ch == ' ' || ch == '-' || ch == '_') sb.append(ch);
            else sb.append('_');
        }
        return sb.toString().trim();
    }
}
