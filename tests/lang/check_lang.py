#!/usr/bin/env python3
"""The app's texts (app/res/values*/): every language has every text, with the same placeholders; every text
the code names exists and every text is used; no text is left in the code where texts are shown; said.xml's
texts are ones the scripts or the code say; and no English text changed since its translations were last brought up
to date (tests/lang/english.txt). Run by the build: python3 tests/lang/check_lang.py [repository]

After changing an English text, change it in every language too, then record that with
    python3 tests/lang/check_lang.py --accept [repository]
(it writes tests/lang/english.txt; the build fails until then)."""
import glob
import hashlib
import os
import re
import sys
import xml.etree.ElementTree as ET

ACCEPT = "--accept" in sys.argv[1:]
ARGS = [a for a in sys.argv[1:] if a != "--accept"]
ROOT = ARGS[0] if ARGS else os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..")
LOCK = os.path.join(ROOT, "tests", "lang", "english.txt")
RES = os.path.join(ROOT, "app", "res")
SRC = os.path.join(ROOT, "app", "src", "com", "eqengine", "app")
LANGS = ["ko", "fr", "es"]
bad = []


def esc(m):
    c = m.group(1)
    if c[0] == "u" and len(c) == 5:
        return chr(int(c[1:], 16))
    return {"n": "\n", "t": "\t"}.get(c, c)


def unescape(t):
    """A text as aapt reads it."""
    t = re.sub(r"\s+", " ", t.strip())
    if len(t) > 1 and t[0] == '"' and t[-1] == '"':
        t = t[1:-1]
    return re.sub(r"\\(u[0-9A-Fa-f]{4}|.)", esc, t)


def load(folder):
    out = {}
    for f in sorted(glob.glob(os.path.join(RES, folder, "*.xml"))):
        raw = open(f, encoding="utf-8").read()
        for m in re.finditer(r'<string name="(\w+)"[^>]*>(.*?)</string>', raw, re.S):
            body = m.group(2).strip()
            if not (body.startswith('"') and body.endswith('"')) and "'" in re.sub(r"\\.", "", body):
                bad.append("%s: %s: an apostrophe without a backslash" % (os.path.relpath(f, RES), m.group(1)))
        for e in ET.parse(f).getroot():
            if e.tag != "string":
                bad.append("%s: <%s>" % (f, e.tag))
                continue
            n = e.get("name")
            if n in out:
                bad.append("%s: %s twice" % (folder, n))
            out[n] = (unescape("".join(e.itertext())), e.get("translatable") != "false")
    return out


def holders(t):
    """A text's placeholders, sorted; None when it has some and also a lone %."""
    h = re.findall(r"%[1-9]\$s", t)
    if h and "%" in re.sub(r"%[1-9]\$s|%%", "", t):
        return None
    return sorted(set(h))


def call_end(t, i):
    """From just after an opening bracket: (index after its closing one, [string literals], arguments at depth 1)."""
    depth, quote, lit, lits, args = 1, False, "", [], 1
    while depth > 0 and i < len(t):
        c = t[i]
        if quote:
            if c == "\\":
                lit += t[i:i + 2]
                i += 1
            elif c == '"':
                quote = False
                lits.append(lit)
            else:
                lit += c
        elif c == "'" and t[i:i + 3].endswith("'"):
            i += 2
        elif c == '"':
            quote, lit = True, ""
        elif c in "([{":
            depth += 1
        elif c in ")]}":
            depth -= 1
        elif c == "," and depth == 1:
            args += 1
        i += 1
    return i, lits, args


en = load("values")
for n, (t, _) in en.items():
    h = holders(t)
    if h is None:
        bad.append("values: %s: a lone %% in a text with placeholders" % n)
    elif h != ["%%%d$s" % (i + 1) for i in range(len(h))]:
        bad.append("values: %s: placeholders %s" % (n, h))
    elif not h and "%%" in t:
        bad.append("values: %s: %%%% in a text without placeholders (it is shown as it is)" % n)
trs = {}
for k in LANGS:
    tr = trs[k] = load("values-" + k)
    if not tr:
        continue
    for n, (t, must) in en.items():
        if not must:
            if n in tr:
                bad.append("values-%s: %s is not to be translated" % (k, n))
        elif n not in tr:
            bad.append("values-%s: %s is missing" % (k, n))
        elif holders(tr[n][0]) != holders(t):
            bad.append("values-%s: %s: placeholders %s, English %s" % (k, n, holders(tr[n][0]), holders(t)))
        elif t.strip() and not tr[n][0].strip():
            bad.append("values-%s: %s is empty" % (k, n))
        elif not holders(t) and "%%" in tr[n][0]:
            bad.append("values-%s: %s: %%%% in a text without placeholders" % (k, n))
    for n in tr:
        if n not in en:
            bad.append("values-%s: %s is not in English" % (k, n))

code = {os.path.basename(f): open(f, encoding="utf-8").read() for f in glob.glob(os.path.join(SRC, "*.java"))}


def blank(m):
    return "\n" * m.group(0).count("\n")


def strip(t):
    """The code without its comments (same line numbers)."""
    out, i, q = [], 0, False
    while i < len(t):
        c = t[i]
        if q:
            out.append(c)
            if c == "\\":
                out.append(t[i + 1])
                i += 1
            elif c == '"':
                q = False
        elif c == '"':
            q = True
            out.append(c)
        elif c == "'" and i + 2 < len(t) and (t[i + 2] == "'" or t[i + 1] == "\\"):
            j = t.index("'", i + 2)
            out.append(t[i:j + 1])
            i = j
        elif t.startswith("//", i):
            i = t.find("\n", i) - 1
        elif t.startswith("/*", i):
            j = t.index("*/", i)
            out.append("\n" * t[i:j].count("\n"))
            i = j + 1
        else:
            out.append(c)
        i += 1
    return "".join(out)


