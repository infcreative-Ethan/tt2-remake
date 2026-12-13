# Embedded gameplay runtime

The Java frontend uses a single-owner-thread C/JNI bridge to an in-process libretro NES core. It emits original-picture video and stereo audio, not the previous desktop HD renderer. The exact matching ROM is imported locally. The tests/mock_core.c library is a synthetic test fixture only, never a production emulator.

Host checks: python3 embedded/tests/test_host.py; bash run_host_tests.sh /path/to/your/game.nes. The latter requires a matching user-provided ROM for identity checking, but uses a mock core. To test an actual Linux-host FCEUmm library, run bash run_real_core_smoke.sh /path/to/core.so /path/to/your/game.nes. These checks do not establish Android compatibility or full playthrough correctness.

See BUILD.md for Android build and acceptance gates. FCEUmm upstream: https://github.com/libretro/libretro-fceumm . Preserve applicable GPL notices and corresponding source when distributing a build.
