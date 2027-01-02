package io.kaizen.codex;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import java.security.KeyStore;
import org.json.JSONObject;

public final class AuthStoreTest extends Instrumentation {
  private static void check(boolean value, String why) {
    if (!value) throw new AssertionError(why);
  }

  @Override
  public void onCreate(Bundle args) {
    super.onCreate(args);
    start();
  }

  @Override
  public void onStart() {
    Bundle result = new Bundle();
    try {
      Context c = getContext();
      check(
          c.getPackageName().equals("io.kaizen.codex.authcheck"), "Isolated test package required");
      AuthStore store = new AuthStore(c);
      JSONObject snapshot = store.read();
      String client = "oaiapp_fixture_keystore";
      JSONObject record =
          new JSONObject()
              .put("client_id", client)
              .put("subject", "fixture-only")
              .put("email", "fixture@example.invalid")
              .put("label", "Fixture")
              .put("access_token", "local-test-access-ONLY")
              .put("refresh_token", "local-test-refresh-ONLY")
              .put("id_token", "local-test-id-ONLY");
      snapshot.getJSONObject("accounts").put(client, record);
      snapshot.put("active", client);
      store.write(snapshot);
      AuthStore reopened = new AuthStore(c);
      check(reopened.host.equals(store.host), "Host stable after reopening");
      JSONObject roundtrip = reopened.read();
      check(
          AuthStore.active(roundtrip).getString("access_token").equals("local-test-access-ONLY"),
          "Encrypted round trip");
      KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
      keyStore.load(null);
      check(keyStore.containsAlias("kaizen.chatgpt.auth.v1"), "Android Keystore key");
      String raw =
          c.getSharedPreferences("chatgpt_auth", Context.MODE_PRIVATE).getString("record", "");
      check(
          !raw.contains("local-test") && !raw.contains("fixture@example.invalid"),
          "No plaintext tokens");
      snapshot.getJSONObject("accounts").put(client, AuthStore.signedOut(record));
      snapshot.put("active", "");
      reopened.write(snapshot);
      JSONObject signedOut = reopened.read();
      check(AuthStore.active(signedOut) == null, "No active credentials after signout");
      JSONObject saved = signedOut.getJSONObject("accounts").getJSONObject(client);
      check(
          !saved.has("access_token") && !saved.has("refresh_token") && !saved.has("id_token"),
          "Tokens removed");
      check(saved.getString("subject").equals("fixture-only"), "Saved registration");
      result.putString(
          "stream", "PASS Android Keystore encryption, reopening and signed-out registration\n");
      finish(-1, result);
    } catch (Throwable e) {
      result.putString(
          "stream", "FAIL " + e.getClass().getSimpleName() + ": " + e.getMessage() + "\n");
      finish(0, result);
    }
  }
}
