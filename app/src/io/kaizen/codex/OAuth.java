package io.kaizen.codex;

import java.io.*;
import java.math.BigInteger;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.RSAPublicKeySpec;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

/** Public-client Sign in with ChatGPT. No embedded client secret or desktop client identity. */
final class OAuth {
  static final String ISSUER = "https://auth.openai.com";
  static final String RESOURCE = "https://api.openai.com/v1";
  static final String CLIENT = "dynamic_agent_client";
  static final String NAME = "kaizen_android";
  static final String SCOPE =
      "openid profile email offline_access resource.invoke chatgpt.tokens.use.direct";
  private static final SecureRandom random = new SecureRandom();
  private static final int MAX_BODY = 1024 * 1024;
  private static final String CALLBACK = "/auth/callback";

  static final class Failure extends IOException {
    final String code;
    final boolean terminal;

    Failure(String message, String code, boolean terminal) {
      super(message);
      this.code = code;
      this.terminal = terminal;
    }
  }

  static String randomValue() {
    byte[] bytes = new byte[32];
    random.nextBytes(bytes);
    return b64(bytes);
  }

  static String b64(byte[] bytes) {
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  static byte[] decode(String value) {
    return Base64.getUrlDecoder().decode(value);
  }

  static String challenge(String verifier) throws GeneralSecurityException {
    return b64(
        MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
  }

  static boolean equal(String a, String b) {
    return a != null
        && b != null
        && MessageDigest.isEqual(
            a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
  }

  static String form(String... fields) {
    StringBuilder result = new StringBuilder();
    try {
      for (int i = 0; i < fields.length; i += 2) {
        if (i != 0) result.append('&');
        result
            .append(URLEncoder.encode(fields[i], "UTF-8"))
            .append('=')
            .append(URLEncoder.encode(fields[i + 1], "UTF-8"));
      }
    } catch (UnsupportedEncodingException impossible) {
      throw new AssertionError(impossible);
    }
    return result.toString();
  }

  static Map<String, String> query(String raw) throws IOException {
    Map<String, String> fields = new LinkedHashMap<>();
    if (raw == null) return fields;
    for (String part : raw.split("&", -1)) {
      String[] pair = part.split("=", 2);
      try {
        String name = URLDecoder.decode(pair[0], "UTF-8");
        String value = pair.length == 2 ? URLDecoder.decode(pair[1], "UTF-8") : "";
        if (fields.put(name, value) != null) throw new IOException("Ambiguous callback");
      } catch (IllegalArgumentException malformed) {
        throw new IOException("Invalid callback");
      }
    }
    return fields;
  }

  static boolean issuedId(String value) {
    return value != null && value.matches("oaiapp_[A-Za-z0-9_.-]{1,512}");
  }

  private static final class CallbackRejected extends IOException {
    CallbackRejected(String message) {
      super(message);
    }
  }

  static final class Grant {
    final String code, client;

    Grant(String code, String client) {
      this.code = code;
      this.client = client;
    }
  }

  static final class Attempt implements Closeable {
    final String verifier = randomValue(), state = randomValue(), nonce = randomValue();
    final String redirect, authorization, selected;
    final ServerSocket listener;
    private volatile boolean closed;
    private volatile Socket connection;
    final long deadline = System.nanoTime() + TimeUnitMinutes.TEN;

    Attempt(String hostId, String client, String idHint, String email, boolean consent)
        throws IOException, GeneralSecurityException {
      selected = client == null || client.isEmpty() ? CLIENT : client;
      if (!CLIENT.equals(selected) && !issuedId(selected))
        throw new IOException("Invalid registration");
      listener = new ServerSocket();
      listener.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 4);
      listener.setSoTimeout(1000);
      redirect = "http://127.0.0.1:" + listener.getLocalPort() + CALLBACK;
      authorization =
          ISSUER
              + "/api/accounts/authorize?"
              + form(
                  "client_id",
                  selected,
                  "ext_agent_host_id",
                  hostId,
                  "response_type",
                  "code",
                  "redirect_uri",
                  redirect,
                  "scope",
                  SCOPE,
                  "resource",
                  RESOURCE,
                  "state",
                  state,
                  "nonce",
                  nonce,
                  "code_challenge_method",
                  "S256",
                  "code_challenge",
                  challenge(verifier))
              + (CLIENT.equals(selected) ? "&" + form("agent_name_hint", NAME) : "")
              + (!CLIENT.equals(selected) && !idHint.isEmpty()
                  ? "&" + form("id_token_hint", idHint)
                  : "")
              + (!CLIENT.equals(selected) && !email.isEmpty()
                  ? "&" + form("login_hint", email)
                  : "")
              + (consent && !CLIENT.equals(selected) ? "&prompt=consent" : "");
    }

    Grant parse(String target) throws IOException {
      URI uri;
      try {
        uri = new URI(target);
      } catch (URISyntaxException e) {
        return null;
      }
      if (uri.isAbsolute()
          || uri.getRawAuthority() != null
          || uri.getRawFragment() != null
          || !CALLBACK.equals(uri.getRawPath())) return null;
      Map<String, String> q;
      try {
        q = query(uri.getRawQuery());
      } catch (IOException invalid) {
        return null;
      }
      if (!equal(state, q.get("state"))) return null;
      if (q.containsKey("iss") && !ISSUER.equals(q.get("iss"))) return null;
      if (q.containsKey("error"))
        throw new Failure(
            "Authorization was declined or could not complete. You can try again.",
            "authorization_denied",
            false);
      String code = q.get("code"), client = q.get("client_id");
      if (CLIENT.equals(selected)) {
        if (!issuedId(client))
          throw new IOException("OpenAI did not return an issued registration");
      } else {
        if (client != null && !selected.equals(client))
          throw new IOException("Registration changed in callback");
        client = selected;
      }
      if (code == null || code.isEmpty() || code.length() > 8192)
        throw new IOException("Authorization code missing");
      return new Grant(code, client);
    }

    Grant waitForCallback() throws IOException {
      try {
        while (!closed && System.nanoTime() < deadline) {
          Socket s;
          try {
            s = listener.accept();
          } catch (SocketTimeoutException retry) {
            continue;
          }
          connection = s;
          try (Socket peer = s) {
            if (closed) throw new IOException("Sign-in canceled");
            peer.setSoTimeout(2500);
            String request = readLine(peer.getInputStream(), 32768);
            String[] line = request.split(" ", 3);
            if (line.length != 3 || !line[0].equals("GET") || !line[2].startsWith("HTTP/1.")) {
              respond(peer, false, "Invalid request.");
              continue;
            }
            // Require the loopback address and the exact port opened for this attempt.
            String host = "";
            for (int i = 0; i < 60; i++) {
              String header = readLine(peer.getInputStream(), 8192);
              if (header.isEmpty()) break;
              if (header.toLowerCase(Locale.ROOT).startsWith("host:"))
                host = header.substring(5).trim();
            }
            if (!host.equals("127.0.0.1:" + listener.getLocalPort())) {
              respond(peer, false, "Invalid host.");
              continue;
            }
            Grant grant;
            try {
              grant = parse(line[1]);
            } catch (IOException denied) {
              try {
                respond(peer, false, "Sign-in did not complete. Return to Codex.");
              } catch (IOException ignored) {
              }
              if (denied instanceof Failure) throw denied;
              throw new CallbackRejected("OpenAI callback was incomplete or mismatched");
            }
            if (grant == null) {
              respond(peer, false, "This is not the active sign-in. Return to Codex.");
              continue;
            }
            // The browser response confirms the callback only, not token exchange.
            try {
              respond(peer, true, "Authorization received. Return to Codex to finish signing in.");
            } catch (IOException ignored) {
            }
            return grant;
          } catch (Failure | CallbackRejected verifiedError) {
            throw verifiedError;
          } catch (IOException invalidRequest) {
            // A stray, canceled or incomplete connection cannot complete this attempt.
          } finally {
            connection = null;
          }
        }
        throw new IOException(closed ? "Sign-in canceled" : "Sign-in timed out. Start again.");
      } finally {
        close();
      }
    }

    @Override
    public void close() {
      closed = true;
      try {
        listener.close();
      } catch (IOException ignored) {
      }
      Socket s = connection;
      if (s != null)
        try {
          s.close();
        } catch (IOException ignored) {
        }
    }
  }

  private static final class TimeUnitMinutes {
    static final long TEN = java.util.concurrent.TimeUnit.MINUTES.toNanos(10);
  }

  private static String readLine(InputStream input, int max) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    while (out.size() < max) {
      int next = input.read();
      if (next < 0) throw new EOFException();
      if (next == 10)
        return new String(out.toByteArray(), StandardCharsets.US_ASCII).replaceFirst("\\r$", "");
      out.write(next);
    }
    throw new EOFException();
  }

  private static void respond(Socket peer, boolean ok, String body) throws IOException {
    byte[] text =
        ("<!doctype html><meta charset=utf-8><meta name=viewport"
             + " content='width=device-width,initial-scale=1'><title>Codex for Android</title><main"
             + " style='font:18px system-ui;max-width:440px;margin:15vh"
             + " auto;padding:24px'><h2>Codex for Android</h2><p>"
                + body
                + "</p></main>")
            .getBytes(StandardCharsets.UTF_8);
    OutputStream out = peer.getOutputStream();
    out.write(
        ("HTTP/1.1 "
                + (ok ? "200 OK" : "400 Bad Request")
                + "\r\n"
                + "Content-Type: text/html; charset=utf-8\r\n"
                + "Cache-Control: no-store\r\n"
                + "Referrer-Policy: no-referrer\r\n"
                + "Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'\r\n"
                + "Connection: close\r\n"
                + "Content-Length: "
                + text.length
                + "\r\n\r\n")
            .getBytes(StandardCharsets.US_ASCII));
    out.write(text);
    out.flush();
  }

  static JSONObject exchange(Attempt a, Grant g) throws Exception {
    return request(
        ISSUER + "/api/accounts/oauth/token",
        form(
            "grant_type",
            "authorization_code",
            "client_id",
            g.client,
            "code",
            g.code,
            "code_verifier",
            a.verifier,
            "redirect_uri",
            a.redirect,
            "resource",
            RESOURCE),
        "");
  }

  static JSONObject renew(JSONObject saved) throws Exception {
    return request(
        ISSUER + "/api/accounts/oauth/token",
        form(
            "grant_type",
            "refresh_token",
            "client_id",
            saved.getString("client_id"),
            "refresh_token",
            saved.getString("refresh_token"),
            "resource",
            RESOURCE),
        "");
  }

  static void revoke(JSONObject saved) throws Exception {
    if (!saved.optString("refresh_token").isEmpty())
      request(
          ISSUER + "/api/accounts/oauth/revoke",
          form(
              "token",
              saved.getString("refresh_token"),
              "token_type_hint",
              "refresh_token",
              "client_id",
              saved.getString("client_id")),
          "");
  }

  static JSONArray models(String access) throws Exception {
    return modelCatalog(request(RESOURCE + "/models", null, access));
  }

  static JSONArray modelCatalog(JSONObject r) throws Exception {
    JSONArray all = r.getJSONArray("models"), result = new JSONArray();
    for (int i = 0; i < all.length(); i++) {
      JSONObject item = all.optJSONObject(i);
      if (item != null
          && "list".equals(item.optString("visibility"))
          && item.optString("slug").matches("[A-Za-z0-9_./:-]{1,160}"))
        result.put(
            new JSONObject()
                .put("model", item.getString("slug"))
                .put("displayName", item.optString("display_name", item.getString("slug"))));
    }
    if (result.length() == 0) throw new IOException("No models available for this account");
    return result;
  }

  private static JSONObject request(String endpoint, String body, String access) throws Exception {
    // Endpoint constants are controlled by this class. Never follow redirects with credentials.
    HttpsURLConnection h = (HttpsURLConnection) new URL(endpoint).openConnection();
    h.setInstanceFollowRedirects(false);
    h.setConnectTimeout(12000);
    h.setReadTimeout(18000);
    h.setUseCaches(false);
    h.setRequestProperty("Accept", "application/json");
    if (!access.isEmpty()) h.setRequestProperty("Authorization", "Bearer " + access);
    try {
      if (body != null) {
        h.setRequestMethod("POST");
        h.setDoOutput(true);
        h.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        h.setFixedLengthStreamingMode(bytes.length);
        try (OutputStream out = h.getOutputStream()) {
          out.write(bytes);
        }
      }
      int status = h.getResponseCode();
      boolean ok = status >= 200 && status < 300;
      String raw = "";
      try (InputStream in = ok ? h.getInputStream() : h.getErrorStream()) {
        if (in != null) {
          ByteArrayOutputStream bytes = new ByteArrayOutputStream();
          byte[] chunk = new byte[4096];
          for (int n; (n = in.read(chunk)) != -1; ) {
            if (bytes.size() + n > MAX_BODY) throw new IOException("OpenAI response too large");
            bytes.write(chunk, 0, n);
          }
          raw = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        }
      }
      JSONObject result;
      try {
        result = raw.isEmpty() ? new JSONObject() : new JSONObject(raw);
      } catch (JSONException bad) {
        if (ok) throw new IOException("Invalid OpenAI response");
        result = new JSONObject();
      }
      if (!ok) {
        JSONObject error = result.optJSONObject("error");
        String code = error != null ? error.optString("code") : result.optString("error");
        if (!code.matches("[a-zA-Z0-9_-]{1,100}")) code = "http_" + status;
        boolean terminal =
            Arrays.asList(
                    "invalid_grant",
                    "invalid_refresh_token",
                    "token_expired",
                    "refresh_token_expired",
                    "refresh_token_invalidated",
                    "refresh_token_reused")
                .contains(code);
        throw new Failure("OpenAI returned HTTP " + status + " (" + code + ")", code, terminal);
      }
      return result;
    } finally {
      h.disconnect();
    }
  }

  static JSONObject verifiedIdentity(String jwt, String client, String nonce) throws Exception {
    return validate(
        jwt,
        client,
        nonce,
        request(ISSUER + "/.well-known/jwks.json", null, ""),
        System.currentTimeMillis() / 1000);
  }

  // Only RS256 is advertised in OpenAI's published OIDC discovery document.
  static JSONObject validate(String jwt, String client, String nonce, JSONObject jwks, long now)
      throws Exception {
    String[] parts = jwt.split("\\.", -1);
    if (parts.length != 3 || jwt.length() > 65536) throw new IOException("Invalid ID token");
    JSONObject header = new JSONObject(new String(decode(parts[0]), StandardCharsets.UTF_8));
    if (!"RS256".equals(header.optString("alg")) || header.optString("kid").isEmpty())
      throw new IOException("Unsupported ID token signing key");
    JSONArray keys = jwks.getJSONArray("keys");
    boolean valid = false;
    for (int i = 0; i < keys.length(); i++) {
      JSONObject key = keys.getJSONObject(i);
      if (!header.getString("kid").equals(key.optString("kid"))
          || !"RSA".equals(key.optString("kty"))
          || !key.optString("alg", "RS256").equals("RS256")
          || !key.optString("use", "sig").equals("sig")) continue;
      RSAPublicKeySpec spec =
          new RSAPublicKeySpec(
              new BigInteger(1, decode(key.getString("n"))),
              new BigInteger(1, decode(key.getString("e"))));
      if (spec.getModulus().bitLength() < 2048) continue;
      Signature verifier = Signature.getInstance("SHA256withRSA");
      verifier.initVerify(KeyFactory.getInstance("RSA").generatePublic(spec));
      verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
      if (verifier.verify(decode(parts[2]))) {
        valid = true;
        break;
      }
    }
    if (!valid) throw new IOException("ID token signature verification failed");
    JSONObject id = new JSONObject(new String(decode(parts[1]), StandardCharsets.UTF_8));
    Object aud = id.opt("aud");
    boolean audience = client.equals(aud);
    if (aud instanceof JSONArray) {
      JSONArray values = (JSONArray) aud;
      for (int i = 0; i < values.length(); i++)
        if (client.equals(values.optString(i))) audience = true;
      if (values.length() > 1 && !client.equals(id.optString("azp"))) audience = false;
    }
    if (!ISSUER.equals(id.optString("iss"))
        || !audience
        || id.optLong("exp", 0) <= now
        || id.optLong("iat", Long.MAX_VALUE) > now + 120
        || id.optLong("nbf", 0) > now + 120
        || id.optString("sub").isEmpty()
        || (id.has("azp") && !client.equals(id.optString("azp")))
        || (nonce != null && !equal(nonce, id.optString("nonce"))))
      throw new IOException("ID token claims did not match this authorization");
    return id;
  }

  static boolean plan(JSONObject record) {
    List<String> scopes = Arrays.asList(record.optString("scope").split("\\s+"));
    return scopes.containsAll(Arrays.asList("chatgpt.tokens.use.direct", "resource.invoke"));
  }

  static boolean usable(JSONObject r) {
    return r != null
        && plan(r)
        && !r.optString("access_token").isEmpty()
        && r.optLong("expires_at", 0) > System.currentTimeMillis() + 90000;
  }

  static JSONObject record(
      JSONObject tokens, String client, JSONObject identity, JSONObject previous) throws Exception {
    String access = tokens.getString("access_token");
    String refresh = tokens.optString("refresh_token");
    String id =
        tokens.optString("id_token", previous == null ? "" : previous.optString("id_token"));
    String scope = tokens.optString("scope", previous == null ? "" : previous.optString("scope"));
    long expires = tokens.getLong("expires_in");
    if (!issuedId(client)
        || !tokens.optString("token_type").equalsIgnoreCase("Bearer")
        || !access.matches("[!-~]+")
        || access.length() > 65536
        || expires <= 0
        || expires > 86400
        || (!refresh.isEmpty() && (!refresh.matches("[!-~]+") || refresh.length() > 65536)))
      throw new IOException("Invalid token response");
    if (plan(new JSONObject().put("scope", scope)) && refresh.isEmpty())
      throw new IOException("OpenAI did not return a renewable session");
    return new JSONObject()
        .put("client_id", client)
        .put("subject", identity.getString("sub"))
        .put(
            "email",
            identity.optString("email", previous == null ? "" : previous.optString("email")))
        .put(
            "label",
            previous == null ? "ChatGPT account" : previous.optString("label", "ChatGPT account"))
        .put("id_token", id)
        .put("access_token", access)
        .put("refresh_token", refresh)
        .put("scope", scope)
        .put("expires_at", System.currentTimeMillis() + expires * 1000);
  }
}
