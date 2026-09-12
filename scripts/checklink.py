#!/usr/bin/env python3
# checklink.py - forensic scam/phishing link analyzer.
# SAFE: never opens the link in a browser, never runs page scripts. Headers/HTML are
# fetched read-only with curl; everything else is offline analysis.
# Zero third-party deps (stdlib + curl/dig/whois/openssl).
# Keys in ~/.checklink-keys (VT_KEY=, URLSCAN_KEY=, GSB_KEY=, SHODAN_KEY=).
# Usage: checklink.py <url>
import sys, subprocess, re, json, os, base64, shlex, ipaddress, unicodedata, difflib
from datetime import datetime
from urllib.parse import urlparse, parse_qsl, unquote

# ---------------------------------------------------------------- helpers
def sh(cmd, timeout=18):
    try:
        r = subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout)
        return r.stdout.strip()
    except Exception:
        return ""

def q(s):
    # shell-quote any untrusted value before it touches a shell command
    return shlex.quote(str(s))

def line():   print("-" * 64)
def header(t):
    print(); print("=" * 64); print("  " + t); print("=" * 64)

def load_keys():
    keys = {}
    p = os.environ.get("VYOM_CHECKLINK_KEYS") or os.path.expanduser("~/ALPHAP/ultron/runtime/.checklink-keys")
    if os.path.exists(p):
        for ln in open(p):
            if "=" in ln and not ln.strip().startswith("#"):
                k, v = ln.strip().split("=", 1)
                keys[k.strip()] = v.strip()
    return keys

# weighted risk register: (points, tier, message)
RISK = []
def risk(points, tier, msg):
    RISK.append((points, tier, msg))
EVIDENCE = []
D = {}   # structured facts for the visual dashboard (--html mode)

# ---------------------------------------------------------------- known data
BRANDS = ["paytm","phonepe","googlepay","gpay","google","sbi","hdfc","icici","axis",
          "kotak","yesbank","pnb","bankofbaroda","amazon","flipkart","myntra","paypal",
          "netflix","whatsapp","instagram","facebook","meta","microsoft","apple","icloud",
          "netbanking","irctc","epfo","incometax","aadhaar","uidai","rbi","upi","dhl",
          "fedex","dpd","usps","coinbase","binance","metamask","wetransfer","dropbox",
          "linkedin","outlook","office365","adobe","steam"]
# TLDs frequently abused for phishing / throwaway registration
SUS_TLDS = {"zip","mov","tk","ml","ga","cf","gq","xyz","top","work","click","link","live",
            "country","kim","science","party","gdn","review","stream","download","loan",
            "racing","win","bid","date","faith","cricket","accountant","men","rest","cam",
            "quest","sbs","cyou","icu","monster","buzz","fit","lol","autos","boats","mom"}
SHORTENERS = {"bit.ly","tinyurl.com","t.co","goo.gl","ow.ly","is.gd","buff.ly","adf.ly",
              "cutt.ly","rebrand.ly","shorturl.at","rb.gy","t.ly","tiny.cc","bl.ink",
              "s.id","v.gd","x.co","lnkd.in","db.tt","qr.ae","po.st","clck.ru","surl.li",
              "shorturl.com","1url.com","tr.im","snip.ly"}
# multi-label public suffixes so we can find the registered domain (eTLD+1)
MULTI_SUFFIX = {"co.in","co.uk","co.jp","co.kr","co.za","co.nz","com.au","com.br","com.cn",
                "com.mx","com.tr","com.sg","com.hk","com.tw","org.in","org.uk","net.in",
                "gov.in","ac.in","edu.in","res.in","gen.in","gov.uk","ac.uk","org.au",
                "net.au","co.il","com.pk","com.bd","com.np","or.jp","ne.jp","co.id",
                "net.uk","sch.in","nic.in","firm.in","ind.in"}

def registered_domain(host):
    parts = (host or "").split(".")
    if len(parts) <= 2:
        return host
    last2 = ".".join(parts[-2:])
    if last2 in MULTI_SUFFIX and len(parts) >= 3:
        return ".".join(parts[-3:])
    return last2

def char_script(ch):
    try:
        nm = unicodedata.name(ch)
    except ValueError:
        return "UNKNOWN"
    for s in ("LATIN","CYRILLIC","GREEK","ARABIC","HEBREW","HAN","HIRAGANA","KATAKANA",
              "CJK","DEVANAGARI","ARMENIAN","GEORGIAN","THAI"):
        if s in nm:
            return s
    return "OTHER"

# ---------------------------------------------------------------- parse
argv = [a for a in sys.argv[1:] if a not in ("--html", "-H", "--text", "-t")]
# Mode: --text forces the plain report, --html forces the visual one. With neither, auto-detect:
# a real terminal (TTY) gets text; anything piped (Vyom's link.check / shell.run) gets the HTML
# marker so the report ALWAYS opens in a frame no matter which routing path invoked us.
if ("--text" in sys.argv) or ("-t" in sys.argv):
    HTML_MODE = False
elif ("--html" in sys.argv) or ("-H" in sys.argv):
    HTML_MODE = True
else:
    try: HTML_MODE = not sys.stdout.isatty()
    except Exception: HTML_MODE = True
if not argv:
    print("Usage: checklink.py [--html|--text] <url>"); sys.exit(1)

raw = argv[0].strip()
url = raw if raw.startswith(("http://","https://")) else "http://" + raw
parsed = urlparse(url)
host = parsed.hostname or ""
if not host:
    print("Could not parse a domain from that URL."); sys.exit(1)

# decode punycode host for display / analysis
try:
    host_uni = host.encode("ascii").decode("idna") if host.startswith("xn--") or "xn--" in host else host
except Exception:
    host_uni = host
domain = host
regdom = registered_domain(host)
keys = load_keys()
D.update(url=url, raw=raw, host=host, host_uni=host_uni, regdom=regdom)

# in --html mode, capture all the section text into a buffer (embedded as the
# "full technical report" panel) and keep real stdout for the marker only.
import io as _io
_real_stdout = sys.stdout
if HTML_MODE:
    sys.stdout = _io.StringIO()

header("FORENSIC LINK ANALYSIS")
print("  input     : " + raw)
print("  full url  : " + url)
print("  host      : " + host + (("   (unicode: " + host_uni + ")") if host_uni != host else ""))
print("  reg. domain: " + regdom)

# ================================================================ [0] URL DECONSTRUCTION
header("[0] URL DECONSTRUCTION  (pure structure - no network)")
print("   scheme     : " + (parsed.scheme or "(none)"))
if parsed.username or parsed.password:
    print("   *** userinfo in URL: '" + str(parsed.username) + "@' BEFORE the host ***")
    print("       This is the classic '@' trick: the REAL site is what comes AFTER the @,")
    print("       here -> " + host + " . Everything before @ is ignored by the browser.")
    risk(45, "CRITICAL", "URL uses the '@' credential trick - real host is " + host)
print("   host       : " + host)
print("   port       : " + (str(parsed.port) if parsed.port else "(default)"))
if parsed.port and parsed.port not in (80, 443):
    print("       -> non-standard port")
    risk(10, "MEDIUM", "non-standard port " + str(parsed.port))
print("   path       : " + (parsed.path or "/"))
qs = parse_qsl(parsed.query, keep_blank_values=True)
if qs:
    print("   query params (" + str(len(qs)) + "):")
    for k, v in qs[:20]:
        print("      " + k + " = " + (v[:80] + ("..." if len(v) > 80 else "")))
    blob = (parsed.query or "").lower()
    for sensitive in ("password","passwd","pwd","otp","token","card","cvv","upi","aadhaar","email","phone"):
        if sensitive in blob:
            print("      -> query string mentions '" + sensitive + "' (data-harvest via URL?)")
            risk(8, "MEDIUM", "sensitive field '" + sensitive + "' in query string")
if parsed.fragment:
    print("   fragment   : #" + parsed.fragment[:80])

subs = host.split(".")
depth = max(0, len(subs) - len(regdom.split(".")))
print("   subdomain depth : " + str(depth) + "  (" + host + ")")
if depth >= 3:
    print("       -> unusually deep subdomains (a way to hide the real domain)")
    risk(12, "MEDIUM", "deep subdomain nesting (" + str(depth) + " levels)")

