# V0.1.4 — gameplay-first Android build

This repository contains the original-picture Android frontend. It is not a finished remake or a verified playable APK. HD assets remain in the separate engineering checkpoint and are not a dependency.

## Cloud build
The Build TT2 gameplay Android workflow runs on main pushes that change build or source files, and can also be dispatched manually. It installs JDK 17, Gradle 8.9, Android SDK 35, NDK 28.0.13004108 and CMake 3.22.1, compiles upstream FCEUmm for arm64-v8a, builds a debug APK, checks its signature, native ELF segments and ZIP alignment. It publishes the APK, SHA-256, exact upstream commit and corresponding FCEUmm source archive if all checks pass.

No ROM is required for this build and no ROM is included. For runtime verification import a lawfully obtained matching ROM locally. The frontend verifies its identity by length and SHA-256. Debug signing keys can differ between builds: updates are not guaranteed to install over earlier builds until stable signing is configured.

## Local build
- Install the same SDK, NDK, JDK and Gradle versions. Set ANDROID_HOME.
- Run bash build_core_from_source.sh with a trusted upstream commit/ref (default master). Use the recorded full SHA for repeat builds. Alternatively use prepare_core.py --archive with a trusted Android arm64 FCEUmm core.
- Run python3 build_game.py. The app build rejects missing/non-AArch64 cores.
- Install app/build/outputs/apk/debug/app-debug.apk and import the exact compatible ROM.
- The runtime supports landscape, API 26+, directional controls, A/B/select/start, 10 immediate-save slots, original battery RAM and stereo audio.

## Verification status
Previous desktop C/JNI, mock-core save/restore, PCM queue and Java syntax checks passed in the development checkpoint. Those are not real Android or Mapper 198 boot tests. The cloud build, actual device installation, real core ROM boot, audio, full-speed execution and full playthrough must be verified separately. Do not substitute mock libraries for a production core.

## Acceptance
First: install and boot, verify controls, battle/total attack, sound, saves and relaunch. Then complete the original game's story. Add HD visuals only after core gameplay works.

Upstream FCEUmm: https://github.com/libretro/libretro-fceumm . Retain applicable upstream license and corresponding source with any distributed binaries. No ROM, game saves or signing keys are published.
