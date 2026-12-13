#!/usr/bin/env python3
import pathlib,sys
p=pathlib.Path(sys.argv[1])/"src/drivers/libretro/libretro.c"
s=p.read_text(); marker='/* TT2_HD_FRAME_EXPORT_V1 */'
if marker not in s:
    if 'extern uint8_t *XBuf;' not in s or 'void retro_run(void)' not in s:
        raise SystemExit('Unsupported FCEUmm source layout')
    s+='\n'+marker+'''\nsize_t retro_tt2_screen_indices(uint8_t *out, size_t capacity)
{
   if (!out || capacity < 65536 || !XBuf || !GameInfo) return 0;
   memcpy(out, XBuf, 256 * 240);
   memset(out + 256 * 240, 0, 256 * 16);
   return 65536;
}
'''
    p.write_text(s)
