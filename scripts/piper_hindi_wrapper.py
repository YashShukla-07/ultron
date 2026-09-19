#!/usr/bin/env python3
"""Piper Hindi wrapper — transliterate romanized Hinglish to Devanagari, then speak with Piper (Rohan).

Vyom's Hindi voice is Piper's hi_IN-rohan, whose beauty comes from clean Devanagari phonemes. But Vyom
replies to a Hinglish message in Hinglish (Latin) so the user reads back their own language. Feeding that
Latin straight to Piper wrecks the voice. So this wrapper sits in front of Piper: it converts the Hindi
words to Devanagari (keeping genuine English words in Latin, which Rohan reads with a natural Indian-English
accent), then hands the result to Piper. The screen still shows the original Hinglish; only the voice gets
the Devanagari. Text already in Devanagari passes through untouched.

Usage: python piper_hindi_wrapper.py <all the normal `python -m piper` args>   (text on stdin)
"""
import sys, os, re, subprocess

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

# Genuine English words to LEAVE in Latin so Rohan voices them as Indian-English, not mangled Devanagari.
KEEP_ENGLISH = {
    "deploy","logs","log","server","file","files","folder","check","update","code","app","apps",
    "system","build","run","test","tests","email","message","link","browser","screen","download",
    "upload","ok","okay","yes","no","sir","online","offline","error","status","commit","push","pull",
    "api","key","keys","model","voice","git","branch","merge","laptop","phone","wifi","internet",
    "battery","volume","play","pause","stop","start","open","close","search","google","chrome","safari",
}

def to_devanagari(text):
    out = []
    for w in text.split():
        m = re.match(r'^([^A-Za-z]*)([A-Za-z]+)([^A-Za-z]*)$', w)
        if not m:                       # already Devanagari / punctuation / number -> unchanged
            out.append(w); continue
        pre, core, post = m.groups()
        lc = core.lower()
        if lc in KEEP_ENGLISH:
            out.append(w)               # keep English in Latin (Indian-English accent)
        elif lc in hinglish_dict:
            out.append(pre + hinglish_dict[lc] + post)
        else:
            try:
                from indic_transliteration import sanscript
                from indic_transliteration.sanscript import transliterate
                out.append(pre + transliterate(core, sanscript.OPTITRANS, sanscript.DEVANAGARI) + post)
            except Exception:
                out.append(w)           # lib missing -> leave as-is rather than fail the voice
    return " ".join(out)

def main():
    text = sys.stdin.read()
    speak = to_devanagari(text.strip())
    # Run the real Piper with the args we were handed, feeding it the transliterated text.
    proc = subprocess.run([sys.executable, "-m", "piper", *sys.argv[1:]],
                          input=speak.encode("utf-8"))
    sys.exit(proc.returncode)

if __name__ == "__main__":
    main()