plain = {f: strip(t) for f, t in code.items()}
used = set()
for f, t in plain.items():
    for n in re.findall(r"R\.string\.(\w+)", t):
        used.add(n)
        if n != "class" and n not in en:
            bad.append("%s: R.string.%s does not exist" % (f, n))
    for m in re.finditer(r"L\.(?:s|en)\(R\.string\.(\w+)\s*([,)])", t):
        n = m.group(1)
        if n not in en:
            continue
        h = holders(en[n][0]) or []
        given = 0 if m.group(2) == ")" else call_end(t, m.end())[2]
        if given != len(h):
            bad.append("%s: L.s(R.string.%s): %d placeholders, %d arguments" % (f, n, len(h), given))
for n in en:
    if n not in used and not n.startswith("said_") and n != "app_name":
        bad.append("values: %s is not used" % n)

# texts left in the code, where texts are shown
SHOWN = r"(?:Ui\.(?:text|button|chip|card|switchRow|actionRow)|\bsetText|overlay\.(?:show|confirm|prompt|choose|progress|finish)|\btell|\bbegin" \
        r"|headerLine|\bheader|headerButton|headerSwitch|drawText|rootAsync)\("
# what is the same in every language: units, names of files and folders, symbols
SAME = re.compile(r"^[^A-Za-z]*$|^(\W|\d|Hz|kHz|dB|ms|us|s|Q|EQ|x)+$|^ ?(curves|conv|open|restart|save|report|trace|on|off|shot) ?'?$|EQENGINE|^eqengine-")
for f, t in plain.items():
    for m in re.finditer(SHOWN, t):
        if t[m.start() - 5:m.start()].endswith("void "):
            continue
        end, lits, _ = call_end(t, m.end())
        # (a listener's body is inside the call: only what comes before it counts)
        body = t[m.end():end]
        cut = body.find("new ")
        head = call_end(t[m.end():m.end() + cut] + ")", 0)[1] if cut >= 0 else lits
        for s in head:
            if re.search(r"[A-Za-z]{2,}", s) and not SAME.search(s):
                bad.append('%s:%d: "%s" is a text in the code' % (f, t[:m.start()].count("\n") + 1, s[:70]))

# each text of said.xml is said somewhere: its fixed parts are in a script or in the code
src = "\n".join(open(f, encoding="utf-8").read() for f in glob.glob(os.path.join(ROOT, "pkg", "bin", "*.sh"))
                + glob.glob(os.path.join(ROOT, "pkg", "scripts", "*.sh")) + glob.glob(os.path.join(ROOT, "rescue", "*.sh"))) + "\n".join(code.values())
src = re.sub(r"\s+", " ", re.sub(r'"\s*\+\s*"', "", src)).replace('\\"', '"')
for n, (t, _) in en.items():
    if n.startswith("said_"):
        for p in re.split(r"%[1-9]\$s", t.replace("%%", "%") if holders(t) else t):
            p = re.sub(r"\s+", " ", p).strip()
            if len(p) > 3 and p not in src:
                bad.append('values: %s: "%s" is said nowhere' % (n, p))



def sha(t):
    return hashlib.sha1(t.encode("utf-8")).hexdigest()[:10]


# The English each translation was made from: a text whose English changed since then (or a new one) fails the build
# until every language has been brought up to date and --accept has recorded it. A translation still the same as when
# the English was recorded is named, so a forgotten one shows.
now = {n: [sha(t)] + [sha(trs[k][n][0]) if n in trs.get(k, {}) else "-" for k in LANGS]
       for n, (t, must) in sorted(en.items()) if must}
was = {}
if os.path.exists(LOCK):
    for line in open(LOCK, encoding="utf-8"):
        f = line.rstrip("\n").split("\t")
        if len(f) == 2 + len(LANGS) and not line.startswith("#"):
            was[f[0]] = f[1:]
stale = []
for n, h in now.items():
    if n not in was:
        stale.append("%s: new (check it in %s)" % (n, ", ".join(LANGS)))
    elif h[0] != was[n][0]:
        same = [k for i, k in enumerate(LANGS) if h[i + 1] == was[n][i + 1]]
        stale.append("%s: the English changed%s" % (n, "; not changed since in " + ", ".join(same) if same else ""))
stale += ["%s: no longer in English" % n for n in was if n not in now]
if stale and not ACCEPT:
    bad.append("%d texts changed in English since their translations were last brought up to date:" % len(stale))
    bad += ["  " + s for s in stale]
    bad.append("Change them in every language (app/res/values-ko, -fr, -es), then run: python3 tests/lang/check_lang.py --accept")
if ACCEPT and not bad:
    with open(LOCK, "w", encoding="utf-8", newline="\n") as o:
        o.write("# The English each translation was made from (sha1 of each text, en %s). Written by check_lang.py --accept\n"
                "# after the translations were brought up to date; the build fails when the English changes again.\n" % " ".join(LANGS))
        for n, h in now.items():
            o.write("\t".join([n] + h) + "\n")
    print("\n".join("  " + s for s in stale))
    print("recorded %d texts in %s (%d had changed, listed above)" % (len(now), os.path.relpath(LOCK, ROOT), len(stale)))

if bad:
    print("\n".join(bad[:400]))
    print("%d problems in the app's texts" % len(bad))
    sys.exit(1)
have = [k for k in LANGS if os.path.isdir(os.path.join(RES, "values-" + k))]
print("texts ok: %d, in %s" % (len(en), ", ".join(["en"] + have)))
