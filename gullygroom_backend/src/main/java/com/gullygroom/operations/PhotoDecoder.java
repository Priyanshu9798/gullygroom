package com.gullygroom.operations;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

// Runs only in the disposable decoder JVM. Accept one still raster and emit new JPEG bytes.
public final class PhotoDecoder {
    // Exit codes are the only error channel. Stdout is reserved for normalized bytes.
    static final int MALFORMED=2, UNSUPPORTED=10, ANIMATION=11, DIMENSIONS=12, UNAVAILABLE=13;

    private static final class Rejected extends IOException {
        final int code;
        Rejected(int code) { this.code=code; }
    }

    private static void check(boolean valid) throws IOException {
        if (!valid) throw new IOException("Invalid still image");
    }

    private static String container(byte[] b) throws IOException {
        check(b.length >= 24);
        ByteBuffer in=ByteBuffer.wrap(b);
        if (in.getLong(0)==0x89504e470d0a1a0aL) {
            for(int p=8;p<=b.length-12;) {
                int n=in.getInt(p), type=in.getInt(p+4);
                check(n>=0 && n<=b.length-p-12);
                if(type==0x6163544c || type==0x6663544c || type==0x66644154) throw new Rejected(ANIMATION); // acTL, fcTL, fdAT
                p+=12+n;
                if(type==0x49454e44) {
                    check(n==0 && p==b.length);
                    return "png";
                }
            }
        } else if(in.getInt(0)==0x52494646 && in.getInt(8)==0x57454250) {
            check(in.order(ByteOrder.LITTLE_ENDIAN).getInt(4)==b.length-8);
            int images=0;
            for(int p=12;p<b.length;) {
                check(p<=b.length-8);
                int n=in.getInt(p+4), type=Integer.reverseBytes(in.getInt(p));
                check(n>0 && n+(long)p+8+(n&1)<=b.length);
                if(type==0x414e494d || type==0x414e4d46) throw new Rejected(ANIMATION); // ANIM, ANMF
                if(type==0x56503858 && (b[p+8]&2)!=0) throw new Rejected(ANIMATION);
                if(type==0x56503820 || type==0x5650384c) images++;
                p+=8+n+(n&1);
            }
            check(images==1);
            return "webp";
        } else if(in.getShort(0)==(short)0xffd8) {
            // Skip length-delimited marker payloads (including EXIF thumbnails).
            boolean scan=false;
            for(int p=2;p<b.length;) {
                if((b[p++]&255)!=255) { check(scan); continue; }
                while(p<b.length && b[p]==-1) p++;
                check(p<b.length);
                int marker=b[p++]&255;
                if(scan && (marker==0 || (marker>=208 && marker<=215))) continue;
                if(marker==217) {
                    check(p==b.length);
                    return "jpeg";
                }
                check(marker!=216 && p<=b.length-2);
                int n=Short.toUnsignedInt(in.getShort(p));
                check(n>=2 && p+n<=b.length);
                if(marker==226 && n>=6 && in.getInt(p+2)==0x4d504600) throw new Rejected(ANIMATION); // MPF
                scan=marker==218;
                p+=n;
            }
        } else throw new Rejected(UNSUPPORTED);
        throw new Rejected(MALFORMED);
    }

    static void convert(byte[] bytes,int edge,long pixels,OutputStream output) throws IOException {
        String format=container(bytes);
        ImageIO.setUseCache(false);
        try(var input=new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var reader=ImageIO.getImageReadersByFormatName(format).next();
            try {
                reader.setInput(input,true,true);
                reader.addIIOReadWarningListener((r,w)-> { throw new IllegalArgumentException(); });
                int w=reader.getWidth(0),h=reader.getHeight(0);
                check(w>0 && h>0);
                if(w>edge || h>edge || (long)w*h>pixels) throw new Rejected(DIMENSIONS);
                BufferedImage decoded=reader.read(0);
                check(decoded.getWidth()==w && decoded.getHeight()==h);
                var image=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
                var g=image.createGraphics();
                try { g.drawImage(decoded,0,0,java.awt.Color.WHITE,null); }
                finally { g.dispose(); }
                if(!ImageIO.write(image,"jpeg",output)) throw new Rejected(UNAVAILABLE);
            } finally { reader.dispose(); }
        }
    }

    public static void main(String[] args) {
        try {
            byte[] bytes=System.in.readNBytes(5_000_001);
            check(bytes.length<=5_000_000);
            convert(bytes,Integer.parseInt(args[0]),Long.parseLong(args[1]),System.out);
            System.out.flush();
            if(System.out.checkError()) System.exit(UNAVAILABLE);
        } catch(Rejected rejected) { System.exit(rejected.code); }
        catch(IOException | IllegalArgumentException invalid) { System.exit(MALFORMED); }
        catch(Throwable failure) { System.exit(UNAVAILABLE); }
    }
}
