package io.kaizen.codex;

import static android.view.ViewGroup.LayoutParams.*;

import android.content.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;

final class Navigation {
  final MainActivity a;

  Navigation(MainActivity host) {
    a = host;
  }

  private int dp(int n) {
    return a.dp(n);
  }

  private boolean idle() {
    if (a.busy || a.login || a.book.loading) {
      a.toast("Wait for the current operation to finish");
      return false;
    }
    return true;
  }

  private void copy(String content) {
    a.getSystemService(android.content.ClipboardManager.class)
        .setPrimaryClip(ClipData.newPlainText("Codex", content));
    if (Build.VERSION.SDK_INT < 33) a.toast("Copied");
  }

  void message(String msg, boolean user) {
    Sheet sheet =
        a.dialog(user ? "Your message" : "Response")
            .item("copy", "Copy text", null, () -> copy(msg));
    if (!user && msg.contains("\u0060\u0060\u0060")) {
      String[] parts = msg.split("\u0060\u0060\u0060", -1);
      for (int j = 1; j < parts.length; j += 2) {
        String block = parts[j].substring(parts[j].indexOf('\n') + 1);
        sheet.item(
            "terminal", "Copy code " + (j / 2 + 1), Notebook.shortTitle(block), () -> copy(block));
      }
    }
    if (user) sheet.item("new", "Edit in composer", null, () -> draft(msg));
    sheet.show();
  }

  private void draft(String text) {
    a.prompt.setText(text);
    a.prompt.setSelection(a.prompt.length());
    a.prompt.requestFocus();
    a.prompt.postDelayed(
        () ->
            a.getSystemService(android.view.inputmethod.InputMethodManager.class)
                .showSoftInput(a.prompt, 0),
        225);
  }

  private String title(MainActivity.Session s) {
    String draft = s == a.current ? a.prompt.getText().toString() : s.draft;
    return s.name.equals("New thread") && !draft.trim().isEmpty()
        ? Notebook.shortTitle(draft)
        : s.name;
  }

  private List<MainActivity.Session> sorted() {
    List<MainActivity.Session> list = new ArrayList<>(a.sessions);
    list.sort(
        (l, r) ->
            l.pinned != r.pinned
                ? Boolean.compare(r.pinned, l.pinned)
                : Long.compare(r.updated, l.updated));
    return list;
  }

  private String relative(long time) {
    long minutes = (System.currentTimeMillis() - time) / 60000;
    if (minutes < 1) return "Now";
    if (minutes < 60) return minutes + "m";
    if (minutes < 1440) return minutes / 60 + "h";
    return android.text.format.DateFormat.format("MMM d", time).toString();
  }

  private View thread(Sheet parent, MainActivity.Session s) {
    LinearLayout r =
        parent.row(
            s.pinned ? "pin" : "chat",
            title(s),
            null,
            null,
            s == a.current,
            () -> {
              parent.dismiss();
              a.switchTo(s);
            });
    TextView more =
        a.button(
            relative(s.updated),
            "Thread options for " + title(s),
            () -> {
              parent.dismiss();
              manage(s);
            });
    more.setTextSize(12);
    more.setPadding(0, 0, 0, 0);
    more.setTextColor(a.muted);
    r.addView(more, dp(50), dp(38));
    r.setOnLongClickListener(
        v -> {
          parent.dismiss();
          manage(s);
          return true;
        });
    return r;
  }

  void drawer() {
    Sheet d = a.dialog("Codex").drawer();
    d.item("new", "New thread", null, a::fresh)
        .item("find", "Search threads", null, this::threads)
        .item(
            "folder",
            "Project files",
            a.tree == null ? "Choose a folder" : a.tree.title,
            a::project)
        .item("gateway", "Gateway", null, a::gatewayMenu)
        .divider();
    boolean pins = false, recent = false;
    for (MainActivity.Session s : sorted()) {
      if (s.pinned && !pins) {
        d.section("Pinned");
        pins = true;
      }
      if (!s.pinned && !recent) {
        d.section("Recent");
        recent = true;
      }
      d.add(thread(d, s));
    }
    LinearLayout foot = a.column();
    foot.setPadding(dp(10), 0, dp(10), dp(4));
    foot.addView(
        d.row(
            "sliders",
            "Settings",
            null,
            "next",
            false,
            () -> {
              d.dismiss();
              settings();
            }));
    d.footer(foot).show();
  }

