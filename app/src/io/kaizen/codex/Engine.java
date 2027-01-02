package io.kaizen.codex;

import static java.nio.charset.StandardCharsets.UTF_8;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.system.Os;
import android.util.Base64;
import java.io.*;
import java.security.KeyStore;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

final class Engine {
  interface Callback {
    void accept(JSONObject value);
  }

  interface Listener {
    void ready(String version);

    void event(JSONObject msg);

    void failed(String error);
  }

  static JSONObject obj(Object... kv) {
    JSONObject out = new JSONObject();
    try {
      for (int i = 0; i < kv.length; i += 2) out.put((String) kv[i], kv[i + 1]);
    } catch (JSONException e) {
      throw new IllegalArgumentException(e);
    }
    return out;
  }

  static JSONArray array(Object... values) {
    JSONArray a = new JSONArray();
    for (Object v : values) a.put(v);
    return a;
  }

  static String message(Throwable t) {
    return t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
  }

  private final Handler ui = new Handler(Looper.getMainLooper());
  private final ExecutorService writer = Executors.newSingleThreadExecutor();
  private final Map<Integer, Callback> callbacks = new HashMap<>();
  private volatile Process process;
  private BufferedWriter stdin;
  private volatile boolean closed;
  private int id = 0;
  private final Listener client;
  private final Context context;

  static final class Provider {
    final String endpoint, id, token;

    Provider(String endpoint, String id, String token) throws Exception {
      java.net.URI url = new java.net.URI(endpoint);
      if (!"https".equalsIgnoreCase(url.getScheme())
          || url.getHost() == null
          || url.getUserInfo() != null
          || url.getQuery() != null
          || url.getFragment() != null
          || !id.matches("[A-Za-z0-9_./:-]{1,160}")
          || token.isEmpty()
          || token.length() > 4096
          || !token.matches("[!-~]+")) throw new IllegalArgumentException();
      this.endpoint = url.toASCIIString().replaceAll("/+$", "");
      this.id = id;
      this.token = token;
    }

    void configure(ProcessBuilder pb) {
      pb.environment().put("KAIZEN_PROVIDER_KEY", token);
      Collections.addAll(
          pb.command(),
          "-c",
          "model_provider=\"kaizen\"",
          "-c",
          "model=" + "\"" + id + "\"",
          "-c",
          "model_providers.kaizen={name=\"Custom\",base_url="
              + "\""
              + endpoint
              + "\""
              + ",env_key=\"KAIZEN_PROVIDER_KEY\",wire_api=\"responses\"}");
    }
  }

  final Provider provider;
  final String planToken, planClient, planModel;

  private void configurePlan(ProcessBuilder pb) {
    pb.environment().put("ACCESS_TOKEN", planToken);
    Collections.addAll(
        pb.command(),
        "-c",
        "model_provider=\"openai_chatgpt_plan\"",
        "-c",
        "model=\"" + planModel + "\"",
        "-c",
        "model_providers.openai_chatgpt_plan.name=\"ChatGPT plan\"",
        "-c",
        "model_providers.openai_chatgpt_plan.base_url=\"https://api.openai.com/v1\"",
        "-c",
        "model_providers.openai_chatgpt_plan.env_key=\"ACCESS_TOKEN\"",
        "-c",
        "model_providers.openai_chatgpt_plan.wire_api=\"responses\"",
        "-c",
        "model_providers.openai_chatgpt_plan.requires_openai_auth=false",
        "-c",
        "model_providers.openai_chatgpt_plan.supports_websockets=false");
  }

  Engine(
      Context c,
      Listener l,
      Provider provider,
      String planToken,
      String planClient,
      String planModel) {
    this.provider = provider;
    this.planToken = planToken;
    this.planClient = planClient;
    this.planModel = planModel;
    context = c.getApplicationContext();
    client = l;
  }

  void start() {
    new Thread(this::run, "codex-stdio").start();
  }

