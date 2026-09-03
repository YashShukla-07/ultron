#!/usr/bin/env python3
"""Vaani ear daemon - local STT / optional wake-kws / VAD / turn sidecar for Vyom.

Persistent process. JSON-lines on stdin:

    {"op":"stt","wav":"/tmp/x.wav","mode":"wake"|"cmd"|"stream"}
    {"op":"wake","wav":"/tmp/x.wav"}
    {"op":"turn","text":"...","silence_ms":380}
    {"op":"pcm","b64":"..."}   # 16 kHz s16le; rolling in-memory stream STT
    {"op":"pcm","reset":true}

Replies:

    READY faster-whisper,moonshine,...
    OK transcribed text
    OK transcribed text |c=0.81
    ERR reason

Every engine is optional. Java keeps EarVad + WakeSpot + SmartTurn as the floor.
"""
from __future__ import annotations

import base64
import json
import math
import os
import struct
import sys
import time
import tempfile
import wave

ENGINES: list[str] = []
_fw_wake = None
_fw_cmd = None
_moon = None
_wake_sess = None
_silero = None
_pcm = bytearray()
_pcm_at = 0.0            # monotonic time of last pcm ingest (silero needs FRESH audio)
MAX_PCM = 16000 * 2 * 8
FILLER = {
    "and", "or", "but", "the", "a", "an", "um", "uh", "er", "ah",
    "like", "so", "to", "of", "if", "when", "because", "with", "for",
    "from", "into", "about",
}
COMMAND = {
    "open", "close", "play", "stop", "search", "find", "show", "run",
    "write", "read", "list", "go", "set", "make", "create", "delete",
}


def _load() -> None:
    global _fw_wake, _fw_cmd, _moon, _wake_sess, _silero
    try:
        from faster_whisper import WhisperModel
        compute = os.environ.get("VYOM_EAR_COMPUTE", "int8")
        wake_name = os.environ.get("VYOM_EAR_WAKE_MODEL", "tiny.en")
        cmd_name = os.environ.get("VYOM_EAR_MODEL", "base.en")
        _fw_wake = WhisperModel(wake_name, device="cpu", compute_type=compute)
        if cmd_name == wake_name:
            _fw_cmd = _fw_wake
        else:
            _fw_cmd = WhisperModel(cmd_name, device="cpu", compute_type=compute)
        ENGINES.append("faster-whisper")
    except Exception:
        _fw_wake = _fw_cmd = None

    try:
        import moonshine  # usefulsensors/moonshine
        _moon = moonshine
        ENGINES.append("moonshine")
    except Exception:
        try:
            import moonshine_asr as moonshine
            _moon = moonshine
            ENGINES.append("moonshine")
        except Exception:
            _moon = None

    wake_path = os.environ.get("VYOM_WAKE_ONNX") or os.path.expanduser("~/vyom-ear/hey_vyom.onnx")
    try:
        if os.path.isfile(wake_path):
            import onnxruntime as ort
            _wake_sess = ort.InferenceSession(wake_path, providers=["CPUExecutionProvider"])
            ENGINES.append("wake-onnx")
    except Exception:
        _wake_sess = None

    try:
        from silero_vad import load_silero_vad
        _silero = load_silero_vad()
        ENGINES.append("silero-vad")
    except Exception:
        _silero = None

    # "smart-turn" here = rule grammar refined by silero's acoustic endpoint (see turn()).
    # A prosodic ONNX would need the utterance audio, which the turn RPC does not carry,
    # so there is no ONNX turn model loaded; wire one through _recent_audio() if added.
    ENGINES.append("smart-turn")