  private EditText field(String hint) {
    EditText e = new EditText(a);
    e.setTextSize(15);
    e.setTextColor(a.ink);
    e.setHintTextColor(a.muted);
    e.setHint(hint);
    e.setSingleLine(true);
    e.setBackground(a.pill(a.panel, 18));
    e.setPadding(dp(14), dp(13), dp(14), dp(13));
    e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
    e.setContentDescription(hint);
    e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    return e;
  }

  void threads() {
    Sheet d = a.dialog("Threads").page();
    EditText find = field("Search messages and drafts");
    LinearLayout rows = a.column();
    d.add(find).add(rows);
    Runnable fill =
        () -> {
          String query = find.getText().toString().toLowerCase(Locale.ROOT).trim();
          rows.removeAllViews();
          for (MainActivity.Session s : sorted()) {
            boolean ok =
                title(s).toLowerCase(Locale.ROOT).contains(query)
                    || s.draft.toLowerCase(Locale.ROOT).contains(query);
            for (int i = 0; !ok && i < s.transcript.getChildCount(); i++) {
              View v = s.transcript.getChildAt(i);
              if (v instanceof TextView)
                ok = ((TextView) v).getText().toString().toLowerCase(Locale.ROOT).contains(query);
            }
            if (ok) rows.addView(thread(d, s));
          }
          if (rows.getChildCount() == 0) {
            TextView empty = a.text("No matching threads", 15, a.muted, false);
            empty.setGravity(Gravity.CENTER);
            rows.addView(empty, MATCH_PARENT, dp(90));
          }
        };
    find.addTextChangedListener(
        new Notebook.Changed() {
          public void afterTextChanged(Editable e) {
            fill.run();
          }
        });
    fill.run();
    d.setPositiveButton("New thread", (v, i) -> a.fresh()).show();
  }

  void manage(MainActivity.Session s) {
    if (!idle()) return;
    Sheet d = a.dialog(title(s));
    d.item(
            "pin",
            s.pinned ? "Unpin thread" : "Pin thread",
            null,
            () -> {
              s.pinned = !s.pinned;
              a.book.save();
              drawer();
            })
        .item(
            "new",
            "Rename",
            null,
            () -> {
              EditText e = field("Thread name");
              e.setText(title(s));
              e.selectAll();
              a.dialog("Rename thread")
                  .setView(e)
                  .setNegativeButton("Cancel", null)
                  .setPositiveButton(
                      "Save",
                      (v, i) -> {
                        s.name = Notebook.shortTitle(e.getText().toString());
                        if (s == a.current) a.title.setText(s.name);
                        a.book.save();
                      })
                  .show();
            })
        .item(
            "copy",
            "Copy conversation",
            null,
            () -> {
              StringBuilder b = new StringBuilder();
              for (int i = 0; i < s.transcript.getChildCount(); i++) {
                View v = s.transcript.getChildAt(i);
                if (!(v instanceof TextView)) continue;
                TextView t = (TextView) v;
                b.append("user".equals(t.getTag()) ? "You\n" : "")
                    .append(a.book.raw.getOrDefault(t, t.getText().toString()))
                    .append("\n\n");
              }
              if (b.length() == 0) a.toast("This thread is empty");
              else copy(b.toString());
            })
        .item(
            "trash",
            "Delete thread",
            null,
            () ->
                a.dialog("Delete this thread?")
                    .setMessage("Its saved messages and draft will be removed from this phone.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Delete", (v, i) -> a.book.forget(s))
                    .show())
        .show();
  }

