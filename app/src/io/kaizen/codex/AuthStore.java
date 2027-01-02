package io.kaizen.codex;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.*;

/** All registrations stored as one atomic, authenticated-encrypted record. */
final class AuthStore {
  private static final String KEY = "kaizen.chatgpt.auth.v1";
  private final SharedPreferences prefs;
  final String host;

  AuthStore(Context context) {
    prefs = context.getSharedPreferences("chatgpt_auth", Context.MODE_PRIVATE);
    synchronized (AuthStore.class) {
      String id = prefs.getString("host", "");
      if (id.isEmpty()) {
        id = "urn:uuid:" + UUID.randomUUID();
        if (!prefs.edit().putString("host", id).commit())
          throw new IllegalStateException("Cannot save installation ID");
      }
      host = id;
    }
  }

  private SecretKey key() throws Exception {
    KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
    ks.load(null);
    if (!ks.containsAlias(KEY)) {
      KeyGenerator gen =
          KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
      gen.init(
          new KeyGenParameterSpec.Builder(
                  KEY, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
              .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
              .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
              .setKeySize(256)
              .build());
      return gen.generateKey();
    }
    return (SecretKey) ks.getKey(KEY, null);
  }

  synchronized JSONObject read() throws Exception {
    String cipherText = prefs.getString("record", "");
    if (cipherText.isEmpty()) return empty();
    String[] parts = cipherText.split("\\.", -1);
    if (parts.length != 2) throw new IllegalStateException("Invalid encrypted account record");
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(
        Cipher.DECRYPT_MODE,
        key(),
        new GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)));
    cipher.updateAAD(host.getBytes(StandardCharsets.UTF_8));
    byte[] clear = cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP));
    return new JSONObject(new String(clear, StandardCharsets.UTF_8));
  }

  synchronized void write(JSONObject value) throws Exception {
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(Cipher.ENCRYPT_MODE, key());
    cipher.updateAAD(host.getBytes(StandardCharsets.UTF_8));
    byte[] encrypted = cipher.doFinal(value.toString().getBytes(StandardCharsets.UTF_8));
    String packed =
        Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP)
            + "."
            + Base64.encodeToString(encrypted, Base64.NO_WRAP);
    if (!prefs.edit().putString("record", packed).commit())
      throw new IllegalStateException("Cannot save account");
  }

  static JSONObject empty() throws JSONException {
    return new JSONObject().put("active", "").put("accounts", new JSONObject());
  }

  static JSONObject active(JSONObject snapshot) {
    return snapshot.optJSONObject("accounts").optJSONObject(snapshot.optString("active"));
  }

  static JSONObject signedOut(JSONObject r) throws JSONException {
    return new JSONObject()
        .put("client_id", r.getString("client_id"))
        .put("subject", r.getString("subject"))
        .put("email", r.optString("email"))
        .put("label", r.optString("label", "ChatGPT account"));
  }
}
