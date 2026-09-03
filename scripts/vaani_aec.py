#!/usr/bin/env python3
"""Vaani AEC - WebRTC echo cancel for every mic frame (primary DSP, not optional).

Protocol after READY:
  stdin  : uint32le near_len, near, uint32le far_len, far
  stdout : uint32le out_len, out
"""
from __future__ import annotations

import os
import struct
import sys

RATE = 16000
FRAME = 320  # 10 ms at 16 kHz, 16-bit mono
ENGINE = ""
_ap = None


def _make() -> bool:
    global ENGINE, _ap
    try:
        from webrtc_audio_processing import AudioProcessor
    except Exception as e:
        print("READY none " + str(e).replace("\n", " "), flush=True)
        return False

    last = None
    for kwargs in (
        dict(aec_type=2, enable_ns=True, agc_type=1, enable_vad=False),
        dict(aec_type=1, enable_ns=True, agc_type=1),
        dict(enable_aec=True, enable_ns=True, enable_agc=True),
        dict(),
    ):
        try:
            _ap = AudioProcessor(**kwargs)
            last = None
            break
        except TypeError as e:
            last = e
            _ap = None
    if _ap is None:
        print("READY none " + str(last).replace("\n", " "), flush=True)
        return False

    for args in ((RATE, 1, RATE, 1), (RATE, 1)):
        try:
            _ap.set_stream_format(*args)
            break
        except Exception:
            continue
    try:
        if hasattr(_ap, "set_stream_delay"):
            _ap.set_stream_delay(int(os.environ.get("VYOM_AEC_DELAY_MS", "40")))
    except Exception:
        pass
    ENGINE = "webrtc-apm"
    return True


def _rev(pcm: bytes) -> None:
    fn = getattr(_ap, "process_reverse_stream", None) or getattr(_ap, "ProcessReverseStream", None)
    if fn is not None:
        fn(pcm)


def _cap(pcm: bytes) -> bytes:
    fn = getattr(_ap, "process_stream", None) or getattr(_ap, "ProcessStream", None)
    if fn is None:
        return pcm
    out = fn(pcm)
    if isinstance(out, (bytes, bytearray)):
        return bytes(out)
    return pcm


def process(near: bytes, far: bytes) -> bytes:
    n = bytearray(near)
    f = bytearray(far or b"")
    if len(f) < len(n):
        f.extend(b"\x00" * (len(n) - len(f)))
    elif len(f) > len(n):
        f = bytearray(f[-len(n) :])
    orig = len(n)
    pad = (FRAME - (orig % FRAME)) % FRAME
    if pad:
        n.extend(b"\x00" * pad)
        f.extend(b"\x00" * pad)
    out = bytearray()
    for i in range(0, len(n), FRAME):
        try:
            _rev(bytes(f[i : i + FRAME]))
            out.extend(_cap(bytes(n[i : i + FRAME])))
        except Exception:
            out.extend(n[i : i + FRAME])
    return bytes(out[:orig])


def _read_i32():
    b = sys.stdin.buffer.read(4)
    if not b or len(b) < 4:
        return None
    return struct.unpack("<I", b)[0]


def _write_i32(v: int) -> None:
    sys.stdout.buffer.write(struct.pack("<I", v))


def main() -> None:
    os.environ.setdefault("PYTHONUNBUFFERED", "1")
    if not _make():
        return
    print("READY " + ENGINE, flush=True)
    while True:
        nlen = _read_i32()
        if nlen is None:
            break
        near = sys.stdin.buffer.read(nlen) if nlen else b""
        if nlen and len(near) < nlen:
            break
        flen = _read_i32()
        if flen is None:
            break
        far = sys.stdin.buffer.read(flen) if flen else b""
        if flen and len(far) < flen:
            break
        cleaned = process(near, far)
        _write_i32(len(cleaned))
        if cleaned:
            sys.stdout.buffer.write(cleaned)
        sys.stdout.buffer.flush()


if __name__ == "__main__":
    main()