  void models() {
    if (a.provider != null) {
      a.gatewayMenu();
      return;
    }
    if (!idle()) return;
    if (a.auth.plan() && (!a.engineHasPlan() || a.auth.catalog.length() == 0)) {
      a.auth.ensureReady(true);
      return;
    }
    if (a.models.isEmpty()) {
      a.toast("Waiting for the model list");
      return;
    }
    Sheet d = a.dialog("Select model").popup(a.model);
    if (!a.auth.plan())
      d.option(
          "Default model",
          "Use the engine recommendation",
          a.modelId.isEmpty(),
          () -> setModel("", ""));
    for (JSONObject item : a.models) {
      String id = item.optString("model");
      if (id.isEmpty()) continue;
      d.option(
          item.optString("displayName", id), null, id.equals(a.modelId), () -> reasoning(item));
    }
    d.show();
  }

  private void reasoning(JSONObject item) {
    String id = item.optString("model");
    JSONArray levels = item.optJSONArray("supportedReasoningEfforts");
    if (levels == null || levels.length() == 0) {
      setModel(id, "");
      return;
    }
    Sheet d = a.dialog("Reasoning effort").popup(a.model).parent(this::models);
    String picked = id.equals(a.modelId) ? a.effort : "";
    d.description(item.optString("displayName", id));
    d.option("Default", null, picked.isEmpty(), () -> setModel(id, ""));
    for (int k = 0; k < levels.length(); k++) {
      JSONObject level = levels.optJSONObject(k);
      if (level == null) continue;
      String value = level.optString("reasoningEffort");
      if (value.isEmpty()) continue;
      d.option(
          value.substring(0, 1).toUpperCase(Locale.ROOT) + value.substring(1),
          level.optString("description"),
          picked.equals(value),
          () -> setModel(id, value));
    }
    d.show();
  }

  private void setModel(String id, String effort) {
    a.modelId = id;
    a.effort = effort;
    a.prefs.edit().putString("model", id).putString("effort", effort).apply();
    a.refresh();
  }

  private View toggle(
      Sheet sheet, String key, String label, String note, boolean fallback, Runnable after) {
    Switch toggle = new Switch(a);
    toggle.setChecked(a.prefs.getBoolean(key, fallback));
    toggle.setClickable(false);
    toggle.setFocusable(false);
    toggle.setContentDescription(label);
    toggle.setTrackTintList(
        new android.content.res.ColorStateList(
            new int[][] {new int[] {android.R.attr.state_checked}, new int[0]},
            new int[] {a.ink, a.night ? 0x55ffffff : 0x33000000}));
    toggle.setThumbTintList(android.content.res.ColorStateList.valueOf(a.base));
    LinearLayout line =
        sheet.row(
            null,
            label,
            note,
            null,
            false,
            () -> {
              if (!idle()) return;
              toggle.toggle();
              a.prefs.edit().putBoolean(key, toggle.isChecked()).apply();
              if (after != null) after.run();
            });
    line.addView(toggle, WRAP_CONTENT, dp(40));
    return line;
  }

  void settings() {
    if (!idle()) return;
    Sheet s = a.dialog("Settings").page();
    s.section("Account")
        .item(
            "chat",
            "ChatGPT account",
            a.auth.connected() ? a.auth.email() : "Sign in",
            a::accountMenu)
        .item("gateway", "Manage ChatGPT usage", "Plan and app limits", a.auth::usage)
        .divider()
        .section("Workspace")
        .item(
            "folder",
            "Project folder",
            a.tree == null ? "Choose a project" : a.tree.title,
            a::project)
        .item(
            "model",
            "Model & reasoning",
            a.provider != null ? a.provider.id : a.modelId.isEmpty() ? "Default model" : a.modelId,
            a::chooseModel)
        .item(
            "gateway",
            "Gateway",
            a.provider == null ? "Computer and custom providers" : a.provider.id,
            a::gatewayMenu)
        .item(
            "new",
            "Custom instructions",
            a.prefs.getString("instructions", "").isEmpty()
                ? "Apply to new model sessions"
                : "Enabled",
            this::instructions)
        .divider()
        .section("Preferences")
        .item("theme", "Appearance", a.night ? "Dark" : "Light", this::appearance)
        .item("terminal", "Editor", a.prefs.getInt("font", 15) + " sp", this::editorSettings)
        .item("shield", "Data & permissions", "Saved threads and agent writes", this::privacy)
        .divider()
        .section("About")
        .item("about", "Engine and credits", "Codex for Android 0.3.0", a::details)
        .item("file", "Open-source licenses", null, a::licenses)
        .show();
  }

