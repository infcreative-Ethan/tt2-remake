#define _POSIX_C_SOURCE 200809L
#include <unistd.h>
#include "hd_capture.h"
#include "core_host.h"
#include <dlfcn.h>
#include <stdlib.h>
#include <string.h>
#include <stdio.h>
#include <math.h>

typedef bool (*env_cb)(unsigned,void*);
typedef void (*video_cb)(const void*,unsigned,unsigned,size_t);
typedef void (*audio_cb)(int16_t,int16_t);
typedef size_t (*batch_cb)(const int16_t*,size_t);
typedef void (*poll_cb)(void);
typedef int16_t (*input_cb)(unsigned,unsigned,unsigned,unsigned);
typedef struct {const char *path; const void *data; size_t size; const char *meta;} game_info;
typedef struct {const char *name,*version,*extensions; bool fullpath,block_extract;} system_info;
typedef struct {unsigned bw,bh,mw,mh; float aspect;} geometry;
typedef struct {geometry geo; struct {double fps,sample_rate;} timing;} av_info;
typedef struct {const char *key,*value;} variable;
static struct {
 void *lib; bool initialized,loaded,shutdown,badframe;
 void (*init)(void),(*deinit)(void),(*run)(void),(*unload)(void);
 unsigned (*api)(void);
 void (*sys)(system_info*),(*av)(av_info*);
 void (*setenv)(env_cb); void (*setvideo)(video_cb); void (*setaudio)(audio_cb);
 void (*setbatch)(batch_cb); void (*setpoll)(poll_cb); void (*setinput)(input_cb);
 void (*device)(unsigned,unsigned);
 bool (*load_game)(const game_info*);
 void *(*memory_data)(unsigned); size_t (*memory_size)(unsigned);
 size_t (*size)(void); bool (*serialize)(void*,size_t); bool (*unserialize)(const void*,size_t);
 unsigned mask,w,h,format; size_t audio_count;
 size_t (*screen_indices)(uint8_t*,size_t); uint8_t *state_buf; size_t state_cap; uint32_t frame_count; bool capture_ready;
 char *romdir,*rompath;
 uint32_t pixels[512*512]; int16_t pcm[16384*2];
 unsigned char *rom; char *directory,*library; double fps,rate;
 char keys[256][128],values[256][256]; size_t options;
} c;
static char error[256];
static int fail(const char *s){snprintf(error,sizeof(error),"%s",s);return -1;}
const char *tt2_error(void){return error;}
static char *copy_string(const char *s){size_t n=strlen(s)+1;char *r=malloc(n);if(r)memcpy(r,s,n);return r;}
static bool env(unsigned cmd,void *data){
 switch(cmd){
 case 7:c.shutdown=true;return true;
 case 2:if(data){*(bool*)data=false;return true;}return false;
 case 3:if(data){*(bool*)data=true;return true;}return false;
 case 9:case 31:if(data){*(const char**)data=c.directory;return true;}return false;
 case 19:if(data){*(const char**)data=c.library;return true;}return false;
 case 10:if(data){unsigned f=*(unsigned*)data;if(f>2)return false;c.format=f;return true;}return false;
 case 15:if(data){variable *v=data;v->value=NULL;if(!v->key)return false;for(size_t i=0;i<c.options;i++)if(!strcmp(v->key,c.keys[i])){v->value=c.values[i];return true;}}return false;
 case 16:if(data){variable *v=data;c.options=0;for(;v->key&&c.options<256;v++){if(!v->value)continue;const char *s=strchr(v->value,';');if(!s)continue;s++;while(*s==' ')s++;size_t len=strcspn(s,"|");if(!len||len>=256||strlen(v->key)>=128)continue;size_t i=c.options++;strcpy(c.keys[i],v->key);memcpy(c.values[i],s,len);c.values[i][len]=0;}return true;}return false;
 case 17:if(data){*(bool*)data=false;return true;}return false;
 case 11:case 18:case 35:case 37: return true;
 case 39:if(data){*(unsigned*)data=0;return true;}return false;
 case 47:case (47|0x10000):if(data){*(unsigned*)data=3;return true;}return false;
 case 51:case (51|0x10000):return true;
 case 52:if(data){*(unsigned*)data=0;return true;}return false; /* request legacy core options */
 default:return false;
 }
}
static unsigned expand5(unsigned x){return (x<<3)|(x>>2);}
static void video(const void *data,unsigned w,unsigned h,size_t pitch){
 if(!data){if(!c.w)c.badframe=true;return;}
 unsigned bpp=c.format==1?4:2;
 if(data==(const void*)(intptr_t)-1||!w||!h||w>512||h>512||pitch<(size_t)w*bpp||pitch>65536){c.badframe=true;return;}
 for(unsigned y=0;y<h;y++)for(unsigned x=0;x<w;x++){
  const uint8_t *p=(const uint8_t*)data+y*pitch+x*bpp;uint32_t rgb;
  if(c.format==1){memcpy(&rgb,p,4);rgb&=0xffffff;}
  else{uint16_t q;memcpy(&q,p,2);unsigned r,g,b=expand5(q&31);
   if(c.format==2){r=expand5((q>>11)&31);g=(q>>5)&63;g=(g<<2)|(g>>4);}
   else{r=expand5((q>>10)&31);g=expand5((q>>5)&31);}
   rgb=(r<<16)|(g<<8)|b;
  }
  c.pixels[(size_t)y*w+x]=0xff000000u|rgb;
 }
 c.w=w;c.h=h;
}
static size_t batch(const int16_t *p,size_t frames){
 if(!p)return 0;
 size_t left=16384-c.audio_count,n=frames<left?frames:left;
 memcpy(c.pcm+2*c.audio_count,p,n*2*sizeof(int16_t));c.audio_count+=n;
 if(n!=frames)c.badframe=true;
 return n;
}
static void audio(int16_t l,int16_t r){int16_t p[2]={l,r};batch(p,1);}
static void poll(void){}
static int16_t input(unsigned port,unsigned device,unsigned index,unsigned id){
 /* existing project masks A,B,SELECT,START,UP,DOWN,LEFT,RIGHT; RetroPad A=8,B=0 */
 static const int ids[9]={1,-1,2,3,4,5,6,7,0};
 if(port||device!=1||index)return 0;
 if(id==256){unsigned m=0;for(unsigned i=0;i<9;i++)if(ids[i]>=0&&(c.mask&(1u<<ids[i])))m|=1u<<i;return (int16_t)m;}
 return id<9&&ids[id]>=0?(int16_t)((c.mask>>ids[id])&1u):0;
}
void tt2_close(void){
 if(c.loaded)c.unload();
 if(c.initialized)c.deinit();
 if(c.lib)dlclose(c.lib);
 if(c.rompath&&*c.rompath)unlink(c.rompath);
 if(c.romdir&&*c.romdir)rmdir(c.romdir);
 free(c.romdir);free(c.rompath);free(c.state_buf);free(c.rom);free(c.directory);free(c.library);memset(&c,0,sizeof(c));
}
#define SYM(member,name) do{*(void **)(&c.member)=dlsym(c.lib,name);if(!c.member){tt2_close();return fail("Missing symbol " name);}}while(0)
int tt2_open(const char *library,const char *directory,const void *rom,size_t size){
 if(c.lib)return fail("Core already open");
 if(!library||!directory||!rom||size<16||size>16*1024*1024)return fail("Invalid core arguments");
 c.lib=dlopen(library,RTLD_NOW|RTLD_LOCAL);if(!c.lib)return fail(dlerror());
 SYM(api,"retro_api_version");SYM(init,"retro_init");SYM(deinit,"retro_deinit");SYM(sys,"retro_get_system_info");SYM(av,"retro_get_system_av_info");
 SYM(setenv,"retro_set_environment");SYM(setvideo,"retro_set_video_refresh");SYM(setaudio,"retro_set_audio_sample");SYM(setbatch,"retro_set_audio_sample_batch");SYM(setpoll,"retro_set_input_poll");SYM(setinput,"retro_set_input_state");SYM(device,"retro_set_controller_port_device");SYM(load_game,"retro_load_game");SYM(unload,"retro_unload_game");SYM(run,"retro_run");SYM(size,"retro_serialize_size");SYM(serialize,"retro_serialize");SYM(unserialize,"retro_unserialize");
 *(void **)(&c.memory_data)=dlsym(c.lib,"retro_get_memory_data");
 *(void **)(&c.memory_size)=dlsym(c.lib,"retro_get_memory_size");
 *(void **)(&c.screen_indices)=dlsym(c.lib,"retro_tt2_screen_indices");
 if(c.api()!=1){tt2_close();return fail("Unsupported libretro API");}
 c.rom=malloc(size);c.directory=copy_string(directory);c.library=copy_string(library);
 if(!c.rom||!c.directory||!c.library){tt2_close();return fail("Out of memory");}
 memcpy(c.rom,rom,size);
 c.setenv(env);c.setvideo(video);c.setaudio(audio);c.setbatch(batch);c.setpoll(poll);c.setinput(input);
 c.init();c.initialized=true;
 system_info si={0};c.sys(&si);
 if(si.fullpath){
  size_t n=strlen(directory)+32;c.romdir=calloc(n,1);c.rompath=calloc(n+16,1);
  if(!c.romdir||!c.rompath){tt2_close();return fail("Out of memory");}
  snprintf(c.romdir,n,"%s/tt2-rom-XXXXXX",directory);c.rompath[0]=0;
  if(!mkdtemp(c.romdir)){tt2_close();return fail("Cannot create private ROM directory");}
  snprintf(c.rompath,n+16,"%s/game.nes",c.romdir);
  FILE *f=fopen(c.rompath,"wb");if(!f){tt2_close();return fail("Cannot open private ROM");}
  size_t written=fwrite(c.rom,1,size,f);int closed=fclose(f);
  if(written!=size||closed){tt2_close();return fail("Cannot write private ROM");}
 }
 game_info gi={c.rompath?c.rompath:"game.nes",si.fullpath?NULL:c.rom,si.fullpath?0:size,NULL};
 if(!c.load_game(&gi)){tt2_close();return fail("Core rejected ROM");}
 c.loaded=true;c.device(0,1);
 av_info av={0};c.av(&av);
 if(!isfinite(av.timing.fps)||av.timing.fps<10||av.timing.fps>200||!isfinite(av.timing.sample_rate)||av.timing.sample_rate<8000||av.timing.sample_rate>192000||av.geo.mw>512||av.geo.mh>512){tt2_close();return fail("Unsupported AV format");}
 c.fps=av.timing.fps;c.rate=av.timing.sample_rate;error[0]=0;return 0;
}
int tt2_step(unsigned mask,tt2_frame *out){
 if(!c.loaded||!out||mask>255||c.shutdown)return fail("Invalid step");
 if((mask&48)==48)mask&=~48u;
 if((mask&192)==192)mask&=~192u;
 c.capture_ready=false;c.mask=mask;c.audio_count=0;c.badframe=false;c.run();
 if(c.badframe||!c.w||!c.h||c.shutdown)return fail("Invalid core frame or shutdown");
 c.frame_count++;c.capture_ready=true;
 *out=(tt2_frame){c.pixels,c.w,c.h,c.pcm,c.audio_count};return 0;
}
double tt2_fps(void){return c.fps;}
double tt2_sample_rate(void){return c.rate;}
size_t tt2_state_size(void){if(!c.loaded)return 0;size_t n=c.size();return n<=8*1024*1024?n:0;}
int tt2_save(void *out,size_t size){if(!out||!size||size!=tt2_state_size()||!c.serialize(out,size))return fail("Save failed");return 0;}
int tt2_load(const void *data,size_t size){if(!data||!size||size!=tt2_state_size()||!c.unserialize(data,size))return fail("Load failed");c.w=c.h=0;c.audio_count=0;c.mask=0;c.capture_ready=false;return 0;}

