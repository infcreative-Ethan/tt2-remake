#!/usr/bin/env python3
"""Install a real Android arm64 libretro FCEUmm core; never build the mock."""
import argparse, hashlib, io, json, os, pathlib, shutil, struct, subprocess, tempfile, urllib.request, zipfile

ROOT = pathlib.Path(__file__).resolve().parent
TARGET = ROOT / "app/src/main/jniLibs/arm64-v8a/libfceumm.so"
URL = "https://buildbot.libretro.com/nightly/android/latest/arm64-v8a/fceumm_libretro_android.so.zip"
MAX = 32 * 1024 * 1024
SYMBOLS = """retro_api_version retro_init retro_deinit retro_get_system_info retro_get_system_av_info
retro_set_environment retro_set_video_refresh retro_set_audio_sample retro_set_audio_sample_batch
retro_set_input_poll retro_set_input_state retro_set_controller_port_device retro_load_game
retro_unload_game retro_run retro_serialize_size retro_serialize retro_unserialize
retro_get_memory_data retro_get_memory_size retro_tt2_screen_indices""".split()

def unpack(blob):
    if blob.startswith(b"PK"):
        with zipfile.ZipFile(io.BytesIO(blob)) as z:
            names = [i for i in z.infolist() if not i.is_dir() and
                     pathlib.PurePosixPath(i.filename).name in
                     ("fceumm_libretro_android.so", "libfceumm.so")]
            if len(names) != 1 or not 64 <= names[0].file_size <= MAX:
                raise ValueError("Archive must contain exactly one bounded FCEUmm shared library")
            return z.read(names[0])
    return blob

def validate_elf(blob, reader=None):
    if not 64 <= len(blob) <= MAX or blob[:6] != b"\x7fELF\x02\x01":
        raise ValueError("Expected 64-bit little-endian ELF")
    if struct.unpack_from("<HH", blob, 16) != (3, 183):
        raise ValueError("Expected AArch64 shared library")
    reader = reader or shutil.which("llvm-readelf") or shutil.which("readelf")
    if not reader:
        raise ValueError("Install readelf/llvm-readelf or supply --readelf from Android NDK")
    with tempfile.TemporaryDirectory() as d:
        p = pathlib.Path(d) / "core.so"; p.write_bytes(blob)
        r = subprocess.run([reader, "--dyn-syms", "--wide", str(p)], check=True, capture_output=True, text=True)
        actual = set()
        for line in r.stdout.splitlines():
            a = line.split()
            if len(a) >= 8 and a[0].endswith(":") and a[4] in ("GLOBAL", "WEAK") and a[6] != "UND":
                actual.add(a[7].split("@")[0])
        missing = sorted(set(SYMBOLS) - actual)
        if missing:
            raise ValueError("Missing required exports: " + ", ".join(missing))
    return hashlib.sha256(blob).hexdigest()

def main():
    p = argparse.ArgumentParser(description=__doc__)
    group = p.add_mutually_exclusive_group(required=True)
    group.add_argument("--archive", type=pathlib.Path, help="Official downloaded ZIP or local built Android .so")
    group.add_argument("--download", action="store_true", help="Fetch official Libretro nightly (internet required)")
    p.add_argument("--sha256", help="Expected extracted .so SHA-256 from a trusted source")
    p.add_argument("--readelf", help="Path to readelf or llvm-readelf")
    args = p.parse_args()
    if args.archive:
        if args.archive.stat().st_size > MAX:
            raise ValueError("Input too large")
        blob = args.archive.read_bytes(); source = args.archive.name
    else:
        with urllib.request.urlopen(URL, timeout=30) as r:
            blob = r.read(MAX + 1)
        source = URL
    if len(blob) > MAX:
        raise ValueError("Input too large")
    elf = unpack(blob); digest = validate_elf(elf, args.readelf)
    if args.sha256 and digest.lower() != args.sha256.lower():
        raise ValueError("Core SHA-256 mismatch")
    TARGET.parent.mkdir(parents=True, exist_ok=True)
    fd, name = tempfile.mkstemp(dir=TARGET.parent, suffix=".tmp")
    try:
        with os.fdopen(fd,"wb") as f: f.write(elf)
        os.replace(name,TARGET)
    finally:
        if os.path.exists(name): os.unlink(name)
    provenance = {"source":source,"archive_sha256":hashlib.sha256(blob).hexdigest(),
                  "core_sha256":digest,"bytes":len(elf),
                  "verification":"ELF architecture and required exports only; runtime not verified"}
    (ROOT/"core_provenance.json").write_text(json.dumps(provenance,indent=2)+"\n")
    print(json.dumps(provenance,indent=2))
    print("Core staged; real Mapper 198 boot and Android test are still required.")

if __name__ == "__main__":
    try: main()
    except Exception as e: raise SystemExit("Core preparation failed: "+str(e))