  void instructions() {
    EditText e = field("How should Codex work?");
    e.setSingleLine(false);
    e.setMinLines(4);
    e.setMaxLines(9);
    e.setGravity(Gravity.TOP | Gravity.START);
    e.setFilters(new InputFilter[] {new InputFilter.LengthFilter(4000)});
    e.setText(a.prefs.getString("instructions", ""));
    a.dialog("Custom instructions")
        .parent(this::settings)
        .setMessage("Included with new model conversations. Leave out passwords and API keys.")
        .setView(e)
        .setNegativeButton("Cancel", null)
        .setPositiveButton(
            "Save",
            (d, i) -> {
              a.prefs.edit().putString("instructions", e.getText().toString().trim()).apply();
              a.toast("Saved for new model sessions");
            })
        .show();
  }

  void appearance() {
    Sheet s = a.dialog("Appearance").parent(this::settings);
    Runnable reload =
        () -> {
          s.closeNow();
          a.book.save();
          a.recreate();
        };
    boolean auto = !a.prefs.contains("night");
    s.section("Theme")
        .option(
            "System",
            null,
            auto,
            () -> {
              a.prefs.edit().remove("night").apply();
              reload.run();
            })
        .option(
            "Light",
            null,
            !auto && !a.night,
            () -> {
              a.prefs.edit().putBoolean("night", false).apply();
              reload.run();
            })
        .option(
            "Dark",
            null,
            !auto && a.night,
            () -> {
              a.prefs.edit().putBoolean("night", true).apply();
              reload.run();
            })
        .divider();
    if (Build.VERSION.SDK_INT >= 33)
      s.add(
          toggle(
              s, "glass", "Liquid Glass", "Blur and refract content behind panels", true, reload));
    s.add(toggle(s, "motion", "Animations", "Spring transitions and press feedback", true, null));
    s.show();
  }

  void editorSettings() {
    Sheet s = a.dialog("Editor").parent(this::settings);
    s.section("Text size");
    for (int size : new int[] {13, 15, 17, 19})
      s.option(
          size + " sp",
          null,
          a.prefs.getInt("font", 15) == size,
          () -> {
            a.prefs.edit().putInt("font", size).apply();
            editorSettings();
          });
    s.divider()
        .add(toggle(s, "numbers", "Line numbers", "Show the line number gutter", true, null))
        .add(toggle(s, "wrap", "Wrap long lines", null, true, null))
        .add(toggle(s, "syntax", "Syntax colors", "Highlight code in smaller files", true, null))
        .show();
  }

  void privacy() {
    Sheet s = a.dialog("Data & permissions").parent(this::settings);
    s.add(
            toggle(
                s,
                "readonly",
                "Read-only agent",
                "Block model write requests. Manual edits stay available.",
                false,
                () -> {
                  for (MainActivity.Session item : a.sessions)
                    if (!item.thread.isEmpty()) {
                      a.engine.request(
                          "thread/unsubscribe", Engine.obj("threadId", item.thread), r -> {});
                      item.thread = "";
                      item.restored = true;
                    }
                }))
        .divider()
        .add(
            toggle(
                s,
                "history",
                "Save threads on device",
                "Keep recent messages and drafts for each project",
                true,
                () -> {
                  if (a.book.enabled()) a.book.save();
                }))
        .description(
            "Turning this off stops future saves. Clear existing history below. Reopened threads"
                + " start a fresh model session.")
        .item(
            "trash",
            "Clear all local history",
            "All projects on this phone",
            () ->
                a.dialog("Clear all history?")
                    .setMessage(
                        "This removes local threads and drafts across all projects. Your files are"
                            + " unchanged.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton(
                        "Clear",
                        (d, i) -> {
                          a.book.disk.edit().clear().apply();
                          a.book.clear();
                        })
                    .show())
        .show();
  }

