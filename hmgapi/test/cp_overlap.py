#!/usr/bin/env python3
"""EQ on CarPlay next to Wireless CarPlay + Android Auto: do they touch the same bytes of the factory
libCarPlayAudio.so? EQ Engine's layer (native/cpwatch.c, swap_imports) writes four import-table
slots (pcm_open, pcm_close, pcm_write, pcm_read: R_ARM_JUMP_SLOT relocations) and reads the ELF
header, the program headers' types and addresses, PT_DYNAMIC and what it points to (the dynamic
section, the relocation tables, the dynamic symbols and their names). Wireless's native patches
are hash-only recipes (verify <off> <len> <stock md5> <patched md5> / patch <off> <hex>), applied in
memory in the CarPlay app after the library loads. This checks, on the car's own file:
  1. every recipe's verify regions are the stock bytes (the recipe is for this build),
  2. no patched byte is one the layer writes or reads (above),
  3. no memory page holds both a patched byte and an import slot the layer writes (each side's
     mprotect calls then leave the other's page as it was).
The car's file is read here only (private, never in the repo).
  python3 hmgapi/test/cp_overlap.py <libCarPlayAudio.so> <recipe>...     (exit 0: no overlap)"""
import hashlib
import struct
import sys

PAGE = 4096
WANT = ("pcm_open", "pcm_close", "pcm_write", "pcm_read")
lib_path, recipes = sys.argv[1], sys.argv[2:]
b = open(lib_path, "rb").read()
assert b[:4] == b"\x7fELF" and b[4] == 1 and b[5] == 1, "not a 32-bit little-endian ELF file"
e_phoff, e_shoff = struct.unpack_from("<II", b, 0x1c)
e_phentsize, e_phnum, e_shentsize, e_shnum = struct.unpack_from("<HHHH", b, 0x2a)
ph = [struct.unpack_from("<8I", b, e_phoff + i * e_phentsize) for i in range(e_phnum)]
sh = [struct.unpack_from("<10I", b, e_shoff + i * e_shentsize) for i in range(e_shnum)]


def v2o(v):
    for p in ph:
        if p[0] == 1 and p[2] <= v < p[2] + p[4]:
            return v - p[2] + p[1]
    return None


def o2v(o):
    # a loaded range is mapped in whole pages: bytes past its end on its last page (a recipe's code
    # cave, where the file has room) are at the same distance in memory
    for p in ph:
        if p[0] == 1 and p[1] <= o < (p[1] + p[4] + PAGE - 1) // PAGE * PAGE:
            return o - p[1] + p[2]
    return None


print("file %s md5 %s" % (lib_path.rsplit("/", 1)[-1], hashlib.md5(b).hexdigest()))
# what the layer reads: the ELF header, each program header's p_type/p_offset/p_vaddr (and all of
# PT_DYNAMIC's), the dynamic section and the tables it names (DT_JMPREL, DT_REL, DT_SYMTAB, DT_STRTAB)
reads = [(0, 0x34, "ELF header")]
for i, p in enumerate(ph):
    base = e_phoff + i * e_phentsize
    reads.append((base, 12, "program header %d type/offset/vaddr" % i))
    if p[0] == 2:
        reads.append((base, e_phentsize, "PT_DYNAMIC program header"))
        dyn_off, dyn_size = p[1], p[4]
reads.append((dyn_off, dyn_size, "dynamic section"))
dyn = {}
for k in range(dyn_size // 8):
    tag, val = struct.unpack_from("<iI", b, dyn_off + 8 * k)
    if tag == 0:
        break
    dyn[tag] = val
DT_STRTAB, DT_SYMTAB, DT_STRSZ, DT_REL, DT_RELSZ, DT_JMPREL, DT_PLTRELSZ = 5, 6, 10, 17, 18, 23, 2
strtab, symtab = v2o(dyn[DT_STRTAB]), v2o(dyn[DT_SYMTAB])
reads.append((strtab, dyn[DT_STRSZ], "dynamic names"))
for t, sz, what in ((DT_JMPREL, DT_PLTRELSZ, "PLT relocations"), (DT_REL, DT_RELSZ, "relocations")):
    if t in dyn:
        reads.append((v2o(dyn[t]), dyn[sz], what))
# the import slots the layer writes (and the symbols it reads for them)
slots = {}
for t, sz in ((DT_JMPREL, DT_PLTRELSZ), (DT_REL, DT_RELSZ)):
    if t not in dyn:
        continue
    o0 = v2o(dyn[t])
    for k in range(dyn[sz] // 8):
        r_off, r_info = struct.unpack_from("<II", b, o0 + 8 * k)
        sym, typ = r_info >> 8, r_info & 0xff
        name_off = struct.unpack_from("<I", b, symtab + 16 * sym)[0]
        name = b[strtab + name_off:b.index(b"\0", strtab + name_off)].decode()
        if name in WANT and typ in (21, 22):  # R_ARM_GLOB_DAT, R_ARM_JUMP_SLOT
            slots[name] = r_off
            reads.append((symtab + 16 * sym, 16, "symbol " + name))
print("import slots the layer writes: " + ", ".join("%s 0x%x" % (n, slots[n]) for n in WANT if n in slots))
missing = [n for n in WANT if n not in slots]

bad = 0
patched = []  # (file offset, length, recipe)
for r in recipes:
    target = None
    for line in open(r):
        w = line.split()
        if not w or w[0].startswith("#"):
            continue
        if w[0] == "file":
            target = w[1]
        elif w[0] == "verify":
            off, n = int(w[1], 16), int(w[2])
            h = hashlib.md5(b[off:off + n]).hexdigest()
            if h != w[3]:
                print("FAIL  %s: verify 0x%x/%d is not this file's stock bytes" % (r, off, n))
                bad = 1
        elif w[0] == "patch":
            patched.append((int(w[1], 16), len(bytes.fromhex(w[2])), r.rsplit("/", 1)[-1]))
    if target and not target.endswith("/libCarPlayAudio.so"):
        print("note  %s is for %s, not this library" % (r, target))
print("recipe bytes patched: " + ", ".join("0x%x+%d" % (o, n) for o, n, _ in patched))
for o, n, r in patched:
    for ro, rn, what in reads:
        if o < ro + rn and ro < o + n:
            print("FAIL  %s patches 0x%x+%d, which the layer reads (%s, 0x%x+%d)" % (r, o, n, what, ro, rn))
            bad = 1
    for name, v in slots.items():
        so = v2o(v)
        if so is not None and o < so + 4 and so < o + n:
            print("FAIL  %s patches %s's import slot" % (r, name))
            bad = 1
patch_pages = set()
for o, n, r in patched:
    for x in (o, o + n - 1):
        v = o2v(x)
        if v is not None:
            patch_pages.add(v // PAGE)
slot_pages = {v // PAGE for v in slots.values()}
both = patch_pages & slot_pages
if both:
    print("FAIL  a page holds both patched bytes and an import slot: " + ", ".join("0x%x" % (p * PAGE) for p in sorted(both)))
    bad = 1
print("pages: patched %s, import slots %s" % (sorted("0x%x" % (p * PAGE) for p in patch_pages), sorted("0x%x" % (p * PAGE) for p in slot_pages)))
if missing:
    print("FAIL  no import slot for " + ", ".join(missing))
    bad = 1
print("no overlap" if not bad else "OVERLAP or not provable")
sys.exit(bad)
