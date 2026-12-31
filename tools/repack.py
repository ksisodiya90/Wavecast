"""Recompress an APK's DEFLATE streams without changing its payload.

Install zopfli==0.4.3. Use zipalign and apksigner after repacking.
Only standard, non-Zip64 Android packaging output is supported.
"""
import argparse
import concurrent.futures
import hashlib
import os
from pathlib import Path
import struct
import zipfile
import zlib

import zopfli.zlib


def pack(job):
    src, name, iterations, cache = job
    with zipfile.ZipFile(src) as apk:
        info = apk.getinfo(name)
        payload = apk.read(name)
        apk.fp.seek(info.header_offset + 26)
        n, m = struct.unpack("<HH", apk.fp.read(4))
        apk.fp.seek(n + m, 1)
        original = apk.fp.read(info.compress_size)
    if info.compress_type == zipfile.ZIP_STORED:
        return original
    if info.compress_type != zipfile.ZIP_DEFLATED:
        raise ValueError(name)
    # Keep precompressed archives intact, including the offline model.
    if len(payload) < 1024 or name.endswith(".zip"):
        return original
    path = cache / (hashlib.sha256(payload).hexdigest() + "-" + str(iterations))
    if path.exists():
        compressed = path.read_bytes()
    else:
        compressed = zopfli.zlib.compress(payload, numiterations=iterations)[2:-4]
        if zlib.decompress(compressed, -15) != payload:
            raise ValueError(name)
        path.write_bytes(compressed)
    best = min(original, compressed, key=len)
    if len(payload) > 100000:
        print(name, "saved", len(original) - len(best), "bytes", flush=True)
    return best


def verify(src, dst):
    with zipfile.ZipFile(src) as a, zipfile.ZipFile(dst) as b:
        if a.namelist() != b.namelist() or len(set(a.namelist())) != len(a.namelist()):
            raise ValueError("Unexpected file list")
        for item in a.infolist():
            if a.read(item) != b.read(item.filename):
                raise ValueError("Changed content in " + item.filename)
        print("Identical payloads in", len(a.infolist()), "entries")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--iterations", type=int, default=6)
    parser.add_argument("--jobs", type=int, default=min(6, os.cpu_count() or 1))
    parser.add_argument("--verify-only", action="store_true")
    args = parser.parse_args()
    if args.verify_only:
        return verify(args.source, args.output)
    if args.output.resolve() == args.source.resolve():
        parser.error("Choose a separate output path")
    cache = args.output.parent / "deflate-cache"
    cache.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(args.source) as apk:
        entries = apk.infolist()
    jobs = [(args.source, i.filename, args.iterations, cache)
            for i in sorted(entries, key=lambda i: -i.file_size)]
    with concurrent.futures.ProcessPoolExecutor(args.jobs) as pool:
        work = {job[1]: pool.submit(pack, job) for job in jobs}
        with args.output.open("wb") as out:
            index = []
            for entry in entries:
                data = work.pop(entry.filename).result()
                name = entry.filename.encode("utf-8")
                offset = out.tell()
                year, month, day, hour, minute, second = entry.date_time
                date = ((year - 1980) << 9) | (month << 5) | day
                time = (hour << 11) | (minute << 5) | (second // 2)
                header = struct.pack("<5H3I2H", 20, 0x800, entry.compress_type, time,
                                     date, entry.CRC, len(data), entry.file_size, len(name), 0)
                out.write(b"PK\x03\x04" + header + name)
                out.write(data)
                index.append(b"PK\x01\x02" + struct.pack("<H", 0x0314) + header +
                             struct.pack("<3H2I", 0, 0, 0, entry.external_attr, offset) + name)
            start = out.tell()
            out.writelines(index)
            out.write(struct.pack("<4s4H2IH", b"PK\x05\x06", 0, 0, len(index),
                                  len(index), out.tell() - start, start, 0))
    verify(args.source, args.output)


if __name__ == "__main__":
    main()
