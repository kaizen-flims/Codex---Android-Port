package io.kaizen.desktoplab;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.os.Bundle;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.File;

public class Desktop extends Activity {
    TextView status;
    Button start, test, stop, keyboard;
    Panel panel;
    boolean active;
    Bitmap lastImage;
    int lastGeneration;
    final Runnable refresh = new Runnable() {
        public void run() {
            if (!active) return;
            GuestService service = GuestService.current;
            boolean running = service != null;
            String message = GuestService.status;
            if (!message.contentEquals(status.getText())) status.setText(message);
            Bitmap image = running ? service.bitmap : null;
            int generation = image == null ? 0 : image.getGenerationId();
            if (lastImage != image || generation != lastGeneration) {
                lastImage = image;
                lastGeneration = generation;
                panel.invalidate();
            }
            start.setVisibility(running ? View.GONE : View.VISIBLE);
            test.setVisibility(running ? View.GONE : View.VISIBLE);
            stop.setVisibility(running ? View.VISIBLE : View.GONE);
            keyboard.setVisibility(running ? View.VISIBLE : View.GONE);
            if (!running) {
                String action = new File(getNoBackupFilesDir(),"guest").isDirectory() ? "Boot guest" : "Import local VM";
                if (!action.contentEquals(start.getText())) start.setText(action);
            }
            panel.postDelayed(this, running ? 50 : 300);
        }
    };
    Button button(LinearLayout bar,String name,View.OnClickListener action) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(name); b.setOnClickListener(action); bar.addView(b); return b;
    }
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setFitsSystemWindows(true);
        status = new TextView(this);
        status.setPadding(28,24,28,20);
        status.setTextSize(16);
        status.setTextColor(Color.WHITE);
        layout.addView(status);
        panel = new Panel();
        layout.addView(panel,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER);
        layout.addView(bar);
        test = button(bar,"Test runtime",v -> runGuest("test",null));
        start = button(bar,"Import local VM",v -> {
            if (new File(getNoBackupFilesDir(),"guest").isDirectory()) runGuest("boot",null);
            else startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE),5);
        });
        keyboard = button(bar,"Keyboard",v -> {
            panel.requestFocus();
            getSystemService(InputMethodManager.class).showSoftInput(panel,0);
        });
        stop = button(bar,"Stop",v -> {
            if (GuestService.current != null) startService(new Intent(this,GuestService.class).setAction("stop"));
        });
        setContentView(layout);
    }
    void runGuest(String action,android.net.Uri uri) {
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},7);
        startForegroundService(new Intent(this,GuestService.class).setAction(action).setData(uri));
    }
    protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==5 && result==RESULT_OK && data!=null && data.getData()!=null)
            new android.app.AlertDialog.Builder(this).setTitle("Boot your local image?")
                .setMessage("Only use an image you built yourself. The guest is offline. Import requires 7 GiB of free space.")
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Import", (d,w) -> runGuest("boot",data.getData())).show();
    }
    protected void onResume() { super.onResume(); active=true; refresh.run(); }
    protected void onPause() { active=false; panel.removeCallbacks(refresh); super.onPause(); }
    class Panel extends View {
        float zoom=1, dx,dy,scale=1,left,top;
        boolean pinched;
        final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        final ScaleGestureDetector pinch;
        final GestureDetector gestures;
        Panel() {
            super(Desktop.this);
            setFocusableInTouchMode(true);
            setBackgroundColor(0xff101114);
            pinch = new ScaleGestureDetector(getContext(), new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                public boolean onScale(ScaleGestureDetector d) {
                    float old=zoom;
                    zoom=Math.max(1,Math.min(5,zoom*d.getScaleFactor()));
                    dx=(dx+getWidth()/2f-d.getFocusX())*zoom/old-getWidth()/2f+d.getFocusX();
                    dy=(dy+getHeight()/2f-d.getFocusY())*zoom/old-getHeight()/2f+d.getFocusY();
                    return true;
                }
            });
            gestures = new GestureDetector(getContext(), new GestureDetector.SimpleOnGestureListener() {
                public boolean onDown(MotionEvent e) { pinched=false; return true; }
                public boolean onSingleTapUp(MotionEvent e) { click(e,1); return true; }
                public void onLongPress(MotionEvent e) { click(e,4); }
                public boolean onScroll(MotionEvent a, MotionEvent b, float x, float y) {
                    if (pinch.isInProgress() || pinched) return false;
                    if (zoom > 1) { dx-=x; dy-=y; }
                    else if (Math.abs(y)>4) click(b,y>0 ? 16 : 8);
                    return true;
                }
            });
        }
        void click(MotionEvent event,int mask) {
            GuestService g=GuestService.current;
            if (g==null || g.bitmap==null || pinched) return;
            int x=(int)((event.getX()-left)/scale), y=(int)((event.getY()-top)/scale);
            if (x<0 || y<0 || x>=g.bitmap.getWidth() || y>=g.bitmap.getHeight()) return;
            g.pointer(x,y,mask); g.pointer(x,y,0);
        }
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getPointerCount()>1) pinched=true;
            pinch.onTouchEvent(e); gestures.onTouchEvent(e); invalidate(); return true;
        }
        protected void onSizeChanged(int w,int h,int ow,int oh) { zoom=1; dx=dy=0; }
        protected void onDraw(Canvas c) {
            GuestService g=GuestService.current;
            Bitmap bitmap=g==null ? null : g.bitmap;
            if (bitmap==null) return;
            scale=zoom*Math.min(getWidth()/(float)bitmap.getWidth(),getHeight()/(float)bitmap.getHeight());
            float w=bitmap.getWidth()*scale,h=bitmap.getHeight()*scale;
            float maxX=Math.max(0,(w-getWidth())/2f),maxY=Math.max(0,(h-getHeight())/2f);
            dx=Math.max(-maxX,Math.min(maxX,dx));dy=Math.max(-maxY,Math.min(maxY,dy));
            left=(getWidth()-w)/2f+dx;top=(getHeight()-h)/2f+dy;
            synchronized(bitmap) { c.drawBitmap(bitmap,null,new RectF(left,top,left+w,top+h),paint); }
        }
        public boolean onCheckIsTextEditor() { return true; }
        void stroke(int key) {
            GuestService g=GuestService.current;
            if (g!=null) { g.key(key,true);g.key(key,false); }
        }
        public InputConnection onCreateInputConnection(EditorInfo info) {
            info.inputType=android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS |
                    android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE;
            info.imeOptions=EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
            return new BaseInputConnection(this,false) {
                public boolean commitText(CharSequence text,int cursor) {
                    for(int i=0; i<text.length();) {
                        int cp=Character.codePointAt(text,i);i+=Character.charCount(cp);
                        stroke(cp=='\n' ? 0xff0d : cp<=255 ? cp : 0x01000000|cp);
                    }
                    return true;
                }
                public boolean deleteSurroundingText(int before,int after) {
                    for(int i=0;i<Math.min(before,100);i++) stroke(0xff08);
                    for(int i=0;i<Math.min(after,100);i++) stroke(0xffff);
                    return true;
                }
            };
        }
        public boolean onKeyDown(int key,KeyEvent event) {
            switch(key) {
                case KeyEvent.KEYCODE_DEL: stroke(0xff08); return true;
                case KeyEvent.KEYCODE_ENTER: stroke(0xff0d); return true;
                case KeyEvent.KEYCODE_TAB: stroke(0xff09); return true;
                case KeyEvent.KEYCODE_ESCAPE: stroke(0xff1b); return true;
                default:
                    if (event.getUnicodeChar()!=0) {stroke(event.getUnicodeChar());return true;}
                    return super.onKeyDown(key,event);
            }
        }
    }
}
