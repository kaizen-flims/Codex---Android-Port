package io.kaizen.codex;

import android.content.*;
import android.net.Uri;
import android.os.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Coordinates browser consent, protected local accounts, and the plan-enabled engine. */
final class ChatAuth {
  // One queue per process. Refresh tokens rotate; no two activities may refresh concurrently.
  private static final ExecutorService work = Executors.newSingleThreadExecutor();
  private static final String USAGE = "https://chatgpt.com/settings/usage";
  final MainActivity a;
  final AuthStore store;
  private JSONObject snapshot;
  private volatile OAuth.Attempt attempt;
  private volatile boolean dead;
  private boolean pending;
  private boolean catalogPending;
  private String catalogError = "";
  private JSONObject retryRegistration;
  JSONArray catalog = new JSONArray();
  private Sheet waiting;
  private long generation;
  private final Object gate = new Object();
  private final Handler ui = new Handler(Looper.getMainLooper());

  ChatAuth(MainActivity a) {
    this.a = a;
    store = new AuthStore(a);
    try {
      snapshot = store.read();
    } catch (Exception e) {
      // Do not overwrite unreadable credentials automatically.
      try {
        snapshot = AuthStore.empty();
      } catch (JSONException impossible) {
        throw new AssertionError(impossible);
      }
      catalogError = "Saved credentials could not be opened. They remain on this device.";
    }
  }

  JSONObject active() {
    return AuthStore.active(snapshot);
  }

  String registration() {
    return active() == null ? "" : active().optString("client_id");
  }

  String email() {
    return active() == null ? "" : active().optString("email", "");
  }

  boolean connected() {
    return active() != null && !active().optString("access_token").isEmpty();
  }

  boolean plan() {
    return connected() && OAuth.plan(active());
  }

  boolean usable() {
    return OAuth.usable(active());
  }

  String access() {
    return usable() ? active().optString("access_token") : "";
  }

  boolean working() {
    return pending || catalogPending;
  }

  void usage() {
    browser(USAGE);
  }

  private void browser(String url) {
    try {
      a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
    } catch (ActivityNotFoundException noBrowser) {
      a.toast("Install a web browser to continue");
    }
  }

  void menu() {
    if (a.busy) {
      a.toast("Finish the current turn first");
      return;
    }
    if (catalogPending) {
      a.toast("Checking your ChatGPT plan…");
      return;
    }
    if (pending) {
      if (waiting != null && !waiting.isShowing()) waiting.show();
      else if (waiting == null) a.toast("Finishing account operation…");
      return;
    }
    Sheet d = a.dialog("ChatGPT account");
    JSONObject current = active();
    if (connected()) {
      d.section("Active account")
          .description(
              (email().isEmpty() ? current.optString("label") : email())
                  + "\n"
                  + (plan() ? "ChatGPT plan authorized" : "Signed in · plan usage unavailable"));
      if (plan()) {
        d.item("gateway", "Manage usage", "Review your plan and this app’s limits", this::usage);
        d.item(
            "chat",
            "Reconnect account",
            "Review your existing registration",
            () -> login(current, false));
        if (catalog.length() == 0 || !usable())
          d.item(
              "model",
              "Retry model list",
              catalogError.isEmpty() ? null : catalogError,
              () -> ensureReady(true));
      } else
        d.item(
            "chat",
            "Enable ChatGPT plan usage",
            "Review permissions with OpenAI",
            () -> login(current, true));
      d.item(
          "close",
          "Sign out",
          "Revoke this session and retain local project files",
          this::confirmSignOut);
    } else {
      d.description(
          "Sign in on OpenAI’s website and authorize this independent app to use your eligible"
              + " ChatGPT plan. Local files and notes work without an account.");
      if (!catalogError.isEmpty()) d.description(catalogError);
    }
    if (retryRegistration != null)
      d.item(
          "chat",
          "Retry pending registration",
          "Continue the previous browser authorization",
          () -> login(retryRegistration, false));
    JSONObject accounts = snapshot.optJSONObject("accounts");
    if (accounts.length() > 0) {
      d.divider().section("Saved accounts");
      Iterator<String> it = accounts.keys();
      while (it.hasNext()) {
        JSONObject saved = accounts.optJSONObject(it.next());
        if (saved == null || (connected() && registration().equals(saved.optString("client_id"))))
          continue;
        d.item(
            "chat",
            saved.optString("email", "").isEmpty()
                ? saved.optString("label")
                : saved.optString("email"),
            saved.optString("label")
                + " · "
                + (saved.optString("access_token").isEmpty() ? "Sign in again" : "Continue"),
            () -> login(saved, false));
      }
    }
    d.setPositiveButton(
        connected() || accounts.length() > 0 ? "Add account" : "Continue with ChatGPT",
        (box, i) -> login(null, false));
    d.show();
  }

