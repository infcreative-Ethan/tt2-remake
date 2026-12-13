#ifndef TT2_FRAME_PACKET_H
#define TT2_FRAME_PACKET_H
#include <stddef.h>
#include <stdint.h>
enum tt2_field { TT2_RAM, TT2_WRAM, TT2_CHRR, TT2_NTAR, TT2_PRAM, TT2_SPRA,
 TT2_PPUR, TT2_REGS, TT2_CMD, TT2_A000, TT2_TADD, TT2_XOFF, TT2_SCREEN_RAW,
 TT2_JOYS, TT2_FRAM, TT2_FIELD_COUNT };
#define TT2_HEADER_SIZE 48u
#define TT2_PAYLOAD_SIZE (2048u+16384u+8192u+2048u+32u+256u+4u+8u+1u+1u+2u+1u+65536u+4u+4u)
#define TT2_PACKET_SIZE (TT2_HEADER_SIZE+TT2_PAYLOAD_SIZE)
struct tt2_span { const uint8_t *data; size_t size; };
size_t tt2_pack_frame(uint8_t *out, size_t capacity, const uint8_t rom_sha256[32],
                      const struct tt2_span fields[TT2_FIELD_COUNT]);
#endif
