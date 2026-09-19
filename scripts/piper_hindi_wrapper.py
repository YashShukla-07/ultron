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

def _load_lexicon():
    """A large romanized-Hindi -> Devanagari lexicon, built from Google's Dakshina dataset
    (CC BY-SA 4.0). Sits next to this script as hinglish_lexicon.tsv (roman<TAB>devanagari). It is
    the BASE vocabulary; the hand-curated dict below is applied on top so verified spellings win.
    Missing file -> just the hand-curated dict, so the voice never depends on it."""
    d = {}
    here = os.path.dirname(os.path.abspath(__file__))
    for path in (os.path.join(here, "hinglish_lexicon.tsv"),
                 os.path.join(os.path.expanduser("~"), "ALPHAP/ultron/scripts/hinglish_lexicon.tsv")):
        try:
            with open(path, encoding="utf-8") as f:
                for line in f:
                    parts = line.rstrip("\n").split("\t")
                    if len(parts) >= 2 and parts[0] and parts[1]:
                        d.setdefault(parts[0], parts[1])
            if d:
                break
        except Exception:
            continue
    return d

hinglish_dict = _load_lexicon()

hinglish_dict.update({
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
    })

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
    "lijiye":"लीजिए","dijiye":"दीजिए","kijiye":"कीजिए","dono":"दोनों","donon":"दोनों","rakhna":"रखना",
})

# Common English loanwords, spelled the way they're SPOKEN in Hindi. A Hindi voice reading the English
# spelling ("battery") mumbles through Hindi phonemes; written as बैटरी it says them crisply and naturally,
# exactly as an Indian speaker does. So these are converted, not kept in Latin.
ENGLISH_DEVA = {
    "battery":"बैटरी","charge":"चार्ज","charging":"चार्जिंग","file":"फ़ाइल","files":"फ़ाइल्स",
    "folder":"फ़ोल्डर","check":"चेक","update":"अपडेट","deploy":"डिप्लॉय","logs":"लॉग्स","log":"लॉग",
    "server":"सर्वर","system":"सिस्टम","code":"कोड","app":"ऐप","apps":"ऐप्स","link":"लिंक",
    "message":"मैसेज","email":"ईमेल","screen":"स्क्रीन","download":"डाउनलोड","upload":"अपलोड",
    "browser":"ब्राउज़र","online":"ऑनलाइन","offline":"ऑफ़लाइन","error":"एरर","status":"स्टेटस",
    "laptop":"लैपटॉप","phone":"फ़ोन","wifi":"वाईफ़ाई","internet":"इंटरनेट","volume":"वॉल्यूम",
    "play":"प्ले","pause":"पॉज़","stop":"स्टॉप","start":"स्टार्ट","open":"ओपन","close":"क्लोज़",
    "search":"सर्च","google":"गूगल","chrome":"क्रोम","safari":"सफ़ारी","test":"टेस्ट","run":"रन",
    "build":"बिल्ड","commit":"कमिट","push":"पुश","pull":"पुल","branch":"ब्रांच","merge":"मर्ज",
    "model":"मॉडल","voice":"वॉइस","ready":"रेडी","please":"प्लीज़","sorry":"सॉरी","ok":"ओके",
    "okay":"ओके","yes":"यस","done":"डन","message":"मैसेज","call":"कॉल","video":"वीडियो",
    "photo":"फ़ोटो","camera":"कैमरा","music":"म्यूज़िक","song":"सॉन्ग","volume":"वॉल्यूम",
    "meeting":"मीटिंग","project":"प्रोजेक्ट","report":"रिपोर्ट","data":"डेटा","network":"नेटवर्क",
    "sir":"सर","low":"लो","high":"हाई","full":"फुल","save":"सेव","send":"सेंड","delete":"डिलीट",
    "detail":"डिटेल","details":"डिटेल्स","interesting":"इंटरेस्टिंग","minute":"मिनट","second":"सेकंड",
    "problem":"प्रॉब्लम","solution":"सोल्यूशन","idea":"आइडिया","plan":"प्लान","list":"लिस्ट",
    "folder":"फ़ोल्डर","password":"पासवर्ड","account":"अकाउंट","setting":"सेटिंग","settings":"सेटिंग्स",
}
# Acronyms/identifiers said letter-by-letter. A Hindi voice can't read Latin cleanly, so instead of
# leaving them in Latin we SPELL them in Devanagari the way they're said aloud (API -> "ए पी आई").
SPELL_LATIN = {"api","url","id","ai","pdf","html","css","http","https","sql","gpu","cpu","ram","ui","ux","os","ip"}
# a few said as words, not spelled out
WORD_ACRONYM = {"js":"जेएस","json":"जेसन","jpeg":"जेपेग","png":"पीएनजी","wifi":"वाईफ़ाई","gui":"गूई"}
# Latin letter -> how it's pronounced in Devanagari (for spelling out an acronym).
LETTER_DEVA = {"a":"ए","b":"बी","c":"सी","d":"डी","e":"ई","f":"एफ़","g":"जी","h":"एच","i":"आई",
    "j":"जे","k":"के","l":"एल","m":"एम","n":"एन","o":"ओ","p":"पी","q":"क्यू","r":"आर","s":"एस",
    "t":"टी","u":"यू","v":"वी","w":"डब्ल्यू","x":"एक्स","y":"वाई","z":"ज़ेड"}

def _spell(core):
    return "".join(LETTER_DEVA.get(ch, "") for ch in core.lower())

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
    s = re.sub(r'aunga$', 'AU.NgA', s); s = re.sub(r'aungi$', 'AU.NgI', s)
    s = re.sub(r'unga$', 'U.NgA', s);   s = re.sub(r'ungi$', 'U.NgI', s);  s = re.sub(r'unge$', 'U.Nge', s)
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
        if lc in hinglish_dict:
            piece = hinglish_dict[lc]
        elif lc in ENGLISH_DEVA:
            piece = ENGLISH_DEVA[lc]                     # English loanword, spoken the Indian way
        elif lc in WORD_ACRONYM:
            piece = WORD_ACRONYM[lc]
        elif lc in SPELL_LATIN or (core.isupper() and len(core) <= 4):
            piece = _spell(core)                         # acronym -> spelled out in Devanagari
        else:
            try:
                piece = _rule_deva(core)
            except Exception:
                piece = _spell(core)                     # last resort: spell it, never leave Latin
        # Safety net: NO Latin reaches the Hindi voice. Anything that slipped through gets spelled out.
        if re.search(r'[A-Za-z]', piece):
            piece = _spell(re.sub(r'[^A-Za-z]', '', core)) or piece
        out.append(pre + piece + post)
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