  private void setPending(boolean value) {
    pending = value;
    a.login = value;
    a.refresh();
  }

  private void hideWaiting() {
    if (waiting != null) waiting.closeNow();
    waiting = null;
  }

  private void login(JSONObject selected, boolean consent) {
    if (pending || catalogPending || a.busy || a.book.loading || a.link != null) {
      a.toast("Finish the current operation first");
      return;
    }
    setPending(true);
    long epoch = ++generation;
    final OAuth.Attempt flow;
    try {
      flow =
          new OAuth.Attempt(
              store.host,
              selected == null ? null : selected.optString("client_id"),
              selected == null ? "" : selected.optString("id_token"),
              selected == null ? "" : selected.optString("email"),
              consent);
    } catch (Exception e) {
      setPending(false);
      error("Could not start the local browser callback. Try again.");
      return;
    }
    attempt = flow;
    waiting =
        a.dialog("Continue in your browser")
            .setMessage(
                "OpenAI will ask you to review account and plan permissions. After approving,"
                    + " return here. This app never asks for your ChatGPT password. The callback"
                    + " stays on this device.")
            .setNegativeButton("Cancel", (d, i) -> cancel())
            .setPositiveButton("Open browser", null)
            .cancelWith(d -> cancel())
            .present();
    waiting.getButton(-1).setOnClickListener(v -> browser(flow.authorization));
    browser(flow.authorization);
    work.execute(
        () -> {
          OAuth.Grant grant = null;
          try {
            grant = flow.waitForCallback();
            if (dead || attempt != flow) return;
            JSONObject tokens = OAuth.exchange(flow, grant);
            JSONObject identity =
                OAuth.verifiedIdentity(tokens.getString("id_token"), grant.client, flow.nonce);
            if (selected != null
                && !selected.optString("subject").isEmpty()
                && !selected.getString("subject").equals(identity.getString("sub")))
              throw new java.io.IOException("The browser returned a different ChatGPT account");
            JSONObject record = OAuth.record(tokens, grant.client, identity, selected);
            JSONObject next = store.read();
            JSONObject accounts = next.getJSONObject("accounts");
            JSONObject existing = accounts.optJSONObject(grant.client);
            if (existing != null
                && !existing.getString("subject").equals(identity.getString("sub")))
              throw new java.io.IOException("Registration identity changed");
            if (selected == null || selected.optString("subject").isEmpty())
              record.put(
                  "label",
                  "Account "
                      + (existing == null
                          ? (accounts.length() + 1)
                          : existing.optString("label").replace("Account ", "")));
            boolean stored = false;
            synchronized (gate) {
              if (!dead && attempt == flow) {
                accounts.put(grant.client, record);
                next.put("active", grant.client);
                store.write(next);
                attempt = null; // no cancellation after the durable commit
                stored = true;
              }
            }
            if (!stored) {
              try {
                OAuth.revoke(record);
              } catch (Exception ignored) {
              }
              return;
            }
            ui.post(
                () -> {
                  if (dead || epoch != generation) return;
                  attempt = null;
                  retryRegistration = null;
                  hideWaiting();
                  applyAccount(next);
                  setPending(false);
                  boolean first = !a.prefs.getBoolean("plan_welcome", false) && plan();
                  ensureReady(false);
                  if (first) {
                    a.prefs.edit().putBoolean("plan_welcome", true).apply();
                    a.dialog("You’re using your ChatGPT plan")
                        .setMessage(
                            "Eligible AI requests in this app use your ChatGPT plan. Review usage"
                                + " and limits in ChatGPT settings.")
                        .setNegativeButton("Manage usage", (d, i) -> usage())
                        .setPositiveButton("Got it", null)
                        .show();
                  } else if (!plan()) {
                    a.dialog("Signed in")
                        .setMessage(
                            "Your account was verified. ChatGPT plan permission is unavailable. You"
                                + " can enable it in Account or use your existing provider.")
                        .setPositiveButton("Done", null)
                        .show();
                  }
                });
          } catch (Exception e) {
            final String retry =
                grant != null
                        && e instanceof OAuth.Failure
                        && "invalid_grant".equals(((OAuth.Failure) e).code)
                    ? grant.client
                    : "";
            ui.post(
                () -> {
                  if (dead || epoch != generation) return;
                  if (!retry.isEmpty()) {
                    try {
                      retryRegistration =
                          selected != null ? selected : new JSONObject().put("client_id", retry);
                    } catch (JSONException ignored) {
                    }
                  }
                  attempt = null;
                  hideWaiting();
                  setPending(false);
                  error(
                      safe(
                          e,
                          "Sign-in could not complete. Check your browser and connection, then try"
                              + " again."));
                });
          }
        });
  }

