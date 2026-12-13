package org.tt2hd.embedded;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Original-picture runtime, independent of Python, the desktop bridge and HD assets.
 * Single instance and owner-thread access required by the libretro callback API. */
public final class EmbeddedCore implements AutoCloseable {
    static { System.loadLibrary("tt2_embedded"); }
    private static boolean active;
    private final Thread owner=Thread.currentThread();
    private boolean open;
    private static final String ROM_SHA="9511fe8eb63b7e95ae7cea3ec31185ce39f83be5987d1eeb0fed0886ce39c644";
    public static final class Frame {
        public final int width,height;
        public final int[] argb;
        public final short[] stereoPcm;
        public Frame(int w,int h,int[] p,short[] a){width=w;height=h;argb=p;stereoPcm=a;}
    }
    private static void checkRom(byte[] rom)throws IOException{
        if(rom==null||rom.length!=655376)throw new IOException("Wrong ROM size");
        try{
            StringBuilder s=new StringBuilder();
            for(byte b:MessageDigest.getInstance("SHA-256").digest(rom))s.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
            if(!ROM_SHA.contentEquals(s))throw new IOException("Unsupported ROM");
        }catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
    public EmbeddedCore(String library,String directory,byte[] rom)throws IOException{
        byte[] copy=rom==null?null:rom.clone();checkRom(copy);
        if(library==null||directory==null)throw new IllegalArgumentException("Core and storage paths required");
        synchronized(EmbeddedCore.class){
            if(active)throw new IllegalStateException("Only one embedded core allowed");
            nativeOpen(library,directory,copy);active=true;open=true;
        }
    }
    private void check(){if(Thread.currentThread()!=owner)throw new IllegalStateException("Wrong core thread");if(!open)throw new IllegalStateException("Core closed");}
    public Frame step(int mask)throws IOException{check();if((mask&~255)!=0)throw new IllegalArgumentException("Mask");return nativeStep(mask);}
    public double[] timing(){check();return nativeTiming();}
    public byte[] readSram()throws IOException{check();return nativeReadSram();}
    public void writeSram(byte[] data)throws IOException{check();if(data==null||data.length==0||data.length>8*1024*1024)throw new IOException("Invalid battery RAM size");nativeWriteSram(data.clone());}
    public byte[] save()throws IOException{check();return nativeSave();}
    public void load(byte[] state)throws IOException{check();if(state==null||state.length==0||state.length>8*1024*1024)throw new IOException("Invalid state size");nativeLoad(state.clone());}
    @Override public void close(){
        if(Thread.currentThread()!=owner)throw new IllegalStateException("Wrong core thread");
        synchronized(EmbeddedCore.class){if(open){try{nativeClose();}finally{open=false;active=false;}}}
    }
    private static native void nativeOpen(String lib,String directory,byte[] rom)throws IOException;
    private static native Frame nativeStep(int mask)throws IOException;
    private static native double[] nativeTiming();
    private static native byte[] nativeReadSram()throws IOException;
    private static native void nativeWriteSram(byte[] data)throws IOException;
    private static native byte[] nativeSave()throws IOException;
    private static native void nativeLoad(byte[] data)throws IOException;
    private static native void nativeClose();
}
