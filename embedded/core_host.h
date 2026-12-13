#ifndef TT2_CORE_HOST_H
#define TT2_CORE_HOST_H
#include <stdbool.h>
#include <stdint.h>
#include <stddef.h>
/* One process-wide software libretro core; calls confined to a single owner thread. */
typedef struct {
 const uint32_t *pixels; unsigned width,height;
 const int16_t *audio; size_t audio_frames;
} tt2_frame;
int tt2_open(const char *library,const char *directory,const void *rom,size_t size);
int tt2_step(unsigned mask,tt2_frame *out);
double tt2_fps(void);
double tt2_sample_rate(void);
size_t tt2_state_size(void);
int tt2_save(void *out,size_t size);
int tt2_load(const void *data,size_t size);
size_t tt2_sram_size(void);
int tt2_sram_read(void *out,size_t size);
int tt2_sram_write(const void *data,size_t size);
int tt2_hd_available(void);
size_t tt2_hd_snapshot(uint8_t *out,size_t cap);
void tt2_close(void);
const char *tt2_error(void);
#endif
