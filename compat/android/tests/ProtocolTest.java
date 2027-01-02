package io.kaizen.desktoplab;

import java.io.*;
import java.util.Arrays;

public class ProtocolTest implements Rfb.Screen {
    private int width,height,events;
    int[] observed;
    public void size(int w, int h) {width=w;height=h;}
    public void pixels(int x, int y, int w, int h, int[] argb) {
        assert x==0 && y==0 && w==2 && h==1;
        observed=argb.clone();
    }
    public void ready() {events++;}
    public static void main(String[] args) throws Exception {
        ByteArrayOutputStream raw=new ByteArrayOutputStream();
        DataOutputStream server=new DataOutputStream(raw);
        server.writeBytes("RFB 003.008\n");
        server.writeByte(1); server.writeByte(1); server.writeInt(0);
        server.writeShort(2); server.writeShort(1);
        server.write(new byte[16]); server.writeInt(4); server.writeBytes("test");
        server.writeInt(1); server.writeInt(0); server.writeShort(2); server.writeShort(1);
        server.writeInt(0); server.writeInt(0x12345600); server.writeInt(0xabcdef00);
        server.writeInt(1); server.writeInt(0); server.writeShort(800);server.writeShort(1280);server.writeInt(-223);
        server.writeInt(1); server.writeInt(0); server.writeShort(4097); server.writeShort(1); server.writeInt(0);
        ProtocolTest screen=new ProtocolTest();
        ByteArrayOutputStream client = new ByteArrayOutputStream();
        Rfb rfb=new Rfb(new ByteArrayInputStream(raw.toByteArray()),client,screen);
        rfb.start();
        assert screen.width==2 && screen.height==1;
        rfb.frame();
        assert Arrays.equals(screen.observed,new int[]{0xff563412,0xffefcdab}) && screen.events==1;
        rfb.frame();
        assert screen.width==800 && screen.height==1280;
        client.reset();
        rfb.pointer(-1, 3200, 1);rfb.key(0xff0d,true);
        assert Arrays.equals(client.toByteArray(),new byte[]{5,1,0,0,4,-1,4,1,0,0,0,0,-1,13});
        try { rfb.frame(); throw new AssertionError("invalid rectangle accepted"); }
        catch(IOException expected) {}
        System.out.println("PASS raw color, desktop resize, pointer, keyboard and invalid rectangles");
    }
}
