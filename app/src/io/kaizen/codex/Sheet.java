package io.kaizen.codex;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.Dialog;
import android.content.DialogInterface;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.text.*;
import android.view.*;
import android.view.animation.*;
import android.widget.*;
import java.util.*;

/** Bottom sheet, left drawer and anchored menu with a shared glass material. */
final class Sheet extends Dialog {
  static final int BOTTOM = 0, DRAWER = 1, POPUP = 2, PAGE = 3;
  final MainActivity a;
  private final String title;
  private String message = "";
  private TextView copy;
  private int mode;
  private View anchor, extra, footer;
  private LinearLayout layout;
  private FrameLayout frame;
  private View shade;
  private Glass surface;
  private final Map<Integer, TextView> buttons = new HashMap<>();
  private boolean built, closing;
  private Runnable back;
  private View scrollTarget;

  private int dp(int n) {
    return a.dp(n);
  }

  Sheet(MainActivity a, String title) {
    super(
        a,
        a.night
            ? android.R.style.Theme_Material_NoActionBar
            : android.R.style.Theme_Material_Light_NoActionBar);
    this.a = a;
    this.title = title;
    layout = a.column();
    layout.setPadding(dp(10), 0, dp(10), dp(8));
  }

  Sheet drawer() {
    mode = DRAWER;
    return this;
  }

  Sheet page() {
    mode = PAGE;
    return this;
  }

  Sheet popup(View v) {
    mode = POPUP;
    anchor = v;
    return this;
  }

  Sheet parent(Runnable r) {
    back = r;
    return this;
  }

  Sheet footer(View v) {
    footer = v;
    return this;
  }

  Sheet setMessage(String msg) {
    message = msg;
    if (copy != null) copy.setText(msg);
    return this;
  }

  Sheet setView(View v) {
    extra = v;
    return this;
  }

  Sheet prepared() {
    return this;
  }

  Sheet present() {
    show();
    return this;
  }

  TextView getButton(int what) {
    return buttons.get(what);
  }

  Sheet setPositiveButton(String name, DialogInterface.OnClickListener cb) {
    return action(-1, name, cb);
  }

  Sheet setNegativeButton(String name, DialogInterface.OnClickListener cb) {
    return action(-2, name, cb);
  }

  Sheet setNeutralButton(String name, DialogInterface.OnClickListener cb) {
    return action(-3, name, cb);
  }

  Sheet cancelWith(DialogInterface.OnCancelListener cb) {
    setOnCancelListener(cb);
    return this;
  }

  private Sheet action(int what, String label, DialogInterface.OnClickListener cb) {
    TextView b =
        a.button(
            label,
            label,
            () -> {
              dismiss();
              if (cb != null) cb.onClick(this, what);
            });
    b.setId(
        what == -1
            ? android.R.id.button1
            : what == -2 ? android.R.id.button2 : android.R.id.button3);
    b.setTextSize(14);
    b.setBackground(a.pill(what == -1 ? a.ink : a.panel, 24));
    b.setTextColor(what == -1 ? a.base : a.ink);
    buttons.put(what, b);
    return this;
  }

  Sheet add(View child) {
    layout.addView(child, MATCH_PARENT, WRAP_CONTENT);
    return this;
  }

  Sheet section(String label) {
    TextView t = a.text(label, 13, a.muted, true);
    t.setPadding(dp(13), dp(18), dp(10), dp(7));
    return add(t);
  }

  Sheet description(String label) {
    TextView t = a.text(label, 14, a.sub, false);
    t.setLineSpacing(dp(2), 1);
    t.setPadding(dp(13), dp(5), dp(13), dp(12));
    return add(t);
  }

  Sheet divider() {
    View v = new View(a);
    v.setBackgroundColor(a.night ? 0x21ffffff : 0x16000000);
    LinearLayout.LayoutParams p = a.lp(MATCH_PARENT, Math.max(1, dp(1)), 0);
    p.setMargins(dp(12), dp(7), dp(12), dp(7));
    layout.addView(v, p);
    return this;
  }

