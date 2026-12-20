package com.libra.mixer;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;

/** Convierte la mezcla a AAC listo para meterlo en el MP4. */
final class AacEncoder {

    private static final int CHUNK = 4096;

    private final Mixer mixer;
    private final long totalFrames;
    private final long startFrame;
    private final int bitrate;
    private MediaCodec codec;
    MediaFormat format;
    private final short[] pcm = new short[CHUNK * 2];
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    private final ArrayDeque<Sample> queue = new ArrayDeque<Sample>();
    private long framePos = 0;
    private boolean inputDone = false;
    private boolean eof = false;

    private static final class Sample {
        final byte[] data;
        final long pts;
        final int flags;
        Sample(byte[] d, long p, int f) { data = d; pts = p; flags = f; }
    }

    AacEncoder(Mixer mixer, double totalSec, int bitrate) {
        this(mixer, 0, totalSec, bitrate);
    }

    AacEncoder(Mixer mixer, double fromSec, double totalSec, int bitrate) {
        this.mixer = mixer;
        this.startFrame = (long) (Math.max(0, fromSec) * Mixer.SR);
        this.totalFrames = (long) Math.max(1, Math.ceil(totalSec * Mixer.SR));
        this.bitrate = bitrate > 0 ? bitrate : 160000;
    }

    void prepare() throws Exception {
        MediaFormat f = MediaFormat.createAudioFormat("audio/mp4a-latm", Mixer.SR, 2);
        f.setInteger(MediaFormat.KEY_AAC_PROFILE,
                MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        f.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
        f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, CHUNK * 4);
        codec = MediaCodec.createEncoderByType("audio/mp4a-latm");
        codec.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        codec.start();
        // Bombear hasta que el codificador publique su formato de salida.
        for (int i = 0; i < 200 && format == null; i++) pump();
    }

    double positionSec() { return framePos / (double) Mixer.SR; }

    long pts() { return queue.isEmpty() ? Long.MAX_VALUE : queue.peek().pts; }

    boolean advance() {
        while (queue.isEmpty()) {
            if (eof) return false;
            pump();
        }
        return true;
    }

    void write(MediaMuxer mux, int track) {
        Sample s = queue.poll();
        if (s == null) return;
        MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
        bi.set(0, s.data.length, s.pts, s.flags);
        mux.writeSampleData(track, ByteBuffer.wrap(s.data), bi);
    }

    /** Vacía todo el audio codificado en el muxer. */
    void writeAll(MediaMuxer mux, int track) {
        while (advance()) write(mux, track);
    }

    private void pump() {
        try {
            if (!inputDone) {
                int inIdx = codec.dequeueInputBuffer(10000);
                if (inIdx >= 0) {
                    ByteBuffer ib = codec.getInputBuffer(inIdx);
                    if (ib == null) {
                        codec.queueInputBuffer(inIdx, 0, 0, 0, 0);
                    } else {
                        ib.clear();
                        long remaining = totalFrames - framePos;
                        int n = (int) Math.min(CHUNK, Math.max(0, remaining));
                        long ptsUs = framePos * 1000000L / Mixer.SR;
                        if (n <= 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, ptsUs,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            mixer.mixInto(startFrame + framePos, n, pcm);
                            ib.asShortBuffer().put(pcm, 0, n * 2);
                            codec.queueInputBuffer(inIdx, 0, n * 2 * 2, ptsUs, 0);
                            framePos += n;
                        }
                    }
                }
            }

            int outIdx = codec.dequeueOutputBuffer(info, 10000);
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                format = codec.getOutputFormat();
            } else if (outIdx >= 0) {
                boolean cfg = (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
                boolean end = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                if (!cfg && info.size > 0) {
                    ByteBuffer ob = codec.getOutputBuffer(outIdx);
                    if (ob != null) {
                        byte[] data = new byte[info.size];
                        ob.position(info.offset);
                        ob.limit(info.offset + info.size);
                        ob.get(data);
                        queue.add(new Sample(data, info.presentationTimeUs, 0));
                    }
                }
                codec.releaseOutputBuffer(outIdx, false);
                if (end) eof = true;
            }
        } catch (Exception e) {
            eof = true;
        }
    }

    void close() {
        if (codec != null) {
            try { codec.stop(); } catch (Exception ignored) {}
            try { codec.release(); } catch (Exception ignored) {}
            codec = null;
        }
    }
}
