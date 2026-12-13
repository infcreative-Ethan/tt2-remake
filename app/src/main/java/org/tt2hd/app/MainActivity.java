package org.tt2hd.app;

import android.app.*;
import android.os.*;
import android.content.*;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicReference;
import org.tt2hd.embedded.*;

public final class MainActivity extends Activity {
    private GameLoop loop;
    private Screen screen;
    private TextView status;
    private int mask,slot;
    private boolean visible,destroyed;
    private final AtomicReference<EmbeddedCore.Frame> latest=new AtomicReference<>();
    private boolean pendingFrame;
    private final Object frameLock=new Object();
    private static final int ROM_REQUEST=198;
    private Path romPath(){return getFilesDir().toPath().resolve("game.nes");}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setMotionEventSplittingEnabled(true);
        root.setPadding(12,8,12,8);
        LinearLayout top=new LinearLayout(this);
        button(top,"导入 ROM",()->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,ROM_REQUEST);});
        button(top,"开始",()->{if(loop==null)launch();else resumeGame();});
        button(top,"暂停",()->{clearInput();pauseGame();});
        button(top,"存档",()->saveLoad(true));
        button(top,"读档",()->saveLoad(false));
        button(top,"退出",()->finish());
        Spinner slots=new Spinner(this);String[] names=new String[10];for(int i=0;i<10;i++)names[i]="存档 "+(i+1);
        slots.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,names));
        slots.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> p){}
            public void onItemSelected(AdapterView<?> p,View v,int i,long id){slot=i;}
        });top.addView(slots);root.addView(top);
        status=new TextView(this);status.setText("请选择原版 ROM，或点击开始");root.addView(status);
        LinearLayout center=new LinearLayout(this);center.setMotionEventSplittingEnabled(true);
        LinearLayout dpad=new LinearLayout(this);dpad.setOrientation(LinearLayout.VERTICAL);
        LinearLayout r=new LinearLayout(this);pad(r,"↑",16);dpad.addView(r);
        r=new LinearLayout(this);pad(r,"←",64);pad(r,"→",128);dpad.addView(r);
        r=new LinearLayout(this);pad(r,"↓",32);dpad.addView(r);
        center.addView(dpad,new LinearLayout.LayoutParams(-2,-1));
        screen=new Screen();center.addView(screen,new LinearLayout.LayoutParams(0,-1,1));
        LinearLayout right=new LinearLayout(this);right.setOrientation(LinearLayout.VERTICAL);
        r=new LinearLayout(this);pad(r,"B",2);pad(r,"A",1);right.addView(r);
        r=new LinearLayout(this);pad(r,"选择",4);pad(r,"开始",8);right.addView(r);
        center.addView(right,new LinearLayout.LayoutParams(-2,-1));
        root.addView(center,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
    }
    private void button(LinearLayout p,String t,Runnable f){Button b=new Button(this);b.setText(t);b.setOnClickListener(v->f.run());p.addView(b);}
    private void pad(LinearLayout p,String t,int bit){
        Button b=new Button(this);b.setText(t);b.setMinWidth(0);
        b.setOnTouchListener((v,e)->{
            int a=e.getActionMasked();
            if(a==MotionEvent.ACTION_DOWN){mask|=bit;applyInput();v.setPressed(true);return true;}
            if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL){mask&=~bit;applyInput();v.setPressed(false);return true;}
            return true;
        });p.addView(b,new LinearLayout.LayoutParams(-2,-2));
    }
    private void resumeGame(){if(loop!=null)try{loop.resume();}catch(IllegalStateException ignored){}}
    private void pauseGame(){if(loop!=null)try{loop.pause();}catch(IllegalStateException ignored){}}
    private void applyInput(){if(loop!=null)loop.input(mask);}
    private void clearInput(){mask=0;applyInput();}
    private void saveLoad(boolean save){
        if(loop==null)return;int s=slot;
        (save?loop.save(s):loop.load(s)).whenComplete((x,e)->runOnUiThread(()->{
            if(!destroyed)status.setText(e==null?(save?"已保存":"已读取")+"存档 "+(s+1):"存读档失败："+e.getMessage());
        }));
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=ROM_REQUEST||result!=RESULT_OK||data==null||data.getData()==null)return;
        if(loop!=null){status.setText("请退出游戏后再导入 ROM");return;}
        try(InputStream in=getContentResolver().openInputStream(data.getData())){
            if(in==null)throw new IOException("无法读取 ROM");
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            byte[] buf=new byte[8192];int n;
            while((n=in.read(buf))!=-1){if(out.size()+n>655376)throw new IOException("ROM 大小不正确");out.write(buf,0,n);}
            byte[] bytes=out.toByteArray();
            if(bytes.length!=655376)throw new IOException("ROM 大小不正确");
            // The embedded core validates the exact SHA-256 again before starting.
            byte[] hash=java.security.MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder hex=new StringBuilder();for(byte v:hash)hex.append(String.format(java.util.Locale.ROOT,"%02x",v&255));
            if(!hex.toString().equals("9511fe8eb63b7e95ae7cea3ec31185ce39f83be5987d1eeb0fed0886ce39c644"))throw new IOException("ROM 版本不匹配");
            Path tmp=Files.createTempFile(getFilesDir().toPath(),"rom-",".tmp");
            try{Files.write(tmp,bytes);Files.move(tmp,romPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}finally{Files.deleteIfExists(tmp);}
            status.setText("ROM 已导入");
            launch();
        }catch(Exception e){status.setText("导入失败："+e.getMessage());}
    }
    private void launch(){
        if(loop!=null)return;
        try{
            File lib=new File(getApplicationInfo().nativeLibraryDir,"libfceumm.so");
            if(!lib.isFile())throw new IOException("缺少 arm64-v8a FCEUmm 核心");
            byte[] rom=Files.readAllBytes(romPath());
            loop=new GameLoop(lib.getAbsolutePath(),getFilesDir().toPath().resolve("saves"),rom,new AudioVideo());
            if(visible)resumeGame();
        }catch(Exception e){status.setText("启动失败："+e.getMessage());}
    }
    private final class AudioVideo implements GameLoop.Output {
        private AudioTrack track;
        private PcmQueue pcm;
        public void start(double sampleRate)throws Exception{
            int rate=(int)Math.round(sampleRate),min=AudioTrack.getMinBufferSize(rate,AudioFormat.CHANNEL_OUT_STEREO,AudioFormat.ENCODING_PCM_16BIT);
            if(min<=0)throw new IOException("音频格式不支持");
            track=new AudioTrack(AudioManager.STREAM_MUSIC,rate,AudioFormat.CHANNEL_OUT_STEREO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min,rate*4/10),AudioTrack.MODE_STREAM);
            pcm=new PcmQueue(Math.max(1,rate/10));
            if(track.getState()!=AudioTrack.STATE_INITIALIZED)throw new IOException("音频初始化失败");
            runOnUiThread(()->{if(!destroyed)status.setText("游戏已启动");});
        }
        public void frame(EmbeddedCore.Frame f)throws IOException{
            synchronized(frameLock){
                latest.set(f);
                if(!pendingFrame){pendingFrame=true;runOnUiThread(()->{
                    EmbeddedCore.Frame next;
                    synchronized(frameLock){next=latest.getAndSet(null);pendingFrame=false;}
                    if(!destroyed&&next!=null)screen.show(next);
                });}
            }
            pcm.drain((data,off,count)->track.write(data,off,count,AudioTrack.WRITE_NON_BLOCKING));
            pcm.offer(f.stereoPcm);
            pcm.drain((data,off,count)->track.write(data,off,count,AudioTrack.WRITE_NON_BLOCKING));
        }
        public void paused(boolean p){if(track==null)return;if(p){track.pause();track.flush();pcm.clear();synchronized(frameLock){latest.set(null);}}else track.play();}
        public void stop(){if(track!=null){track.release();track=null;pcm=null;}}
        public void error(Throwable e){runOnUiThread(()->{if(!destroyed){loop=null;status.setText("运行失败："+e.getMessage());}});}
    }
    private final class Screen extends View{
        private Bitmap bitmap;private final Paint paint=new Paint();
        Screen(){super(MainActivity.this);paint.setFilterBitmap(false);}
        void show(EmbeddedCore.Frame f){
            if(bitmap==null||bitmap.getWidth()!=f.width||bitmap.getHeight()!=f.height){
                if(bitmap!=null)bitmap.recycle();bitmap=Bitmap.createBitmap(f.width,f.height,Bitmap.Config.ARGB_8888);
            }
            bitmap.setPixels(f.argb,0,f.width,0,0,f.width,f.height);invalidate();
        }
        @Override protected void onDraw(Canvas c){
            c.drawColor(Color.BLACK);if(bitmap==null)return;
            float s=Math.min((float)getWidth()/bitmap.getWidth(),(float)getHeight()/bitmap.getHeight());
            float w=s*bitmap.getWidth(),h=s*bitmap.getHeight();
            c.drawBitmap(bitmap,null,new RectF((getWidth()-w)/2,(getHeight()-h)/2,(getWidth()+w)/2,(getHeight()+h)/2),paint);
        }
    }
    @Override protected void onResume(){super.onResume();visible=true;resumeGame();}
    @Override protected void onPause(){visible=false;clearInput();pauseGame();super.onPause();}
    @Override protected void onDestroy(){destroyed=true;if(loop!=null){loop.close();loop=null;}super.onDestroy();}
}
