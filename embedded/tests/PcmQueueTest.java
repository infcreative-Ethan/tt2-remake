import org.tt2hd.embedded.PcmQueue;
import java.util.*;
import java.io.IOException;
public class PcmQueueTest {
 static int checks=0;
 static void ok(boolean a){checks++;if(!a)throw new AssertionError("check "+checks);}
 static short[] pcm(int start,int frames){short[] a=new short[frames*2];for(int i=0;i<frames;i++){a[2*i]=(short)(start+i);a[2*i+1]=(short)(-start-i);}return a;}
 static void equal(List<Short> a,short[] b){ok(a.size()==b.length);for(int i=0;i<b.length;i++)ok(a.get(i)==b[i]);}
 public static void main(String[] args)throws Exception{
  PcmQueue q=new PcmQueue(4);List<Short> out=new ArrayList<>();
  PcmQueue.Sink all=(a,o,n)->{for(int i=0;i<n;i++)out.add(a[o+i]);return n;};
  q.offer(pcm(1,3));q.drain((a,o,n)->0);ok(q.queuedFrames()==3);
  q.drain((a,o,n)->all.write(a,o,2));ok(q.queuedFrames()==2);
  equal(out,pcm(1,1));out.clear();
  q.offer(pcm(4,3));ok(q.queuedFrames()==4&&q.droppedFrames()==1);
  q.drain(all);equal(out,pcm(3,4));ok(q.queuedFrames()==0);out.clear();
  q.offer(pcm(10,10));ok(q.queuedFrames()==4&&q.droppedFrames()==7);
  q.drain(all);equal(out,pcm(16,4));out.clear();
  q.offer(pcm(25,2));q.clear();q.drain(all);ok(out.isEmpty()&&q.queuedFrames()==0);
  q.offer(pcm(30,1));try{q.drain((a,o,n)->-6);throw new AssertionError();}catch(IOException e){ok(q.queuedFrames()==1);}
  try{q.drain((a,o,n)->1);throw new AssertionError();}catch(IOException e){ok(q.queuedFrames()==1);}
  try{q.offer(new short[1]);throw new AssertionError();}catch(IllegalArgumentException e){ok(q.queuedFrames()==1);}
  q.clear();
  for(int i=0;i<10000;i++){q.offer(pcm(i,3));q.drain((a,o,n)->0);ok(q.queuedFrames()<=4);}
  ok(q.droppedFrames()==30003);
  q.clear();q.offer(pcm(100,4));q.drain(all);equal(out,pcm(100,4));
  System.out.println("PcmQueue: PASS ("+checks+" assertions, stereo order, partial writes, overflow, clear, errors, 10000 blocked writes)");
 }
}
