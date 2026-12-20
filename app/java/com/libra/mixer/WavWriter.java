package com.libra.mixer;

import java.io.IOException;
import java.io.OutputStream;

/** Escribe un WAV PCM 16-bit (cabecera + datos), en streaming. */
public final class WavWriter {

    private final OutputStream os;
    private final int channels;
    private final int sampleRate;
    private final long totalFrames;
    private long written;

    public WavWriter(OutputStream os, int sampleRate, int channels, long totalFrames) {
        this.os = os;
        this.sampleRate = sampleRate;
        this.channels = channels;
        this.totalFrames = totalFrames;
    }

    public void writeHeader() throws IOException {
        int bits = 16;
        int byteRate = sampleRate * channels * bits / 8;
        int blockAlign = channels * bits / 8;
        long dataBytes = totalFrames * channels * 2L;
        long riffSize = 36 + dataBytes;

        ByteBufferLE b = new ByteBufferLE(44);
        b.ascii("RIFF");
        b.u32(riffSize);
        b.ascii("WAVE");
        b.ascii("fmt ");
        b.u32(16);
        b.u16(1);              // PCM
        b.u16(channels);
        b.u32(sampleRate);
        b.u32(byteRate);
        b.u16(blockAlign);
        b.u16(bits);
        b.ascii("data");
        b.u32(dataBytes);
        os.write(b.bytes, 0, b.pos);
    }

    public void writeShorts(short[] data, int len) throws IOException {
        os.write(shortsToBytes(data, len), 0, len * 2);
        written += len / channels;
    }

    /** Escribe 'len' muestras a partir de 'offset'. */
    public void writeShorts(short[] data, int offset, int len) throws IOException {
        short[] part = new short[len];
        System.arraycopy(data, offset, part, 0, len);
        writeShorts(part, len);
    }

    public long writtenFrames() { return written; }

    private static byte[] shortsToBytes(short[] data, int len) {
        byte[] out = new byte[len * 2];
        for (int i = 0; i < len; i++) {
            out[i * 2] = (byte) (data[i] & 0xFF);
            out[i * 2 + 1] = (byte) ((data[i] >> 8) & 0xFF);
        }
        return out;
    }

    private static final class ByteBufferLE {
        final byte[] bytes;
        int pos = 0;

        ByteBufferLE(int n) { bytes = new byte[n]; }

        void ascii(String s) {
            for (int i = 0; i < s.length(); i++) bytes[pos++] = (byte) s.charAt(i);
        }

        void u16(int v) {
            bytes[pos++] = (byte) (v & 0xFF);
            bytes[pos++] = (byte) ((v >> 8) & 0xFF);
        }

        void u32(long v) {
            bytes[pos++] = (byte) (v & 0xFF);
            bytes[pos++] = (byte) ((v >> 8) & 0xFF);
            bytes[pos++] = (byte) ((v >> 16) & 0xFF);
            bytes[pos++] = (byte) ((v >> 24) & 0xFF);
        }
    }
}
