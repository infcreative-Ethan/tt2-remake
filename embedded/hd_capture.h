#ifndef TT2_HD_CAPTURE_H
#define TT2_HD_CAPTURE_H
#include "frame_packet.h"
size_t tt2_capture_from_fcs(uint8_t *out,size_t cap,const uint8_t *fcs,size_t size,
                           const uint8_t raw[65536],uint32_t frame);
#endif