print("   url length : " + str(len(url)) + " chars")
if len(url) > 100:
    risk(6, "LOW", "very long URL (" + str(len(url)) + " chars) - often hides the target")
hyphens = host.count("-")
if hyphens >= 3:
    print("   hyphens in host : " + str(hyphens) + "  (brand-like padding e.g. secure-login-verify)")
    risk(8, "MEDIUM", str(hyphens) + " hyphens in hostname")
if re.search(r"%[0-9a-fA-F]{2}", url):
    print("   *** percent-encoded characters in URL: " + unquote(url)[:120])
    risk(8, "MEDIUM", "percent-encoded characters obscure the real URL")
if "xn--" in host:
    print("   *** PUNYCODE host detected (xn--) -> unicode: " + host_uni)

# is the host a raw IP?
host_is_ip = False
try:
    ipaddress.ip_address(host)
    host_is_ip = True
    print("   *** host is a RAW IP ADDRESS, not a domain name ***")
    risk(20, "HIGH", "link points at a raw IP address, not a domain")
except ValueError:
    pass

# ================================================================ [1] HOMOGRAPH / SCRIPT
header("[1] HOMOGRAPH / UNICODE SPOOF ANALYSIS")
scripts_seen = {}
suspects = []
for ch in host_uni:
    if ch in ".-_0123456789" or ch.isascii() and ch.isalpha():
        continue
    if not ch.isascii():
        sc = char_script(ch)
        scripts_seen[sc] = scripts_seen.get(sc, 0) + 1
        suspects.append((ch, sc))
letter_scripts = {char_script(c) for c in host_uni if c.isalpha()}
if suspects:
    print("   Non-ASCII characters in the hostname:")
    for ch, sc in suspects[:12]:
        try:  nm = unicodedata.name(ch)
        except ValueError: nm = "?"
        print("      '" + ch + "'  U+%04X  %s  [%s]" % (ord(ch), nm, sc))
    if len({s for s in letter_scripts if s != "OTHER"}) > 1:
        print("   *** MIXED-SCRIPT hostname: " + ", ".join(sorted(letter_scripts)) + " ***")
        print("       Mixing alphabets (e.g. Latin + Cyrillic) is a hallmark of homograph")
        print("       phishing - lookalike letters that render like a trusted brand.")
        risk(40, "CRITICAL", "mixed-script homograph hostname (" + ", ".join(sorted(letter_scripts)) + ")")
    else:
        risk(15, "HIGH", "non-ASCII/unicode characters in hostname")
else:
    print("   Hostname is plain ASCII - no unicode/homograph spoofing.")

# ================================================================ [2] BRAND & TYPOSQUAT
header("[2] BRAND IMPERSONATION & TYPOSQUATTING")
low_host = host_uni.lower()
core = regdom.split(".")[0].lower()          # the registrable label, e.g. "paypal" in paypal.com
# brand appears somewhere but is NOT the registered domain
brand_in_host = [b for b in BRANDS if b in low_host]
owns = any(core == b for b in BRANDS)
if brand_in_host and not owns:
    where = "subdomain/path" if any(b in low_host and b not in core for b in brand_in_host) else "domain"
    print("   Hostname contains brand name(s): " + ", ".join(sorted(set(brand_in_host))))
    print("   BUT the registered domain is '" + regdom + "' - NOT owned by that brand.")
    print("   Real brands serve from their OWN domain. This impersonates: " + ", ".join(sorted(set(brand_in_host))))
    risk(40, "CRITICAL", "impersonates brand in " + where + ": " + ", ".join(sorted(set(brand_in_host))))
elif owns:
    print("   Registered domain label '" + core + "' matches a known brand - looks legitimate")
    print("   (still verify the TLD/spelling is the brand's real one).")
else:
    print("   No exact brand name embedded in the hostname.")
# typosquat: near-miss to a brand
near = []
for b in BRANDS:
    if len(b) < 4 or b == core:
        continue
    ratio = difflib.SequenceMatcher(None, core, b).ratio()
    if 0.72 <= ratio < 1.0:
        near.append((b, round(ratio, 2)))
near.sort(key=lambda x: -x[1])
if near:
    top = near[:4]
    print("   *** LOOKALIKE of known brand(s): " +
          ", ".join(b + " (" + str(int(r*100)) + "% match)" for b, r in top) + " ***")
    print("       '" + core + "' is a near-miss of a real brand - classic typosquatting.")
    risk(30, "HIGH", "typosquat lookalike of " + ", ".join(b for b, _ in top))
# digit-for-letter tricks
if re.search(r"[a-z][0-9]|[0-9][a-z]", core) and any(
        difflib.SequenceMatcher(None, re.sub(r"0","o",re.sub(r"1","l",core)), b).ratio() > 0.85 for b in BRANDS):
    print("   -> digit-for-letter swap detected (0->o, 1->l style)")
    risk(20, "HIGH", "digit-for-letter brand spoof in '" + core + "'")

# ================================================================ [3] TLD REPUTATION
header("[3] TLD REPUTATION")
tld = host.split(".")[-1].lower()
D["tld"] = tld; D["tld_bad"] = tld in SUS_TLDS
print("   TLD: ." + tld)
if tld in SUS_TLDS:
    print("   *** '." + tld + "' is a HIGH-ABUSE TLD (cheap/free, heavily used for phishing) ***")
    risk(18, "HIGH", "high-abuse TLD ." + tld)
else:
    print("   TLD not on the high-abuse list.")

# ================================================================ [4] SHORTENER EXPANSION
header("[4] URL SHORTENER CHECK")
if regdom in SHORTENERS or host in SHORTENERS:
    print("   '" + host + "' is a URL SHORTENER - the real destination is hidden.")
    real = sh("curl -sIL --max-time 12 -A 'Mozilla/5.0' -o /dev/null -w '%{url_effective}' " + q(url))
    if real and real != url:
        print("   Expands to -> " + real)
        rp = urlparse(real); rh = rp.hostname or ""
        print("   Real host   : " + rh + "   (reg domain: " + registered_domain(rh) + ")")
        risk(10, "MEDIUM", "shortened link hides real target " + rh)
        rbrand = [b for b in BRANDS if b in rh.lower()]
        if rbrand and not any(registered_domain(rh).split(".")[0] == b for b in BRANDS):
            risk(35, "CRITICAL", "shortener hides brand-impersonation target: " + rh)
    else:
        print("   Could not expand (dead or blocking).")
else:
    print("   Not a known URL shortener.")

# ================================================================ [5] DNS & IP (full)
header("[5] DNS & IP INTELLIGENCE")
ips = [i for i in sh("dig +short " + q(domain) + " A").splitlines() if re.match(r'^\d+\.\d+\.\d+\.\d+$', i)]
aaaa = [i for i in sh("dig +short " + q(domain) + " AAAA").splitlines() if ":" in i]
if ips:  print("   A     : " + ", ".join(ips))
else:
    print("   A     : (none - does not resolve)")
    risk(15, "HIGH", "domain does not resolve to an IP (dead/brand-new)")
if aaaa: print("   AAAA  : " + ", ".join(aaaa[:4]))
ns  = sh("dig +short " + q(domain) + " NS").splitlines()
mx  = sh("dig +short " + q(domain) + " MX").splitlines()
txt = sh("dig +short " + q(domain) + " TXT").splitlines()
cname = sh("dig +short " + q(domain) + " CNAME").splitlines()
if ns:    print("   NS    : " + ", ".join(ns[:4]))
if cname: print("   CNAME : " + ", ".join(cname[:3]))
if mx:    print("   MX    : " + ", ".join(mx[:4]))
else:     print("   MX    : (none - cannot receive email; odd for a real business)")
spf  = [t for t in txt if "spf" in t.lower()]
dmarc = sh("dig +short _dmarc." + q(domain) + " TXT")
if spf:   print("   SPF   : present")
if dmarc: print("   DMARC : present")
if txt and not spf: print("   TXT   : " + " | ".join(t[:60] for t in txt[:2]))
D["ips"] = ips
for ip in ips[:2]:
    geo = sh("curl -s --max-time 8 'http://ip-api.com/line/" + q(ip).strip("'") + "?fields=country,regionName,city,isp,org,as,reverse'")
    if geo:
        g = geo.splitlines()
        print("   IP " + ip + " -> " + " | ".join(g))
        if "geo" not in D:
            D["geo"] = (g[0] if len(g) > 0 else "") + (", " + g[2] if len(g) > 2 else "")
            D["isp"] = g[3] if len(g) > 3 else (g[-1] if g else "")
            D["asn"] = g[5] if len(g) > 5 else ""