  void offline() {
    a.dialog("Choose how to work")
        .item(
            "terminal", "Local commands", "Notes, files and search without a model", this::commands)
        .item("gateway", "Gateway", "Use a computer or your own provider", a::gatewayMenu)
        .item("chat", "Sign in", "Use your eligible ChatGPT plan", a::accountMenu)
        .show();
  }

  void commands() {
    if (!idle()) return;
    a.dialog("Local commands")
        .popup(a.model)
        .item(
            "new",
            "Save a note",
            "/note",
            () -> {
              String text = a.prompt.getText().toString().trim();
              if (text.isEmpty()) draft("/note ");
              else if (text.startsWith("/note ")) command(text);
              else command("/note " + text);
            })
        .item("find", "Search in files", "/search", this::search)
        .item("folder", "Browse files", "/files", () -> command("/files"))
        .item("filePlus", "New file", "/new", () -> command("/new"))
        .item("terminal", "Command guide", "/help", () -> command("/help"))
        .show();
  }

  boolean command(String text) {
    if (!text.startsWith("/")) return false;
    String[] parts = text.split("\\s+", 2);
    String arg = parts.length > 1 ? parts[1].trim() : "";
    switch (parts[0]) {
      case "/note":
        if (arg.isEmpty()) {
          a.toast("Type a note after /note");
          return true;
        }
        if (a.current.name.equals("New thread")) {
          a.current.name = Notebook.shortTitle(arg);
          a.title.setText(a.current.name);
        }
        a.prompt.setText("");
        a.line("Note  ·  " + (a.book.enabled() ? "On this device" : "This session"), 13, a.muted);
        a.book.format(a.line("", 16, a.ink), arg);
        a.book.save();
        return true;
      case "/files":
      case "/new":
      case "/open":
      case "/search":
        if (!idle()) return true;
        if (a.tree == null) {
          a.pick();
          return true;
        }
        if (a.prompt.getText().toString().trim().equals(text)) a.prompt.setText("");
        if (parts[0].equals("/search")) {
          if (arg.isEmpty()) search();
          else results(arg);
        } else if (parts[0].equals("/new")) new ProjectEditor(a, a.tree).open(null);
        else if (parts[0].equals("/open") && !arg.isEmpty()) new ProjectEditor(a, a.tree).open(arg);
        else a.browse("");
        return true;
      case "/settings":
      case "/gateway":
      case "/model":
      case "/help":
        if (a.prompt.getText().toString().trim().equals(text)) a.prompt.setText("");
        if (parts[0].equals("/gateway")) a.gatewayMenu();
        else if (parts[0].equals("/settings")) settings();
        else if (parts[0].equals("/model")) models();
        else
          a.dialog("Local commands")
              .description("Run these from the composer without sending anything to a model.")
              .description(
                  "/note text    Save a local note\n"
                      + "/files    Browse the project\n"
                      + "/new    Create a text file\n"
                      + "/open path    Open a file\n"
                      + "/search text    Search the project\n"
                      + "/model    Model and effort\n"
                      + "/gateway    Connections\n"
                      + "/settings    Preferences")
              .show();
        return true;
      default:
        return false;
    }
  }

  void search() {
    if (!idle()) return;
    if (a.tree == null) {
      a.pick();
      return;
    }
    EditText e = field("Find text in " + a.tree.title);
    Sheet s =
        a.dialog("Search in files")
            .setView(e)
            .setPositiveButton("Search", (d, i) -> results(e.getText().toString()))
            .setNegativeButton("Cancel", null);
    e.setOnEditorActionListener(
        (v, i, event) -> {
          s.dismiss();
          results(e.getText().toString());
          return true;
        });
    s.show();
  }

