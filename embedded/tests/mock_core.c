#include <stdint.h>
#include <stdbool.h>
#include <stddef.h>
#include <string.h>
typedef struct {const char *path;const void *data;size_t size;const char *meta;} game_info;
typedef struct {const char *name,*version,*extensions;bool fullpath,block_extract;} system_info;
typedef struct {unsigned bw,bh,mw,mh;float aspect;} geometry;
typedef struct {geometry geo;struct {double fps,sample_rate;} timing;} av_info;
typedef struct {const char *key,*value;} variable;
static bool (*env)(unsigned,void*);
static void (*video)(const void*,unsigned,unsigned,size_t);
static void (*audio)(int16_t,int16_t);
static size_t (*batch)(const int16_t*,size_t);
static void (*poll)(void);
static int16_t (*input)(unsigned,unsigned,unsigned,unsigned);
static uint32_t frame;static unsigned format;static uint8_t sram[8192];
unsigned retro_api_version(void){return 1;}
void retro_init(void){frame=0;memset(sram,0,sizeof(sram));variable v[]={{"test","Mode; first|second"},{NULL,NULL}};env(16,v);}
void retro_deinit(void){}
void retro_get_system_info(system_info *s){*s=(system_info){"mock","1","nes",false,false};}
void retro_get_system_av_info(av_info *s){*s=(av_info){{2,2,2,2,1},{60.1,48000}};}
void retro_set_environment(bool(*f)(unsigned,void*)){env=f;}
void retro_set_video_refresh(void(*f)(const void*,unsigned,unsigned,size_t)){video=f;}
void retro_set_audio_sample(void(*f)(int16_t,int16_t)){audio=f;}
void retro_set_audio_sample_batch(size_t(*f)(const int16_t*,size_t)){batch=f;}
void retro_set_input_poll(void(*f)(void)){poll=f;}
void retro_set_input_state(int16_t(*f)(unsigned,unsigned,unsigned,unsigned)){input=f;}
void retro_set_controller_port_device(unsigned p,unsigned d){(void)p;(void)d;}
bool retro_load_game(const game_info *g){if(g->size<16||memcmp(g->data,"NES\x1a",4))return false;format=((const unsigned char*)g->data)[15]%3;variable v={"test",NULL};return env(10,&format)&&env(15,&v)&&!strcmp(v.value,"first");}
void retro_unload_game(void){}
void retro_run(void){
 frame++;sram[0]++;poll();unsigned m=(uint16_t)input(0,1,0,256);
 if(format==1){uint32_t p[6]={0x00123456,0x00abcdef,0,0x000000ff,0x00ff0000,0};video(p,2,2,12);}
 else {uint16_t p[6]={format==2?0xf800:0x7c00,format==2?0x07e0:0x03e0,0,0x001f,0,0};video(p,2,2,6);}
 audio((int16_t)frame,(int16_t)m);int16_t a[]={1,2,3,4};batch(a,2);
}
size_t retro_serialize_size(void){return sizeof(frame);}
bool retro_serialize(void *p,size_t n){if(n!=4)return false;memcpy(p,&frame,4);return true;}
bool retro_unserialize(const void *p,size_t n){if(n!=4)return false;memcpy(&frame,p,4);return true;}

void *retro_get_memory_data(unsigned id){return id==0?sram:NULL;}
size_t retro_get_memory_size(unsigned id){return id==0?sizeof(sram):0;}
