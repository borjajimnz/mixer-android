package com.libra.mixer;

import android.content.Context;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Locale;

/**
 * Decodifica casi cualquier audio (WhatsApp .opus/.ogg, m4a/aac, mp3, wav…)
 * a PCM estéreo entrelazado de 16 bits a la frecuencia del proyecto (Mixer.SR).
 */
public final class AudioDecoder {

    private AudioDecoder() {}

    public static Track decode(Context ctx, Uri uri, String fallbackName) throws Exception {
        String name = fallbackName;
        try {
            String n = queryName(ctx, uri);
            if (n != null && !n.isEmpty()) name = n;
        } catch (Exception ignored) {}
        name = Utils.cleanName(name);

        short[] src = null;
        int srcRate = Mixer.SR;
        int srcCh = 1;

        try {
            Raw raw = extract(ctx, uri);
            src = raw.pcm;
            srcRate = raw.sampleRate;
            srcCh = raw.channels;
        } catch (Exception e) {
            // Fallback: quizá sea un WAV que el extractor no soporta
            InputStream in = ctx.getContentResolver().openInputStream(uri);
            if (in == null) throw e;
            Raw raw = parseWav(in);
            src = raw.pcm;
            srcRate = raw.sampleRate;
            srcCh = raw.channels;
        }

        if (src == null || src.length < 2) throw new Exception("Audio vacío");
        Track t = toTrack(name, src, srcRate, srcCh);
        t.sourceUri = uri;
        return t;
    }

    // ---------------- MediaExtractor + MediaCodec ----------------

    private static final class Raw {
        short[] pcm;
        int sampleRate;
        int channels;
    }

    private static Raw extract(Context ctx, Uri uri) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        try {
            ex.setDataSource(ctx, uri, null);
        } catch (Exception e) {
            throw new Exception("Formato no soportado");
        }
        int trackIndex = -1;
        MediaFormat fmt = null;
        for (int i = 0; i < ex.getTrackCount(); i++) {
            MediaFormat f = ex.getTrackFormat(i);
            String m = f.getString(MediaFormat.KEY_MIME);
            if (m != null && m.startsWith("audio/")) {
                trackIndex = i;
                fmt = f;
                break;
            }
        }
        if (trackIndex < 0 || fmt == null) {
            ex.release();
            throw new Exception("Sin pista de audio");
        }
        ex.selectTrack(trackIndex);

