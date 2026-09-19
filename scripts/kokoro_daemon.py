#!/usr/bin/env python3
"""Persistent Kokoro TTS. WAV per request, or streamed PCM chunks when stream=true.

"voice" takes a name ("am_echo") or a blend ("am_echo:0.6+hm_omega:0.4") - see resolve_voice.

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


_VOICE_CACHE = {}


def resolve_voice(spec):
    """Turn a voice field into something k.create/_create_audio accepts.

    A plain name ("am_echo") passes straight through. A blend spec mixes the style
    vectors of several voices - each Kokoro voice IS just an array, so a weighted
    average of two is a real third voice, at no extra cost and no extra latency.

        "am_echo+hm_omega"              -> half and half
        "am_echo:0.6+hm_omega:0.4"      -> weighted
        "af_heart:2+am_echo:1"          -> weights are normalized, so any scale works

    Blends are cached: the arrays are 510x1x256 floats and the mix is pure numpy,
    but there is no reason to redo it for every clause.
    """
    if not isinstance(spec, str) or "+" not in spec:
        return spec
    if spec in _VOICE_CACHE:
        return _VOICE_CACHE[spec]
    total, mixed = 0.0, None
    for part in spec.split("+"):
        part = part.strip()
        if not part:
            continue
        name, _, w = part.partition(":")
        try:
            weight = float(w) if w.strip() else 1.0
        except ValueError:
            weight = 1.0
        if weight <= 0:
            continue
        style = np.asarray(k.get_voice_style(name.strip()), dtype=np.float32)
        mixed = style * weight if mixed is None else mixed + style * weight
        total += weight
    if mixed is None or total <= 0:
        raise ValueError("empty voice blend: %r" % spec)
    out = (mixed / total).astype(np.float32)
    _VOICE_CACHE[spec] = out
    return out


def voice_style(spec):
    """Style array for the streaming path, whether spec is a name or a blend."""
    v = resolve_voice(spec)
    return v if not isinstance(v, str) else k.get_voice_style(v)


def pcm16(samples):
    return np.clip(np.asarray(samples) * 32767.0, -32768, 32767).astype(np.int16).tobytes()


def stream(text, voice, speed, lang):
    """Emit the PCM framing. Raises only BEFORE the header, so the caller may still
    report ERR on the text channel. Once "PCM <sr>" is out the reader is parsing
    length-prefixed binary: an ERR line there is read as a ~500 MB frame length and
    the reader blocks forever, so past that point we always close the framing."""
    hdr = False
    try:
        style = voice_style(voice)
        phonemes = k.tokenizer.phonemize(text, lang)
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


def ensure_devanagari(text, lang):
    if lang != "hi":
        return text
    import re
    if re.search(r'[\u0900-\u097F]', text):
        return text
    
    try:
        from indic_transliteration import sanscript
        from indic_transliteration.sanscript import transliterate
    except ImportError:
        return text

    hinglish_dict = {
        "main": "मैं", "hoon": "हूँ", "hun": "हूँ", "hai": "है", "hain": "हैं",
        "theek": "ठीक", "thik": "ठीक", "kaise": "कैसे", "kaisa": "कैसा",
        "ho": "हो", "tum": "तुम", "aap": "आप", "kya": "क्या", "kyun": "क्यों",
        "kyon": "क्यों", "haan": "हाँ", "nahi": "नहीं", "nahin": "नहीं",
        "bhai": "भाई", "aur": "और", "yah": "यह", "yeh": "यह", "vah": "वह",
        "woh": "वह", "mujhe": "मुझे", "tujhe": "तुझे", "mera": "मेरा",
        "mere": "मेरे", "meri": "मेरी", "tera": "तेरा", "tere": "तेरे",
        "teri": "तेरी", "ham": "हम", "hum": "हम", "hamaara": "हमारा",
        "humara": "हमारा", "karo": "करो", "kar": "कर", "raha": "रहा",
        "rahe": "रहे", "rahi": "रही", "chalo": "चलो", "kuch": "कुछ",
        "kuchh": "कुछ", "bahut": "बहुत", "bohot": "बहुत", "bhi": "भी",
        "hi": "ही", "toh": "तो", "to": "तो", "sahi": "सही", "baat": "बात",
        "aaj": "आज", "kal": "कल", "ab": "अब", "jab": "जब", "tab": "तब",
        "kab": "कब", "yahan": "यहाँ", "vahan": "वहाँ", "wahan": "वहाँ",
        "mein": "में", "men": "में", "se": "से", "ko": "को", "ka": "का",
        "ke": "के", "ki": "की", "liye": "लिए", "karna": "करना", "karti": "करती",
        "karte": "करते", "hua": "हुआ", "hui": "हुई", "hue": "हुए",
        "hoga": "होगा", "hogi": "होगी", "hoge": "होंगे", "tha": "था",
        "thi": "थी", "the": "थे", "yaar": "यार", "kaam": "काम", "naam": "नाम",
        "achha": "अच्छा", "acha": "अच्छा", "achaa": "अच्छा", "samajh": "समझ",
        "aaya": "आया", "diya": "दिया", "liya": "लिया", "koi": "कोई"
    }

    words = text.split()
    out = []
    for w in words:
        m = re.match(r'^([^a-zA-Z]*)([a-zA-Z]+)([^a-zA-Z]*)$', w)
        if m:
            pre, core, post = m.groups()
            core_low = core.lower()
            if core_low in hinglish_dict:
                out.append(pre + hinglish_dict[core_low] + post)
            else:
                mapped = transliterate(core, sanscript.OPTITRANS, sanscript.DEVANAGARI)
                out.append(pre + mapped + post)
        else:
            out.append(w)
    return " ".join(out)

for line in sys.stdin:
    line = line.strip()
    if not line:
        continue
    try:
        r = json.loads(line)
        text = r["text"]
        voice = r.get("voice", "am_echo")
        speed = float(r.get("speed", 1.0))
        lang = r.get("lang", "en-us")
        
        text = ensure_devanagari(text, lang)
        
        if r.get("stream"):
            stream(text, voice, speed, lang)
            continue
        samples, sr = k.create(text, voice=resolve_voice(voice), speed=speed, lang=lang)
        sf.write(r["out"], samples, sr, subtype="PCM_16")
        sys.stdout.write("OK\n")
        sys.stdout.flush()
    except Exception as e:
        sys.stdout.write("ERR " + str(e).replace("\n", " ") + "\n")
        sys.stdout.flush()
