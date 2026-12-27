#!/usr/bin/env python3
"""Mach-O gate for the bundled llama-server binaries.

Asserts: 64-bit Mach-O, x86_64, LC_BUILD_VERSION (or
LC_VERSION_MIN_MACOSX) minimum OS <= 10.15, and every linked
library is a macOS system library present on Catalina
(libSystem / libc++ / system frameworks). Prints one line per
fact; exits nonzero on any failure. Usage:
  check-macho.py [--max-minos 10.15] FILE...
"""
import struct
import sys

LC_REQ_DYLD = 0x80000000
LC_LOAD_DYLIB = 0x0C
LC_LOAD_WEAK_DYLIB = 0x18 | LC_REQ_DYLD
LC_REEXPORT_DYLIB = 0x1F
LC_LOAD_UPWARD_DYLIB = 0x23 | LC_REQ_DYLD
LC_VERSION_MIN_MACOSX = 0x24
LC_BUILD_VERSION = 0x32
CPU_X86_64 = 0x01000007

ALLOWED_PREFIXES = ("/usr/lib/libSystem", "/usr/lib/libc++",
                    "/usr/lib/libobjc", "/System/Library/Frameworks/")


def parse_version(v):
    return ((v >> 16) & 0xFFFF, (v >> 8) & 0xFF, v & 0xFF)


def fmt(v):
    return "%d.%d.%d" % v


def check(path, max_minos):
    with open(path, "rb") as f:
        d = f.read()
    ok = True
    if len(d) < 32 or struct.unpack("<I", d[:4])[0] != 0xFEEDFACF:
        print("%s: FAIL not a 64-bit Mach-O" % path)
        return False
    cputype, _sub, _ftype, ncmds = struct.unpack("<iiII", d[4:20])
    arch_ok = (cputype & 0xFFFFFFFF) == CPU_X86_64
    print("%s: %d bytes, arch %s" % (path, len(d),
          "x86_64" if arch_ok else "cputype=0x%x" % (cputype & 0xFFFFFFFF)))
    ok = ok and arch_ok
    minos = None
    libs = []
    off = 32
    for _ in range(ncmds):
        cmd, size = struct.unpack("<II", d[off:off + 8])
        if cmd == LC_BUILD_VERSION:
            _platform, raw_minos, raw_sdk, _n = struct.unpack(
                "<IIII", d[off + 8:off + 24])
            minos = parse_version(raw_minos)
            print("  LC_BUILD_VERSION minos %s sdk %s"
                  % (fmt(minos), fmt(parse_version(raw_sdk))))
        elif cmd == LC_VERSION_MIN_MACOSX:
            raw_minos, raw_sdk = struct.unpack("<II", d[off + 8:off + 16])
            minos = parse_version(raw_minos)
            print("  LC_VERSION_MIN_MACOSX %s sdk %s"
                  % (fmt(minos), fmt(parse_version(raw_sdk))))
        elif cmd in (LC_LOAD_DYLIB, LC_LOAD_WEAK_DYLIB,
                     LC_REEXPORT_DYLIB, LC_LOAD_UPWARD_DYLIB):
            name_off, = struct.unpack("<I", d[off + 8:off + 12])
            name = d[off + name_off:off + size].split(b"\0")[0].decode()
            libs.append(name)
        off += size
    if minos is None:
        print("  FAIL no minimum-OS load command")
        ok = False
    elif minos > max_minos:
        print("  FAIL minos %s > %s" % (fmt(minos), fmt(max_minos)))
        ok = False
    else:
        print("  minos %s <= %s OK" % (fmt(minos), fmt(max_minos)))
    for lib in libs:
        allowed = lib.startswith(ALLOWED_PREFIXES)
        print("  load %s%s" % (lib, "" if allowed else "  FAIL not a Catalina system library"))
        ok = ok and allowed
    if not libs:
        print("  FAIL no linked libraries parsed")
        ok = False
    print("%s: %s" % (path, "PASS" if ok else "FAIL"))
    return ok


def main(argv):
    max_minos = (10, 15, 0)
    files = []
    i = 1
    while i < len(argv):
        if argv[i] == "--max-minos":
            parts = [int(p) for p in argv[i + 1].split(".")]
            max_minos = tuple((parts + [0, 0, 0])[:3])
            i += 2
        else:
            files.append(argv[i])
            i += 1
    if not files:
        print(__doc__)
        return 2
    results = [check(f, max_minos) for f in files]
    return 0 if all(results) else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv))
