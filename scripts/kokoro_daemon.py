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


def stream(text, voice, speed, lang):
    """Emit the PCM framing. Raises only BEFORE the header, so the caller may still
    report ERR on the text channel. Once "PCM <sr>" is out the reader is parsing
    length-prefixed binary: an ERR line there is read as a ~500 MB frame length and
    the reader blocks forever, so past that point we always close the framing."""
    hdr = False
    try:
        style = k.get_voice_style(voice)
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
        samples, sr = k.create(text, voice=voice, speed=speed, lang=lang)
        sf.write(r["out"], samples, sr, subtype="PCM_16")
        sys.stdout.write("OK\n")
        sys.stdout.flush()
    except Exception as e:
        sys.stdout.write("ERR " + str(e).replace("\n", " ") + "\n")
        sys.stdout.flush()
