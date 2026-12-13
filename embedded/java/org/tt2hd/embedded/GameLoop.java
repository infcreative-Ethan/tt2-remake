package org.tt2hd.embedded;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** One owner thread, one core. No Python, no HD renderer. */
public final class GameLoop implements AutoCloseable {
    public interface Output {
        void start(double sampleRate) throws Exception;
        void frame(EmbeddedCore.Frame frame) throws Exception;
        void paused(boolean paused) throws Exception;
        void stop();
        void error(Throwable failure);
    }
    private interface Command { void run(EmbeddedCore c) throws Exception; }
    private final BlockingQueue<Command> queue = new LinkedBlockingQueue<>();
    private final AtomicInteger input = new AtomicInteger();
    private final java.util.Set<CompletableFuture<Void>> pending=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final Thread worker;
    private final Output output;
    private final Path directory;
    private final byte[] identity;
    private volatile boolean running=true;
    private boolean paused=true, resetClock=true;
    private byte[] lastSram;
    private final int SRAM_FLUSH_FRAMES=120;
    private int sinceFlush;
    public GameLoop(String library,Path directory,byte[] rom,Output output) throws IOException {
        this.directory=directory; this.output=output;
        Files.createDirectories(directory);
        try {
            MessageDigest d=MessageDigest.getInstance("SHA-256");
            try(InputStream in=Files.newInputStream(Paths.get(library))){
                byte[] b=new byte[65536]; int n; while((n=in.read(b))!=-1)d.update(b,0,n);
            }
            byte[] core=d.digest(); d.update(core); d.update(rom); identity=d.digest();
        } catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
        byte[] copy=rom.clone();
        worker=new Thread(()->run(library,copy),"tt2-core");worker.start();
    }
    public void input(int mask){if((mask&~255)!=0)throw new IllegalArgumentException("mask");input.set(mask);}
    private synchronized void post(Command c){if(!running)throw new IllegalStateException("Game stopped");queue.add(c);}
    private CompletableFuture<Void> request(Command c,CompletableFuture<Void> f){
        synchronized(this){
            if(!running){f.completeExceptionally(new IOException("Game stopped"));return f;}
            pending.add(f);f.whenComplete((x,e)->pending.remove(f));queue.add(c);
        }
        return f;
    }
    public void pause(){input(0);post(c->{paused=true;output.paused(true);flushSram(c);resetClock=true;});}
    public void resume(){post(c->{paused=false;output.paused(false);resetClock=true;});}
    private Path slot(int i){if(i<0||i>9)throw new IllegalArgumentException("slot");return directory.resolve("slot"+i+".tt2");}
    public CompletableFuture<Void> save(int i){
        Path path=slot(i);CompletableFuture<Void> f=new CompletableFuture<>();
        return request(c->{try{write(path,c.save());f.complete(null);}catch(Exception e){f.completeExceptionally(e);}},f);
    }
    public CompletableFuture<Void> load(int i){
        Path path=slot(i);CompletableFuture<Void> f=new CompletableFuture<>();
        return request(c->{try{input(0);byte[] previous=c.save();byte[] next=read(path);
            try{c.load(next);}catch(IOException e){c.load(previous);throw e;}
            output.paused(true);output.paused(paused);resetClock=true;f.complete(null);
        }catch(Exception e){f.completeExceptionally(e);}},f);
    }
    private static byte[] hash(byte[] b){try{return MessageDigest.getInstance("SHA-256").digest(b);}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
    private void write(Path path,byte[] state)throws IOException{
        if(state.length<1||state.length>8388608)throw new IOException("State size");
        Path temp=Files.createTempFile(directory,"save-",".tmp");
        try {
            try(FileOutputStream fos=new FileOutputStream(temp.toFile());DataOutputStream d=new DataOutputStream(fos)){
                d.writeInt(0x54543231);d.write(identity);d.writeInt(state.length);d.write(hash(state));d.write(state);d.flush();fos.getFD().sync();
            }
            Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{Files.deleteIfExists(temp);}
    }
    private byte[] read(Path path)throws IOException{
        try(DataInputStream d=new DataInputStream(Files.newInputStream(path))){
            if(d.readInt()!=0x54543231)throw new IOException("Unknown save format");
            byte[] id=new byte[32];d.readFully(id);if(!MessageDigest.isEqual(identity,id))throw new IOException("ROM or core version mismatch");
            int n=d.readInt();if(n<1||n>8388608)throw new IOException("State size");
            byte[] h=new byte[32],s=new byte[n];d.readFully(h);d.readFully(s);
            if(d.read()!=-1||!MessageDigest.isEqual(h,hash(s)))throw new IOException("Damaged save");
            return s;
        }
    }
    private Path sramPath(){return directory.resolve("battery.tt2");}
    private void restoreSram(EmbeddedCore core)throws IOException{
        byte[] initial=core.readSram();
        if(Files.exists(sramPath())){
            byte[] stored=read(sramPath());
            if(initial.length==0||stored.length!=initial.length)throw new IOException("Incompatible battery RAM");
            core.writeSram(stored);lastSram=stored;
        }else lastSram=initial;
    }
    private void flushSram(EmbeddedCore core)throws IOException{
        byte[] data=core.readSram();
        if(data.length==0)return;
        if(!java.util.Arrays.equals(lastSram,data)){
            write(sramPath(),data);lastSram=data;
        }
        sinceFlush=0;
    }
    private void run(String library,byte[] rom){
        try(EmbeddedCore core=new EmbeddedCore(library,directory.toString(),rom)){
            double[] timing=core.timing();long period=Math.round(1e9/timing[0]),next=System.nanoTime();
            restoreSram(core);
            try {
            output.start(timing[1]);
            while(running){
                Command cmd;
                if(paused){cmd=queue.take();cmd.run(core);continue;}
                if(resetClock){next=System.nanoTime();resetClock=false;}
                long wait=Math.max(0,next-System.nanoTime());
                cmd=queue.poll(wait,TimeUnit.NANOSECONDS);
                if(cmd!=null){cmd.run(core);continue;}
                if(!running)break;
                output.frame(core.step(input.get()));
                if(++sinceFlush>=SRAM_FLUSH_FRAMES)flushSram(core);
                next+=period;
                if(System.nanoTime()-next>period*4)next=System.nanoTime(); // slow down, never skip logic frames
            }
            } finally {flushSram(core);}
        }catch(Throwable e){if(running)output.error(e);}
        finally{finishPending();output.stop();}
    }
    private synchronized void finishPending(){
        running=false;input.set(0);
        for(CompletableFuture<Void> f:pending)f.completeExceptionally(new IOException("Game stopped"));
        queue.clear();
    }
    @Override public synchronized void close(){finishPending();queue.offer(c->{});}
    public boolean awaitClosed(long millis)throws InterruptedException{worker.join(millis);return !worker.isAlive();}
}
