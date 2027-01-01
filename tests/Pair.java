package io.kaizen.codex;

import java.io.IOException;

public class Pair {
  public static void main(String[] args) throws Exception {
    try (Gateway g = new Gateway()) {
      System.out.println(g.code());
      try {
        g.accept();
      } catch (IOException e) {
        if ("invalid".equals(args[0]) && e.getMessage().contains("Invalid")) return;
        throw e;
      }
      if ("invalid".equals(args[0])) throw new AssertionError("Bad PIN accepted");
      if ("PC".equals(args[0])) {
        g.send("PC");
        g.send("Inspect README.md");
        if (!g.read(2048).equals("Done ✓")) throw new AssertionError();
      } else {
        g.send("PHONE");
        if (!g.read(2048).equals("Review file")) throw new AssertionError();
        g.send("Accepted ✓");
      }
    }
  }
}