  private String safe(Exception e, String fallback) {
    if (e instanceof OAuth.Failure) return e.getMessage();
    // Only display our fixed messages. Transport and parser exceptions may contain tokens or URLs.
    return fallback;
  }

  void cancel() {
    OAuth.Attempt flow;
    synchronized (gate) {
      flow = attempt;
      if (flow == null) {
        a.toast("Finishing sign-in…");
        return;
      }
      generation++;
      attempt = null;
    }
    flow.close();
    hideWaiting();
    setPending(false);
  }

  private void error(String message) {
    a.dialog("ChatGPT connection").setMessage(message).setPositiveButton("OK", null).show();
  }

  private void applyAccount(JSONObject next) {
    String before = registration();
    String after = next.optString("active");
    // Save to the old identity's history before switching scopes.
    if (!before.equals(after)) a.book.save();
    snapshot = next;
    catalog = new JSONArray();
    catalogError = "";
    if (!before.equals(after)) a.book.restore();
    a.invalidateEngineThreads();
    a.start();
  }

  void ensureReady(boolean announce) {
    if (dead || pending || catalogPending || a.busy || a.provider != null || !plan()) return;
    if (usable() && catalog.length() > 0 && !announce) return;
    final String selected = registration();
    catalogPending = true;
    a.refresh();
    work.execute(
        () -> {
          JSONObject updated = null;
          JSONArray list = null;
          String failure = "";
          boolean refreshed = false;
          boolean terminal = false;
          try {
            JSONObject latest = store.read();
            if (!selected.equals(latest.optString("active")))
              throw new java.io.IOException("Account changed");
            JSONObject record = AuthStore.active(latest);
            if (!OAuth.usable(record)) {
              JSONObject tokens = OAuth.renew(record);
              String id = tokens.optString("id_token");
              JSONObject identity =
                  id.isEmpty()
                      ? new JSONObject()
                          .put("sub", record.getString("subject"))
                          .put("email", record.optString("email"))
                      : OAuth.verifiedIdentity(id, selected, null);
              if (!record.getString("subject").equals(identity.getString("sub")))
                throw new java.io.IOException("Account identity changed");
              record = OAuth.record(tokens, selected, identity, record);
              latest.getJSONObject("accounts").put(selected, record);
              store.write(latest);
              refreshed = true;
            }
            updated = latest;
            if (OAuth.plan(record)) list = OAuth.models(record.getString("access_token"));
            else failure = "ChatGPT plan permission is no longer available for this account.";
          } catch (Exception e) {
            failure =
                safe(
                    e,
                    "Could not refresh the session or load your models. Try again from Account.");
            if (e instanceof OAuth.Failure && ((OAuth.Failure) e).terminal) {
              try {
                JSONObject latest = store.read();
                if (selected.equals(latest.optString("active"))) {
                  latest
                      .getJSONObject("accounts")
                      .put(selected, AuthStore.signedOut(AuthStore.active(latest)));
                  store.write(latest);
                  updated = latest;
                  terminal = true;
                }
              } catch (Exception ignored) {
              }
            }
          }
          final JSONObject result = updated;
          final JSONArray available = list;
          final String reason = failure;
          final boolean changed = refreshed || terminal;
          ui.post(
              () -> {
                if (dead) return;
                catalogPending = false;
                if (!selected.equals(registration())) {
                  a.refresh();
                  return;
                }
                if (result != null) snapshot = result;
                if (available != null) catalog = available;
                else if (changed || !usable()) catalog = new JSONArray();
                catalogError = reason;
                if (changed
                    || !usable() && a.engineHasPlan()
                    || (available != null && !a.engineHasPlan())) {
                  a.invalidateEngineThreads();
                  a.start();
                } else if (available != null) a.applyPlanModels();
                a.refresh();
                if (announce && !reason.isEmpty()) error(reason);
                else if (changed && !connected())
                  a.toast("ChatGPT session ended. Sign in again from Account.");
                else if (announce && available != null)
                  a.toast("ChatGPT models updated. Send your task when ready.");
              });
        });
  }