/* RETRO_MEMORY_SAVE_RAM = 0, not CPU RAM or video RAM. */
size_t tt2_sram_size(void){
 if(!c.loaded||!c.memory_size||!c.memory_data)return 0;
 size_t n=c.memory_size(0);
 return n<=8*1024*1024&&n&&c.memory_data(0)?n:0;
}
int tt2_sram_read(void *out,size_t n){
 if(!out||!n||n!=tt2_sram_size())return fail("Invalid battery RAM read");
 memcpy(out,c.memory_data(0),n);return 0;
}
int tt2_sram_write(const void *data,size_t n){
 if(!data||!n||n!=tt2_sram_size())return fail("Invalid battery RAM write");
 memcpy(c.memory_data(0),data,n);return 0;
}

/* Optional HD export. Never synthesize a snapshot. */
int tt2_hd_available(void){return c.loaded&&c.screen_indices!=NULL;}
size_t tt2_hd_snapshot(uint8_t *out,size_t cap){
 if(!tt2_hd_available()||!c.capture_ready||!out||cap<TT2_PACKET_SIZE)return 0;
 size_t n=tt2_state_size();if(!n)return 0;
 if(n>c.state_cap){uint8_t *p=realloc(c.state_buf,n);if(!p)return 0;c.state_buf=p;c.state_cap=n;}
 uint8_t raw[65536];
 if(c.screen_indices(raw,sizeof(raw))!=sizeof(raw)||!c.serialize(c.state_buf,n))return 0;
 return tt2_capture_from_fcs(out,cap,c.state_buf,n,raw,c.frame_count);
}
