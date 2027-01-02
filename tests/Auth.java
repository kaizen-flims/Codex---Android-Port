package io.kaizen.codex;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public final class Auth {
  static void check(boolean value, String name) {
    if (!value) throw new AssertionError(name);
  }

  interface Checked {
    void run() throws Exception;
  }

  static void reject(Checked fn, String name) throws Exception {
    try {
      fn.run();
    } catch (Exception e) {
      return;
    }
    throw new AssertionError(name);
  }

  static final String CLIENT = "oaiapp_fixture_123",
      HOST = "urn:uuid:00000000-0000-4000-8000-000000000000";

  static String http(OAuth.Attempt attempt, String path, boolean correctHost) throws Exception {
    try (Socket conn = new Socket("127.0.0.1", attempt.listener.getLocalPort())) {
      conn.setSoTimeout(5000);
      conn.getOutputStream()
          .write(
              ("GET "
                      + path
                      + " HTTP/1.1\r\nHost: "
                      + (correctHost ? "127.0.0.1" : "localhost")
                      + ":"
                      + attempt.listener.getLocalPort()
                      + "\r\nConnection: close\r\n\r\n")
                  .getBytes(StandardCharsets.US_ASCII));
      ByteArrayOutputStream data = new ByteArrayOutputStream();
      byte[] buffer = new byte[2048];
      for (int n; (n = conn.getInputStream().read(buffer)) != -1; ) data.write(buffer, 0, n);
      return data.toString("UTF-8");
    }
  }

  static void callbacks() throws Exception {
    ExecutorService queue = Executors.newSingleThreadExecutor();
    try (OAuth.Attempt a = new OAuth.Attempt(HOST, null, "", "", false)) {
      Map<String, String> params = OAuth.query(new URI(a.authorization).getRawQuery());
      check(params.get("client_id").equals("dynamic_agent_client"), "dynamic registration");
      check(params.get("agent_name_hint").equals(OAuth.NAME), "actual client name");
      check(params.get("ext_agent_host_id").equals(HOST), "stable host");
      check(params.get("redirect_uri").equals(a.redirect), "redirect");
      check(params.get("resource").equals(OAuth.RESOURCE), "resource");
      check(params.get("code_challenge").equals(OAuth.challenge(a.verifier)), "PKCE");
      check(
          !params.containsKey("code_verifier") && !params.containsKey("client_secret"),
          "no verifier in URL");
      check(!a.nonce.equals(a.state) && !a.state.equals(a.verifier), "independent secrets");
      Future<OAuth.Grant> pending = queue.submit(a::waitForCallback);
      String good = "/auth/callback?code=fixture&client_id=" + CLIENT + "&state=" + a.state;
      check(http(a, good, false).startsWith("HTTP/1.1 400"), "reject wrong host");
      check(
          http(a, good + "&state=extra", true).startsWith("HTTP/1.1 400"),
          "reject duplicate state");
      check(
          http(a, good.replace(a.state, "wrong"), true).startsWith("HTTP/1.1 400"),
          "reject wrong state");
      check(
          http(a, good.replace("/auth/callback", "/other"), true).startsWith("HTTP/1.1 400"),
          "reject wrong path");
      check(!pending.isDone(), "stray events don't consume the attempt");
      check(http(a, good, true).startsWith("HTTP/1.1 200"), "accept correct callback");
      OAuth.Grant g = pending.get(5, TimeUnit.SECONDS);
      check(g.client.equals(CLIENT) && g.code.equals("fixture"), "issued client");
    } finally {
      queue.shutdownNow();
    }
    try (OAuth.Attempt a = new OAuth.Attempt(HOST, CLIENT, "hint", "test@example.invalid", true)) {
      Map<String, String> params = OAuth.query(new URI(a.authorization).getRawQuery());
      check(
          params.get("client_id").equals(CLIENT) && !params.containsKey("agent_name_hint"),
          "reuse issued registration");
      check(params.get("prompt").equals("consent"), "consent only on explicit request");
      String good = "/auth/callback?code=fixture&state=" + a.state;
      check(a.parse(good).client.equals(CLIENT), "optional client id");
      reject(() -> a.parse(good + "&client_id=oaiapp_other"), "reject changed client");
      reject(() -> a.parse(good + "&error=access_denied"), "consent declined");
      reject(() -> a.parse(good.replace("code=fixture", "code=")), "missing code");
      check(
          a.parse(good.replace(a.state, "wrong") + "&error=access_denied") == null,
          "untrusted error");
      check(a.parse(good + "&iss=https%3A%2F%2Fexample.invalid") == null, "issuer mismatch");
    }
    try (OAuth.Attempt a = new OAuth.Attempt(HOST, null, "", "", false)) {
      reject(() -> a.parse("/auth/callback?code=fixture&state=" + a.state), "missing issued id");
      a.close();
      reject(a::waitForCallback, "canceled listener");
    }
    System.out.println("PASS OAuth callback, PKCE, cancellation and registration checks");
  }

  static String jwt(KeyPair keys, JSONObject header, JSONObject data) throws Exception {
    String signed =
        OAuth.b64(header.toString().getBytes(StandardCharsets.UTF_8))
            + "."
            + OAuth.b64(data.toString().getBytes(StandardCharsets.UTF_8));
    Signature signer = Signature.getInstance("SHA256withRSA");
    signer.initSign(keys.getPrivate());
    signer.update(signed.getBytes(StandardCharsets.US_ASCII));
    return signed + "." + OAuth.b64(signer.sign());
  }

  static void tokens() throws Exception {
    KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
    gen.initialize(2048);
    KeyPair keys = gen.generateKeyPair(), other = gen.generateKeyPair();
    RSAPublicKey pub = (RSAPublicKey) keys.getPublic();
    JSONObject key =
        new JSONObject()
            .put("kty", "RSA")
            .put("kid", "fixture")
            .put("use", "sig")
            .put("alg", "RS256")
            .put("n", OAuth.b64(pub.getModulus().toByteArray()))
            .put("e", OAuth.b64(pub.getPublicExponent().toByteArray()));
    JSONObject jwks = new JSONObject().put("keys", new JSONArray().put(key));
    JSONObject header = new JSONObject().put("alg", "RS256").put("kid", "fixture");
    long now = System.currentTimeMillis() / 1000;
    JSONObject claims =
        new JSONObject()
            .put("iss", OAuth.ISSUER)
            .put("aud", CLIENT)
            .put("exp", now + 3600)
            .put("iat", now)
            .put("sub", "subject")
            .put("nonce", "nonce")
            .put("email", "fixture@example.invalid");
    String valid = jwt(keys, header, claims);
    JSONObject id = OAuth.validate(valid, CLIENT, "nonce", jwks, now);
    check(id.getString("sub").equals("subject"), "verified identity");
    reject(() -> OAuth.validate(valid, CLIENT, "wrong", jwks, now), "wrong nonce");
    reject(() -> OAuth.validate(valid, "oaiapp_other", "nonce", jwks, now), "wrong audience");
    reject(() -> OAuth.validate(valid, CLIENT, "nonce", jwks, now + 3601), "expired");
    reject(
        () -> OAuth.validate(jwt(other, header, claims), CLIENT, "nonce", jwks, now),
        "wrong signature");
    reject(
        () ->
            OAuth.validate(
                jwt(keys, new JSONObject().put("alg", "none").put("kid", "fixture"), claims),
                CLIENT,
                "nonce",
                jwks,
                now),
        "no alg");
    JSONObject tokens =
        new JSONObject()
            .put("access_token", "fixture-access")
            .put("refresh_token", "fixture-refresh")
            .put("id_token", valid)
            .put("token_type", "Bearer")
            .put("expires_in", 3600)
            .put("scope", OAuth.SCOPE);
    JSONObject record = OAuth.record(tokens, CLIENT, id, null);
    check(OAuth.usable(record), "plan and renewed session");
    JSONObject noPermission =
        new JSONObject(tokens.toString()).put("scope", "openid profile email");
    check(
        !OAuth.usable(OAuth.record(noPermission, CLIENT, id, null)),
        "identity alone is not plan permission");
    JSONObject renewal =
        new JSONObject(tokens.toString())
            .put("refresh_token", "replacement")
            .put("access_token", "new");
    renewal.remove("id_token");
    renewal.remove("scope");
    JSONObject renewed = OAuth.record(renewal, CLIENT, id, record);
    check(renewed.getString("refresh_token").equals("replacement"), "rotate refresh token");
    check(
        renewed.getString("id_token").equals(valid) && OAuth.usable(renewed),
        "preserve validated identity and scope");
    renewal.remove("refresh_token");
    reject(() -> OAuth.record(renewal, CLIENT, id, record), "reject missing refresh");
    JSONObject catalog =
        new JSONObject()
            .put(
                "models",
                new JSONArray()
                    .put(
                        new JSONObject()
                            .put("slug", "model-b")
                            .put("display_name", "Model B")
                            .put("visibility", "list"))
                    .put(new JSONObject().put("slug", "hidden").put("visibility", "hidden"))
                    .put(new JSONObject().put("slug", "model-a").put("visibility", "list")));
    JSONArray models = OAuth.modelCatalog(catalog);
    check(
        models.length() == 2 && models.getJSONObject(0).getString("model").equals("model-b"),
        "eligible catalog order/filter");
    System.out.println(
        "PASS signed identity, nonce, audience, expiry, plan scope, rotating tokens and model"
            + " catalog");
  }

  public static void main(String[] args) throws Exception {
    callbacks();
    tokens();
  }
}