  private void results(String term) {
    Tree tree = a.tree;
    if (tree == null || term.trim().isEmpty()) {
      a.toast("Enter a search term");
      return;
    }
    Sheet busy =
        a.dialog("Searching…").setMessage(term).setNegativeButton("Cancel", null).present();
    a.files.execute(
        () -> {
          try {
            JSONObject data = new JSONObject(tree.search(".", term));
            a.runOnUiThread(
                () -> {
                  if (!busy.isShowing() || a.isDestroyed() || tree != a.tree) return;
                  busy.dismiss();
                  JSONArray hits = data.optJSONArray("matches");
                  Sheet d = a.dialog("Search results").parent(this::search);
                  d.description(
                      hits.length()
                          + " matches for “"
                          + term
                          + "”"
                          + (data.optBoolean("truncated") ? " · Scan limit reached" : ""));
                  for (int i = 0; i < hits.length(); i++) {
                    JSONObject m = hits.optJSONObject(i);
                    String path = m.optString("path");
                    int line = m.optInt("line");
                    d.item(
                        "file",
                        path + "  ·  " + line,
                        m.optString("excerpt").trim(),
                        () -> new ProjectEditor(a, tree).at(line, term).open(path));
                  }
                  d.show();
                });
          } catch (Exception ex) {
            a.runOnUiThread(
                () -> {
                  busy.dismiss();
                  a.toast(Engine.message(ex));
                });
          }
        });
  }

  void changes() {
    if (!idle() || a.tree == null) return;
    Tree project = a.tree;
    Sheet d = a.dialog("Recent changes").page().parent(a::project);
    d.description(
        "Reviews from this session in "
            + project.title
            + ". Earlier versions stay in memory until this workspace closes.");
    List<Tree.Edit> edits = project.changes();
    if (edits.isEmpty())
      d.item(
          "filePlus",
          "New file",
          "Start with a reviewed change",
          () -> new ProjectEditor(a, project).open(null));
    for (Tree.Edit edit : edits) {
      int added = 0, removed = 0;
      for (String line : edit.preview.split("\n")) {
        if (line.startsWith("+")) added++;
        if (line.startsWith("-")) removed++;
      }
      d.item(
          edit.id == null ? "filePlus" : "file",
          edit.path,
          (edit.id == null ? "Created" : "Edited")
              + "  ·  +"
              + added
              + "  −"
              + removed
              + "  ·  "
              + relative(edit.savedAt),
          () -> {
            Sheet detail =
                a.reviewBox(edit, edit.path)
                    .parent(this::changes)
                    .setPositiveButton(
                        "Open", (v, i) -> new ProjectEditor(a, project).open(edit.path))
                    .setNeutralButton("Copy diff", (v, i) -> copy(edit.preview));
            if (edit.id != null)
              detail.setNegativeButton("Revert…", (v, i) -> revert(project, edit));
            detail.show();
          });
    }
    d.show();
  }

  private void revert(Tree project, Tree.Edit edit) {
    a.files.execute(
        () -> {
          try {
            Tree.Edit restore = edit.reversal();
            a.runOnUiThread(
                () -> {
                  if (a.tree != project || a.isDestroyed() || !idle()) return;
                  a.reviewBox(restore, "Revert " + edit.path + "?")
                      .setNegativeButton("Cancel", null)
                      .setPositiveButton(
                          "Apply",
                          (d, i) ->
                              a.files.execute(
                                  () -> {
                                    try {
                                      restore.apply();
                                      a.runOnUiThread(() -> a.toast("Reverted " + edit.path));
                                    } catch (Exception error) {
                                      a.runOnUiThread(() -> a.toast(Engine.message(error)));
                                    }
                                  }))
                      .show();
                });
          } catch (Exception error) {
            a.runOnUiThread(() -> a.toast(Engine.message(error)));
          }
        });
  }

  void mkdir() {
    Tree tree = a.tree;
    EditText e = field("Folder name");
    a.dialog("New folder")
        .setView(e)
        .setNegativeButton("Cancel", null)
        .setPositiveButton(
            "Create",
            (d, i) -> {
              String name = e.getText().toString();
              a.files.execute(
                  () -> {
                    try {
                      tree.createFolder(name);
                      a.runOnUiThread(
                          () -> {
                            if (a.tree == tree && !a.isDestroyed()) a.browse("");
                          });
                    } catch (Exception error) {
                      a.runOnUiThread(() -> a.toast(Engine.message(error)));
                    }
                  });
            })
        .show();
  }
}
