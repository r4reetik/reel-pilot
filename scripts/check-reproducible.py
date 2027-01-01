#!/usr/bin/env python3
"""Is a signed APK, without its signature, identical to an unsigned build of the same source?

F-Droid only ships the APK signed by the developer if its own build matches it exactly
(docs/F-DROID.md). The release workflow runs this check before it publishes anything.

Usage: scripts/check-reproducible.py SIGNED.apk UNSIGNED.apk

Exits 0 if they match, 1 if they don't (listing the files that differ), 2 on bad input.
Needs only Python 3. Knows APK Signature Scheme v2 and later, which is all a minSdk 33 app uses.
"""
import struct
import sys
import zipfile

MAGIC = b"APK Sig Block 42"


def fail(message):
    print(f"error: {message}", file=sys.stderr)
    sys.exit(2)


def split(path):
    """(entries, signing block, central directory, end record with its offset field zeroed)."""
    with open(path, "rb") as f:
        data = f.read()
    end = data.rfind(b"PK\x05\x06")
    if end < 0:
        fail(f"{path} is not a zip file")
    directory = struct.unpack_from("<I", data, end + 16)[0]
    entries_end, block = directory, b""
    if data[directory - 16 : directory] == MAGIC:
        size = struct.unpack_from("<Q", data, directory - 24)[0]
        entries_end = directory - size - 8
        block = data[entries_end:directory]
    record = data[end : end + 16] + b"\0\0\0\0" + data[end + 20 :]
    return data[:entries_end], block, data[directory:end], record


def main():
    if len(sys.argv) != 3:
        fail("usage: check-reproducible.py SIGNED.apk UNSIGNED.apk")
    signed, unsigned = sys.argv[1:]
    s_entries, s_block, s_directory, s_record = split(signed)
    u_entries, u_block, u_directory, u_record = split(unsigned)
    if not s_block:
        fail(f"{signed} has no v2+ signature")
    if u_block:
        fail(f"{unsigned} is signed")
    # Signing may pad the gap before its block with zeros; nothing else may differ.
    padding = s_entries[len(u_entries) :]
    same = s_entries.startswith(u_entries) and not padding.strip(b"\0")
    if same and s_directory == u_directory and s_record == u_record:
        print(f"Reproducible: without its signature, {signed} is identical to {unsigned}.")
        return 0

    print(f"NOT reproducible: {signed} and {unsigned} differ.")
    with zipfile.ZipFile(signed) as a, zipfile.ZipFile(unsigned) as b:
        first = {i.filename: i for i in a.infolist()}
        second = {i.filename: i for i in b.infolist()}
        for name in sorted(first.keys() | second.keys()):
            if name not in second:
                print(f"  only in the signed APK:   {name}")
            elif name not in first:
                print(f"  only in the unsigned APK: {name}")
            elif first[name].CRC != second[name].CRC:
                print(f"  different contents:       {name}")
        if list(first) != list(second):
            print("  the files are in a different order")
    return 1


if __name__ == "__main__":
    sys.exit(main())