def _pcm16(wav: str):
    with wave.open(wav, "rb") as w:
        n, sw, rate, frames, _, _ = w.getparams()
        raw = w.readframes(frames)
    if sw != 2:
        return None, rate
    samples = struct.unpack("<" + "h" * (len(raw) // 2), raw)
    if n > 1:
        samples = samples[0::n]
    return samples, rate


def _conf(logprob: float) -> float:
    return max(0.0, min(1.0, 1.0 / (1.0 + math.exp(-5.0 * (logprob + 0.35)))))


def _fw(model, wav: str):
    segments, _ = model.transcribe(wav, language="en", vad_filter=True, beam_size=1)
    texts, cs = [], []
    for s in segments:
        t = (s.text or "").strip()
        if t:
            texts.append(t)
            lp = getattr(s, "avg_logprob", None)
            cs.append(_conf(lp) if lp is not None else 0.55)
    if not texts:
        return "", -1.0
    return " ".join(texts), sum(cs) / len(cs)


def _ok(text: str, conf: float = -1.0) -> str:
    t = (text or "").replace("\n", " ").strip()
    if conf >= 0:
        return "OK " + t + " |c=" + ("%.3f" % conf)
    return "OK " + t


def _moonshine(wav: str) -> str:
    out = _moon.transcribe(wav, model="moonshine/tiny")
    if isinstance(out, (list, tuple)):
        return " ".join(str(x) for x in out).strip()
    return str(out).strip()


def stt(wav: str, mode: str):
    mode = (mode or "cmd").lower()
    if mode in ("wake", "stream"):
        if _moon is not None:
            try:
                return _moonshine(wav), -1.0
            except Exception:
                pass
        if _fw_wake is not None:
            return _fw(_fw_wake, wav)
        return "", -1.0
    if _fw_cmd is not None:
        try:
            return _fw(_fw_cmd, wav)
        except Exception:
            pass
    if _moon is not None:
        return _moonshine(wav), -1.0
    if _fw_wake is not None:
        return _fw(_fw_wake, wav)
    return "", -1.0


def wake_kws(wav: str) -> str:
    """Optional trained wake ONNX. Returns 1/0. Empty means 'use Java WakeSpot'."""
    if _wake_sess is None:
        return ""
    try:
        import numpy as np
        samples, rate = _pcm16(wav)
        if samples is None:
            return "0"
        x = np.array(samples, dtype=np.float32) / 32768.0
        inp = _wake_sess.get_inputs()[0]
        shape = [d if isinstance(d, int) and d > 0 else (1 if i == 0 else x.shape[0])
                 for i, d in enumerate(inp.shape)]
        arr = x.reshape(shape) if int(np.prod(shape)) == x.size else x.reshape(1, -1)
        out = _wake_sess.run(None, {inp.name: arr})[0]
        score = float(np.max(out))
        return "1" if score >= 0.5 else "0"
    except Exception:
        return ""


def _turn_rules(text: str, silence_ms: int) -> str:
    """Grammar-only end-of-turn. Mirrors Java SmartTurn so behaviour is identical
    when no acoustic evidence is available."""
    s = (text or "").strip().lower()
    if silence_ms >= 900:
        return "END"
    if not s:
        return "END" if silence_ms >= 420 else "WAIT"
    if s.endswith((".", "!", "?")):
        return "END"
    if s.endswith((",", ";", "-", "...", "\u2026")):
        return "WAIT"
    w = s.split()
    tail = "".join(ch for ch in w[-1] if ch.isalpha() or ch == "'")
    if tail in FILLER:
        return "WAIT"
    if any("".join(ch for ch in tok if ch.isalpha()) in COMMAND for tok in w) and silence_ms >= 240:
        return "END"
    if s.startswith("i want to") and len(w) < 5:
        return "WAIT"
    if s.startswith("can you") and len(w) < 4:
        return "WAIT"
    return "END" if silence_ms >= 620 else "WAIT"


def _recent_audio(max_s: float = 8.0):
    """The buffered utterance as a float32 tensor, or None if we have no FRESH pcm.

    turn() is also reached on the wav path where _pcm is stale; using stale audio
    would make silero judge the WRONG utterance, so require a recent ingest."""
    if _silero is None or not _pcm:
        return None
    if time.monotonic() - _pcm_at > 1.5:
        return None
    try:
        import numpy as np
        import torch
        n = int(max_s * 16000) * 2
        raw = bytes(_pcm[-n:]) if len(_pcm) > n else bytes(_pcm)
        x = np.frombuffer(raw, dtype="<i2").astype(np.float32) / 32768.0
        if x.size < 512:
            return None
        return torch.from_numpy(np.ascontiguousarray(x))
    except Exception:
        return None


def _silence_tail_ms(audio) -> int:
    """Milliseconds of non-speech after the LAST speech silero detected in the
    buffered utterance. -1 = silero could not measure (caller keeps rules only)."""
    try:
        from silero_vad import get_speech_timestamps
        _silero.reset_states()
        segs = get_speech_timestamps(audio, _silero, sampling_rate=16000)
        total_ms = int(audio.shape[-1] * 1000 / 16000)
        if not segs:
            return -1
        last_end_ms = int(segs[-1]["end"] * 1000 / 16000)
        return max(0, total_ms - last_end_ms)
    except Exception:
        return -1


def turn(text: str, silence_ms: int) -> str:
    """End-of-turn. Grammar rules refined by silero's ACOUSTIC endpoint when we have
    fresh audio: a real pause after the last detected word ends the turn even if the
    words look unfinished, and speech still running at the tail holds it open.

    (The smart_turn.onnx hook was removed: it can only judge from audio, which the
    turn RPC never received, so it was running inference on all-zeros. Drop a properly
    wired prosodic model here later; silero + rules is the floor until then.)"""
    audio = _recent_audio()
    if audio is not None:
        gap = _silence_tail_ms(audio)
        if gap >= 0:
            # a clear pause after real speech -> end (this is what rules miss)
            if gap >= 700:
                return "END"
            # still talking at the very end -> never cut a word in half
            if gap < 160 and silence_ms < 900:
                return "WAIT"
            # otherwise let grammar decide, but feed it the measured acoustic pause
            return _turn_rules(text, max(silence_ms, gap))
    return _turn_rules(text, silence_ms)


def pcm_ingest(b64: str):
    global _pcm, _pcm_at
    try:
        chunk = base64.b64decode(b64, validate=False)
    except Exception:
        return "", -1.0
    _pcm.extend(chunk)
    _pcm_at = time.monotonic()
    if len(_pcm) > MAX_PCM:
        _pcm[:] = _pcm[-MAX_PCM:]
    if len(_pcm) < int(16000 * 2 * 0.22):
        return "", -1.0
    fd, path = tempfile.mkstemp(suffix=".wav")
    os.close(fd)
    try:
        with wave.open(path, "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(16000)
            w.writeframes(bytes(_pcm))
        return stt(path, "stream")
    finally:
        try:
            os.remove(path)
        except Exception:
            pass


def pcm_reset() -> None:
    global _pcm, _pcm_at
    _pcm = bytearray()
    _pcm_at = 0.0
    if _silero is not None:
        try:
            _silero.reset_states()
        except Exception:
            pass


def main() -> None:
    _load()
    print("READY " + (",".join(ENGINES) if ENGINES else "none"), flush=True)
    if not ENGINES:
        return
    for raw in sys.stdin:
        line = raw.strip()
        if not line:
            continue
        try:
            req = json.loads(line)
            op = req.get("op", "stt")
            if op == "stt":
                text, conf = stt(req.get("wav", ""), req.get("mode", "cmd"))
                print(_ok(text, conf), flush=True)
            elif op == "wake":
                print("OK " + (wake_kws(req.get("wav", "")) or ""), flush=True)
            elif op == "turn":
                print("OK " + (turn(req.get("text", ""), int(req.get("silence_ms") or 0)) or ""), flush=True)
            elif op == "pcm":
                if req.get("reset"):
                    pcm_reset()
                    print("OK", flush=True)
                else:
                    text, conf = pcm_ingest(req.get("b64", ""))
                    print(_ok(text, conf), flush=True)
            else:
                print("ERR unknown op", flush=True)
        except Exception as e:
            print("ERR " + str(e).replace("\n", " "), flush=True)


if __name__ == "__main__":
    main()