# ================================================================ [6] WHOIS & AGE (full)
header("[6] WHOIS & DOMAIN AGE")
w = sh("whois " + q(domain))
def wfind(pats):
    for pat in pats:
        m = re.search(pat, w, re.I)
        if m: return m.group(1).strip()
    return ""
created = wfind([r"Creation Date:\s*(.+)", r"created:\s*(.+)", r"Registered on:\s*(.+)",
                 r"Registration Time:\s*(.+)", r"Domain Registration Date:\s*(.+)"])
updated = wfind([r"Updated Date:\s*(.+)", r"last-update:\s*(.+)", r"Last Modified:\s*(.+)"])
expires = wfind([r"Regi?stry Expiry Date:\s*(.+)", r"Expiration Date:\s*(.+)", r"paid-till:\s*(.+)",
                 r"Expiry date:\s*(.+)", r"Registrar Registration Expiration Date:\s*(.+)"])
registrar = wfind([r"Registrar:\s*(.+)"])
rorg = wfind([r"Registrant Organization:\s*(.+)", r"org-name:\s*(.+)", r"Registrant Name:\s*(.+)"])
rcountry = wfind([r"Registrant Country:\s*(.+)", r"country:\s*(.+)"])
D["registrar"] = registrar or "unknown"; D["created"] = created
statuses = re.findall(r"(?:Domain Status|status):\s*(.+)", w, re.I)
print("   Registrar  : " + (registrar or "unknown"))
if rorg:     print("   Registrant : " + rorg)
if rcountry: print("   Country    : " + rcountry)
if statuses: print("   Status     : " + ", ".join(sorted(set(s.split()[0] for s in statuses))[:5]))
if updated:  print("   Updated    : " + updated)
if expires:  print("   Expires    : " + expires)
if created:
    print("   Created    : " + created)
    for fmt in ("%Y-%m-%dT%H:%M:%SZ", "%Y-%m-%d", "%Y-%m-%dT%H:%M:%S.%fZ", "%d-%b-%Y", "%Y.%m.%d"):
        try:
            dt = datetime.strptime(created[:len(datetime.now().strftime(fmt))], fmt)
            age = (datetime.now() - dt).days
            D["age_days"] = age
            print("   Domain age : ~" + str(age) + " days (" + str(round(age/365.0, 1)) + " yrs)")
            if age < 30:   risk(30, "HIGH", "domain is BRAND-NEW (~" + str(age) + " days) - top scam signal")
            elif age < 90: risk(20, "HIGH", "very new domain (~" + str(age) + " days)")
            elif age < 365: risk(6, "LOW", "domain under 1 year old (~" + str(age) + " days)")
            break
        except Exception: continue
else:
    print("   Created    : not found (privacy-protected or unusual registry)")

# ================================================================ [7] TLS CERT (full)
header("[7] TLS / SSL CERTIFICATE")
if parsed.scheme == "http" and not host_is_ip:
    print("   URL uses plain HTTP (no encryption).")
cert = sh("echo | openssl s_client -servername " + q(domain) + " -connect " + q(domain) +
          ":443 2>/dev/null | openssl x509 -noout -issuer -subject -dates -ext subjectAltName 2>/dev/null")
if cert:
    issuer = subject = nb = na = ""
    sans = []
    grab = False
    for l in cert.splitlines():
        l = l.strip()
        if l.startswith("issuer="):  issuer = l[7:]
        elif l.startswith("subject="): subject = l[8:]
        elif l.startswith("notBefore="): nb = l[10:]
        elif l.startswith("notAfter="):  na = l[9:]
        elif "Subject Alternative Name" in l: grab = True; continue
        elif grab:
            sans = [s.strip().replace("DNS:","") for s in l.split(",")]; grab = False
    D["ssl_ok"] = True; D["ssl_issuer"] = issuer or "?"; D["ssl_until"] = na or "?"
    print("   Issuer     : " + (issuer or "?"))
    print("   Subject    : " + (subject or "?"))
    print("   Valid from : " + (nb or "?"))
    print("   Valid until: " + (na or "?"))
    if sans:
        print("   Covers (SAN): " + ", ".join(sans[:8]) + (" ..." if len(sans) > 8 else ""))
    if na:
        for fmt in ("%b %d %H:%M:%S %Y %Z", "%b %d %H:%M:%S %Y GMT"):
            try:
                exp = datetime.strptime(na, fmt)
                if exp < datetime.now():
                    print("   *** CERTIFICATE HAS EXPIRED ***")
                    risk(20, "HIGH", "TLS certificate is expired")
                break
            except Exception: continue
    if issuer and subject and issuer == subject:
        print("   *** SELF-SIGNED certificate (not from a trusted CA) ***")
        risk(20, "HIGH", "self-signed TLS certificate")
    # cert doesn't cover the host at all
    if sans and not any(host == s or (s.startswith("*.") and host.endswith(s[1:])) for s in sans):
        print("   *** Certificate does NOT list this hostname in its SAN ***")
        risk(15, "HIGH", "TLS cert does not cover " + host)
else:
    D["ssl_ok"] = False
    print("   No TLS certificate retrieved (no HTTPS, or connection refused).")
    if not host_is_ip:
        risk(12, "MEDIUM", "no valid HTTPS certificate")

# ================================================================ [8] HTTP HEADERS + REDIRECTS
header("[8] HTTP RESPONSE HEADERS & REDIRECT CHAIN  (headers only - not opened)")
raw_heads = sh("curl -sIL --max-time 14 -A 'Mozilla/5.0' " + q(url))
status_codes = re.findall(r"^HTTP/\S+\s+(\d{3})", raw_heads, re.M)
locations = re.findall(r"^location:\s*(.+)$", raw_heads, re.I | re.M)
final = sh("curl -sIL --max-time 14 -A 'Mozilla/5.0' -o /dev/null -w '%{url_effective}' " + q(url))
if status_codes:
    print("   Status chain : " + " -> ".join(status_codes))
def show_header(name):
    m = re.search(r"^" + name + r":\s*(.+)$", raw_heads, re.I | re.M)
    if m: print("   " + name + ": " + m.group(1).strip()[:90])
for h in ["Server", "Content-Type", "Set-Cookie", "Strict-Transport-Security",
          "Content-Security-Policy", "X-Frame-Options", "X-Powered-By", "Via"]:
    show_header(h)
fd = urlparse(final).hostname if final else host
same_base = registered_domain(fd) == registered_domain(host)
D["redirects"] = [l.strip()[:100] for l in locations[:8]]
D["final_host"] = fd; D["final_diff"] = (bool(locations) and not same_base); D["final"] = final
if locations:
    print("   Redirect hops:")
    for loc in locations[:8]:
        print("      -> " + loc.strip()[:100])
if locations and not same_base:
    print("   *** ENDS ON A DIFFERENT DOMAIN: " + str(fd) + " (started on " + host + ") ***")
    risk(25, "HIGH", "redirects to a different domain: " + str(fd))
elif locations:
    print("   (redirects stay within the same registered domain - usually normal)")
print("   Final URL    : " + (final or url))
# meta-refresh / JS redirect are checked in content scan below

# ================================================================ [9] PAGE CONTENT DEEP-SCAN
header("[9] PAGE CONTENT DEEP-SCAN  (raw HTML - no browser, no scripts run)")
html = sh("curl -s -L --compressed --max-time 14 -A 'Mozilla/5.0' " + q(url), timeout=17)
if not html:
    print("   Could not fetch page content (down, blocking, or dead).")
