package io.kaizen.codex;

import android.graphics.*;
import android.text.*;
import android.text.style.ForegroundColorSpan;
import android.widget.*;
import java.util.*;
import java.util.regex.*;

/** Text editor with bounded delta undo, line numbers and lightweight highlighting. */
final class CodeField extends EditText {
  private final MainActivity host;
  private final Paint ruler = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final boolean numbers, syntax;
  private final Deque<Change> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
  private boolean moving;
  private int[] starts = {0};
  private final Runnable paintCode = this::highlight;

  private static final class Change {
    int offset;
    String before, after;
  }

  private static final Pattern tokens =
      Pattern.compile(
          "(?m)(//[^\\n"
              + "]*|#[^\\n"
              + "]*)|(\"[^\"\\n"
              + "]*\"|'[^'\\n"
              + "]*')|\\b(abstract|export|import|package|public|private|static|const|val|var|let|mut|function|fun|fn|def|class|enum|return|int|float|boolean|String|void|if|else|for|while|async|await|use|from|in|new|true|false|null|match|struct|try|catch|break|continue)\\b|\\b[0-9]+\\b");

  CodeField(MainActivity a) {
    super(a);
    host = a;
    numbers = a.prefs.getBoolean("numbers", true);
    syntax = a.prefs.getBoolean("syntax", true);
    ruler.setTextSize(a.dp(12));
    ruler.setColor(a.muted);
    ruler.setTextAlign(Paint.Align.RIGHT);
    ruler.setTypeface(Typeface.MONOSPACE);
  }

  void attach(TextView info) {
    setHorizontallyScrolling(!host.prefs.getBoolean("wrap", true));
    if (numbers) setPadding(host.dp(58), getPaddingTop(), getPaddingRight(), getPaddingBottom());
    addTextChangedListener(
        new Notebook.Changed() {
          Change next;

          public void beforeTextChanged(CharSequence s, int p, int n, int after) {
            if (moving) return;
            next = new Change();
            next.offset = p;
            next.before = s.subSequence(p, p + n).toString();
          }

          public void onTextChanged(CharSequence s, int p, int before, int n) {
            if (moving || next == null) return;
            next.after = s.subSequence(p, p + n).toString();
            if (!next.before.equals(next.after)) {
              undo.push(next);
              redo.clear();
              if (undo.size() > 80) undo.removeLast();
            }
            next = null;
          }

          public void afterTextChanged(Editable s) {
            update(info);
          }
        });
    update(info);
  }

  private void update(TextView info) {
    String t = getText().toString();
    int count = 1;
    for (int i = 0; i < t.length(); i++) if (t.charAt(i) == '\n') count++;
    starts = new int[count];
    int k = 1;
    for (int i = 0; i < t.length(); i++) if (t.charAt(i) == '\n') starts[k++] = i + 1;
    info.setText(count + (count == 1 ? " line" : " lines") + "  ·  UTF-8");
    if (syntax) {
      removeCallbacks(paintCode);
      postDelayed(paintCode, 145);
    }
    invalidate();
  }

  private static class Token extends ForegroundColorSpan {
    Token(int c) {
      super(c);
    }
  }

  private void highlight() {
    Editable e = getText();
    for (Token span : e.getSpans(0, e.length(), Token.class)) e.removeSpan(span);
    if (e.length() > 32000) return;
    Matcher m = tokens.matcher(e.toString());
    int left = 1600;
    while (left-- > 0 && m.find()) {
      int c =
          m.group(1) != null
              ? host.muted
              : m.group(2) != null
                  ? (host.night ? 0xff8bd998 : 0xff11764a)
                  : m.group(3) != null ? (host.night ? 0xffc6a1fe : 0xff713bb2) : host.accent;
      e.setSpan(new Token(c), m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }
  }

  void move(boolean backwards) {
    Deque<Change> from = backwards ? undo : redo;
    if (from.isEmpty()) {
      host.toast(backwards ? "Nothing to undo" : "Nothing to redo");
      return;
    }
    Change c = from.peek();
    String prev = backwards ? c.after : c.before, replacement = backwards ? c.before : c.after;
    if (!getText().toString().startsWith(prev, c.offset)) return;
    moving = true;
    try {
      getText().replace(c.offset, c.offset + prev.length(), replacement);
      setSelection(c.offset + replacement.length());
      (backwards ? redo : undo).push(from.pop());
    } finally {
      moving = false;
    }
  }

  void jump(int line, String text) {
    int start =
        line > 0 && line <= starts.length ? starts[line - 1] : Math.max(0, getSelectionEnd());
    String all = getText().toString();
    int match = all.indexOf(text, start);
    if (match < 0) match = all.indexOf(text);
    if (match < 0 || text.isEmpty()) {
      host.toast("No match in this file");
      return;
    }
    requestFocus();
    setSelection(match, match + text.length());
    bringPointIntoView(match);
  }

  @Override
  protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    Layout lines = getLayout();
    if (!numbers || lines == null) return;
    int scroll = getScrollY();
    int first = lines.getLineForVertical(Math.max(0, scroll - getTotalPaddingTop()));
    int last = lines.getLineForVertical(scroll + getHeight());
    int left = getScrollX();
    canvas.save();
    canvas.clipRect(left, scroll, left + getPaddingLeft() - host.dp(4), scroll + getHeight());
    canvas.drawColor(host.base);
    for (int i = first; i <= last; i++) {
      int n = Arrays.binarySearch(starts, lines.getLineStart(i));
      if (n >= 0)
        canvas.drawText(
            Integer.toString(n + 1),
            left + getPaddingLeft() - host.dp(14),
            getTotalPaddingTop() + lines.getLineBaseline(i),
            ruler);
    }
    canvas.restore();
  }
}
