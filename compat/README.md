# Desktop compatibility investigation

This branch is separate from the Android-native preview. Its target is running a legitimately obtained, unmodified vendor desktop executable locally on ARM64 Android. No replica GUI, vendor assets, installer, authentication credentials, or extracted proprietary code are included. No application compatibility claim or APK release is made by this branch.

## Initial milestones

1. Inspect the exact original executable and bundled native helpers. Record architecture, minimum OS, loader commands, library imports and SHA-256 hashes. Do not modify the vendor files. Inspect before selecting a runtime.
2. Run a small non-vendor GUI test under the proposed runtime, then verify original desktop boot without network credentials. A Windows test can evaluate Wine with an appropriate CPU translation layer. A macOS test must evaluate a Darwin/Mach-O compatibility layer such as Darling; ARM64 instructions alone cannot satisfy macOS system calls, frameworks, Mach IPC, graphics or compositor behavior. Existing Linux support does not imply stock Android support. Apple's OS-level glass rendering is specifically unverified.
3. Only advance to real app launch when the runtime works on stock Android without root or disabling device protections. Keep vendor authorization intact; scope project access to user-selected files. Test official browser sign-in, window sizing, keyboard, pointer/touch, terminal, subprocesses, local project changes and memory pressure against the actual app. Never report a functional port on the basis of screenshots, a boot splash or the CLI engine alone.

## Read-only executable inventory

Requires Python 3.10+ and LLVM tools (the Android NDK contains `llvm-objdump` and `llvm-readobj`). First obtain the original desktop application from an authorized source and prepare the app bundle on its normal OS. Supply its executable or extracted application directory; do not commit the installer or inventory containing private project data.

```sh
python3 compat/binary_inventory.py /path/to/vendor.app --llvm-bin /path/to/llvm/bin > inventory.json
LLVM_BIN=/path/to/llvm/bin python3 -m unittest discover -s compat/tests -v
```

The inventory prints hashes, architectures, Mach-O load commands and dependencies, or PE imports / ELF needed libraries. It does not verify vendor signatures or execute software. Tests construct original tiny ARM64 Mach-O and x64 PE fixtures with LLVM, and check that scanning does not alter the binary. No source from the vendor application is read or rewritten.

## Android host capability probe

Build with the matching Android NDK compiler (no root or additional system permissions). This is a read-only diagnostic binary, not a runtime. On the host the output reports host capabilities only. Target builds must be tested on Android hardware.

```sh
cc -Wall -Wextra -Werror compat/host_probe.c -o host-probe
./host-probe
/path/to/ndk/bin/aarch64-linux-android29-clang -Wall -Wextra -Werror compat/host_probe.c -o host-probe-arm64
```

Device accessibility is only a preliminary observation and does not prove the corresponding kernel/GPU features are usable. Do not change system permissions to make a probe pass.

## Current blockers

* The specific original desktop installer has not been supplied to this compatibility lab. The existing v0.3.0 APK is an independent Android UI and is not the target executable.
* This Linux build host is x86-64, has no Android-connected device or exposed KVM/FUSE/GPU; ARM64 Android diagnostics can be compiled, but not verified on physical hardware here.
* [Darling](https://github.com/darlinghq/darling) and [Winlator](https://github.com/brunodev85/winlator) are compatibility-runtime research candidates, not confirmed dependencies. No third-party runtime has been integrated. Actual runtime redistribution requires reviewing its license and credits.

The existing release and main branch are retained unchanged while evaluating this approach.