else:
    low = html.lower()
    mt = re.search(r"<title[^>]*>(.*?)</title>", html, re.I | re.S)
    if mt: print("   Page title : " + re.sub(r"\s+", " ", mt.group(1)).strip()[:100])
    print("   HTML size  : " + str(len(html)) + " bytes")
    # forms & their action targets
    forms = re.findall(r"<form[^>]*>", html, re.I)
    actions = re.findall(r"<form[^>]*action=[\"']?([^\"'\s>]+)", html, re.I)
    print("   Forms      : " + str(len(forms)))
    for a in actions[:5]:
        ah = urlparse(a if a.startswith("http") else "http://x/" + a).hostname if a.startswith("http") else ""
        note = ""
        if ah and registered_domain(ah) != regdom:
            note = "  *** posts to EXTERNAL domain " + ah + " ***"
            risk(30, "HIGH", "form submits to external domain " + ah)
        print("      action -> " + a[:80] + note)
    # input fields (every one)
    inputs = re.findall(r"<input[^>]*>", html, re.I)
    field_types = re.findall(r"<input[^>]*type=[\"']?([a-z]+)", html, re.I)
    names = re.findall(r"<input[^>]*name=[\"']?([\w\-\[\]]+)", html, re.I)
    if inputs:
        print("   Input fields (" + str(len(inputs)) + "): types=" +
              ", ".join(sorted(set(t.lower() for t in field_types))[:8]))
        if names: print("      names: " + ", ".join(sorted(set(names))[:12]))
    has_pw = "password" in [t.lower() for t in field_types]
    # scan ONLY inside the form/input region (tags + field names + label text),
    # never the whole page prose - avoids matching 'pin' in 'shipping' etc.
    labels = re.findall(r"<label[^>]*>(.*?)</label>", html, re.I | re.S)
    ph_txt = re.findall(r'placeholder=[\"\']([^\"\']+)', html, re.I)
    form_blob = (" ".join(inputs) + " " + " ".join(names) + " " +
                 " ".join(labels) + " " + " ".join(ph_txt)).lower()
    # (word-boundary, exact) matchers - short ambiguous words need boundaries
    df = {r"\botp\b":"OTP", r"\bcvv\b":"card CVV", r"\bpin\b":"PIN", r"\bssn\b":"SSN",
          r"card\s*number":"CARD NUMBER", r"card\s*no":"CARD NUMBER",
          r"net\s*banking":"netbanking login", r"aadh?aar":"Aadhaar",
          r"account\s*number":"account number", r"\bupi\b":"UPI ID",
          r"\bpasscode\b":"passcode", r"debit\s*card":"card details"}
    ff = []
    if forms or inputs:
        if has_pw: ff.append("PASSWORD")
        for pat, msg in df.items():
            if re.search(pat, form_blob): ff.append(msg)
    if ff:
        print("   *** Collects sensitive data: " + "; ".join(sorted(set(ff))) + " ***")
        risk(25, "HIGH", "page form collects: " + ", ".join(sorted(set(ff))))
    else:
        print("   No obvious credential-harvesting fields.")
    # password field but no HTTPS
    if has_pw and parsed.scheme != "https":
        risk(20, "HIGH", "password field served over plain HTTP")
    # urgency / fear language
    urg = ["account has been blocked","will be suspended","verify within","kyc expired",
           "kyc update","account suspended","immediate action","account is locked",
           "update your details","within 24 hours","unusual activity","confirm your identity",
           "you have won","claim your prize","limited time","act now","verify your account"]
    uh = [u for u in urg if u in low]
    if uh:
        print("   Urgency/fear language: " + ", ".join(uh[:5]))
        risk(12, "MEDIUM", "uses fear/urgency language (classic phishing)")
    # meta refresh & JS redirects
    mr = re.search(r"http-equiv=[\"']?refresh[\"']?[^>]*url=([^\"'>\s]+)", html, re.I)
    if mr:
        print("   *** meta-refresh redirect -> " + mr.group(1)[:80])
        risk(12, "MEDIUM", "hidden meta-refresh redirect")
    jsr = re.findall(r"(?:window\.location|location\.href)\s*=\s*[\"']([^\"']+)", html, re.I)
    if jsr:
        print("   JS redirect(s): " + ", ".join(jsr[:3]))
        risk(10, "MEDIUM", "JavaScript redirect in page")
    # iframes & external resources
    iframes = re.findall(r"<iframe[^>]*src=[\"']?([^\"'\s>]+)", html, re.I)
    if iframes:
        ext = [i for i in iframes if urlparse(i).hostname and registered_domain(urlparse(i).hostname or "") != regdom]
        print("   iframes    : " + str(len(iframes)) + (" (" + str(len(ext)) + " external)" if ext else ""))
    ext_links = set()
    for l in re.findall(r'href=[\"\']?(https?://[^\"\'\s>]+)', html, re.I):
        h2 = urlparse(l).hostname or ""
        if h2 and registered_domain(h2) != regdom:
            ext_links.add(registered_domain(h2))
    if ext_links:
        print("   Links out to: " + ", ".join(sorted(ext_links)[:8]) + (" ..." if len(ext_links) > 8 else ""))
    # obfuscation hints
    if low.count("eval(") + low.count("unescape(") + low.count("fromcharcode") >= 2:
        print("   *** heavy JS obfuscation (eval/unescape/fromCharCode) ***")
        risk(15, "HIGH", "obfuscated JavaScript on page")
    # money trail
    upis = re.findall(r'\b[\w.\-]{2,}@(?:okhdfcbank|okaxis|oksbi|okicici|ybl|paytm|apl|ibl|axl|upi)\b', html)
    if upis:
        print("   *** UPI ID(s) (money trail - report): " + ", ".join(set(upis)) + " ***")
        EVIDENCE.append("UPI: " + ", ".join(set(upis)))
        risk(35, "CRITICAL", "page contains UPI payment IDs - active payment scam")
    wallets = re.findall(r'\b(?:0x[a-fA-F0-9]{40}|bc1[a-z0-9]{20,}|[13][a-km-zA-HJ-NP-Z1-9]{25,34})\b', html)
    if wallets:
        print("   *** Crypto wallet address(es): " + ", ".join(list(set(wallets))[:3]) + " ***")
        EVIDENCE.append("Wallet: " + ", ".join(list(set(wallets))[:3]))
        risk(30, "CRITICAL", "page contains crypto wallet addresses")
    ph = re.findall(r'\b(?:\+91[\-\s]?)?[6-9]\d{9}\b', html)
    if ph:
        print("   Phone number(s): " + ", ".join(list(set(ph))[:4]))
        EVIDENCE.append("Phones: " + ", ".join(list(set(ph))[:4]))
    emails = re.findall(r'[\w.\-]+@[\w.\-]+\.[a-z]{2,}', html, re.I)
    if emails:
        print("   Emails on page: " + ", ".join(list(set(emails))[:4]))

# ================================================================ [10] WAYBACK
header("[10] WAYBACK MACHINE HISTORY")
wb = sh("curl -s --max-time 10 'http://archive.org/wayback/available?url=" + q(domain).strip("'") + "'")
try:
    snap = (json.loads(wb) if wb else {}).get("archived_snapshots", {}).get("closest", {})
    if snap:
        ts = snap.get("timestamp","?")
        print("   Oldest known snapshot: " + ts)
        try:
            first = datetime.strptime(ts[:8], "%Y%m%d")
            print("   First archived ~" + str((datetime.now()-first).days) + " days ago")
        except Exception: pass
    else:
        print("   No archive history (brand-new or never-indexed).")
        risk(10, "MEDIUM", "no web-archive history - very new/obscure site")
except Exception:
    print("   Could not check archive.")

# ================================================================ [11] VIRUSTOTAL
header("[11] VIRUSTOTAL  (70+ security vendors)")
vt_key = keys.get("VT_KEY", "")
D["vt"] = "skip"
if not vt_key:
    print("   (no VT_KEY - skipped)")
else:
    uid = base64.urlsafe_b64encode(url.encode()).decode().strip("=")
    out = sh("curl -s --max-time 15 -H 'x-apikey: " + q(vt_key).strip("'") +
             "' 'https://www.virustotal.com/api/v3/urls/" + uid + "'")
    try:
        j = json.loads(out)
        at = j.get("data", {}).get("attributes", {})
        st = at.get("last_analysis_stats", {})
        mal, susp = st.get("malicious", 0), st.get("suspicious", 0)
        if mal or susp:
            D["vt"] = "flagged"; D["vt_detail"] = str(mal) + " malicious / " + str(susp) + " suspicious"
            print("   *** FLAGGED: " + str(mal) + " malicious, " + str(susp) + " suspicious ***")
            eng = at.get("last_analysis_results", {})
            named = [k for k, v in eng.items() if v.get("category") in ("malicious","suspicious")]
            if named: print("   Flagged by: " + ", ".join(named[:8]))
            risk(45, "CRITICAL", str(mal) + " malicious + " + str(susp) + " suspicious on VirusTotal")
        elif st:
            D["vt"] = "clean"; D["vt_detail"] = str(st.get("harmless",0)) + " harmless"
            print("   Clean: 0 vendors flagged (" + str(st.get("harmless",0)) + " harmless, " +
                  str(st.get("undetected",0)) + " undetected).")
        else:
            print("   Not yet in VirusTotal. Submitting for analysis...")
            sh("curl -s --max-time 10 -X POST -H 'x-apikey: " + q(vt_key).strip("'") +
               "' --data-urlencode url=" + q(url) + " 'https://www.virustotal.com/api/v3/urls' >/dev/null 2>&1")
    except Exception:
        print("   Could not query VirusTotal.")

