import org.tt2hd.embedded.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
public class GameLoopTest {
 static void ok(boolean a){if(!a)throw new AssertionError();}
 static class Output implements GameLoop.Output {
  final AtomicInteger frames=new AtomicInteger();
  final AtomicReference<Throwable> error=new AtomicReference<>();
  volatile int left,right; volatile boolean paused;
  public void start(double rate){ok(rate==48000);}
  public void frame(EmbeddedCore.Frame f){left=f.stereoPcm[0];right=f.stereoPcm[1];frames.incrementAndGet();}
  public void paused(boolean p){paused=p;}
  public void stop(){}
  public void error(Throwable t){error.set(t);}
 }
 static void waitFor(java.util.function.BooleanSupplier b)throws Exception{
  long until=System.nanoTime()+3_000_000_000L;
  while(!b.getAsBoolean()){if(System.nanoTime()>until)throw new AssertionError("timeout");Thread.sleep(3);}
 }
 static void failed(CompletableFuture<Void> f)throws Exception{
  try{f.get(3,TimeUnit.SECONDS);throw new AssertionError("expected failure");}catch(ExecutionException e){}
 }
 public static void main(String[] args)throws Exception{
  byte[] rom=Files.readAllBytes(Paths.get(args[1]));Path dir=Files.createTempDirectory("tt2-slots");
  Output o=new Output();GameLoop loop=new GameLoop(args[0],dir,rom,o);
  loop.input(1);loop.resume();waitFor(()->o.frames.get()>=8&&o.right==256);
  loop.pause();loop.save(0).get(3,TimeUnit.SECONDS);int saved=o.left,n=o.frames.get();Thread.sleep(100);ok(o.frames.get()==n);
  for(int i=1;i<10;i++)loop.save(i).get(3,TimeUnit.SECONDS);
  loop.input(2);loop.resume();waitFor(()->o.left>=saved+5&&o.right==1);
  loop.pause();loop.load(0).get(3,TimeUnit.SECONDS);loop.resume();waitFor(()->o.frames.get()>n+6);
  loop.pause();loop.save(9).get(3,TimeUnit.SECONDS);
  byte[] damaged=Files.readAllBytes(dir.resolve("slot9.tt2"));damaged[damaged.length-1]^=1;Files.write(dir.resolve("slot9.tt2"),damaged);
  failed(loop.load(9));ok(o.error.get()==null);
  loop.close();ok(loop.awaitClosed(3000));failed(loop.save(0));
  byte[] battery=Files.readAllBytes(dir.resolve("battery.tt2"));
  ok(battery.length==8192+72);
  try(EmbeddedCore core=new EmbeddedCore(args[0],dir.toString(),rom)){
    byte[] data=java.util.Arrays.copyOfRange(battery,72,battery.length);
    ok(data[0]!=0);core.writeSram(data);ok(java.util.Arrays.equals(data,core.readSram()));
  }
  Output p=new Output();GameLoop again=new GameLoop(args[0],dir,rom,p);again.load(0).get(3,TimeUnit.SECONDS);again.resume();
  waitFor(()->p.frames.get()>=1);ok(p.left>=saved+1&&p.right==0);
  again.close();ok(again.awaitClosed(3000));ok(p.error.get()==null);
  byte[] after=Files.readAllBytes(dir.resolve("battery.tt2"));
  ok((after[72]&255)>(battery[72]&255));
  after[after.length-1]^=1;Files.write(dir.resolve("battery.tt2"),after);
  Output broken=new Output();GameLoop invalid=new GameLoop(args[0],dir,rom,broken);
  invalid.resume();waitFor(()->broken.error.get()!=null);ok(invalid.awaitClosed(3000));
  ok(java.util.Arrays.equals(after,Files.readAllBytes(dir.resolve("battery.tt2"))));
  System.out.println("Battery RAM: PASS (mock, restore and corruption preservation)");
  System.out.println("GameLoop: PASS (mock core, persistent 10 slots, pause, input, resume, corruption, restart)");
 }
}
