package com.libra.mixer;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/**
 * Biblioteca de sonidos libres a partir de la API pública de Openverse
 * (https://api.openverse.org), que agrega audio de Freesound y otros archivos
 * con licencia Creative Commons. Se filtra por licencia CC0 (dominio público,
 * sin obligación de atribución). No requiere clave de API.
 */
public final class SoundLibrary {

    private static final String UA = "Mezclador/1.0 (Android)";
    private static final String ENDPOINT = "https://api.openverse.org/v1/audio/";

    private SoundLibrary() {}

    public static class Item {
        public String id = "";
        public String title = "";
        public String creator = "";
        public String license = "cc0";
        public String url = "";
        public String provider = "";
        public String filetype = "mp3";
        public double durationMs = 0;
        public long filesize = 0;

        public String subtitle() {
            StringBuilder sb = new StringBuilder();
            if (creator != null && !creator.isEmpty()) sb.append(creator);
            if (durationMs > 0) {
                if (sb.length() > 0) sb.append("  ·  ");
                sb.append(Utils.timeShort(durationMs / 1000.0));
            }
            if (provider != null && !provider.isEmpty()) {
                if (sb.length() > 0) sb.append("  ·  ");
                sb.append(provider);
            }
            return sb.toString();
        }
    }

    public static int lastResultCount = 0;
    public static int lastPageCount = 0;

    /** Busca audio CC0. 'page' empieza en 1. */
    public static List<Item> search(String query, int page, int pageSize) throws Exception {
        String u = ENDPOINT
                + "?q=" + URLEncoder.encode(query == null ? "" : query, "UTF-8")
                + "&license=cc0"
                + "&mature=false"
                + "&page=" + Math.max(1, page)
                + "&page_size=" + Math.max(1, Math.min(50, pageSize));
        String body = httpGet(u);
        JSONObject o = new JSONObject(body);
        lastResultCount = o.optInt("result_count", 0);
        lastPageCount = o.optInt("page_count", 1);

        List<Item> out = new ArrayList<Item>();
        JSONArray arr = o.optJSONArray("results");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject r = arr.getJSONObject(i);
                String url = r.optString("url", "");
                if (url == null || url.isEmpty()) continue;
                Item it = new Item();
                it.id = r.optString("id", "");
                it.title = r.optString("title", "Sonido");
                it.creator = r.optString("creator", "");
                it.license = r.optString("license", "cc0");
                it.url = url;
                it.provider = r.optString("provider", "");
                it.filetype = r.optString("filetype", "mp3");
                it.durationMs = r.optDouble("duration", 0);
                it.filesize = r.optLong("filesize", 0);
                out.add(it);
            }
        }
        return out;
    }

    /** Descarga el audio a la caché y devuelve el fichero. */
    public static File download(Context ctx, Item it) throws Exception {
        String ext = (it.filetype == null || it.filetype.isEmpty()) ? "mp3" : it.filetype;
        File dir = new File(ctx.getCacheDir(), "sounds");
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("Sin caché");
        File f = new File(dir, "snd_" + Math.abs(it.url.hashCode()) + "." + ext);

        HttpURLConnection c = open(it.url);
        int code = c.getResponseCode();
        if (code < 200 || code >= 300) {
            c.disconnect();
            throw new IOException("HTTP " + code);
        }
        InputStream in = c.getInputStream();
        FileOutputStream out = new FileOutputStream(f);
        try {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
        } finally {
            try { out.close(); } catch (Exception ignored) {}
            try { in.close(); } catch (Exception ignored) {}
            c.disconnect();
        }
        return f;
    }

    // ---------------- HTTP ----------------

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept", "*/*");
        return c;
    }

    private static String httpGet(String url) throws Exception {
        HttpURLConnection c = open(url);
        c.setRequestProperty("Accept", "application/json");
        int code = c.getResponseCode();
        InputStream in = (code >= 200 && code < 300) ? c.getInputStream() : c.getErrorStream();
        String body = readAll(in);
        c.disconnect();
        if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
        return body;
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) return "";
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return new String(bos.toByteArray(), "UTF-8");
    }
}
