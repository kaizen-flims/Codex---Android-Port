package io.kaizen.codex;

import static io.kaizen.codex.Engine.obj;

import android.content.*;
import android.graphics.Typeface;
import android.os.*;
import android.text.*;
import android.text.style.*;
import android.widget.*;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/** A transcript is a local record, never a model session or an implicit prompt. */
final class Notebook {
  final MainActivity a;
  final SharedPreferences disk;
  final Handler ui = new Handler(Looper.getMainLooper());
  final WeakHashMap<TextView, String> raw = new WeakHashMap<>();
  boolean loading = true, binding;
  String scope;
  final Runnable persist = this::save;

  abstract static class Changed implements TextWatcher {
    public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

    public void onTextChanged(CharSequence s, int start, int before, int count) {}
  }

  Notebook(MainActivity a) {
    this.a = a;
    disk = a.getSharedPreferences("local_threads", 0);
  }

  boolean enabled() {
    return a.prefs.getBoolean("history", true);
  }

  String scope() {
    String folder = a.tree == null ? "" : a.tree.root.toString();
    if (a.provider == null && !a.auth.registration().isEmpty())
      return Engine.array(folder, "chatgpt-plan", a.auth.registration()).toString();
    return Engine.array(folder, a.provider == null ? "" : a.provider.endpoint).toString();
  }

  static String shortTitle(String text) {
    String first = text.trim().split("\n", 2)[0];
    return first.isEmpty() ? "New thread" : first.substring(0, Math.min(first.length(), 68));
  }

  void changed() {
    if (!loading && !binding) {
      ui.removeCallbacks(persist);
      ui.postDelayed(persist, 480);
    }
  }

  void close() {
    ui.removeCallbacks(persist);
  }

  void save() {
    close();
    if (loading || a.current == null || scope == null) return;
    a.current.draft = a.prompt.getText().toString();
    if (!enabled()) return;
    JSONArray rows = new JSONArray();
    int remaining = 850000;
    ArrayList<MainActivity.Session> sessions = new ArrayList<>(a.sessions);
    sessions.remove(a.current);
    sessions.add(0, a.current);
    for (MainActivity.Session s : sessions) {
      if (rows.length() >= 40 || remaining <= 0) break;
      if (s.draft.isEmpty() && s.transcript.getChildCount() == 0 && !s.pinned && s != a.current)
        continue;
      JSONArray list = new JSONArray();
      int size = 0;
      for (int i = s.transcript.getChildCount() - 1; i >= 0 && list.length() < 100; i--) {
        if (!(s.transcript.getChildAt(i) instanceof TextView)) continue;
        TextView v = (TextView) s.transcript.getChildAt(i);
        String msg = raw.getOrDefault(v, v.getText().toString());
        if (msg.isEmpty()) continue;
        if (msg.length() > 65536) msg = msg.substring(0, 65536) + "\n…";
        if (size + msg.length() > 175000) break;
        list.put(obj("role", v.getTag(), "text", msg));
        size += msg.length();
      }
      String draft = s.draft.substring(0, Math.min(65536, s.draft.length()));
      remaining -= size + draft.length();
      rows.put(
          obj(
              "title", s.name, "draft", draft, "lines", list, "pin", s.pinned, "updated", s.updated,
              "id", s.uid));
    }
    disk.edit().putString(scope, rows.toString()).apply();
  }

  void restore() {
    close();
    loading = true;
    scope = scope();
    a.sessions.clear();
    a.current = null;
    try {
      JSONArray rows = new JSONArray(enabled() ? disk.getString(scope, "[]") : "[]");
      for (int i = 0; i < rows.length(); i++) {
        JSONObject row = rows.getJSONObject(i);
        MainActivity.Session s = a.new Session();
        s.uid = row.optString("id", s.uid);
        s.pinned = row.optBoolean("pin");
        s.name = row.optString("title", "New thread");
        s.draft = row.optString("draft");
        s.updated = row.optLong("updated", System.currentTimeMillis());
        a.sessions.add(s);
        a.current = s;
        JSONArray lines = row.getJSONArray("lines");
        for (int k = lines.length() - 1; k >= 0; k--) {
          JSONObject line = lines.getJSONObject(k);
          String msg = line.getString("text");
          switch (line.optString("role")) {
            case "user":
              a.userLine(msg);
              break;
            case "activity":
              a.line(msg, 13, a.muted);
              break;
            default:
              format(a.line("", 16, a.ink), msg);
          }
        }
        s.restored = lines.length() > 0;
      }
    } catch (JSONException error) {
      a.toast("Some saved threads could not be restored");
    }
    a.current = null;
    if (a.sessions.isEmpty()) a.fresh();
    else a.switchTo(a.sessions.get(0));
    loading = false;
    a.bottom();
  }

  void clear() {
    if (scope != null) disk.edit().remove(scope).apply();
    a.clearSessions();
  }

  void forget(MainActivity.Session s) {
    if (!s.thread.isEmpty() && a.online)
      a.engine.request("thread/unsubscribe", obj("threadId", s.thread), r -> {});
    a.sessions.remove(s);
    if (s == a.current) {
      a.current = null;
      if (a.sessions.isEmpty()) a.fresh();
      else a.switchTo(a.sessions.get(0));
    }
    save();
  }

  private static final Pattern markup =
      Pattern.compile("(?m)^#{1,4} (.+)$|\\*\\*([^*\\n]+)\\*\\*|\u0060([^\u0060\\n]+)\u0060");

  void format(TextView v, String text) {
    raw.put(v, text);
    SpannableStringBuilder out = new SpannableStringBuilder();
    String[] parts = text.split("\u0060\u0060\u0060", -1);
    for (int i = 0; i < parts.length; i++) {
      String part = parts[i];
      if (i % 2 == 1) {
        int first = part.indexOf('\n');
        int at = out.length();
        String code = first >= 0 ? part.substring(first + 1) : part;
        out.append(code);
        if (out.length() > at) {
          out.setSpan(new TypefaceSpan("monospace"), at, out.length(), 33);
          out.setSpan(new BackgroundColorSpan(a.panel), at, out.length(), 33);
          out.setSpan(new RelativeSizeSpan(.87f), at, out.length(), 33);
        }
        continue;
      }
      Matcher m = markup.matcher(part);
      int from = 0;
      while (m.find()) {
        out.append(part.substring(from, m.start()));
        int at = out.length();
        boolean mono = m.group(3) != null;
        out.append(mono ? m.group(3) : m.group(1) != null ? m.group(1) : m.group(2));
        out.setSpan(
            mono ? new TypefaceSpan("monospace") : new StyleSpan(Typeface.BOLD),
            at,
            out.length(),
            33);
        if (mono) out.setSpan(new BackgroundColorSpan(a.panel), at, out.length(), 33);
        if (m.group(1) != null) out.setSpan(new RelativeSizeSpan(1.12f), at, out.length(), 33);
        from = m.end();
      }
      out.append(part.substring(from));
    }
    v.setText(out);
    v.setOnLongClickListener(
        view -> {
          a.nav.message(text, false);
          return true;
        });
  }
}
