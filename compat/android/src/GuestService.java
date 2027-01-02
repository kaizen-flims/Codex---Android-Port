package io.kaizen.desktoplab;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.net.*;
import android.os.*;
import android.system.Os;
import android.util.Log;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;

public final class GuestService extends Service implements Rfb.Screen {
    static volatile GuestService current;
    static volatile String status = "Offline compatibility test";
    static final String CHANNEL = "desktop-status";
    volatile Bitmap bitmap;
    private volatile java.lang.Process process;
    private volatile LocalSocket socket;
    private volatile Rfb rfb;
    private volatile boolean closed;
    private final ExecutorService input = Executors.newSingleThreadExecutor();
    private File root;
    private boolean fixture;
    private volatile boolean drawn;
    private boolean renderer;
    private String phase = "";
    static final String STOP = "stop";
    public IBinder onBind(Intent intent) { return null; }
    private Notification notification(String info) {
        PendingIntent open = PendingIntent.getActivity(this, 1, new Intent(this, Desktop.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 2, new Intent(this, GuestService.class).setAction(STOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL).setContentTitle("Desktop Lab")
                .setSmallIcon(android.R.drawable.ic_menu_view).setContentText(info)
                .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE).addAction(
                        new Notification.Action.Builder(null, "Stop", stop).build()).build();
    }
    private synchronized void update(String s) {
        if (closed) return;
        status = s;
        Log.i("DesktopLab", s);
        getSystemService(NotificationManager.class).notify(1, notification(s));
    }
    public synchronized int onStartCommand(Intent intent, int flags, int id) {
        if (intent == null || STOP.equals(intent.getAction())) {
            status = "Stopped"; stopSelf(); return START_NOT_STICKY;
        }
        if (current != null) return START_NOT_STICKY;
        root = getNoBackupFilesDir();
        fixture = "test".equals(intent.getAction());
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel(CHANNEL, "Local virtual machine", NotificationManager.IMPORTANCE_LOW));
        status = fixture ? "Testing ARM64 runtime" : "Preparing local desktop";
        startForeground(1, notification(status));
        current = this;
        new Thread(() -> {
            try { boot(intent.getData()); }
            catch (Exception e) {
                if (!closed) { Log.e("DesktopLab", "Startup failed", e); update("Stopped · " + e.getMessage()); }
            } finally { stopSelf(); }
        }, "guest").start();
        return START_NOT_STICKY;
    }
    private long copy(InputStream src, File dest, long limit) throws IOException {
        long total = 0;
        try (FileOutputStream file = new FileOutputStream(dest)) {
            byte[] buf = new byte[131072];
            int n;
            while ((n = src.read(buf)) != -1) {
                if (closed || (total += n) > limit) throw new IOException("Import cancelled or file too large");
                file.write(buf, 0, n);
                if (limit == (6L << 30) && (total >> 28) != ((total-n) >> 28)) {
                    update("Importing Linux · " + (total*100/limit) + "%");
                }
            }
            file.getFD().sync();
        }
        return total;
    }
    private void importGuest(Uri uri) throws IOException {
        File stage = new File(root, "incoming");
        if (!stage.isDirectory() && !stage.mkdir()) throw new IOException("No staging directory");
        if (root.getUsableSpace() < 7L * 1024 * 1024 * 1024) throw new IOException("Need 7 GiB free");
        Set<String> names = new HashSet<>(Arrays.asList("Image", "initrd", "root.ext4"));
        try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(getContentResolver().openInputStream(uri)))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (!names.remove(name)) throw new IOException("Unexpected guest entry");
                update("Importing " + name);
                boolean disk = name.equals("root.ext4");
                long size = copy(zip, new File(stage, name), disk ? 6L << 30 : 256L << 20);
                if (size < 4096 || (disk && size != (6L << 30))) throw new IOException("Wrong guest image size");
                zip.closeEntry();
            }
            if (closed || !names.isEmpty() || !stage.renameTo(new File(root, "guest"))) throw new IOException("Incomplete or existing guest");
        } finally {
            for (String n : new String[]{"Image","initrd","root.ext4"}) new File(stage,n).delete();
            stage.delete();
        }
    }
    private void boot(Uri uri) throws Exception {
        File lib = new File(getApplicationInfo().nativeLibraryDir);
        File path = new File(root, "libs");
        if (!path.isDirectory() && !path.mkdir()) throw new IOException("No library directory");
        try (BufferedReader lines = new BufferedReader(new InputStreamReader(getAssets().open("libraries")))) {
            String line;
            while ((line = lines.readLine()) != null) {
                String[] pair = line.split(" ");
                File link = new File(path, pair[0]);
                link.delete();
                Os.symlink(new File(lib, pair[1]).getAbsolutePath(), link.getAbsolutePath());
            }
        }
        if (uri != null) importGuest(uri);
        if (fixture) try (InputStream in = getAssets().open("fixture.bin")) {
            copy(in, new File(root, "fixture.bin"), 65536);
        }
        if (fixture) try (InputStream in = getAssets().open("en-us")) {
            File keymaps = new File(root, "keymaps");
            if (!keymaps.isDirectory() && !keymaps.mkdir()) throw new IOException("No keyboard map directory");
            copy(in, new File(keymaps, "en-us"), 65536);
        }
        File display = new File(root, "screen.sock");
        display.delete();
        List<String> args = new ArrayList<>(Arrays.asList(new File(lib,"libguest.so").getPath(),
            "-machine","virt","-accel","tcg,thread=multi","-cpu","max","-smp",fixture ? "1" : "2",
            "-m",fixture ? "192" : "2304","-nodefaults","-no-reboot","-display","none","-monitor","none",
            "-serial","stdio","-nic","none"));
        if (fixture) Collections.addAll(args, "-L",root.getAbsolutePath(),"-kernel","fixture.bin", "-vnc","unix:screen.sock",
            "-device","virtio-gpu-device,xres=1280,yres=800");
        else Collections.addAll(args, "-kernel","guest/Image","-initrd","guest/initrd",
            "-append","root=/dev/vda rw rootwait console=ttyAMA0 loglevel=4",
            "-device","virtio-serial-device","-chardev","socket,id=rfb,path=screen.sock,server=on,wait=off",
            "-device","virtserialport,chardev=rfb,name=desktop,nr=1",
            "-drive","file=guest/root.ext4,snapshot=on,format=raw,if=none,id=disk","-device","virtio-blk-device,drive=disk");
        ProcessBuilder builder = new ProcessBuilder(args).directory(root).redirectErrorStream(true);
        builder.environment().put("LD_LIBRARY_PATH",path.getPath() + ":" + lib.getPath());
        builder.environment().put("HOME",root.getPath());
        builder.environment().put("TMPDIR",getCacheDir().getPath());
        synchronized(this) {
            if (closed) return;
            process = builder.start();
        }
        update("Starting ARM64 guest");
        new Thread(() -> connect(display), "private-display").start();
        try (BufferedReader output = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = output.readLine()) != null) {
                if (fixture) Log.i("GuestFixture", line);
                if (line.contains("LAB_ARM64_CPU_READY") && fixture) {
                    synchronized(this) { phase = "cpu"; reportFixture(); }
                } else if (!fixture && line.contains("DESKTOP_LINUX_READY")) update("Linux started · preparing display");
                else if (!fixture && line.contains("DESKTOP_X11_READY")) update("Linux display ready");
                else if (!fixture && line.contains("DESKTOP_RENDERER_READY")) {
                    synchronized(this) { renderer = true; reportDesktop(); }
                } else if (!fixture && line.contains("DESKTOP_SESSION_FAILED")) update("Linux desktop session failed");
                else if (!fixture && line.contains("DESKTOP_RENDERER_TIMEOUT")) update("Desktop launch timed out");
            }
        }
        update("Guest exited · " + process.waitFor());
    }
    private void connect(File file) {
        try {
            for (int i=0; !closed && !file.exists() && i<600; i++) Thread.sleep(100);
            if (closed) return;
            LocalSocket s = new LocalSocket();
            socket = s;
            s.connect(new LocalSocketAddress(file.getAbsolutePath(), LocalSocketAddress.Namespace.FILESYSTEM));
            Rfb client = new Rfb(s.getInputStream(), s.getOutputStream(), this);
            client.start();
            rfb = client;
            while (!closed) client.frame();
        } catch (Exception e) {
            if (!closed) { Log.e("DesktopLab","Display failed",e); update("Display failed · " + e.getMessage()); stopSelf(); }
        }
    }
    public void size(int w,int h) { bitmap = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888); }
    public void pixels(int x,int y,int w,int h,int[] argb) {
        Bitmap b = bitmap;
        synchronized(b) { b.setPixels(argb,0,w,x,y,w,h); }
    }
    public synchronized void ready() {
        if (!drawn) { drawn = true; if (fixture) reportFixture(); else reportDesktop(); }
    }
    private void reportDesktop() {
        if (renderer && drawn) update("Desktop window open");
        else if (drawn) update("Display connected · opening desktop");
        else update("Desktop started · waiting for pixels");
    }
    private void reportFixture() {
        if (drawn && phase.equals("cpu")) update("ARM64 CPU and display passed");
    }
    void pointer(int x,int y,int mask) { send(c -> c.pointer(x,y,mask)); }
    void key(int code, boolean down) { send(c -> c.key(code,down)); }
    interface Write { void run(Rfb c) throws IOException; }
    private synchronized void send(Write w) {
        if (!closed && rfb != null) input.execute(() -> {try { w.run(rfb); } catch(IOException e) { stopSelf(); }});
    }
    public synchronized void onDestroy() {
        closed=true; current=null;
        input.shutdownNow();
        try { if(socket!=null) socket.close(); } catch(IOException ignored) {}
        if (process!=null) process.destroy();
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
