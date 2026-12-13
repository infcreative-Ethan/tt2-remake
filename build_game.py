#!/usr/bin/env python3
"""Validate source and prerequisites, then build a real debug APK. Never use mock core."""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parent

def run(*args):
    subprocess.run([str(x) for x in args], cwd=ROOT, check=True)

def syntax_check():
    javac = shutil.which("javac")
    java = shutil.which("java")
    if not javac or not java:
        raise RuntimeError("Install JDK 17 and add java/javac to PATH")
    sources = sorted((ROOT / "app/src/main/java").rglob("*.java"))
    sources += sorted((ROOT / "embedded/java").rglob("*.java"))
    sources += sorted((ROOT / "embedded/tests").glob("*.java"))
    if not sources:
        raise RuntimeError("No sources found")
    with tempfile.TemporaryDirectory() as tmp:
        run(javac, "-d", tmp, ROOT / "embedded/tests/JavaSyntaxCheck.java")
        run(java, "-cp", tmp, "JavaSyntaxCheck", *sources)

def sdk_dir():
    for key in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        value = os.getenv(key)
        if value and Path(value).is_dir():
            return Path(value)
    local = ROOT / "local.properties"
    if local.is_file():
        for line in local.read_text().splitlines():
            if line.startswith("sdk.dir="):
                value = line.split("=", 1)[1].replace("\\\\", "\\").replace("\\:", ":")
                if Path(value).is_dir():
                    return Path(value)
    return None

def build(args):
    syntax_check()
    sdk = sdk_dir()
    gradle = shutil.which("gradle")
    if not sdk or not (sdk / "platforms/android-35/android.jar").is_file():
        raise RuntimeError("Android SDK platform 35 missing; set ANDROID_HOME")
    if not gradle:
        raise RuntimeError("Gradle 8.9 is required")
    if not (sdk / "ndk/28.0.13004108/source.properties").is_file():
        raise RuntimeError("Install Android NDK 28.0.13004108 using SDK Manager")
    if not any((sdk / "cmake/3.22.1/bin").glob("cmake*")):
        raise RuntimeError("Install Android SDK CMake 3.22.1 using SDK Manager")
    core = ROOT / "app/src/main/jniLibs/arm64-v8a/libfceumm.so"
    if args.core:
        run(sys.executable, "prepare_core.py", "--archive", args.core.resolve())
    elif not core.is_file():
        run(sys.executable, "prepare_core.py", "--download")
    from prepare_core import validate_elf
    validate_elf(core.read_bytes())
    apk = ROOT / "app/build/outputs/apk/debug/app-debug.apk"
    # Never report a previous stale build as a new success.
    if apk.exists():
        apk.unlink()
    run(gradle, ":app:assembleDebug")
    if not apk.is_file():
        raise RuntimeError("Gradle did not produce expected APK")
    with zipfile.ZipFile(apk) as z:
        required = {"AndroidManifest.xml", "classes.dex", "lib/arm64-v8a/libfceumm.so",
                    "lib/arm64-v8a/libtt2_embedded.so"}
        if not required.issubset(z.namelist()) or z.testzip() is not None:
            raise RuntimeError("APK missing runtime components or is corrupt")
        if z.read("lib/arm64-v8a/libfceumm.so") != core.read_bytes():
            raise RuntimeError("Packaged core differs from verified input")
    print("APK archive structure OK:", apk)
    print("Actual install, Mapper 198 boot, sound and full playthrough still require device testing.")

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--syntax-only", action="store_true")
    parser.add_argument("--core", type=Path, help="Trusted local Android ARM64 FCEUmm ZIP or SO")
    args = parser.parse_args()
    if args.syntax_only:
        syntax_check()
    else:
        build(args)

if __name__ == "__main__":
    try:
        main()
    except (RuntimeError, OSError, ValueError, subprocess.CalledProcessError) as exc:
        raise SystemExit("Build stopped: " + str(exc))
