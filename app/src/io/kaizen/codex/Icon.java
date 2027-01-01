package io.kaizen.codex;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Shared 24-unit outline grid for the Android workspace. */
final class Icon extends Drawable {
  final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  final Path shape;
  final int side;

  Icon(MainActivity a, String name, int color, int size) {
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(1.65f);
    paint.setStrokeJoin(Paint.Join.ROUND);
    paint.setStrokeCap(Paint.Cap.ROUND);
    paint.setColor(color);
    side = a.dp(size);
    shape = path(name);
    setBounds(0, 0, side, side);
  }

  public void draw(Canvas c) {
    Rect b = getBounds();
    c.save();
    c.translate(b.left, b.top);
    c.scale(b.width() / 24f, b.height() / 24f);
    c.drawPath(shape, paint);
    c.restore();
  }

  public void setAlpha(int x) {
    paint.setAlpha(x);
  }

  public void setColorFilter(ColorFilter x) {
    paint.setColorFilter(x);
  }

  public int getOpacity() {
    return PixelFormat.TRANSLUCENT;
  }

  public int getIntrinsicWidth() {
    return side;
  }

  public int getIntrinsicHeight() {
    return side;
  }

  private Path path(String key) {
    Path p = new Path();
    switch (key) {
      case "sidebar":
        p.moveTo(6f, 4f);
        p.lineTo(18f, 4f);
        p.quadTo(21f, 4f, 21f, 7f);
        p.lineTo(21f, 17f);
        p.quadTo(21f, 20f, 18f, 20f);
        p.lineTo(6f, 20f);
        p.quadTo(3f, 20f, 3f, 17f);
        p.lineTo(3f, 7f);
        p.quadTo(3f, 4f, 6f, 4f);
        p.close();
        p.moveTo(9f, 4f);
        p.lineTo(9f, 20f);
        return p;
      case "new":
        p.moveTo(13f, 4f);
        p.lineTo(6f, 4f);
        p.quadTo(3f, 4f, 3f, 7f);
        p.lineTo(3f, 18f);
        p.quadTo(3f, 21f, 6f, 21f);
        p.lineTo(17f, 21f);
        p.quadTo(20f, 21f, 20f, 18f);
        p.lineTo(20f, 11f);
        p.moveTo(19f, 2f);
        p.lineTo(22f, 5f);
        p.lineTo(12f, 15f);
        p.lineTo(8f, 16f);
        p.lineTo(9f, 12f);
        p.close();
        return p;
      case "chat":
        p.moveTo(21f, 11f);
        p.quadTo(21f, 19f, 12f, 19f);
        p.quadTo(10f, 19f, 8f, 18f);
        p.lineTo(3f, 20f);
        p.lineTo(4f, 15f);
        p.quadTo(3f, 13f, 3f, 11f);
        p.quadTo(3f, 3f, 12f, 3f);
        p.quadTo(21f, 3f, 21f, 11f);
        p.close();
        return p;
      case "find":
        p.moveTo(17f, 10f);
        p.cubicTo(17f, 19.4f, 3f, 19.4f, 3f, 10f);
        p.cubicTo(3f, 0.6f, 17f, 0.6f, 17f, 10f);
        p.moveTo(15f, 15f);
        p.lineTo(21f, 21f);
        return p;
      case "folder":
        p.moveTo(2f, 7f);
        p.quadTo(2f, 4f, 5f, 4f);
        p.lineTo(9f, 4f);
        p.lineTo(12f, 7f);
        p.lineTo(19f, 7f);
        p.quadTo(22f, 7f, 22f, 10f);
        p.lineTo(22f, 17f);
        p.quadTo(22f, 20f, 19f, 20f);
        p.lineTo(5f, 20f);
        p.quadTo(2f, 20f, 2f, 17f);
        p.close();
        p.moveTo(2f, 10f);
        p.lineTo(21f, 10f);
        return p;
      case "gateway":
        p.moveTo(5f, 3f);
        p.lineTo(19f, 3f);
        p.quadTo(21f, 3f, 21f, 5f);
        p.lineTo(21f, 15f);
        p.quadTo(21f, 17f, 19f, 17f);
        p.lineTo(5f, 17f);
        p.quadTo(3f, 17f, 3f, 15f);
        p.lineTo(3f, 5f);
        p.quadTo(3f, 3f, 5f, 3f);
        p.moveTo(8f, 21f);
        p.lineTo(16f, 21f);
        p.moveTo(12f, 17f);
        p.lineTo(12f, 21f);
        p.moveTo(7f, 7f);
        p.lineTo(10f, 10f);
        p.lineTo(7f, 13f);
        p.moveTo(12f, 13f);
        p.lineTo(16f, 13f);
        return p;
      case "sliders":
        p.moveTo(3f, 7f);
        p.lineTo(6f, 7f);
        p.moveTo(11f, 7f);
        p.lineTo(21f, 7f);
        p.moveTo(3f, 17f);
        p.lineTo(13f, 17f);
        p.moveTo(18f, 17f);
        p.lineTo(21f, 17f);
        p.moveTo(11f, 7f);
        p.cubicTo(11f, 10.3f, 6f, 10.3f, 6f, 7f);
        p.cubicTo(6f, 3.7f, 11f, 3.7f, 11f, 7f);
        p.moveTo(18f, 17f);
        p.cubicTo(18f, 20.3f, 13f, 20.3f, 13f, 17f);
        p.cubicTo(13f, 13.7f, 18f, 13.7f, 18f, 17f);
        return p;
      case "terminal":
        p.moveTo(4f, 5f);
        p.lineTo(11f, 12f);
        p.lineTo(4f, 19f);
        p.moveTo(13f, 19f);
        p.lineTo(21f, 19f);
        return p;
      case "file":
        p.moveTo(6f, 2f);
        p.lineTo(14f, 2f);
        p.lineTo(20f, 8f);
        p.lineTo(20f, 20f);
        p.quadTo(20f, 22f, 18f, 22f);
        p.lineTo(6f, 22f);
        p.quadTo(4f, 22f, 4f, 20f);
        p.lineTo(4f, 4f);
        p.quadTo(4f, 2f, 6f, 2f);
        p.close();
        p.moveTo(14f, 2f);
        p.lineTo(14f, 8f);
        p.lineTo(20f, 8f);
        p.moveTo(8f, 13f);
        p.lineTo(16f, 13f);
        p.moveTo(8f, 17f);
        p.lineTo(14f, 17f);
        return p;
      case "filePlus":
        p.moveTo(6f, 2f);
        p.lineTo(14f, 2f);
        p.lineTo(20f, 8f);
        p.lineTo(20f, 20f);
        p.quadTo(20f, 22f, 18f, 22f);
        p.lineTo(6f, 22f);
        p.quadTo(4f, 22f, 4f, 20f);
        p.lineTo(4f, 4f);
        p.quadTo(4f, 2f, 6f, 2f);
        p.close();
        p.moveTo(14f, 2f);
        p.lineTo(14f, 8f);
        p.lineTo(20f, 8f);
        p.moveTo(9f, 15f);
        p.lineTo(15f, 15f);
        p.moveTo(12f, 12f);
        p.lineTo(12f, 18f);
        return p;
      case "model":
        p.moveTo(12f, 2f);
        p.lineTo(22f, 7f);
        p.lineTo(12f, 12f);
        p.lineTo(2f, 7f);
        p.close();
        p.moveTo(2f, 12f);
        p.lineTo(12f, 17f);
        p.lineTo(22f, 12f);
        p.moveTo(2f, 17f);
        p.lineTo(12f, 22f);
        p.lineTo(22f, 17f);
        return p;
      case "theme":
        p.moveTo(10f, 3f);
        p.cubicTo(-2f, 6f, 3f, 24f, 15f, 21f);
        p.quadTo(20f, 19f, 21f, 15f);
        p.quadTo(14f, 17f, 11f, 11f);
        p.quadTo(9f, 8f, 10f, 3f);
        p.close();
        return p;
      case "time":
        p.moveTo(21f, 12f);
        p.cubicTo(21f, 24f, 3f, 24f, 3f, 12f);
        p.cubicTo(3f, 0f, 21f, 0f, 21f, 12f);
        p.moveTo(12f, 7f);
        p.lineTo(12f, 12f);
        p.lineTo(15f, 14f);
        return p;
      case "about":
        p.moveTo(21f, 12f);
        p.cubicTo(21f, 24f, 3f, 24f, 3f, 12f);
        p.cubicTo(3f, 0f, 21f, 0f, 21f, 12f);
        p.moveTo(12f, 11f);
        p.lineTo(12f, 16f);
        p.moveTo(12f, 7.5f);
        p.lineTo(12f, 8f);
        return p;
      case "pin":
        p.moveTo(10f, 3f);
        p.lineTo(19f, 3f);
        p.lineTo(17f, 6f);
        p.lineTo(17f, 11f);
        p.lineTo(20f, 15f);
        p.lineTo(5f, 15f);
        p.lineTo(8f, 11f);
        p.lineTo(8f, 6f);
        p.lineTo(6f, 3f);
        p.close();
        p.moveTo(12.5f, 15f);
        p.lineTo(12.5f, 22f);
        return p;
      case "shield":
        p.moveTo(12f, 2f);
        p.lineTo(21f, 6f);
        p.lineTo(21f, 11f);
        p.quadTo(21f, 18f, 12f, 22f);
        p.quadTo(3f, 18f, 3f, 11f);
        p.lineTo(3f, 6f);
        p.close();
        p.moveTo(8f, 12f);
        p.lineTo(11f, 15f);
        p.lineTo(16f, 9f);
        return p;
      case "trash":
        p.moveTo(3f, 6f);
        p.lineTo(21f, 6f);
        p.moveTo(9f, 6f);
        p.lineTo(9f, 3f);
        p.lineTo(15f, 3f);
        p.lineTo(15f, 6f);
        p.moveTo(6f, 6f);
        p.lineTo(7f, 21f);
        p.lineTo(17f, 21f);
        p.lineTo(18f, 6f);
        p.moveTo(10f, 10f);
        p.lineTo(10f, 17f);
        p.moveTo(14f, 10f);
        p.lineTo(14f, 17f);
        return p;
      case "copy":
        p.moveTo(8f, 8f);
        p.lineTo(20f, 8f);
        p.lineTo(20f, 21f);
        p.lineTo(8f, 21f);
        p.close();
        p.moveTo(15f, 5f);
        p.lineTo(15f, 3f);
        p.lineTo(3f, 3f);
        p.lineTo(3f, 16f);
        p.lineTo(5f, 16f);
        return p;
      case "check":
        p.moveTo(4f, 12f);
        p.lineTo(9f, 17f);
        p.lineTo(20f, 6f);
        return p;
      case "close":
        p.moveTo(6f, 6f);
        p.lineTo(18f, 18f);
        p.moveTo(6f, 18f);
        p.lineTo(18f, 6f);
        return p;
      case "plus":
        p.moveTo(12f, 4f);
        p.lineTo(12f, 20f);
        p.moveTo(4f, 12f);
        p.lineTo(20f, 12f);
        return p;
      case "down":
        p.moveTo(6f, 9f);
        p.lineTo(12f, 15f);
        p.lineTo(18f, 9f);
        return p;
      case "back":
        p.moveTo(15f, 5f);
        p.lineTo(8f, 12f);
        p.lineTo(15f, 19f);
        return p;
      case "up":
        p.moveTo(5f, 11f);
        p.lineTo(12f, 4f);
        p.lineTo(19f, 11f);
        p.moveTo(12f, 4f);
        p.lineTo(12f, 20f);
        return p;
      case "undo":
        p.moveTo(8f, 4f);
        p.lineTo(3f, 9f);
        p.lineTo(8f, 14f);
        p.moveTo(4f, 9f);
        p.lineTo(15f, 9f);
        p.cubicTo(23f, 9f, 23f, 20f, 15f, 20f);
        p.lineTo(13f, 20f);
        return p;
      case "redo":
        p.moveTo(16f, 4f);
        p.lineTo(21f, 9f);
        p.lineTo(16f, 14f);
        p.moveTo(20f, 9f);
        p.lineTo(9f, 9f);
        p.cubicTo(1f, 9f, 1f, 20f, 9f, 20f);
        p.lineTo(11f, 20f);
        return p;
      case "stop":
        p.moveTo(7f, 7f);
        p.lineTo(17f, 7f);
        p.lineTo(17f, 17f);
        p.lineTo(7f, 17f);
        p.close();
        return p;
      case "more":
        p.moveTo(5f, 12f);
        p.lineTo(5f, 12.2f);
        p.moveTo(12f, 12f);
        p.lineTo(12f, 12.2f);
        p.moveTo(19f, 12f);
        p.lineTo(19f, 12.2f);
        return p;
      default:
        p.moveTo(9f, 6f);
        p.lineTo(15f, 12f);
        p.lineTo(9f, 18f);
        return p;
    }
  }
}
