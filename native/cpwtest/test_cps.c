/* The CarPlay watch's PC test program, in the place of Dalvik: it loads the watch under the name
   libCarPlayAndroid.so and calls its JNI_OnLoad, as Dalvik does when the app loads its JNI
   library. The watch loads the stand-in factory library (libCarPlayAndroid.car.so), which
   brings the stand-in libCarPlayAudio.so and libtinyalsa.so, and points the audio library's TinyALSA
   imports at itself. Then the audio library plays (cpa_play) and checks that nothing changed in what
   reaches TinyALSA. run.sh checks the watch's notes.

   Usage: test_cps <watch> <copy> normal|failed|guarded|eq <seconds of writes>
     eq:      EQ on CarPlay's music (cpa_eq: the control file from CPE_TEST_CTL, ...)
     normal:  JNI_OnLoad returns the factory library's result, which saw the same JavaVM pointer
     failed:  the factory library is not there: JNI_OnLoad returns -1 (Dalvik then refuses the load)
     guarded: the watch finds another TinyALSA than the one the audio library imports: (after 0.8.7)
              each call is handed on to the audio library's own, and the music still plays
     badphoff, badphnum, baddyn (after 0.7.6): the audio library is loaded first and its headers
              are changed in memory so that they point where it is not loaded (program headers
              elsewhere, too many of them, the dynamic section elsewhere); the watch must leave it
              alone without reading there, and the music still plays
     (after 0.8.7) another package in front of TinyALSA (its stand-in: fake_tap.c):
     tap1:    the audio library was linked with libtap.so ahead of TinyALSA (run.sh's lib dir t1), so its
              pcm_write import holds libtap.so's when the watch comes: the watch hands that call on to it
     tap2:    the same with libtap2.so, whose pcm_open and pcm_close stand in front of TinyALSA's too
     tapafter, tapdirect: after JNI_OnLoad, libtap.so's tap_hook_write (which hands the call on to what
              the import held: the watch) or tap_direct_write (straight to TinyALSA) is put in the
              audio library's pcm_write import
     anon:    before JNI_OnLoad, the pcm_write import is pointed at a page of anonymous memory (no
              library's code): the watch must leave that import alone; the import is put back before
              the music plays
     jit:     the same with an executable mapping of a file that is not a library (a memfd, as Dalvik's
              JIT code is in ashmem)
     taploop: tap1, then libtap.so's pcm_write is put in front of the watch again, handing each call on to
              the watch, which hands it on to libtap.so's pcm_write: no circle */
#define _GNU_SOURCE
#include <dlfcn.h>
#include <elf.h>
#include <link.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <unistd.h>

static int fails;
#define CHECK(c, what)                   \
    do {                                 \
        if (!(c)) {                      \
            fails++;                     \
            printf("  FAIL %s\n", what); \
        } else {                         \
            printf("  ok   %s\n", what); \
        }                                \
    } while (0)

/* the protection of the mapping that holds addr, from /proc/self/maps; -1 if none */
static int prot_of(uintptr_t addr) {
    FILE *f = fopen("/proc/self/maps", "r");
    if (f == NULL) return -1;
    char line[600], perms[8];
    unsigned long s, e;
    int p = -1;
    while (fgets(line, sizeof(line), f) != NULL) {
        if (sscanf(line, "%lx-%lx %7s", &s, &e, perms) != 3) continue;
        if (addr >= s && addr < e) {
            p = (perms[0] == 'r' ? PROT_READ : 0) | (perms[1] == 'w' ? PROT_WRITE : 0) | (perms[2] == 'x' ? PROT_EXEC : 0);
            break;
        }
    }
    fclose(f);
    return p;
}

/* the bad* modes: the audio library loaded before the watch, its first page's headers changed in
   place; *undo puts them back (after JNI_OnLoad, before the music plays) */
static unsigned char g_saved[4096];
static unsigned char *g_hdr;
static size_t g_hlen;