# ================================================================ [12] URLSCAN
header("[12] urlscan.io  (sandbox history)")
us_key = keys.get("URLSCAN_KEY", "")
if not us_key:
    print("   (no URLSCAN_KEY - skipped)")
else:
    res = sh("curl -s --max-time 12 -H 'API-Key: " + q(us_key).strip("'") +
             "' 'https://urlscan.io/api/v1/search/?q=domain:" + q(domain).strip("'") + "'")
    try:
        jd = json.loads(res) if res else {}
    except Exception:
        jd = None
    if jd is None:
        print("   Could not query urlscan.")
    elif jd.get("status") in (401, 403, 429) or ("results" not in jd and jd.get("message")):
        print("   *** urlscan key rejected: " + str(jd.get("message", "auth error"))[:70] + " ***")
        print("       (fix ~/.checklink-keys - this section is unreliable until then)")
    else:
        results = jd.get("results", [])
        if results:
            print("   " + str(len(results)) + " prior sandbox scan(s) on record.")
            bad = any(isinstance(r.get("verdicts",{}).get("overall"), dict) and
                      r["verdicts"]["overall"].get("malicious") for r in results[:8])
            if bad:
                print("   *** urlscan verdict: MALICIOUS ***")
                risk(40, "CRITICAL", "urlscan.io sandbox flagged this domain malicious")
            else:
                print("   No malicious verdict on record.")
        else:
            print("   No prior scans (domain not widely seen).")

# ============================================= [12b] DNS BLOCKLIST REPUTATION (no key)
header("[12b] DNS BLOCKLIST REPUTATION  (threat-intel resolvers - no key needed)")
def resolves(server):
    out = sh("dig +short @" + server + " " + q(domain) + " A", timeout=8)
    return [i for i in out.splitlines() if re.match(r'^\d+\.\d+\.\d+\.\d+$', i)]
base_ips = resolves("8.8.8.8")          # Google - neutral baseline
if not base_ips:
    D["dns_block"] = "n/a"
    print("   Domain does not resolve on a neutral resolver - nothing to compare.")
else:
    D["dns_block"] = "clean"
    # Quad9 (threat-intel blocklist): returns NXDOMAIN / no answer for known-bad domains
    q9 = resolves("9.9.9.9")
    if not q9:
        D["dns_block"] = "blocked"
        print("   *** Quad9 (9.9.9.9) BLOCKS this domain - flagged by its threat intel ***")
        risk(35, "HIGH", "Quad9 threat-intel resolver blocks this domain (known-bad)")
    else:
        print("   Quad9 (9.9.9.9)        : resolves - not on its blocklist")
    # Cloudflare malware filter: returns 0.0.0.0 (or nothing) for malware domains
    cf = sh("dig +short @1.1.1.2 " + q(domain) + " A", timeout=8)
    cf_ips = [i for i in cf.splitlines() if re.match(r'^\d+\.\d+\.\d+\.\d+$', i)]
    if "0.0.0.0" in cf or not cf_ips:
        D["dns_block"] = "blocked"
        print("   *** Cloudflare malware filter (1.1.1.2) BLOCKS this domain ***")
        risk(35, "HIGH", "Cloudflare malware-blocking DNS flags this domain")
    else:
        print("   Cloudflare (1.1.1.2)   : resolves - not flagged as malware")
    # OpenDNS FamilyShield also blocks known-malicious; 208.67.222.123
    od = sh("dig +short @208.67.222.123 " + q(domain) + " A", timeout=8)
    if "0.0.0.0" in od or re.search(r'146\.112\.61\.', od):
        print("   *** OpenDNS blocks/redirects this domain (flagged) ***")
        risk(20, "MEDIUM", "OpenDNS blocks this domain")

# ================================================================ [13] RELATED DOMAINS
header("[13] RELATED DOMAINS  (same server - possible scam network)")
if ips:
    rev = sh("curl -s --max-time 10 'https://api.hackertarget.com/reverseiplookup/?q=" +
             q(ips[0]).strip("'") + "'", timeout=12)
    if rev and not any(x in rev.lower() for x in ("error","exceeded","no dns")):
        others = [d for d in rev.splitlines() if d.strip() and d.strip() != domain and "." in d]
        if others:
            print("   " + str(len(others)) + " other domain(s) share this IP (up to 8):")
            for d in others[:8]: print("      " + d)
        else:
            print("   No other domains on this IP (dedicated/new).")
    else:
        print("   Reverse-IP lookup unavailable or no data.")
else:
    print("   No IP to check.")

# ================================================================ [14] GOOGLE SAFE BROWSING
header("[14] GOOGLE SAFE BROWSING")
gsb = keys.get("GSB_KEY", "")
D["gsb"] = "skip"
if not gsb:
    print("   (no GSB_KEY - skipped)")
else:
    payload = {"client":{"clientId":"checklink","clientVersion":"2.0"},
               "threatInfo":{"threatTypes":["MALWARE","SOCIAL_ENGINEERING","UNWANTED_SOFTWARE",
               "POTENTIALLY_HARMFUL_APPLICATION"],
               "platformTypes":["ANY_PLATFORM"],"threatEntryTypes":["URL"],
               "threatEntries":[{"url":url}]}}
    tmp = "/tmp/gsb_body.json"
    open(tmp, "w").write(json.dumps(payload))
    out = sh("curl -s --max-time 12 -X POST -H 'Content-Type: application/json' -d @" + tmp +
             " 'https://safebrowsing.googleapis.com/v4/threatMatches:find?key=" + q(gsb).strip("'") + "'")
    try:
        j = json.loads(out) if out else {}
        if j.get("matches"):
            t = j["matches"][0].get("threatType","threat")
            D["gsb"] = "flagged"; D["gsb_detail"] = t
            print("   *** Google flags this as: " + t + " ***")
            risk(45, "CRITICAL", "Google Safe Browsing flags this as " + t)
        else:
            D["gsb"] = "clean"
            print("   Not on Google's threat list.")
    except Exception:
        print("   Could not query Safe Browsing.")

# ================================================================ [15] SHODAN
header("[15] SHODAN  (server exposure)")
shk = keys.get("SHODAN_KEY", "")
if not shk or not ips:
    print("   (no SHODAN_KEY or no IP - skipped)")
else:
    out = sh("curl -s --max-time 12 'https://api.shodan.io/shodan/host/" + q(ips[0]).strip("'") +
             "?key=" + q(shk).strip("'") + "'")
    try:
        j = json.loads(out) if out else {}
        if j.get("error"):
            print("   *** Shodan: " + str(j.get("error"))[:70] + " ***")
            print("       (free/OSS Shodan plans have 0 query credits - this section")
            print("        stays blank unless you have a paid plan; low priority for phishing)")
        else:
            ports = j.get("ports", [])
            if ports:
                print("   Open ports : " + ", ".join(str(p) for p in ports[:12]))
                if j.get("org"):   print("   Server org : " + j["org"])
                if j.get("os"):    print("   OS         : " + str(j["os"]))
                vulns = j.get("vulns", [])
                if vulns:
                    print("   *** Known CVEs on host: " + ", ".join(list(vulns)[:6]) + " ***")
                    risk(10, "MEDIUM", "server has known CVEs (compromised host risk)")
            else:
                print("   No Shodan data for this IP.")
    except Exception:
        print("   Could not query Shodan.")

# ================================================================ VERDICT
header("VERDICT  (weighted risk score)")
score = sum(p for p, _, _ in RISK)
crit = [m for p, t, m in RISK if t == "CRITICAL"]
high = [m for p, t, m in RISK if t == "HIGH"]
med  = [m for p, t, m in RISK if t == "MEDIUM"]
low  = [m for p, t, m in RISK if t == "LOW"]

