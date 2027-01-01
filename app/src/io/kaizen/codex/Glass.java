package io.kaizen.codex;

import android.content.Context;
import android.graphics.*;
import android.os.Build;
import android.view.View;
import android.widget.LinearLayout;

/** Re-record only the part of the conversation under the composer. */
final class Glass extends LinearLayout {
  private final View source;
  private final boolean dark;
  private final float density;
  private final Paint surface = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Path clip = new Path();
  private final RenderNode backdrop = new RenderNode("Composer backdrop");
  private boolean shader;

  Glass(Context c, View under, boolean night) {
    super(c);
    density = getResources().getDisplayMetrics().density;
    dark = night;
    source = under;
    setWillNotDraw(false);
    edge.setStyle(Paint.Style.STROKE);
    edge.setStrokeWidth(Math.max(1, density * .8f));
    setOutlineProvider(
        new android.view.ViewOutlineProvider() {
          public void getOutline(View v, Outline o) {
            o.setRoundRect(0, 0, getWidth(), getHeight(), 28 * density);
          }
        });
    setElevation(5 * density);
    setOutlineSpotShadowColor(0x37000000);
    setOutlineAmbientShadowColor(0x29000000);
    under.getViewTreeObserver().addOnScrollChangedListener(this::invalidate);
  }

  protected void onSizeChanged(int w, int h, int oldW, int oldH) {
    if (w < 1 || h < 1) return;
    float r = 28 * density;
    clip.reset();
    clip.addRoundRect(0, 0, w, h, r, r, Path.Direction.CW);
    edge.setShader(
        new LinearGradient(
            0,
            0,
            w * .32f,
            h,
            dark
                ? new int[] {0x62ffffff, 0x20ffffff, 0x35ffffff}
                : new int[] {0x24ffffff, 0x13000000, 0x20000000},
            null,
            Shader.TileMode.CLAMP));
    backdrop.setPosition(0, 0, w, h);
    if (Build.VERSION.SDK_INT >= 33) {
      try {
        Lens.apply(backdrop, w, h, r, density);
        shader = true;
      } catch (RuntimeException unsupported) {
        shader = false;
      }
    }
    surface.setShader(
        new LinearGradient(
            0,
            0,
            0,
            h,
            dark
                ? new int[] {shader ? 0xda303134 : 0xff303134, shader ? 0xe3222326 : 0xff222326}
                : new int[] {shader ? 0xdfffffff : 0xffffffff, shader ? 0xe9fafafa : 0xfffafafa},
            null,
            Shader.TileMode.CLAMP));
  }

  protected void onDraw(Canvas c) {
    c.save();
    c.clipPath(clip);
    if (shader && c.isHardwareAccelerated() && source.getWidth() > 0) {
      int[] a = new int[2], b = new int[2];
      source.getLocationInWindow(a);
      getLocationInWindow(b);
      RecordingCanvas rec = backdrop.beginRecording();
      rec.translate(a[0] - b[0], a[1] - b[1]);
      source.draw(rec);
      backdrop.endRecording();
      c.drawRenderNode(backdrop);
    }
    c.drawPaint(surface);
    c.restore();
    float w = edge.getStrokeWidth() / 2;
    c.drawRoundRect(w, w, getWidth() - w, getHeight() - w, 28 * density, 28 * density, edge);
  }

  private static final class Lens {
    static void apply(RenderNode node, int w, int h, float radius, float density) {
      RuntimeShader lens =
          new RuntimeShader(
              "uniform shader layer; uniform float2 size; uniform float radius;"
                  + "half4 main(float2 p){float2 q=p-size*.5;float2 d=abs(q)-size*.5+radius;"
                  + "float2 v=max(d,float2(0.)); float depth=radius-length(v)-min(max(d.x,d.y),0.);"
                  + "float rim=1.-smoothstep(0.,radius*.92,depth);"
                  + "float2 offset=sign(q)*v/max(length(v),1.)*rim*rim*radius*.38;"
                  + "return layer.eval(p-offset);}");
      lens.setFloatUniform("size", (float) w, (float) h);
      lens.setFloatUniform("radius", radius);
      node.setRenderEffect(
          RenderEffect.createChainEffect(
              RenderEffect.createRuntimeShaderEffect(lens, "layer"),
              RenderEffect.createBlurEffect(5 * density, 5 * density, Shader.TileMode.CLAMP)));
    }
  }
}
