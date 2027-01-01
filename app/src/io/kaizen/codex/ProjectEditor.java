package io.kaizen.codex;

import static android.view.ViewGroup.LayoutParams.*;
import static io.kaizen.codex.Engine.message;

import android.app.Dialog;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.os.Build;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;

/** A local-only editor. Only Ask Codex puts a file reference in the task composer. */
final class ProjectEditor {
  private final MainActivity host;
  private final Tree project;
  private Dialog sheet;
  private EditText name;
  private CodeField code;
  private int targetLine;
  private String term = "";

  ProjectEditor at(int line, String text) {
    targetLine = line;
    term = text;
    return this;
  }

  private void find() {
    LinearLayout box = host.column();
    EditText query = host.field(box, "Find in this file", false);
    query.setText(term);
    query.selectAll();
    host.dialog("Find in file")
        .setView(box)
        .setNegativeButton("Cancel", null)
        .setPositiveButton(
            "Find next",
            (d, i) -> {
              term = query.getText().toString();
              code.jump(0, term);
            })
        .show();
  }

  private TextView review, ask, close;
  private String path, original;
  private boolean pending;

  ProjectEditor(MainActivity host, Tree project) {
    this.host = host;
    this.project = project;
  }

  void open(String relative) {
    path = relative;
    if (path == null) {
      show();
      return;
    }
    host.files.execute(
        () -> {
          try {
            String source = project.read(path);
            host.runOnUiThread(
                () -> {
                  original = source;
                  show();
                });
          } catch (Exception e) {
            host.runOnUiThread(() -> host.toast(message(e)));
          }
        });
  }

  private boolean active() {
    return !host.isDestroyed() && !host.isFinishing() && host.tree == project && !host.busy;
  }

  private void show() {
    if (!active()) return;
    sheet =
        new Dialog(
            host,
            host.night
                ? android.R.style.Theme_Material_NoActionBar
                : android.R.style.Theme_Material_Light_NoActionBar) {
          @Override
          public void onBackPressed() {
            leave();
          }
        };
    LinearLayout root = host.column();
    root.setBackgroundColor(host.base);
    sheet.setContentView(root);
    Window window = sheet.getWindow();
    window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    if (Build.VERSION.SDK_INT >= 30) {
      window.setDecorFitsSystemWindows(false);
      root.setOnApplyWindowInsetsListener(
          (v, i) -> {
            Insets a =
                i.getInsets(
                    WindowInsets.Type.systemBars()
                        | WindowInsets.Type.ime()
                        | WindowInsets.Type.displayCutout());
            v.setPadding(a.left, a.top, a.right, a.bottom);
            return i;
          });
    }
    LinearLayout top = host.row();
    int gap = host.dp(16);
    top.setPadding(host.dp(6), host.dp(6), host.dp(10), host.dp(6));
    root.addView(top, MATCH_PARENT, host.dp(62));
    close = host.button("Close", "Close editor", this::leave);
    top.addView(close, WRAP_CONTENT, host.dp(48));
    TextView title = host.text(path == null ? "New file" : project.title, 15, host.sub, true);
    title.setGravity(Gravity.CENTER);
    title.setSingleLine();
    title.setEllipsize(android.text.TextUtils.TruncateAt.END);
    top.addView(title, host.lp(0, MATCH_PARENT, 1));
    review = host.button("Review", "Review changes", this::prepare);
    review.setBackground(host.pill(host.ink, 24));
    review.setTextColor(host.base);
    review.setPadding(gap, 0, gap, 0);
    top.addView(review, WRAP_CONTENT, host.dp(44));
    if (path == null) {
      name = host.field(root, "File name or relative path", false);
      name.setContentDescription("File name");
      name.setPadding(gap, 0, gap, 0);
      name.setBackgroundColor(host.panel);
    } else {
      TextView filename = host.text(path, 14, host.ink, true);
      filename.setSingleLine();
      filename.setEllipsize(android.text.TextUtils.TruncateAt.START);
      filename.setPadding(gap, 0, gap, 0);
      filename.setBackgroundColor(host.panel);
      root.addView(filename, MATCH_PARENT, host.dp(42));
    }
    code = new CodeField(host);
    code.setContentDescription("File contents");
    code.setBackground(null);
    code.setTextColor(host.ink);
    code.setHintTextColor(host.muted);
    code.setTextSize(host.prefs.getInt("font", 15));
    code.setPadding(gap, gap, gap, gap);
    code.setInputType(
        InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_FLAG_MULTI_LINE
            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    code.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
    code.setImeOptions(
        EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
    code.setTypeface(Typeface.MONOSPACE);
    code.setGravity(Gravity.TOP | Gravity.START);
    code.setLineSpacing(host.dp(3), 1);
    code.setVerticalScrollBarEnabled(true);
    code.setHint("Start typing…");
    if (original != null) code.setText(original);
    root.addView(code, host.lp(MATCH_PARENT, 0, 1));
    LinearLayout foot = host.row();
    foot.setPadding(gap, 0, host.dp(6), 0);
    root.addView(foot, MATCH_PARENT, host.dp(52));
    TextView info = host.text("Local  ·  UTF-8  ·  128 KiB max", 12, host.muted, false);
    code.attach(info);
    info.setSingleLine(true);
    foot.addView(info, host.lp(0, MATCH_PARENT, 1));
    foot.addView(
        host.iconButton(
            "undo",
            "Undo edit",
            () -> {
              if (!pending) code.move(true);
            }),
        host.dp(43),
        host.dp(46));
    foot.addView(
        host.iconButton(
            "redo",
            "Redo edit",
            () -> {
              if (!pending) code.move(false);
            }),
        host.dp(43),
        host.dp(46));
    foot.addView(host.iconButton("find", "Find text", this::find), host.dp(43), host.dp(46));
    if (path != null) {
      ask = host.button("Ask Codex", "Ask Codex about this file", this::ask);
      ask.setTextColor(host.accent);
      foot.addView(ask, WRAP_CONTENT, host.dp(48));
    }
    window.setWindowAnimations(0);
    sheet.show();
    if (host.duration(1) > 0) {
      root.setAlpha(.1f);
      root.setTranslationX(host.dp(68));
      root.animate()
          .translationX(0)
          .alpha(1)
          .setDuration(285)
          .setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f))
          .start();
    }
    if (targetLine > 0) code.post(() -> code.jump(targetLine, term));
    window.setLayout(MATCH_PARENT, MATCH_PARENT);
  }

