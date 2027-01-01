package io.kaizen.codex;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.*;
import java.net.*;
import java.security.*;
import java.util.*;

/** A one-task bridge. Only the ADB-forwarded loopback port is used. */
final class Gateway implements Closeable {
  private final ServerSocket listener;
  private volatile Socket socket;
  private final String pin;
  private final long deadline;
  private volatile boolean closed;
  private static final int LIMIT = 256 * 1024;

  Gateway() throws IOException {
    listener = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
    deadline = System.nanoTime() + 120_000_000_000L;
    pin = String.format(Locale.ROOT, "%08d", new SecureRandom().nextInt(100_000_000));
  }

  String code() {
    return listener.getLocalPort() + "-" + pin;
  }

  void accept() throws IOException {
    listener.setSoTimeout(120000);
    socket = listener.accept();
    listener.close();
    if (closed) {
      socket.close();
      throw new IOException("Closed");
    }
    socket.setSoTimeout(10000);
    String auth = read(32);
    if (System.nanoTime() > deadline
        || !MessageDigest.isEqual(pin.getBytes(UTF_8), auth.getBytes(UTF_8)))
      throw new IOException("Invalid or expired pairing code");
    socket.setSoTimeout(900000);
  }

  void send(String s) throws IOException {
    byte[] b = s.getBytes(UTF_8);
    if (b.length > LIMIT) throw new IOException("Gateway message too large");
    DataOutputStream out = new DataOutputStream(socket.getOutputStream());
    out.writeInt(b.length);
    out.write(b);
    out.flush();
  }

  String read(int max) throws IOException {
    DataInputStream in = new DataInputStream(socket.getInputStream());
    int n = in.readInt();
    if (n < 0 || n > Math.min(max, LIMIT)) throw new IOException("Invalid gateway message");
    byte[] b = new byte[n];
    in.readFully(b);
    return new String(b, UTF_8);
  }

  public void close() {
    closed = true;
    try {
      listener.close();
    } catch (IOException ignored) {
    }
    try {
      if (socket != null) socket.close();
    } catch (IOException ignored) {
    }
  }
}
