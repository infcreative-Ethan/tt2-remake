import org.tt2hd.embedded.EmbeddedCore;
import java.nio.file.*;
import java.util.Arrays;
import java.io.IOException;
public class EmbeddedCoreTest {
    static void yes(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] a)throws Exception{
        byte[] rom=Files.readAllBytes(Paths.get(a[2]));
        try(EmbeddedCore c=new EmbeddedCore(a[0],a[1],rom)){
            yes(c.timing()[0]==60.1&&c.timing()[1]==48000);
            EmbeddedCore.Frame first=c.step(1);
            yes(first.width==2&&first.height==2&&first.argb[0]==0xffff0000&&first.stereoPcm[1]==256);
            byte[] state=c.save();
            EmbeddedCore.Frame expected=c.step(128);
            c.step(8);c.load(state);
            EmbeddedCore.Frame replay=c.step(128);
            yes(Arrays.equals(expected.argb,replay.argb)&&Arrays.equals(expected.stereoPcm,replay.stereoPcm));
            yes(first.stereoPcm[0]==1);
            byte[] ram=c.readSram();yes(ram.length==8192&&ram[0]==4);ram[42]=99;c.writeSram(ram);yes(c.readSram()[42]==99);
            try{c.writeSram(new byte[1]);throw new AssertionError();}catch(IOException e){}
            try{new EmbeddedCore(a[0],a[1],rom);throw new AssertionError();}catch(IllegalStateException e){}
            final boolean[] rejected={false};
            Thread t=new Thread(()->{try{c.step(0);}catch(IllegalStateException e){rejected[0]=true;}catch(IOException e){throw new AssertionError(e);}});
            t.start();t.join();yes(rejected[0]);
        }
        byte[] bad=rom.clone();bad[100]^=1;
        try{new EmbeddedCore(a[0],a[1],bad);throw new AssertionError();}catch(IOException e){}
        try(EmbeddedCore c=new EmbeddedCore(a[0],a[1],rom)){yes(c.step(2).stereoPcm[1]==1);}
        System.out.println("JNI smoke: PASS (mock core only)");
    }
}
