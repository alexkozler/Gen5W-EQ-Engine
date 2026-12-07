#!/usr/bin/env python3
"""Checks a NEMESIS.data the way NEMESIS's own parser does (native/ini.c, native/meta.c), so a
package that NEMESIS would refuse ("invalid package metadata") fails the build instead.
Also checks that the changelog line was written for this package-version (tests/meta/changelog_for.txt
records the version it was accepted for; after writing a new line: check_meta.py --accept <NEMESIS.data>).
Usage: check_meta.py [--accept] <NEMESIS.data>"""
import os, re, sys

ACCEPT = "--accept" in sys.argv[1:]
ARGS = [a for a in sys.argv[1:] if a != "--accept"]
CL_FOR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "changelog_for.txt")

SHORT_MAX, DETAIL_MAX = 64, 256            # nemesis.h META_SHORT_MAX, META_DETAIL_MAX
SIZES = {"id": 96, "type": 80, "package-version": 32, "depends": 512, "os": 256, "models": 256}

def parse(text):
    # key=value; a value starting with '"' runs to the next unescaped '"' (\" and \\ escapes).
    sec, out, i, n = None, {}, 0, len(text)
    lines = text.replace("\r\n", "\n").replace("\r", "\n")
    pos = 0
    while pos < len(lines):
        end = lines.find("\n", pos)
        if end < 0: end = len(lines)
        line = lines[pos:end].strip()
        if line.startswith("[") and line.endswith("]"):
            sec = line[1:-1].strip(); pos = end + 1; continue
        if not line or line[0] in "#;" or "=" not in line:
            pos = end + 1; continue
        k = line.split("=", 1)[0].strip()
        vstart = lines.index("=", pos) + 1
        while vstart < len(lines) and lines[vstart] in " \t": vstart += 1
        if vstart < len(lines) and lines[vstart] == '"':
            j, buf = vstart + 1, []
            while True:
                if j >= len(lines): sys.exit("unterminated quoted value for %s" % k)
                c = lines[j]; j += 1
                if c == '"': break
                if c == "\\" and j < len(lines) and lines[j] in '"\\': c = lines[j]; j += 1
                buf.append(c)
            v = "".join(buf)
            end = lines.find("\n", j)
            if end < 0: end = len(lines)
        else:
            v = lines[vstart:end].rstrip()
        out[(sec, k)] = v
        pos = end + 1
    return out

m = parse(open(ARGS[0], encoding="utf-8").read())
get = lambda k: m.get(("nemesis", k))
errs = []
if not get("id"): errs.append("missing id")
# (NEMESIS 1.17) a descriptor newer than the running NEMESIS reads is refused even with the risk
# accepted; 1.2 is the newest one 1.17.1 reads (1.17.2 and later read 1.3; 1.16 reads 1.2 too,
# ignoring favicon)
ver = get("version") or "1.0"
if not re.fullmatch(r"\d+(\.\d+)*", ver): errs.append("bad version=%s" % ver)
elif [int(x) for x in ver.split(".")] + [0] * 3 > [1, 2] + [0] * (len(ver.split(".")) + 1): errs.append("version=%s is newer than NEMESIS 1.17.1 reads (1.2)" % ver)
# (0.8.7) changelog: "What's new" in NEMESIS Package Manager (1.17.2 and later; older ones ignore it).
# NEMESIS refuses the package over 64 characters. EQ Engine's rule: every build has one, one line
# on what changed since the last released version, written for that version.
cl = get("changelog")
if not cl or not cl.strip(): errs.append("changelog is missing: one line on what changed since the last release")
elif len(cl) > SHORT_MAX: errs.append("changelog is %d characters (max %d)" % (len(cl), SHORT_MAX))
elif "\n" in cl: errs.append("changelog must be one line")
fav = get("favicon")
if fav and (fav.startswith("/") or ".." in fav or "\\" in fav): errs.append("favicon must be a path inside the package: %s" % fav)
pv = get("package-version")
if pv and not re.fullmatch(r"\d+(\.\d+)*", pv): errs.append("package-version must be dotted numbers: %s" % pv)
if get("short-desc") and len(get("short-desc")) > SHORT_MAX: errs.append("short-desc is %d characters (max %d)" % (len(get("short-desc")), SHORT_MAX))
if get("detailed-desc") and len(get("detailed-desc")) > DETAIL_MAX: errs.append("detailed-desc is %d characters (max %d)" % (len(get("detailed-desc")), DETAIL_MAX))
for k, cap in SIZES.items():
    v = get(k)
    if v and len(v.encode()) >= cap: errs.append("%s is too long (%d bytes, max %d)" % (k, len(v.encode()), cap - 1))
if errs:
    sys.exit("NEMESIS.data would be refused: " + "; ".join(errs))
# EQ Engine's own rule (NEMESIS would take it): the line must have been written for this version, so a
# version bump fails the build until the changelog is rewritten and accepted
try: done = open(CL_FOR, encoding="utf-8").read().strip()
except OSError: done = ""
if not ACCEPT and pv and done != pv:
    sys.exit("changelog not written for this version: it was accepted for %s, the package is %s. Write the line "
             "for %s (what changed since the last release), then run tests/meta/check_meta.py --accept "
             "pkg/NEMESIS.data" % (done or "no version", pv, pv))
if ACCEPT and pv:
    with open(CL_FOR, "w", encoding="utf-8", newline="\n") as f: f.write(pv + "\n")
    print("changelog accepted for %s: %s" % (pv, cl))
print("NEMESIS.data ok: short-desc %d/%d, detailed-desc %d/%d characters; changelog %d/%d: %s" % (
    len(get("short-desc") or ""), SHORT_MAX, len(get("detailed-desc") or ""), DETAIL_MAX,
    len(cl), SHORT_MAX, cl))
