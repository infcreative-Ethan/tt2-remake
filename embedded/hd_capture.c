#include "hd_capture.h"
#include <string.h>
static uint32_t get32(const uint8_t *p){return (uint32_t)p[0]|((uint32_t)p[1]<<8)|((uint32_t)p[2]<<16)|((uint32_t)p[3]<<24);}
static const uint8_t digest[32]={0x95,0x11,0xfe,0x8e,0xb6,0x3b,0x7e,0x95,0xae,0x7c,0xea,0x3e,0xc3,0x11,0x85,0xce,0x39,0xf8,0x3b,0xe5,0x98,0x7d,0x1e,0xeb,0x0f,0xed,0x08,0x86,0xce,0x39,0xc6,0x44};
static const struct {unsigned chunk;char tag[4];size_t size;enum tt2_field field;} required[]={
 {1,"RAM",2048,TT2_RAM},{16,"WRAM",16384,TT2_WRAM},{16,"CHRR",8192,TT2_CHRR},
 {3,"NTAR",2048,TT2_NTAR},{3,"PRAM",32,TT2_PRAM},{3,"SPRA",256,TT2_SPRA},
 {3,"PPUR",4,TT2_PPUR},{16,"REGS",8,TT2_REGS},{16,"CMD",1,TT2_CMD},{16,"A000",1,TT2_A000},
 {3,"TADD",2,TT2_TADD},{3,"XOFF",1,TT2_XOFF},{4,"JOYS",4,TT2_JOYS}
};
size_t tt2_capture_from_fcs(uint8_t *out,size_t cap,const uint8_t *fcs,size_t size,const uint8_t raw[65536],uint32_t frame){
 struct tt2_span fields[TT2_FIELD_COUNT]={{0}};
 uint8_t counter[4];
 if(!out||cap<TT2_PACKET_SIZE||!fcs||!raw||size<16||memcmp(fcs,"FCS\xff",4))return 0;
 size_t payload=get32(fcs+4);if(payload>size-16||!payload)return 0;
 size_t end=16+payload,pos=16;
 while(pos<end){
  if(end-pos<5)return 0;
  unsigned type=fcs[pos];size_t n=get32(fcs+pos+1);pos+=5;
  if(n>end-pos)return 0;
  size_t stop=pos+n;
  if(type!=1&&type!=3&&type!=4&&type!=16){pos=stop;continue;}
  while(pos<stop){
   if(stop-pos<8)return 0;
   const uint8_t *tag=fcs+pos;size_t len=get32(tag+4);pos+=8;
   if(len>stop-pos)return 0;
   for(size_t k=0;k<sizeof(required)/sizeof(required[0]);k++)if(type==required[k].chunk&&!memcmp(tag,required[k].tag,4)){
    unsigned id=required[k].field;
    if(len!=required[k].size||fields[id].data)return 0;
    fields[id]=(struct tt2_span){fcs+pos,len};
   }
   pos+=len;
  }
 }
 for(unsigned i=0;i<4;i++)counter[i]=(uint8_t)(frame>>(i*8));
 fields[TT2_SCREEN_RAW]=(struct tt2_span){raw,65536};fields[TT2_FRAM]=(struct tt2_span){counter,4};
 return tt2_pack_frame(out,cap,digest,fields);
}