  LinearLayout row(
      String glyph, String label, String detail, String end, boolean selected, Runnable run) {
    LinearLayout r = a.row();
    r.setMinimumHeight(dp(mode == POPUP ? 46 : 51));
    r.setPadding(dp(13), dp(8), dp(13), dp(8));
    if (selected) r.setBackground(a.pill(a.night ? 0x21ffffff : 0x10000000, 17));
    if (glyph != null) {
      ImageView i = new ImageView(a);
      i.setImageDrawable(new Icon(a, glyph, a.ink, 21));
      r.addView(i, dp(21), dp(21));
    }
    LinearLayout body = a.column();
    body.setPadding(glyph == null ? 0 : dp(13), 0, dp(6), 0);
    TextView name = a.text(label, mode == POPUP ? 15 : 16, a.ink, selected);
    name.setMaxLines(2);
    name.setEllipsize(TextUtils.TruncateAt.END);
    body.addView(name, MATCH_PARENT, WRAP_CONTENT);
    if (detail != null && !detail.isEmpty()) {
      TextView note = a.text(detail, 13, a.muted, false);
      note.setPadding(0, dp(3), 0, 0);
      note.setMaxLines(2);
      note.setEllipsize(TextUtils.TruncateAt.END);
      body.addView(note);
    }
    r.addView(body, a.lp(0, WRAP_CONTENT, 1));
    if (end != null) {
      ImageView e = new ImageView(a);
      e.setImageDrawable(new Icon(a, end, selected ? a.ink : a.muted, 18));
      r.addView(e, dp(18), dp(18));
    }
    r.setOnClickListener(v -> run.run());
    a.press(r, .975f);
    return r;
  }

  Sheet item(String glyph, String label, String detail, Runnable run) {
    return add(
        row(
            glyph,
            label,
            detail,
            mode == DRAWER ? null : "next",
            false,
            () -> {
              dismiss();
              run.run();
            }));
  }

  Sheet option(String name, String note, boolean selected, Runnable run) {
    LinearLayout r =
        row(
            null,
            name,
            note,
            selected ? "check" : null,
            selected,
            () -> {
              dismiss();
              run.run();
            });
    if (selected) scrollTarget = r;
    return add(r);
  }

  Sheet setItems(String[] items, DialogInterface.OnClickListener cb) {
    for (int i = 0; i < items.length; i++) {
      final int index = i;
      String label = items[i];
      item(label.endsWith("/") ? "folder" : "file", label, null, () -> cb.onClick(this, index));
    }
    return this;
  }