static int spoil(const char *mode) {
    void *a = dlopen("libCarPlayAudio.so", RTLD_NOW);
    if (a == NULL) return 0;
    Dl_info di;
    void *sym = dlsym(a, "cpa_play");
    if (sym == NULL || dladdr(sym, &di) == 0 || di.dli_fbase == NULL) return 0;
    ElfW(Ehdr) *eh = (ElfW(Ehdr) *)di.dli_fbase;
    long pg = sysconf(_SC_PAGESIZE);
    if (pg <= 0 || pg > (long)sizeof(g_saved)) return 0;
    int prot = prot_of((uintptr_t)eh);
    if (prot < 0 || eh->e_phoff + (size_t)eh->e_phnum * sizeof(ElfW(Phdr)) > (size_t)pg) return 0;
    g_hdr = (unsigned char *)eh;
    g_hlen = (size_t)pg;
    memcpy(g_saved, g_hdr, g_hlen);
    if (mprotect(g_hdr, g_hlen, PROT_READ | PROT_WRITE) != 0) return 0;
    ElfW(Phdr) *ph = (ElfW(Phdr) *)(g_hdr + eh->e_phoff);
    int done = 1;
    if (strcmp(mode, "badphoff") == 0) {
        eh->e_phoff = 0x7ff00000; /* far past anything loaded */
    } else if (strcmp(mode, "badphnum") == 0) {
        eh->e_phnum = 0xffff; /* the table would run on past the first page and the file */
    } else {
        done = 0;
        for (int i = 0; i < eh->e_phnum; i++)
            if (ph[i].p_type == PT_DYNAMIC) {
                ph[i].p_vaddr += 0x40000000; /* the dynamic section where nothing is loaded */
                done = 1;
            }
    }
    mprotect(g_hdr, g_hlen, prot);
    return done;
}

/* (after 0.8.7) the audio library's import slot for `name` (x86-64: its JUMP_SLOT or GLOB_DAT
   relocation), found as the dynamic linker sees the library; NULL if none */
struct gs {
    const char *name;
    void **slot;
};

static int gs_cb(struct dl_phdr_info *info, size_t size, void *data) {
    (void)size;
    struct gs *g = data;
    const char *n = info->dlpi_name, *want = "/libCarPlayAudio.so";
    size_t ln = strlen(n), lw = strlen(want);
    if (ln < lw || strcmp(n + ln - lw, want) != 0) return 0;
    const ElfW(Dyn) *dyn = NULL;
    for (int i = 0; i < info->dlpi_phnum; i++)
        if (info->dlpi_phdr[i].p_type == PT_DYNAMIC) dyn = (const ElfW(Dyn) *)(info->dlpi_addr + info->dlpi_phdr[i].p_vaddr);
    if (dyn == NULL) return 1;
    uintptr_t strtab = 0, symtab = 0, jmprel = 0, rela = 0;
    size_t pltsz = 0, relasz = 0;
    for (; dyn->d_tag != DT_NULL; dyn++) {
        switch (dyn->d_tag) {
        case DT_STRTAB: strtab = dyn->d_un.d_ptr; break;
        case DT_SYMTAB: symtab = dyn->d_un.d_ptr; break;
        case DT_JMPREL: jmprel = dyn->d_un.d_ptr; break;
        case DT_PLTRELSZ: pltsz = dyn->d_un.d_val; break;
        case DT_RELA: rela = dyn->d_un.d_ptr; break;
        case DT_RELASZ: relasz = dyn->d_un.d_val; break;
        default: break;
        }
    }
    uintptr_t at[2] = {jmprel, rela};
    size_t sz[2] = {pltsz, relasz};
    for (int t = 0; t < 2; t++) {
        for (size_t o = 0; at[t] != 0 && o + sizeof(ElfW(Rela)) <= sz[t]; o += sizeof(ElfW(Rela))) {
            const ElfW(Rela) *r = (const ElfW(Rela) *)(at[t] + o);
            unsigned type = (unsigned)ELF64_R_TYPE(r->r_info);
            if (type != R_X86_64_JUMP_SLOT && type != R_X86_64_GLOB_DAT) continue;
            const ElfW(Sym) *sy = (const ElfW(Sym) *)symtab + ELF64_R_SYM(r->r_info);
            if (strcmp((const char *)strtab + sy->st_name, g->name) == 0) {
                g->slot = (void **)(info->dlpi_addr + r->r_offset);
                return 1;
            }
        }
    }
    return 1;
}

