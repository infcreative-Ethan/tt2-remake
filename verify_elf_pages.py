#!/usr/bin/env python3
"""Check that the APK contains 16 KiB-aligned AArch64 ELF load segments."""
import struct, sys, zipfile
from pathlib import Path

def check(data):
    if len(data) < 64 or data[:6] != b"\x7fELF\x02\x01" or struct.unpack_from("<HH", data, 16) != (3,183):
        raise ValueError("expected AArch64 ELF shared object")
    phoff = struct.unpack_from("<Q",data,32)[0]
    phentsize, phnum = struct.unpack_from("<HH",data,54)
    if phentsize != 56 or phnum == 0 or phoff + phnum * phentsize > len(data):
        raise ValueError("invalid program header table")
    loads = 0
    for i in range(phnum):
        typ,flags,offset,vaddr,paddr,filesz,memsz,align = struct.unpack_from("<IIQQQQQQ",data,phoff+i*phentsize)
        if typ == 1:
            loads += 1
            if align < 16384 or align & (align - 1) or (vaddr - offset) % 16384 or filesz > memsz or offset + filesz > len(data):
                raise ValueError("PT_LOAD not compatible with 16 KiB page alignment")
    if loads == 0:
        raise ValueError("no loadable segments")
    return loads

if __name__ == "__main__":
    with zipfile.ZipFile(Path(sys.argv[1])) as z:
        for name in sorted(x for x in z.namelist() if x.startswith("lib/") and x.endswith(".so")):
            print(name, "load segments:", check(z.read(name)))