  private boolean dirty() {
    if (path == null) return code.length() > 0 || name.length() > 0;
    return !original.contentEquals(code.getText());
  }

  private void leave() {
    if (pending) return;
    if (!dirty()) {
      sheet.dismiss();
      return;
    }
    host.dialog("Discard unsaved changes?")
        .setNegativeButton("Keep editing", null)
        .setPositiveButton("Discard", (d, i) -> sheet.dismiss())
        .show();
  }

  private void ask() {
    if (dirty()) {
      host.toast("Review and save your changes first");
      return;
    }
    sheet.dismiss();
    if (host.prompt.length() != 0) host.prompt.append("\n");
    host.prompt.append("Review " + org.json.JSONObject.quote(path) + " and explain what it does.");
    host.prompt.setSelection(host.prompt.length());
    host.prompt.requestFocus();
  }

  private void freeze(boolean value) {
    pending = value;
    review.setEnabled(!value);
    close.setEnabled(!value);
    code.setEnabled(!value);
    if (ask != null) ask.setEnabled(!value);
    if (name != null) name.setEnabled(!value);
  }

  private void failure(Exception error) {
    host.runOnUiThread(
        () -> {
          if (!active() || !sheet.isShowing()) return;
          freeze(false);
          host.toast(message(error));
        });
  }

  private void prepare() {
    if (!active() || pending) return;
    String target = path == null ? name.getText().toString() : path;
    if (target.isEmpty()) {
      name.setError("Enter a file name");
      return;
    }
    if (path != null && !dirty()) {
      host.toast("No changes to review");
      return;
    }
    String text = code.getText().toString();
    freeze(true);
    host.files.execute(
        () -> {
          try {
            Tree.Edit edit = project.new Edit(target, text);
            edit.checkOriginal(original);
            host.runOnUiThread(
                () -> {
                  if (!active() || !sheet.isShowing()) return;
                  host.reviewBox(edit)
                      .setNegativeButton("Decline", (d, i) -> freeze(false))
                      .cancelWith(d -> freeze(false))
                      .setPositiveButton("Apply", (d, i) -> apply(edit))
                      .show();
                });
          } catch (Exception e) {
            failure(e);
          }
        });
  }

  private void apply(Tree.Edit edit) {
    if (!active() || !sheet.isShowing()) return;
    host.files.execute(
        () -> {
          try {
            edit.apply();
            host.runOnUiThread(
                () -> {
                  if (!active()) return;
                  sheet.dismiss();
                  host.toast("Saved " + edit.path);
                });
          } catch (Exception e) {
            failure(e);
          }
        });
  }
}
