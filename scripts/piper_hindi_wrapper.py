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

# More common conversational words the rule fallback still gets wrong (internal आ, nasals, final ई/ऊ).
# Dict entries are exact, so the frequent words are always right; the heuristic covers the long tail.
hinglish_dict.update({
    "bataya":"बताया","banaya":"बनाया","banao":"बनाओ","chahiye":"चाहिए","chahiyе":"चाहिए",
    "dhyan":"ध्यान","samjha":"समझा","samjhe":"समझे","zaroori":"ज़रूरी","zaruri":"ज़रूरी",
    "puri":"पूरी","poori":"पूरी","karunga":"करूँगा","karungi":"करूँगी","karenge":"करेंगे",
    "milega":"मिलेगा","milegi":"मिलेगी","socha":"सोचा","soch":"सोच","dekha":"देखा","dekha":"देखा",
    "dekhta":"देखता","dekhte":"देखते","raha":"रहा","rahi":"रही","rahe":"रहे","gaya":"गया","gayi":"गयी",
    "kaam":"काम","baat":"बात","raat":"रात","subah":"सुबह","sham":"शाम","aaj":"आज","kal":"कल",
    "abhi":"अभी","phir":"फिर","tumhara":"तुम्हारा","tumhari":"तुम्हारी","aapka":"आपका","aapki":"आपकी",
    "kyunki":"क्योंकि","isliye":"इसलिए","matlab":"मतलब","bilkul":"बिलकुल","zaroor":"ज़रूर","zarur":"ज़रूर",
    "koshish":"कोशिश","tarah":"तरह","waqt":"वक़्त","waqat":"वक़्त","dost":"दोस्त","dosto":"दोस्तो",
    "zindagi":"ज़िंदगी","suniye":"सुनिए","kijiye":"कीजिए","batao":"बताओ","dikhao":"दिखाओ","chaliye":"चलिए",
    "ready":"रेडी","haan":"हाँ","nahi":"नहीं","theek":"ठीक","accha":"अच्छा","sahi":"सही",
    "aapko":"आपको","aapke":"आपके","aapka":"आपका","aapse":"आपसे","mujhko":"मुझको","usko":"उसको",
    "maine":"मैंने","tumne":"तुमने","usne":"उसने","humne":"हमने","rakhunga":"रखूँगा","dunga":"दूँगा",
    "jaunga":"जाऊँगा","aaunga":"आऊँगा","jayega":"जाएगा","jayegi":"जाएगी","aayega":"आएगा",
})

# Genuine English words to LEAVE in Latin so Rohan voices them as Indian-English, not mangled Devanagari.
KEEP_ENGLISH = {
    "deploy","logs","log","server","file","files","folder","check","update","code","app","apps",
    "system","build","run","test","tests","email","message","link","browser","screen","download",
    "upload","ok","okay","yes","no","sir","online","offline","error","status","commit","push","pull",
    "api","key","keys","model","voice","git","branch","merge","laptop","phone","wifi","internet",
    "battery","volume","play","pause","stop","start","open","close","search","google","chrome","safari",
}

def _rule_deva(core):
    """Rule fallback for a word not in the dict. Tuned for how Hindi is ACTUALLY romanized (loose),
    not the strict OPTITRANS scheme: map doubled vowels to long ones, read a written final 'a' as the
    long आ (socha->सोचा, not सोच), then drop the trailing halant OPTITRANS leaves on a consonant-final
    word (raat->रात, not रात्). Not perfect - romanized Hindi is ambiguous - but it kills the bare-
    consonant, missing-matra sound the strict scheme produced."""
    from indic_transliteration import sanscript
    from indic_transliteration.sanscript import transliterate
    s = core.lower()
    # future-tense nasal endings people write plainly: karunga->करूँगा, jaaunga->जाऊँगा, rakhungi->रखूँगी
    s = re.sub(r'aunga$', 'AU~gA', s); s = re.sub(r'aungi$', 'AU~gI', s)
    s = re.sub(r'unga$', 'U~gA', s);   s = re.sub(r'ungi$', 'U~gI', s);  s = re.sub(r'unge$', 'U~ge', s)
    s = s.replace("ee", "I").replace("oo", "U").replace("aa", "A")   # long vowels
    s = re.sub(r'([bcdfghjklmnpqrstvwxyz])a$', r'\1A', s)            # written final 'a' = आ
    s = re.sub(r'([bcdfghjklmnpqrstvwxyz])i$', r'\1I', s)            # written final 'i' = ई (puri->पूरी)
    dev = transliterate(s, sanscript.OPTITRANS, sanscript.DEVANAGARI)
    dev = dev.replace('्ग', 'ग')                     # stray halant before ग (…्ग -> …ग)
    return re.sub(r'्$', '', dev)                              # strip a trailing halant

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
                out.append(pre + _rule_deva(core) + post)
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