if score >= 60 or crit:
    band, banner = "CRITICAL", ">>> CRITICAL - almost certainly MALICIOUS / PHISHING <<<"
elif score >= 35:
    band, banner = "DANGEROUS", ">>> DANGEROUS - strong phishing/scam indicators <<<"
elif score >= 15:
    band, banner = "SUSPICIOUS", ">>> SUSPICIOUS - treat with caution <<<"
else:
    band, banner = "LIKELY SAFE", ">>> No strong red flags found <<<"

print("   RISK SCORE : " + str(score) + "   ->   " + band)
print("   " + banner)
print()
def dump(title, arr, mark):
    if arr:
        print("   " + title + " (" + str(len(arr)) + "):")
        for m in arr: print("      " + mark + " " + m)
        print()
dump("CONFIRMED / CRITICAL signals", crit, "[X]")
dump("HIGH-risk signals", high, "[!]")
dump("MEDIUM-risk signals", med, "[-]")
dump("LOW-risk / minor notes", low, "[.]")
if EVIDENCE:
    print("   EVIDENCE for a cybercrime report (cybercrime.gov.in / 1930):")
    for e in EVIDENCE: print("      -> " + e)
    print()

if band in ("CRITICAL", "DANGEROUS"):
    print("   >>> DO NOT open this link, and NEVER enter password, OTP, card, UPI,")
    print("       or personal details. Report it.")
elif band == "SUSPICIOUS":
    print("   >>> Be very careful. Do not log in or pay. Verify the site independently.")
else:
    print("   >>> No strong red flags - but this is NOT a 100% guarantee of safety.")
print()
print("  * GOLDEN RULE (always, even if a link looks safe):")
print("  * NEVER enter passwords, OTP, card, or UPI details from a link someone SENT you.")
print("  * Open the official app/website yourself instead.")
print("=" * 64)

# ================================================================ HTML DASHBOARD (--html)
def _esc(s):
    return (str(s).replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
            .replace('"',"&quot;"))