  private void build() {
    built = true;
    Window w = getWindow();
    w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
    w.setDimAmount(0);
    w.setWindowAnimations(0);
    w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    if (Build.VERSION.SDK_INT >= 30) w.setDecorFitsSystemWindows(false);
    frame = new FrameLayout(a);
    shade = new View(a);
    shade.setBackgroundColor(mode == POPUP ? 0x12000000 : mode == DRAWER ? 0x52000000 : 0x48000000);
    frame.addView(shade, MATCH_PARENT, MATCH_PARENT);
    frame.setOnClickListener(v -> cancel());
    surface = new Glass(a, a.root, a.night, true);
    surface.setClickable(true);
    surface.setOrientation(LinearLayout.VERTICAL);
    surface.setElevation(dp(12));
    surface.setOutlineSpotShadowColor(0x70000000);
    surface.setPadding(0, dp(mode == BOTTOM ? 8 : 6), 0, dp(5));
    if (mode == BOTTOM) {
      View handle = new View(a);
      handle.setBackground(a.pill(a.night ? 0x42ffffff : 0x30000000, 4));
      LinearLayout.LayoutParams hp = a.lp(dp(36), dp(4), 0);
      hp.gravity = Gravity.CENTER_HORIZONTAL;
      surface.addView(handle, hp);
    }
    LinearLayout bar = a.row();
    bar.setPadding(dp(10), 0, dp(10), 0);
    if (mode == DRAWER) {
      ImageView mark = new ImageView(a);
      mark.setImageResource(R.drawable.mark);
      mark.setColorFilter(a.ink);
      LinearLayout.LayoutParams mp = a.lp(dp(31), dp(31), 0);
      mp.setMargins(dp(10), 0, dp(9), 0);
      bar.addView(mark, mp);
    }
    if (back != null)
      bar.addView(
          a.iconButton(
              "back",
              "Back",
              () -> {
                dismiss();
                back.run();
              }),
          dp(42),
          dp(44));
    TextView heading =
        a.text(
            title,
            mode == POPUP ? 14 : mode == DRAWER ? 22 : 20,
            mode == POPUP ? a.muted : a.ink,
            true);
    heading.setLetterSpacing(-.018f);
    heading.setPadding(mode == DRAWER || back != null ? 0 : dp(13), 0, dp(4), 0);
    heading.setMaxLines(2);
    heading.setEllipsize(TextUtils.TruncateAt.END);
    bar.addView(heading, a.lp(0, MATCH_PARENT, 1));
    if (mode != POPUP)
      bar.addView(a.iconButton("close", "Close panel", this::cancel), dp(44), dp(44));
    surface.addView(bar, MATCH_PARENT, dp(mode == POPUP ? 38 : 60));
    drag(bar);
    if (!message.isEmpty()) {
      copy = a.text(message, 15, a.sub, false);
      copy.setLineSpacing(dp(3), 1);
      copy.setPadding(dp(13), dp(4), dp(13), dp(14));
      copy.setTextIsSelectable(true);
      layout.addView(copy, 0, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
    }
    if (extra != null) {
      if (extra instanceof ScrollView && ((ScrollView) extra).getChildCount() == 1) {
        View content = ((ScrollView) extra).getChildAt(0);
        ((ScrollView) extra).removeView(content);
        extra = content;
      }
      add(extra);
    }
    ScrollView scroll = new ScrollView(a);
    scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
    scroll.setVerticalScrollBarEnabled(false);
    scroll.addView(layout, MATCH_PARENT, WRAP_CONTENT);
    surface.addView(
        scroll, a.lp(MATCH_PARENT, mode == DRAWER || mode == PAGE ? 0 : WRAP_CONTENT, 1));
    if (footer != null) surface.addView(footer, MATCH_PARENT, WRAP_CONTENT);
    if (!buttons.isEmpty()) {
      LinearLayout actions = a.row();
      actions.setPadding(dp(10), dp(8), dp(10), dp(10));
      for (int key : new int[] {-3, -2, -1}) {
        TextView v = buttons.get(key);
        if (v == null) continue;
        LinearLayout.LayoutParams p = a.lp(0, dp(48), 1);
        p.setMargins(dp(4), 0, dp(4), 0);
        if (buttons.size() == 3) {
          v.setPadding(dp(3), 0, dp(3), 0);
          v.setTextSize(13);
        }
        actions.addView(v, p);
      }
      surface.addView(actions, MATCH_PARENT, WRAP_CONTENT);
    }
    frame.addView(surface);
    setContentView(frame);
    if (Build.VERSION.SDK_INT >= 30) {
      frame.setOnApplyWindowInsetsListener(
          (v, in) -> {
            Insets i =
                in.getInsets(
                    WindowInsets.Type.systemBars()
                        | WindowInsets.Type.ime()
                        | WindowInsets.Type.displayCutout());
            place(i.left, i.top, i.right, i.bottom);
            return in;
          });
      if (!a.night)
        frame.post(
            () -> {
              if (w.getInsetsController() != null)
                w.getInsetsController().setSystemBarsAppearance(24, 24);
            });
    }
    place(0, 0, 0, 0);
    frame.addOnLayoutChangeListener(
        (v, l, t, r, b, x, y, z, q) -> {
          if ((r - l != z - x || b - t != q - y) && Build.VERSION.SDK_INT >= 30)
            frame.requestApplyInsets();
        });
    if (scrollTarget != null)
      scroll.post(
          () -> scroll.scrollTo(0, Math.max(0, scrollTarget.getTop() - scroll.getHeight() / 2)));
  }

  private void place(int left, int top, int right, int bottom) {
    int width =
        (frame.getWidth() > 0 ? frame.getWidth() : a.getResources().getDisplayMetrics().widthPixels)
            - left
            - right;
    int height =
        (frame.getHeight() > 0
                ? frame.getHeight()
                : a.getResources().getDisplayMetrics().heightPixels)
            - top
            - bottom;
    int pad = dp(10);
    int panelWidth =
        Math.min(width - 2 * pad, dp(mode == DRAWER ? 364 : mode == POPUP ? 324 : 620));
    if (mode == DRAWER) panelWidth = Math.min(panelWidth, (int) (width * .86f));
    FrameLayout.LayoutParams p =
        new FrameLayout.LayoutParams(
            Math.max(1, panelWidth), mode == PAGE || mode == DRAWER ? MATCH_PARENT : WRAP_CONTENT);
    p.gravity =
        mode == DRAWER
            ? Gravity.LEFT | Gravity.CENTER_VERTICAL
            : Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
    p.setMargins(left + pad, top + pad, right + pad, bottom + pad);
    if (mode == POPUP && anchor != null) {
      int[] at = new int[2];
      anchor.getLocationOnScreen(at);
      int gap = Math.max(0, height + top - at[1] + dp(7));
      if (height - gap > dp(180)) p.bottomMargin = bottom + gap;
      p.gravity = Gravity.BOTTOM | Gravity.LEFT;
      p.leftMargin =
          left + Math.max(pad, Math.min(width - panelWidth - pad, at[0] - left - dp(14)));
    }
    surface.heightLimit =
        Math.max(
            dp(80), Math.min(height - 2 * pad, mode == POPUP ? (int) (height * .58f) : height));
    surface.setLayoutParams(p);
  }

  private void drag(View v) {
    if (mode == POPUP) return;
    final float[] start = new float[1];
    v.setOnTouchListener(
        (view, e) -> {
          if (closing) return true;
          float pos = mode == DRAWER ? -e.getRawX() : e.getRawY();
          if (e.getActionMasked() == 0) {
            start[0] = pos;
            surface.animate().cancel();
            surface.setAlpha(1f);
          }
          float d = Math.max(0, pos - start[0]);
          if (e.getActionMasked() == 2) {
            if (mode == DRAWER) surface.setTranslationX(-d);
            else surface.setTranslationY(d);
            shade.setAlpha(Math.max(.1f, 1f - d / dp(340)));
          } else if (e.getActionMasked() == 1 || e.getActionMasked() == 3) {
            if (d > dp(76) && e.getActionMasked() == 1) cancel();
            else {
              surface
                  .animate()
                  .translationX(0)
                  .translationY(0)
                  .setDuration(a.duration(240))
                  .setInterpolator(new OvershootInterpolator(.65f))
                  .start();
              shade.animate().alpha(1).setDuration(a.duration(180)).start();
            }
          }
          return true;
        });
  }

  @Override
  public void show() {
    if (a.isFinishing() || a.isDestroyed() || isShowing()) return;
    if (!built) build();
    closing = false;
    super.show();
    a.windows.add(this);
    getWindow().setLayout(MATCH_PARENT, MATCH_PARENT);
    if (a.duration(1) == 0) return;
    shade.setAlpha(0);
    shade.animate().alpha(1).setDuration(220).start();
    surface.setAlpha(0);
    if (mode == DRAWER) surface.setTranslationX(-a.dp(318));
    else if (mode == POPUP) {
      surface.setScaleX(.88f);
      surface.setScaleY(.8f);
      surface.setTranslationY(dp(26));
    } else surface.setTranslationY(dp(mode == PAGE ? 135 : 86));
    surface.post(
        () -> {
          if (closing) return;
          surface.setPivotY(surface.getHeight());
          surface
              .animate()
              .translationX(0)
              .translationY(0)
              .alpha(1)
              .scaleX(1)
              .scaleY(1)
              .setDuration(mode == POPUP ? 260 : 340)
              .setInterpolator(new OvershootInterpolator(.58f))
              .start();
        });
  }

  @Override
  protected void onStop() {
    a.windows.remove(this);
    super.onStop();
  }

  private void finishDismiss() {
    // Configuration changes can remove the window before an exit animation ends.
    if (isShowing() && getWindow().getDecorView().getParent() != null) super.dismiss();
  }

  void closeNow() {
    closing = true;
    if (!built) return;
    surface.animate().cancel();
    shade.animate().cancel();
    finishDismiss();
  }

  @Override
  public void dismiss() {
    if (!built || !isShowing()) return;
    if (a.isDestroyed() || a.isFinishing() || !frame.isAttachedToWindow() || a.duration(1) == 0) {
      closeNow();
      return;
    }
    if (closing) return;
    closing = true;
    frame.setOnClickListener(null);
    shade.animate().alpha(0).setDuration(140).start();
    surface
        .animate()
        .alpha(0)
        .translationX(mode == DRAWER ? -surface.getWidth() : 0)
        .translationY(mode == DRAWER ? 0 : dp(mode == POPUP ? 24 : 95))
        .scaleX(mode == POPUP ? .94f : 1)
        .scaleY(mode == POPUP ? .92f : 1)
        .setDuration(155)
        .setInterpolator(new AccelerateInterpolator())
        .withEndAction(this::finishDismiss)
        .start();
  }

  @Override
  public void onBackPressed() {
    if (back == null) super.onBackPressed();
    else {
      dismiss();
      back.run();
    }
  }
}
