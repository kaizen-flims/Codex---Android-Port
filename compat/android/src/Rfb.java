package io.kaizen.desktoplab;

import java.io.*;
import java.nio.charset.StandardCharsets;

/** RFB 3.8 over the app-private filesystem socket only. No network listener. */
final class Rfb {
    interface Screen {
        void size(int width, int height);
        void pixels(int x, int y, int width, int height, int[] argb);
        void ready();
    }
    private final DataInputStream in;
    private final DataOutputStream out;
    private final Screen screen;
    private int w, h;
    Rfb(InputStream input, OutputStream output, Screen s) {
        in = new DataInputStream(new BufferedInputStream(input, 65536));
        out = new DataOutputStream(new BufferedOutputStream(output));
        screen = s;
    }
    private void check(boolean ok) throws IOException {
        if (!ok) throw new IOException("Unexpected display protocol or size");
    }
    private void drop(int n) throws IOException {
        check(n >= 0 && n <= 1048576);
        while (n > 0) {
            int skipped = in.skipBytes(n);
            if (skipped == 0) { in.readByte(); skipped = 1; }
            n -= skipped;
        }
    }
    private void resize(int width, int height) throws IOException {
        check(width > 0 && height > 0 && width <= 4096 && height <= 4096 && width * height <= 4194304);
        w = width; h = height;
        screen.size(w, h);
    }
    synchronized void start() throws IOException {
        byte[] version = new byte[12];
        in.readFully(version);
        check("RFB 003.008\n".equals(new String(version, StandardCharsets.US_ASCII)));
        out.write(version); out.flush();
        int count = in.readUnsignedByte();
        boolean supported = false;
        for (int i = 0; i < count; i++) if (in.readUnsignedByte() == 1) supported = true;
        check(supported);
        out.writeByte(1); out.flush();
        check(in.readInt() == 0);
        out.writeByte(1); out.flush();
        resize(in.readUnsignedShort(), in.readUnsignedShort());
        drop(16); drop(in.readInt());
        // 32-bit little-endian true color, raw rectangles and DesktopSize.
        out.write(new byte[]{0,0,0,0,32,24,0,1,0,-1,0,-1,0,-1,16,8,0,0,0,0});
        out.writeInt(0x02000002); out.writeInt(0); out.writeInt(-223);
        request(false);
    }
    private synchronized void request(boolean incremental) throws IOException {
        out.writeByte(3); out.writeBoolean(incremental);
        out.writeInt(0); out.writeShort(w); out.writeShort(h); out.flush();
    }
    void frame() throws IOException {
        int message = in.readUnsignedByte();
        if (message == 2) return;
        if (message == 3) { drop(3); drop(in.readInt()); return; }
        check(message == 0);
        in.readByte();
        int count = in.readUnsignedShort();
        check(count <= 8192);
        boolean changed = false, resized = false;
        for (int n = 0; n < count; n++) {
            int x = in.readUnsignedShort(), y = in.readUnsignedShort();
            int width = in.readUnsignedShort(), height = in.readUnsignedShort();
            int type = in.readInt();
            if (type == -223) { resize(width, height); resized = true; continue; }
            check(type == 0 && width > 0 && height > 0 && x + width <= w && y + height <= h);
            int[] argb = new int[width * Math.min(64, height)];
            for (int row = 0; row < height; row += 64) {
                int rows = Math.min(height - row, 64);
                for (int i = 0; i < width * rows; i++)
                    argb[i] = Integer.reverseBytes(in.readInt()) | 0xff000000;
                screen.pixels(x, y + row, width, rows, argb);
            }
            changed = true;
        }
        if (changed) screen.ready();
        request(!resized);
    }
    synchronized void pointer(int x, int y, int button) throws IOException {
        out.writeByte(5); out.writeByte(button);
        out.writeShort(Math.max(0, Math.min(w - 1, x)));
        out.writeShort(Math.max(0, Math.min(h - 1, y))); out.flush();
    }
    synchronized void key(int key, boolean down) throws IOException {
        out.writeByte(4); out.writeBoolean(down); out.writeShort(0); out.writeInt(key); out.flush();
    }
}
