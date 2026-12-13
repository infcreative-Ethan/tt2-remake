
import org.tt2hd.embedded.EmbeddedCore;
import java.nio.file.*;
import java.util.Arrays;
import java.util.HashSet;

/** Requires the real host-platform FCEUmm library; rejects the 2x2 mock. */
public final class RealCoreSmoke {
    private static void require(boolean b,String m){if(!b)throw new AssertionError(m);}
    private static int keys(int i){return (i%120<10?8:0)|(i%120>=60&&i%120<70?1:0);}
    public static void main(String[] args)throws Exception{
        byte[] rom=Files.readAllBytes(Paths.get(args[1]));
        Path dir=Files.createTempDirectory("tt2-real-smoke");
        try(EmbeddedCore c=new EmbeddedCore(args[0],dir.toString(),rom)){
            double[] timing=c.timing();
            require(timing[0]>49&&timing[0]<61,"NES timing");
            HashSet<Integer> pictures=new HashSet<>();
            long samples=0,nonzero=0;
            for(int i=0;i<360;i++){
                EmbeddedCore.Frame f=c.step(keys(i));
                require(f.width==256&&f.height>=224&&f.height<=240,"Actual NES frame geometry required");
                pictures.add(Arrays.hashCode(f.argb));samples+=f.stereoPcm.length;
                for(short v:f.stereoPcm)if(v!=0)nonzero++;
            }
            require(pictures.size()>1,"No picture changes");
            require(samples>0&&nonzero>0,"No audible PCM");
            byte[] ram=c.readSram();require(ram.length>0,"Battery RAM unavailable");
            byte[] state=c.save();
            EmbeddedCore.Frame[] expected=new EmbeddedCore.Frame[24];
            for(int i=0;i<expected.length;i++)expected[i]=c.step(keys(i));
            c.load(state);
            for(int i=0;i<expected.length;i++){
                EmbeddedCore.Frame f=c.step(keys(i));
                require(Arrays.equals(f.argb,expected[i].argb),"Video replay mismatch at "+i);
                // Some cores do not serialize audio filter history; audio is not a determinism gate.
            }
            System.out.println("Real core smoke PASS: "+timing[0]+" fps nominal, "+pictures.size()+" distinct images, "+samples+" PCM samples, "+ram.length+" SRAM bytes, 24 replay frames.");
            System.out.println("This does not certify full game progression or Android performance.");
        }finally{Files.deleteIfExists(dir);}
    }
}