def write_report_html(d, raw_text):
    band = d.get("band", "LIKELY SAFE")
    score = d.get("score", 0)
    COL = {"CRITICAL":"#ff5a52", "DANGEROUS":"#ff8c42", "SUSPICIOUS":"#ffc23f",
           "LIKELY SAFE":"#35d98a"}
    accent = COL.get(band, "#35d98a")
    ring_pct = min(score, 100)
    import math
    R = 84; C = 2 * math.pi * R
    off = C * (1 - ring_pct / 100.0)

    # reputation tiles
    def rep_badge(label, state):
        m = {"clean":("&#10003;", "#35d98a"), "flagged":("&#10007;", "#ff5a52"),
             "blocked":("&#10007;", "#ff5a52"), "skip":("&#8211;", "#9A5A20"),
             "n/a":("&#8211;", "#9A5A20")}
        ic, col = m.get(state, ("&#8211;", "#9A5A20"))
        return ("<span class='rb'><b style='color:" + col + "'>" + ic + "</b> " + label + "</span>")

    reps = ("<div class='reprow'>" +
            rep_badge("VirusTotal", d.get("vt","skip")) +
            rep_badge("Safe Browsing", d.get("gsb","skip")) +
            rep_badge("DNS blocklists", d.get("dns_block","n/a")) + "</div>")

    # fact tiles
    def fact(lbl, val, sub=""):
        sub = ("<div class='fsub'>" + _esc(sub) + "</div>") if sub else ""
        return ("<div class='fact'><div class='flbl'>" + lbl + "</div><div class='fval'>" +
                _esc(val) + "</div>" + sub + "</div>")
    age = d.get("age_days")
    if age is None:
        age_val, age_sub = "unknown", "whois hidden / not found"
    else:
        yrs = round(age / 365.0, 1)
        age_val = ("~" + str(age) + " days") if age < 400 else (str(yrs) + " yrs")
        age_sub = ("BRAND NEW - red flag" if age < 90 else ("under 1 yr" if age < 365 else str(yrs) + " years old"))
    facts = (fact("Domain age", age_val, age_sub) +
             fact("Registrar", d.get("registrar","unknown")) +
             fact("Server IP", (d.get("ips") or ["-"])[0], d.get("geo","")) +
             fact("Hosting", d.get("isp","-")) +
             fact("HTTPS / TLS", "valid" if d.get("ssl_ok") else "MISSING",
                  d.get("ssl_issuer","") if d.get("ssl_ok") else "no certificate") +
             fact("TLD", "." + d.get("tld","?"), "high-abuse!" if d.get("tld_bad") else "ok"))

    # redirect chain diagram
    redir = ""
    if d.get("redirects"):
        hops = [d.get("host","")]
        for r in d["redirects"]:
            h = urlparse(r if r.startswith("http") else "http://" + r).hostname or r
            hops.append(h)
        seen = []
        for h in hops:
            if not seen or seen[-1] != h: seen.append(h)
        pills = ("<span class='arrow'>&#8594;</span>").join(
            "<span class='hop'>" + _esc(h) + "</span>" for h in seen)
        warn = ("<div class='rwarn'>&#9888; ends on a DIFFERENT domain</div>"
                if d.get("final_diff") else "")
        redir = ("<div class='card'><div class='ctitle'>Redirect chain</div>"
                 "<div class='chain'>" + pills + "</div>" + warn + "</div>")

    # signals - every point is its own rectangular card, laid out in a grid
    def sig_cards(arr, col, tier):
        return "".join("<div class='scard' style='border-left-color:" + col + "'>"
                       "<span class='stag' style='color:" + col + "'>" + tier + "</span>" +
                       _esc(m) + "</div>" for m in arr)
    body_cards = (sig_cards(d.get("crit",[]), "#ff5a52", "CRITICAL") +
                  sig_cards(d.get("high",[]), "#ff8c42", "HIGH") +
                  sig_cards(d.get("med",[]), "#ffc23f", "MEDIUM") +
                  sig_cards(d.get("low",[]), "#9A5A20", "MINOR"))
    if body_cards:
        signals = "<div class='ctitle'>Why &mdash; signals found</div><div class='sgrid'>" + body_cards + "</div>"
    else:
        signals = "<div class='clean'>&#10003; No risk signals detected across all checks.</div>"

    # evidence
    evid = ""
    if d.get("evidence"):
        evid = ("<div class='card evid'><div class='ctitle'>&#9888; Evidence (report to cybercrime.gov.in / 1930)</div>"
                + "".join("<div class='eitem'>" + _esc(e) + "</div>" for e in d["evidence"]) + "</div>")

    sev = d.get("crit",[]), d.get("high",[]), d.get("med",[]), d.get("low",[])
    chips = ("<div class='chips'>"
             "<span class='chip c-crit'>" + str(len(sev[0])) + " critical</span>"
             "<span class='chip c-high'>" + str(len(sev[1])) + " high</span>"
             "<span class='chip c-med'>" + str(len(sev[2])) + " medium</span>"
             "<span class='chip c-low'>" + str(len(sev[3])) + " low</span></div>")

    advice = {"CRITICAL":"DO NOT open. Never enter password, OTP, card or UPI details.",
              "DANGEROUS":"Do not log in or pay. Strong scam indicators present.",
              "SUSPICIOUS":"Be very careful. Verify the site independently before trusting it.",
              "LIKELY SAFE":"No strong red flags - but this is not a 100% guarantee."}[band]

    html = """<!doctype html><html><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Link Report</title><style>
*{box-sizing:border-box;margin:0;padding:0}
:root{--amber:#F0902E;--bright:#FFB25A;--dim:#9A5A20;--ink:#E8C9A0;
 --bg:#0a0603;--card:rgba(20,12,6,0.72);--line:rgba(240,144,46,0.22);--mono:'SF Mono','Menlo',ui-monospace,monospace}
body{font:13px/1.4 var(--mono);background:var(--bg);
 color:var(--ink);padding:14px;-webkit-font-smoothing:antialiased}
.top{display:flex;flex-wrap:wrap;gap:6px;align-items:baseline}
.top .u{font-size:11px;color:var(--dim);word-break:break-all}
.host{font-size:17px;font-weight:700;color:var(--bright);letter-spacing:.3px;word-break:break-all}
.hero{display:flex;gap:16px;align-items:center;background:var(--card);
 border:1px solid var(--line);border-radius:14px;padding:14px;margin:10px 0}
.gauge{position:relative;flex:0 0 118px;width:118px;height:118px}
.gauge svg{width:100%;height:100%;transform:rotate(-90deg)}
.gc{position:absolute;inset:0;display:flex;flex-direction:column;align-items:center;justify-content:center}
.gscore{font-size:32px;font-weight:800;line-height:1;color:@@ACCENT@@}
.gmax{font-size:9px;color:var(--dim);margin-top:2px;text-transform:uppercase;letter-spacing:1px}
.hmeta{flex:1;min-width:180px}
.band{font-size:22px;font-weight:800;color:@@ACCENT@@;letter-spacing:.4px}
.advice{margin-top:5px;color:var(--ink);font-size:12.5px;opacity:.92}
.chips{margin-top:9px;display:flex;gap:6px;flex-wrap:wrap}
.chip{font-size:11px;font-weight:600;padding:3px 9px;border-radius:20px;
 background:rgba(240,144,46,0.06);border:1px solid var(--line)}
.c-crit{color:#ff5a52}.c-high{color:#ff8c42}.c-med{color:#ffc23f}.c-low{color:var(--dim)}
.reprow{display:flex;gap:8px;flex-wrap:wrap;margin:10px 0}
.rb{flex:1;min-width:120px;text-align:center;background:var(--card);border:1px solid var(--line);
 border-radius:10px;padding:8px 6px;font-size:12px;color:var(--ink)}
.rb b{font-size:14px;margin-right:3px}
.grid{display:grid;grid-template-columns:repeat(3,1fr);gap:8px;margin:10px 0}
.fact{background:var(--card);border:1px solid var(--line);border-radius:10px;padding:9px 11px}
.flbl{font-size:10px;text-transform:uppercase;letter-spacing:.5px;color:var(--dim)}
.fval{font-size:13.5px;font-weight:700;color:var(--bright);margin-top:2px;word-break:break-word}
.fsub{font-size:11px;color:var(--ink);opacity:.7;margin-top:1px}
.card{background:var(--card);border:1px solid var(--line);border-radius:10px;padding:10px 12px;margin:10px 0}
.ctitle{font-size:11px;font-weight:700;color:var(--amber);margin:12px 0 6px;text-transform:uppercase;letter-spacing:.7px}
.chain{display:flex;flex-wrap:wrap;gap:6px;align-items:center}
.hop{background:rgba(240,144,46,0.07);border:1px solid var(--line);border-radius:7px;padding:3px 8px;font-size:12px;color:var(--ink)}
.arrow{color:var(--dim)}
.rwarn{margin-top:7px;color:#ff8c42;font-weight:600;font-size:12px}
.sgrid{display:grid;grid-template-columns:repeat(2,1fr);gap:8px}
.scard{background:var(--card);border:1px solid var(--line);border-left:3px solid;border-radius:9px;
 padding:8px 11px;font-size:12px;line-height:1.35;color:var(--ink)}
.stag{display:block;font-size:9px;font-weight:700;letter-spacing:.7px;margin-bottom:3px}
.clean{background:rgba(53,217,138,0.08);border:1px solid rgba(53,217,138,0.35);color:#5fe0a3;border-radius:10px;padding:14px;text-align:center;font-weight:600;font-size:14px}
.evid{margin-top:10px}
.evid .eitem{background:rgba(255,90,82,0.08);border:1px solid rgba(255,90,82,0.35);border-radius:7px;padding:6px 10px;margin-top:5px;font-size:12px;color:#ffb0a8}
details{margin-top:12px;background:rgba(20,12,6,0.5);border:1px solid var(--line);border-radius:10px}
summary{cursor:pointer;padding:10px 14px;font-weight:600;color:var(--amber);list-style:none;font-size:12px}
summary::-webkit-details-marker{display:none}
summary:before{content:"\\25B8 ";color:@@ACCENT@@}
details[open] summary:before{content:"\\25BE "}
pre{padding:0 14px 14px;overflow-x:auto;font:11px/1.45 var(--mono);color:var(--ink);opacity:.85;white-space:pre-wrap;word-break:break-word}
.foot{margin-top:12px;padding:10px 14px;background:rgba(240,144,46,0.06);border:1px solid var(--line);border-radius:10px;color:var(--bright);font-size:11.5px;line-height:1.45}
.foot b{color:var(--amber)}
::-webkit-scrollbar{width:11px;height:11px}
::-webkit-scrollbar-track{background:rgba(10,6,3,0.85);border-left:1px solid var(--line)}
::-webkit-scrollbar-thumb{background:linear-gradient(var(--amber),var(--dim));border-radius:8px;
 border:2px solid rgba(10,6,3,0.85);min-height:40px}
::-webkit-scrollbar-thumb:hover{background:var(--bright)}
::-webkit-scrollbar-corner{background:transparent}
html{scrollbar-color:var(--amber) rgba(10,6,3,0.85);scrollbar-width:thin}
@media(max-width:560px){.grid{grid-template-columns:repeat(2,1fr)}.hero{gap:12px}}
</style></head><body>
<div class="top"><span class="host">@@HOST@@</span></div>
<div class="top"><span class="u">@@URL@@</span></div>
<div class="hero">
 <div class="gauge">
  <svg width="200" height="200" viewBox="0 0 200 200">
   <circle cx="100" cy="100" r="@@R@@" fill="none" stroke="rgba(240,144,46,0.14)" stroke-width="16"/>
   <circle cx="100" cy="100" r="@@R@@" fill="none" stroke="@@ACCENT@@" stroke-width="16"
    stroke-linecap="round" stroke-dasharray="@@C@@" stroke-dashoffset="@@OFF@@"/>
  </svg>
  <div class="gc"><div class="gscore">@@SCORE@@</div><div class="gmax">risk score</div></div>
 </div>
 <div class="hmeta">
  <div class="band">@@BAND@@</div>
  <div class="advice">@@ADVICE@@</div>
  @@CHIPS@@
 </div>
</div>
@@REPS@@
<div class="grid">@@FACTS@@</div>
@@REDIR@@
@@SIGNALS@@
@@EVID@@
<details><summary>Full technical report (all 16 checks)</summary><pre>@@RAWTEXT@@</pre></details>
<div class="foot"><b>Golden rule:</b> never enter passwords, OTP, card or UPI details from a
link someone sent you - open the official app/website yourself instead.</div>
</body></html>"""
    # token replacement (NOT %-formatting: the CSS is full of %, {, } which would collide)
    repl = {"@@ACCENT@@": accent, "@@HOST@@": _esc(d.get("host_uni", d.get("host",""))),
            "@@URL@@": _esc(d.get("url","")), "@@R@@": str(R),
            "@@C@@": ("%.1f" % C), "@@OFF@@": ("%.1f" % off), "@@SCORE@@": str(score),
            "@@BAND@@": _esc(band), "@@ADVICE@@": _esc(advice), "@@CHIPS@@": chips,
            "@@REPS@@": reps, "@@FACTS@@": facts, "@@REDIR@@": redir, "@@SIGNALS@@": signals,
            "@@EVID@@": evid, "@@RAWTEXT@@": _esc(raw_text)}
    for k, v in repl.items():
        html = html.replace(k, v)
    out = "/tmp/vyom-linkreport-" + str(int(datetime.now().timestamp())) + ".html"
    open(out, "w", encoding="utf-8").write(html)
    return out


