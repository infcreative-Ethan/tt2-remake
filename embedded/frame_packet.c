#include "frame_packet.h"
#include <string.h>
static const size_t lengths[TT2_FIELD_COUNT]={2048,16384,8192,2048,32,256,4,8,1,1,2,1,65536,4,4};
static const uint8_t supported_rom[32]={0x95,0x11,0xfe,0x8e,0xb6,0x3b,0x7e,0x95,0xae,0x7c,0xea,0x3e,0xc3,0x11,0x85,0xce,0x39,0xf8,0x3b,0xe5,0x98,0x7d,0x1e,0xeb,0x0f,0xed,0x08,0x86,0xce,0x39,0xc6,0x44};
static void le32(uint8_t *p,uint32_t n){for(unsigned i=0;i<4;i++)p[i]=(uint8_t)(n>>(i*8));}
static uint32_t crc32_bytes(const uint8_t *p,size_t n){
    uint32_t crc=UINT32_C(0xffffffff);
    while(n--){crc^=*p++;for(unsigned i=0;i<8;i++)crc=(crc>>1)^((crc&1)?UINT32_C(0xedb88320):0);}
    return ~crc;
}
size_t tt2_pack_frame(uint8_t *out,size_t capacity,const uint8_t rom_sha256[32],const struct tt2_span fields[TT2_FIELD_COUNT]){
    if(!out||!fields||!rom_sha256||capacity<TT2_PACKET_SIZE||memcmp(rom_sha256,supported_rom,32))return 0;
    for(unsigned i=0;i<TT2_FIELD_COUNT;i++)if(!fields[i].data||fields[i].size!=lengths[i])return 0;
    memcpy(out,"TT2F",4);out[4]=1;out[5]=out[6]=out[7]=0;le32(out+8,TT2_PAYLOAD_SIZE);memcpy(out+16,rom_sha256,32);
    size_t pos=TT2_HEADER_SIZE;
    for(unsigned i=0;i<TT2_FIELD_COUNT;i++){memcpy(out+pos,fields[i].data,lengths[i]);pos+=lengths[i];}
    le32(out+12,crc32_bytes(out+TT2_HEADER_SIZE,TT2_PAYLOAD_SIZE));return pos;
}
