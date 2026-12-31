package io.github.termuxtwo;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Reads the plain information in PS4 files: param.sfo, and the unencrypted
 * param.sfo and icon inside a .pkg. Nothing is decrypted or extracted.
 */
final class Ps4 {

    String text = "";
    byte[] icon;

    static Ps4 read(File file) throws IOException {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            Ps4 result = new Ps4();
            if (in.length() < 20) throw new IOException("not a PS4 file");
            int magic = in.readInt();
            if (magic == 0x00505346) {                     // "\0PSF"
                result.text = sfo(at(in, 0, (int) Math.min(in.length(), 1 << 20)));
            } else if (magic == 0x7F434E54) {              // "\x7FCNT"
                result.pkg(in);
            } else {
                throw new IOException("not a PS4 .pkg or param.sfo file");
            }
            return result;
        }
    }

    private void pkg(RandomAccessFile in) throws IOException {
        StringBuilder out = new StringBuilder();
        if (in.length() >= 0x64)
            out.append("CONTENT_ID: ").append(string(at(in, 0x40, 36), 0, 36)).append('\n');
        in.seek(0x10);
        int count = in.readInt();
        in.seek(0x18);
        long table = in.readInt() & 0xffffffffL;
        for (int i = 0; i < Math.min(Math.max(count, 0), 4096); i++) {
            long entry = table + 32L * i;
            if (entry + 32 > in.length()) break;
            in.seek(entry);
            int id = in.readInt();
            in.skipBytes(4);
            boolean encrypted = (in.readInt() & 0x80000000) != 0;
            in.skipBytes(4);
            long offset = in.readInt() & 0xffffffffL;
            long size = in.readInt() & 0xffffffffL;
            if (encrypted || size > (4 << 20) || offset + size > in.length()) continue;
            if (id == 0x1000) out.append(sfo(at(in, offset, (int) size)));
            if (id == 0x1200) icon = at(in, offset, (int) size);
        }
        text = out.toString();
    }

    private static String sfo(byte[] data) {
        if (data.length < 20) return "";
        ByteBuffer b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        if (b.getInt(0) != 0x46535000) return "";
        int keys = b.getInt(8), values = b.getInt(12), count = b.getInt(16);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < Math.min(Math.max(count, 0), 256) && 36 + 16 * i <= data.length; i++) {
            int entry = 20 + 16 * i;
            int key = keys + (b.getShort(entry) & 0xffff);
            int format = b.getShort(entry + 2) & 0xffff;
            int length = b.getInt(entry + 4);
            int value = values + b.getInt(entry + 12);
            if (key < 0 || key >= data.length || value < 0 || length < 0 || value > data.length - length) continue;
            out.append(string(data, key, data.length - key)).append(": ");
            if (format == 0x0404 && length >= 4) out.append(b.getInt(value) & 0xffffffffL);
            else out.append(string(data, value, length));
            out.append('\n');
        }
        return out.toString();
    }

    private static String string(byte[] data, int from, int limit) {
        int end = from;
        while (end < data.length && end - from < limit && data[end] != 0) end++;
        return new String(data, from, end - from, StandardCharsets.UTF_8);
    }

    private static byte[] at(RandomAccessFile in, long offset, int size) throws IOException {
        byte[] data = new byte[size];
        in.seek(offset);
        in.readFully(data);
        return data;
    }
}