static void **got_slot(const char *name) {
    struct gs g = {name, NULL};
    dl_iterate_phdr(gs_cb, &g);
    return g.slot;
}

/* writes v into a read-only import slot, as a package that changes it in memory would */
static int set_slot(void **slot, void *v) {
    long pg = sysconf(_SC_PAGESIZE);
    uintptr_t page = (uintptr_t)slot & ~(uintptr_t)(pg - 1);
    int prot = prot_of((uintptr_t)slot);
    if (prot < 0 || mprotect((void *)page, (size_t)pg, prot | PROT_WRITE) != 0) return 0;
    *slot = v;
    mprotect((void *)page, (size_t)pg, prot);
    return 1;
}

static void unspoil(void) {
    if (g_hdr == NULL) return;
    int prot = prot_of((uintptr_t)g_hdr);
    if (prot < 0 || mprotect(g_hdr, g_hlen, PROT_READ | PROT_WRITE) != 0) return;
    memcpy(g_hdr, g_saved, g_hlen);
    mprotect(g_hdr, g_hlen, prot);
}

int main(int argc, char **argv) {
    if (argc < 5) return 2;
    const char *watch = argv[1], *copy = argv[2], *mode = argv[3];
    double secs = atof(argv[4]);
    int bad = strncmp(mode, "bad", 3) == 0;
    void **aslot = NULL, *aorig = NULL, *apage = NULL;
    if (strcmp(mode, "anon") == 0 || strcmp(mode, "jit") == 0) {
        void *a0 = dlopen("libCarPlayAudio.so", RTLD_NOW);
        aslot = a0 != NULL ? got_slot("pcm_write") : NULL;
        if (strcmp(mode, "jit") == 0) {
            int fd = memfd_create("dalvik-jit-code-cache", 0);
            apage = fd >= 0 && ftruncate(fd, 4096) == 0 ? mmap(NULL, 4096, PROT_READ | PROT_EXEC, MAP_SHARED, fd, 0) : MAP_FAILED;
        } else {
            apage = mmap(NULL, 4096, PROT_READ | PROT_EXEC, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
        }
        aorig = aslot != NULL ? *aslot : NULL;
        int sp = aslot != NULL && apage != MAP_FAILED && set_slot(aslot, apage);
        CHECK(sp, "the audio library is loaded first and its pcm_write import pointed at anonymous memory");
        if (!sp) return 1;
    }
    if (bad) {
        int sp = spoil(mode);
        CHECK(sp, "the audio library is loaded first and its headers changed in memory");
        if (!sp) return 1;
    }
    void *h = dlopen(watch, RTLD_NOW);
    CHECK(h != NULL, "the watch loads in place of libCarPlayAndroid.so");
    if (h == NULL) {
        printf("       %s\n", dlerror());
        return 1;
    }
    void *p = dlsym(h, "JNI_OnLoad");
    int (*onload)(void *, void *);
    memcpy(&onload, &p, sizeof(p));
    CHECK(p != NULL, "it has JNI_OnLoad");
    if (p == NULL) return 1;
    void *vm = (void *)0x1234;
    int v = onload(vm, NULL);
    if (bad) unspoil();
    if (aslot != NULL) {
        CHECK(*aslot == apage, "the watch left the import that holds no library's code as it was");
        set_slot(aslot, aorig);
    }
    if (strcmp(mode, "failed") == 0) {
        CHECK(v == -1, "no factory library: JNI_OnLoad returns -1 (Dalvik refuses the load)");
        usleep(400000);
        return fails ? 1 : 0;
    }
    CHECK(v == 0x10006, "JNI_OnLoad returns the factory library's own result (JNI_VERSION_1_6)");
    void *c = dlopen(copy, RTLD_NOW | RTLD_NOLOAD);
    CHECK(c != NULL, "the factory library is loaded (under its own name)");
    if (c != NULL) {
        void *(*vmget)(void);
        int (*calls)(void);
        void *q = dlsym(c, "fake_onload_vm");
        memcpy(&vmget, &q, sizeof(q));
        q = dlsym(c, "fake_onload_calls");
        memcpy(&calls, &q, sizeof(q));
        CHECK(vmget != NULL && vmget() == vm && calls() == 1, "its JNI_OnLoad was called once, with Dalvik's JavaVM");
    }
    void *a = dlopen("libCarPlayAudio.so", RTLD_NOW | RTLD_NOLOAD);
    CHECK(a != NULL, "the audio library came with it");
    if (a == NULL) return 1;
    if (strncmp(mode, "tap", 3) == 0) {
        int (*tap)(const char *, int, int);
        void *e = dlsym(a, "cpa_tap");
        memcpy(&tap, &e, sizeof(e));
        CHECK(e != NULL, "the audio library has the other-package test");
        if (e == NULL) return 1;
        if (strcmp(mode, "tap1") == 0) {
            fails += tap("libtap.so", 1, 0);
        } else if (strcmp(mode, "taploop") == 0) {
            /* the package puts its own pcm_write in front of the watch again, keeping the watch as its next */
            void *t = dlopen("libtap.so", RTLD_NOW | RTLD_NOLOAD);
            void **sl = got_slot("pcm_write");
            void (*setprev)(void *);
            void *sp = t != NULL ? dlsym(t, "tap_set_prev") : NULL;
            void *fn = t != NULL ? dlsym(t, "pcm_write") : NULL;
            memcpy(&setprev, &sp, sizeof(sp));
            int ok = sl != NULL && sp != NULL && fn != NULL;
            if (ok) {
                setprev(*sl);
                ok = set_slot(sl, fn);
            }
            CHECK(ok, "the other package's pcm_write is put in front of the watch again, handing on to it");
            if (!ok) return 1;
            fails += tap("libtap.so", 4, 0);
        } else if (strcmp(mode, "tap2") == 0) {
            fails += tap("libtap2.so", 1, 1);
        } else {
            /* put in front of the watch after it took the import */
            void *t = dlopen("libtap.so", RTLD_NOW);
            void **sl = got_slot("pcm_write");
            void (*setprev)(void *);
            void *sp = t != NULL ? dlsym(t, "tap_set_prev") : NULL;
            void *fn = t != NULL ? dlsym(t, strcmp(mode, "tapafter") == 0 ? "tap_hook_write" : "tap_direct_write") : NULL;
            memcpy(&setprev, &sp, sizeof(sp));
            int ok = sl != NULL && sp != NULL && fn != NULL;
            if (ok) {
                setprev(*sl);
                ok = set_slot(sl, fn);
            }
            CHECK(ok, "the other package's function is put in the audio library's pcm_write import, after the watch");
            if (!ok) return 1;
            fails += tap("libtap.so", strcmp(mode, "tapafter") == 0 ? 2 : 3, 0);
        }
        /* the watch's own thread notes a changed import within a tick */
        usleep(600000);
        return fails ? 1 : 0;
    }
    if (strcmp(mode, "eq") == 0) {
        /* EQ on CarPlay's music (0.7.3): the control file, the streams, the live file */
        int (*eq)(void);
        void *e = dlsym(a, "cpa_eq");
        memcpy(&eq, &e, sizeof(e));
        CHECK(e != NULL, "the audio library has the EQ test");
        if (e != NULL) fails += eq();
        usleep(600000);
        return fails ? 1 : 0;
    }
    int (*play)(double);
    void *q = dlsym(a, "cpa_play");
    memcpy(&play, &q, sizeof(q));
    fails += play(secs);
    /* the watch's own thread writes its notes once per tick */
    usleep(600000);
    return fails ? 1 : 0;
}