  private void run() {
    StringBuilder diagnostics = new StringBuilder();
    try {
      File home =
          new File(
              context.getNoBackupFilesDir(),
              provider != null
                  ? "provider"
                  : !planToken.isEmpty() ? "plan-" + planClient : "offline");
      File tmp = new File(context.getCacheDir(), "tmp");
      File libs = new File(context.getCacheDir(), "links");
      File cwd = new File(context.getFilesDir(), "session");
      for (File f : new File[] {home, tmp, libs, cwd})
        if (!f.isDirectory() && !f.mkdirs()) throw new IOException("Cannot create " + f.getName());
      File bin = new File(context.getApplicationInfo().nativeLibraryDir);
      for (String name : new String[] {"ssl", "crypto"}) {
        File alias = new File(libs, "lib" + name + ".so.4");
        File real = new File(bin, "lib" + name + "4.so");
        if (!alias.getCanonicalFile().equals(real)) {
          alias.delete();
          Os.symlink(real.getPath(), alias.getPath());
        }
      }
      File ca = new File(tmp, "roots.pem");
      KeyStore roots = KeyStore.getInstance("AndroidCAStore");
      roots.load(null);
      try (PrintWriter out = new PrintWriter(ca, "UTF-8")) {
        for (String alias : Collections.list(roots.aliases())) {
          if (!alias.startsWith("system:")) continue;
          out.println("-----BEGIN CERTIFICATE-----");
          out.print(
              Base64.encodeToString(roots.getCertificate(alias).getEncoded(), Base64.DEFAULT));
          out.println("-----END CERTIFICATE-----");
        }
      }
      if (ca.length() == 0) throw new IOException("No Android system trust roots");
      ProcessBuilder pb =
          new ProcessBuilder(
              new File(bin, "libcodex.so").getPath(), "app-server", "--listen", "stdio://");
      pb.directory(cwd);
      if (provider != null) provider.configure(pb);
      else if (!planToken.isEmpty()) configurePlan(pb);
      Map<String, String> env = pb.environment();
      env.put("HOME", context.getNoBackupFilesDir().getPath());
      env.put("CODEX_HOME", home.getPath());
      env.put("TMPDIR", tmp.getPath());
      env.put("LD_LIBRARY_PATH", libs.getPath() + ":" + bin.getPath());
      env.put("PATH", "/system/bin:/system/xbin");
      env.put("SHELL", "/system/bin/sh");
      env.put("SSL_CERT_FILE", ca.getPath());
      env.put("CODEX_CA_CERTIFICATE", ca.getPath());
      env.put("RUST_LOG", "error");
      Process p = pb.start();
      process = p;
      if (closed) {
        p.destroy();
        return;
      }
      new Thread(
              () -> {
                try (BufferedReader r =
                    new BufferedReader(new InputStreamReader(p.getErrorStream(), UTF_8))) {
                  String line;
                  while ((line = r.readLine()) != null) {
                    if (line.contains("CANNOT LINK EXECUTABLE")
                        || line.contains("cannot locate symbol")
                        || line.contains("error: unexpected argument"))
                      synchronized (diagnostics) {
                        if (diagnostics.length() < 400) diagnostics.append(line);
                      }
                  }
                } catch (IOException ignored) {
                }
              },
              "codex-errors")
          .start();
      stdin = new BufferedWriter(new OutputStreamWriter(p.getOutputStream(), UTF_8));
      ui.post(
          () -> {
            if (closed) return;
            request(
                "initialize",
                obj(
                    "clientInfo",
                    obj(
                        "name",
                        OAuth.NAME,
                        "title",
                        "Codex for Android by Kaizen",
                        "version",
                        "0.3.0"),
                    "capabilities",
                    obj("experimentalApi", true)),
                r -> {
                  send(obj("method", "initialized", "params", obj()));
                  client.ready(r.optString("userAgent").split(" ")[0]);
                });
          });
      try (BufferedReader r =
          new BufferedReader(new InputStreamReader(p.getInputStream(), UTF_8))) {
        String line;
        while (!closed && (line = r.readLine()) != null) {
          JSONObject msg = new JSONObject(line);
          ui.post(() -> receive(msg));
        }
      }
      if (!closed) {
        int code = p.waitFor();
        throw new IOException("Engine stopped (" + code + "). " + diagnostics);
      }
    } catch (Exception e) {
      fail(message(e));
    }
  }

  void request(String method, JSONObject params, Callback cb) {
    if (closed) return;
    int next = ++id;
    callbacks.put(next, cb);
    send(obj("id", next, "method", method, "params", params));
  }

  void result(Object id, boolean success, String text) {
    send(
        obj(
            "id",
            id,
            "result",
            obj(
                "success",
                success,
                "contentItems",
                array(obj("type", "inputText", "text", text)))));
  }

  void unsupported(Object id) {
    send(
        obj(
            "id",
            id,
            "error",
            obj("code", -32601, "message", "Unavailable in this Android workspace")));
  }

  private void send(JSONObject msg) {
    if (closed) return;
    writer.execute(
        () -> {
          try {
            stdin.write(msg.toString());
            stdin.newLine();
            stdin.flush();
          } catch (Exception e) {
            fail(message(e));
          }
        });
  }

  private void receive(JSONObject msg) {
    if (closed) return;
    if (msg.has("method")) {
      client.event(msg);
      return;
    }
    Callback cb = callbacks.remove(msg.optInt("id"));
    if (cb == null) return;
    if (msg.has("error")) client.event(msg);
    else cb.accept(msg.optJSONObject("result") == null ? obj() : msg.optJSONObject("result"));
  }

  private void fail(String why) {
    ui.post(
        () -> {
          if (!closed) {
            close();
            client.failed(why);
          }
        });
  }

  void close() {
    closed = true;
    callbacks.clear();
    writer.shutdownNow();
    if (process != null) process.destroy();
  }
}
