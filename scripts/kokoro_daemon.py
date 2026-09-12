#!/usr/bin/env python3
"""Persistent Kokoro TTS. WAV per request, or streamed PCM chunks when stream=true.

Protocol (stdin JSON lines):
  {"text","voice","speed","out"}              -> writes WAV, then OK / ERR
  {..., "stream": true}                       -> PCM <sr>\\n + uint32-le length-prefixed
                                                int16 LE chunks, then length 0

Uses the model files next to this script or in ~/vyom-kokoro.
"""
import json, os, sys

import numpy as np
import soundfile as sf
from kokoro_onnx import Kokoro

here = os.path.dirname(os.path.abspath(__file__))
home = os.environ.get("VYOM_KOKORO") or os.path.join(os.path.expanduser("~"), "ALPHAP", "ultron", "runtime", "vyom-kokoro")


def find(name):
    for d in (here, home):
        p = os.path.join(d, name)
        if os.path.isfile(p):
            return p
    return os.path.join(home, name)


k = Kokoro(find("kokoro-v1.0.onnx"), find("voices-v1.0.bin"))
try:
    from kokoro_onnx.trim import trim as trim_audio
except Exception:
    trim_audio = None

sys.stdout.write("READY\n")
sys.stdout.flush()


def pcm16(samples):
    return np.clip(np.asarray(samples) * 32767.0, -32768, 32767).astype(np.int16).tobytes()


def stream(text, voice, speed):
    """Emit the PCM framing. Raises only BEFORE the header, so the caller may still
    report ERR on the text channel. Once "PCM <sr>" is out the reader is parsing
    length-prefixed binary: an ERR line there is read as a ~500 MB frame length and
    the reader blocks forever, so past that point we always close the framing."""
    hdr = False
    try:
        style = k.get_voice_style(voice)
        phonemes = k.tokenizer.phonemize(text, "en-us")
        batches = k._split_phonemes(phonemes)
        for ph in batches:
            audio_part, sr = k._create_audio(ph, style, speed)
            if trim_audio is not None:
                try:
                    audio_part, _ = trim_audio(audio_part)
                except Exception:
                    pass
            raw = pcm16(audio_part)
            if not hdr:
                sys.stdout.write("PCM %d\n" % sr)
                sys.stdout.flush()
                hdr = True
            sys.stdout.buffer.write(len(raw).to_bytes(4, "little"))
            sys.stdout.buffer.write(raw)
            sys.stdout.buffer.flush()
    except Exception:
        if not hdr:
            raise
        sys.stderr.write("kokoro: stream failed after header, truncating\n")
    if not hdr:
        sys.stdout.write("PCM 24000\n")
        sys.stdout.flush()
    sys.stdout.buffer.write((0).to_bytes(4, "little"))
    sys.stdout.buffer.flush()


for line in sys.stdin:
    line = line.strip()
    if not line:
        continue
    try:
        r = json.loads(line)
        text = r["text"]
        voice = r.get("voice", "am_michael")
        speed = float(r.get("speed", 1.0))
        if r.get("stream"):
            stream(text, voice, speed)
            continue
        samples, sr = k.create(text, voice=voice, speed=speed, lang="en-us")
        sf.write(r["out"], samples, sr, subtype="PCM_16")
        sys.stdout.write("OK\n")
        sys.stdout.flush()
    except Exception as e:
        sys.stdout.write("ERR " + str(e).replace("\n", " ") + "\n")
        sys.stdout.flush()