def _update_index(base, d, folder, money_count):
    """Systematic log of every reportable link, DEDUPED by URL. index.json = source of truth;
    index.txt = human-readable table (like the wifi log). Re-checking a link updates its row."""
    idxj = os.path.join(base, "index.json")
    db = {}
    if os.path.exists(idxj):
        try: db = json.load(open(idxj, encoding="utf-8"))
        except Exception: db = {}
    now = datetime.now().strftime("%Y-%m-%d %H:%M")
    u = d.get("url", "")
    e = db.get(u, {"first": now, "count": 0})
    e.update(last=now, count=int(e.get("count", 0)) + 1, verdict=d.get("band"),
             score=d.get("score"), ip=((d.get("ips") or ["-"])[0]),
             folder=os.path.basename(folder), money=money_count)
    e.setdefault("first", now)
    db[u] = e
    try: json.dump(db, open(idxj, "w", encoding="utf-8"), indent=2, ensure_ascii=False)
    except Exception: pass
    rows = sorted(db.items(), key=lambda kv: kv[1].get("last", ""), reverse=True)
    L = ["VYOM  LINK-CHECK  LOG      %d link(s)      updated %s" % (len(db), now), "=" * 118,
         "%-16s  %-11s  %4s  %-15s  %4s  %-3s  %s" % ("LAST CHECKED", "VERDICT", "RISK", "SERVER IP", "SEEN", "$", "URL"),
         "-" * 118]
    for url_, ent in rows:
        L.append("%-16s  %-11s  %4s  %-15s  %4d  %-3d  %s" % (
            ent.get("last", ""), (ent.get("verdict") or "")[:11], str(ent.get("score", "")),
            str(ent.get("ip") or "-")[:15], int(ent.get("count", 0)), int(ent.get("money", 0)), url_[:80]))
    L += ["", "$ = money-trail items (UPI/phone/wallet).  Full evidence per link is in its folder."]
    try: open(os.path.join(base, "index.txt"), "w", encoding="utf-8").write("\n".join(L) + "\n")
    except Exception: pass


def write_evidence_bundle(d, raw_text, page_html):
    """Save a filing-ready evidence pack to ~/vyom-workspace/reports/<ts>-<host>/. All LEGAL passive OSINT
    (public DNS/WHOIS/IP + the page's own contents). Returns (folder, {name: path})."""
    import hashlib as _hl
    ts = datetime.now()
    safe = re.sub(r"[^A-Za-z0-9.-]", "_", (d.get("host", "") or "site"))[:40] or "site"
    # folder keyed by the URL (stable) so re-checking the SAME link UPDATES its folder instead of
    # piling up dated copies. Different URL/path on the same host -> different 8-char hash suffix.
    key = _hl.sha1((d.get("url", "") or "").encode()).hexdigest()[:8]
    base = os.path.join(os.environ.get("VYOM_WORKSPACE") or os.path.expanduser("~/ALPHAP/ultron/runtime/vyom-workspace"), "reports")
    folder = os.path.join(base, safe + "-" + key)
    os.makedirs(folder, exist_ok=True)
    ph = page_html or ""
    upis = sorted(set(re.findall(r"\b[\w.\-]{2,}@(?:okhdfcbank|okaxis|oksbi|okicici|ybl|paytm|apl|ibl|axl|upi)\b", ph)))
    phones = sorted(set(re.findall(r"\b(?:\+91[\-\s]?)?[6-9]\d{9}\b", ph)))
    wallets = sorted(set(re.findall(r"\b(?:0x[a-fA-F0-9]{40}|bc1[a-z0-9]{20,}|[13][a-km-zA-HJ-NP-Z1-9]{25,34})\b", ph)))
    emails = sorted(set(e for e in re.findall(r"[\w.\-]+@[\w.\-]+\.[a-z]{2,}", ph, re.I) if e not in upis))
    j = lambda x: ", ".join(x) if x else "(none found)"
    evj = {
        "captured_ist": ts.strftime("%Y-%m-%d %H:%M:%S"), "tool": "Vyom checklink",
        "url": d.get("url"), "host": d.get("host"), "registered_domain": d.get("regdom"),
        "verdict": d.get("band"), "risk_score": d.get("score"),
        "server_ips": d.get("ips", []), "geo": d.get("geo"), "isp": d.get("isp"), "asn": d.get("asn"),
        "registrar": d.get("registrar"), "domain_created": d.get("created"), "domain_age_days": d.get("age_days"),
        "final_url": d.get("final"), "redirect_chain": d.get("redirects", []),
        "reputation": {"virustotal": d.get("vt"), "safe_browsing": d.get("gsb"), "dns_blocklists": d.get("dns_block")},
        "money_trail": {"upi_ids": upis, "phone_numbers": phones, "crypto_wallets": wallets}, "emails": emails,
        "signals": {"critical": d.get("crit", []), "high": d.get("high", []), "medium": d.get("med", []), "low": d.get("low", [])},
    }
    files = {}
    def w(name, content):
        p = os.path.join(folder, name); open(p, "w", encoding="utf-8").write(content); files[name] = p
    w("evidence.json", json.dumps(evj, indent=2, ensure_ascii=False))
    w("analysis.txt", raw_text)
    if ph.strip():
        w("page-snapshot.html", ph)
    complaint = "\n".join([
        "CYBERCRIME COMPLAINT - PHISHING / ONLINE FINANCIAL FRAUD",
        "File at: https://cybercrime.gov.in     Helpline: 1930",
        "Captured: " + evj["captured_ist"] + " IST by Vyom link checker",
        "",
        "1) SUSPECT WEBSITE",
        "   URL      : " + str(d.get("url")),
        "   Domain   : " + str(d.get("regdom")),
        "   Verdict  : " + str(d.get("band")) + " (risk score " + str(d.get("score")) + ")",
        "",
        "2) MONEY TRAIL  (most actionable - please trace / freeze)",
        "   UPI IDs        : " + j(upis),
        "   Phone numbers  : " + j(phones),
        "   Crypto wallets : " + j(wallets),
        "",
        "3) INFRASTRUCTURE",
        "   Server IP      : " + j(d.get("ips", [])),
        "   Hosting / geo  : " + str(d.get("geo") or "-") + "   ISP: " + str(d.get("isp") or "-") + "   " + str(d.get("asn") or ""),
        "   (this is the HOSTING server location, not necessarily the operator's)",
        "   Registrar      : " + str(d.get("registrar") or "-"),
        "   Domain created : " + str(d.get("created") or "-") + "  (age ~" + (str(d.get("age_days")) if d.get("age_days") is not None else "?") + " days)",
        "   Final URL      : " + str(d.get("final") or d.get("url")),
        "   Redirects      : " + j(d.get("redirects", [])),
        "",
        "4) THREAT-INTEL CONFIRMATION",
        "   VirusTotal           : " + str(d.get("vt")),
        "   Google Safe Browsing : " + str(d.get("gsb")),
        "   DNS blocklists       : " + str(d.get("dns_block")),
        "",
        "5) INTENT TO DEFRAUD (what the page tried to collect)",
        "   " + ("; ".join((d.get("crit", []) + d.get("high", []))) or "see analysis.txt"),
        "",
        "6) EVIDENCE FILES IN THIS FOLDER (integrity hashes in evidence-manifest.txt)",
        "   report.html, analysis.txt, page-snapshot.html, evidence.json",
        "",
        "PLEASE ATTACH: a screenshot of the original SMS / WhatsApp / email showing the",
        "sender's number or ID and the date & time you received it.",
    ])
    w("complaint.txt", complaint)
    _update_index(base, d, folder, len(upis) + len(phones) + len(wallets))
    return folder, files


if HTML_MODE:
    _text = sys.stdout.getvalue()
    sys.stdout = _real_stdout
    D["score"] = score; D["band"] = band
    D["crit"] = crit; D["high"] = high; D["med"] = med; D["low"] = low
    D["evidence"] = EVIDENCE
    _page = html if isinstance(html, str) else ""
    try:
        _bundle = ""
        _path = write_report_html(D, _text)
        # anything worth reporting -> save a full, filing-ready evidence bundle and keep report.html in it
        if band != "LIKELY SAFE":
            import hashlib, shutil
            _folder, _files = write_evidence_bundle(D, _text, _page)
            _dest = os.path.join(_folder, "report.html")
            shutil.copy(_path, _dest); _files["report.html"] = _dest
            _man = ["Vyom evidence manifest", "captured: " + datetime.now().strftime("%Y-%m-%d %H:%M:%S") + " IST",
                    "verdict: " + band + " (risk " + str(score) + ")", ""]
            for _n in sorted(_files):
                try: _man.append("%-20s SHA256 %s" % (_n, hashlib.sha256(open(_files[_n], "rb").read()).hexdigest()))
                except Exception: pass
            open(os.path.join(_folder, "evidence-manifest.txt"), "w").write("\n".join(_man) + "\n")
            _bundle = _folder; _path = _dest
        print("Link safety report ready - verdict: " + band + " (risk score " + str(score) + ")")
        # marker: report.html path + original url + evidence-bundle folder (empty if nothing to report)
        print("VYOM_LINKREPORT\t" + _path + "\t" + url + "\t" + _bundle)
    except Exception as e:
        print(_text)
        print("(report render error: " + str(e) + ")")