  private void confirmSignOut() {
    a.dialog("Sign out?")
        .setMessage(
            "This stops requests for the active account and attempts to revoke its refresh token."
                + " Your project files and local conversation history stay on this phone.")
        .setNegativeButton("Keep", null)
        .setPositiveButton("Sign out", (d, i) -> signOut())
        .show();
  }

  private void signOut() {
    if (pending || catalogPending || a.busy || a.link != null || !connected()) {
      a.toast("Wait for the account operation to finish");
      return;
    }
    final String selected = registration();
    setPending(true);
    // Stop the old engine immediately; never send a request while sign-out is pending.
    if (a.engine != null) a.engine.close();
    a.online = a.signedIn = false;
    a.refresh();
    work.execute(
        () -> {
          boolean revoked = true;
          try {
            JSONObject next = store.read();
            if (!selected.equals(next.optString("active")))
              throw new java.io.IOException("Account changed");
            JSONObject record = AuthStore.active(next);
            try {
              OAuth.revoke(record);
            } catch (Exception e) {
              revoked = false;
              // One bounded retry, preserving the rotation credential until the attempt finishes.
              try {
                Thread.sleep(900);
                OAuth.revoke(record);
                revoked = true;
              } catch (Exception ignored) {
              }
            }
            next.getJSONObject("accounts").put(selected, AuthStore.signedOut(record));
            next.put("active", "");
            store.write(next);
            final boolean remote = revoked;
            ui.post(
                () -> {
                  if (dead) return;
                  applyAccount(next);
                  setPending(false);
                  if (!remote)
                    error(
                        "Signed out locally. OpenAI did not confirm revocation. You can disconnect"
                            + " this app in ChatGPT Settings.");
                  else a.toast("Signed out");
                });
          } catch (Exception e) {
            ui.post(
                () -> {
                  if (dead) return;
                  setPending(false);
                  error("Could not clear the saved session. Retry sign-out. Requests are paused.");
                });
          }
        });
  }

  void close() {
    OAuth.Attempt flow;
    synchronized (gate) {
      dead = true;
      flow = attempt;
      attempt = null;
    }
    if (flow != null) flow.close();
  }
}
