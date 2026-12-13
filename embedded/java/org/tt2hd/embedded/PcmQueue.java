package org.tt2hd.embedded;

import java.io.IOException;

/** Bounded stereo PCM queue. Only the game owner thread uses this class.
 * The sink must be nonblocking and accept whole stereo frames.
 * Drop oldest queued audio on overflow, never skip emulator frames. */
public final class PcmQueue {
    public interface Sink { int write(short[] samples,int offset,int count) throws IOException; }
    private final short[] ring;
    private int head,size;
    private long dropped;
    public PcmQueue(int capacityFrames){
        if(capacityFrames<1||capacityFrames>192000)throw new IllegalArgumentException("PCM capacity");
        ring=new short[capacityFrames*2];
    }
    public int queuedFrames(){return size/2;}
    public long droppedFrames(){return dropped;}
    public void clear(){head=0;size=0;}
    public void offer(short[] pcm){
        if(pcm==null||(pcm.length&1)!=0)throw new IllegalArgumentException("Stereo PCM required");
        int offset=Math.max(0,pcm.length-ring.length),n=pcm.length-offset;
        dropped+=offset/2;
        int excess=Math.max(0,size+n-ring.length);
        if(excess>0){head=(head+excess)%ring.length;size-=excess;dropped+=excess/2;}
        int tail=(head+size)%ring.length,first=Math.min(n,ring.length-tail);
        System.arraycopy(pcm,offset,ring,tail,first);
        System.arraycopy(pcm,offset+first,ring,0,n-first);
        size+=n;
    }
    /** Up to two writes, one per contiguous ring segment. Zero/partial means backpressure. */
    public void drain(Sink sink)throws IOException{
        for(int i=0;i<2&&size>0;i++){
            int count=Math.min(size,ring.length-head);
            int n=sink.write(ring,head,count);
            if(n<0||n>count||(n&1)!=0)throw new IOException("Invalid stereo audio write: "+n);
            head=(head+n)%ring.length;size-=n;
            if(n<count)return;
        }
    }
}