        String mime = fmt.getString(MediaFormat.KEY_MIME);
        int rate = fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)
                ? fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) : Mixer.SR;
        int ch = fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)
                ? fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 1;
        if (ch < 1) ch = 1;

        Raw out = new Raw();
        out.sampleRate = rate;
        out.channels = ch;

        Utils.ShortBuilder sb = new Utils.ShortBuilder();

        if ("audio/raw".equals(mime)) {
            ByteBuffer buf = ByteBuffer.allocateDirect(1 << 16).order(ByteOrder.nativeOrder());
            while (true) {
                int sz = ex.readSampleData(buf, 0);
                if (sz < 0) break;
                buf.position(0);
                buf.limit(sz);
                while (buf.remaining() >= 2) sb.add(buf.getShort());
                ex.advance();
            }
        } else {
            MediaCodec codec = MediaCodec.createDecoderByType(mime);
            final float[] rateHolder = new float[]{rate};
            final float[] chHolder = new float[]{ch};
            codec.configure(fmt, null, null, 0);
            codec.start();

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            final boolean[] floatPcm = new boolean[]{false};
            boolean inputDone = false, outputDone = false;

            while (!outputDone) {
                if (!inputDone) {
                    int inIdx = codec.dequeueInputBuffer(10000);
                    if (inIdx >= 0) {
                        ByteBuffer ib = codec.getInputBuffer(inIdx);
                        if (ib == null) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0, 0);
                        } else {
                            ib.clear();
                            int size = ex.readSampleData(ib, 0);
                            if (size < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                inputDone = true;
                            } else {
                                codec.queueInputBuffer(inIdx, 0, size, ex.getSampleTime(), 0);
                                ex.advance();
                            }
                        }
                    }
                }
                int outIdx = codec.dequeueOutputBuffer(info, 10000);
                if (outIdx >= 0) {
                    ByteBuffer ob = codec.getOutputBuffer(outIdx);
                    if (ob != null && info.size > 0) {
                        ob.position(info.offset);
                        ob.limit(info.offset + info.size);
                        ob.order(ByteOrder.nativeOrder());
                        if (floatPcm[0]) {
                            while (ob.remaining() >= 4) {
                                float f = ob.getFloat();
                                if (f > 1f) f = 1f;
                                if (f < -1f) f = -1f;
                                sb.add((short) (f * 32767f));
                            }
                        } else {
                            while (ob.remaining() >= 2) sb.add(ob.getShort());
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true;
                    }
                } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = codec.getOutputFormat();
                    if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        rateHolder[0] = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    }
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        chHolder[0] = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    }
                    if (of.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        int enc = of.getInteger(MediaFormat.KEY_PCM_ENCODING);
                        floatPcm[0] = (enc == AudioFormat.ENCODING_PCM_FLOAT);
                    }
                }
            }
            codec.stop();
            codec.release();
            out.sampleRate = (int) rateHolder[0];
            out.channels = (int) chHolder[0];
            if (out.channels < 1) out.channels = 1;
        }
        ex.release();

        if (sb.size() == 0) throw new Exception("No se pudo decodificar");
        out.pcm = sb.toArray();
        return out;
    }

    // ---------------- Parser WAV mínimo (fallback) ----------------

    private static Raw parseWav(InputStream in) throws Exception {
        byte[] all = readAll(in);
        if (all.length < 44) throw new Exception("WAV inválido");
        if (!(all[0] == 'R' && all[1] == 'I' && all[2] == 'F' && all[3] == 'F')) {
            throw new Exception("No es WAV");
        }
        int pos = 12;
        int audioFormat = 1, channels = 1, bits = 16, sampleRate = 44100;
        int dataOff = -1, dataLen = 0;
        while (pos + 8 <= all.length) {
            int id0 = all[pos] & 0xFF, id1 = all[pos + 1] & 0xFF,
                    id2 = all[pos + 2] & 0xFF, id3 = all[pos + 3] & 0xFF;
            int size = le32(all, pos + 4);
            int body = pos + 8;
            if (id0 == 'f' && id1 == 'm' && id2 == 't' && id3 == ' ') {
                if (body + 16 <= all.length) {
                    audioFormat = le16(all, body);
                    channels = le16(all, body + 2);
                    sampleRate = le32(all, body + 4);
                    bits = le16(all, body + 14);
                }
            } else if (id0 == 'd' && id1 == 'a' && id2 == 't' && id3 == 'a') {
                dataOff = body;
                dataLen = Math.min(size, all.length - body);
                break;
            }
            pos = body + size + (size & 1);
        }
        if (dataOff < 0) throw new Exception("WAV sin datos");
        if (channels < 1) channels = 1;

        Utils.ShortBuilder sb = new Utils.ShortBuilder();
        if (audioFormat == 3 && bits == 32) {
            for (int i = dataOff; i + 4 <= dataOff + dataLen; i += 4) {
                float f = Float.intBitsToFloat(le32(all, i));
                if (f > 1f) f = 1f;
                if (f < -1f) f = -1f;
                sb.add((short) (f * 32767f));
            }
        } else if (bits == 16) {
            for (int i = dataOff; i + 2 <= dataOff + dataLen; i += 2) {
                sb.add((short) le16(all, i));
            }
        } else if (bits == 8) {
            for (int i = dataOff; i < dataOff + dataLen; i++) {
                sb.add((short) (((all[i] & 0xFF) - 128) << 8));
            }
        } else if (bits == 24) {
            for (int i = dataOff; i + 3 <= dataOff + dataLen; i += 3) {
                int v = (all[i] & 0xFF) | ((all[i + 1] & 0xFF) << 8) | (all[i + 2] << 16);
                sb.add((short) (v >> 8));
            }
        } else {
            throw new Exception("WAV de " + bits + " bits no soportado");
        }
        Raw r = new Raw();
        r.pcm = sb.toArray();
        r.sampleRate = sampleRate;
        r.channels = channels;
        return r;
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return bos.toByteArray();
    }

    private static int le16(byte[] b, int i) {
        return (b[i] & 0xFF) | ((b[i + 1] & 0xFF) << 8);
    }

    private static int le32(byte[] b, int i) {
        return (b[i] & 0xFF) | ((b[i + 1] & 0xFF) << 8)
                | ((b[i + 2] & 0xFF) << 16) | ((b[i + 3] & 0xFF) << 24);
    }

    // ---------------- Conversión a estéreo @ Mixer.SR ----------------

    private static Track toTrack(String name, short[] src, int srcRate, int srcCh) {
        int srcFrames = src.length / srcCh;
        double ratio = (srcRate <= 0) ? 1.0 : (double) Mixer.SR / srcRate;
        int outFrames = (int) Math.floor(srcFrames * ratio);
        if (outFrames < 1) outFrames = 1;

        short[] out = new short[outFrames * 2];
        if (Math.abs(ratio - 1.0) < 0.0001 && srcRate == Mixer.SR) {
            // sin remuestreo
            for (int i = 0; i < outFrames; i++) {
                int idx = i * srcCh;
                float l, r;
                if (srcCh == 1) { l = src[idx]; r = l; }
                else { l = src[idx]; r = src[idx + 1]; }
                out[i * 2] = (short) l;
                out[i * 2 + 1] = (short) r;
            }
        } else {
            for (int i = 0; i < outFrames; i++) {
                double sp = i / ratio;
                int i0 = (int) sp;
                if (i0 >= srcFrames) i0 = srcFrames - 1;
                int i1 = Math.min(srcFrames - 1, i0 + 1);
                float fr = (float) (sp - i0);
                float l, r;
                if (srcCh == 1) {
                    l = lerp(src[i0], src[i1], fr);
                    r = l;
                } else {
                    l = lerp(src[i0 * srcCh], src[i1 * srcCh], fr);
                    r = lerp(src[i0 * srcCh + 1], src[i1 * srcCh + 1], fr);
                }
                out[i * 2] = (short) l;
                out[i * 2 + 1] = (short) r;
            }
        }

        Track t = new Track();
        t.name = name;
        t.pcm = out;
        t.frames = outFrames;
        t.trimStart = 0;
        t.trimEnd = outFrames;
        t.computePeaks();
        return t;
    }

    private static float lerp(short a, short b, float f) {
        return a + (b - a) * f;
    }

    private static String queryName(Context ctx, Uri uri) {
        android.database.Cursor c = null;
        try {
            c = ctx.getContentResolver().query(uri, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) return c.getString(idx);
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        return uri.getLastPathSegment();
    }
}
