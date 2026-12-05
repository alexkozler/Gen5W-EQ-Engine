/*
 * eqe_shot: a screenshot from the display's own write-back (/dev/wdma), for Screenshot to USB.
 * The write-back copies the screen as the display shows it, so Android Auto's video layer is in
 * it at its real size; Android's screencap draws that layer from its whole buffer and squeezes
 * it. act.sh shot runs this first and falls back to screencap whenever it does not save a picture.
 *
 * How: a buffer from ION's carveout heap (heap 2), its physical address from the head unit's ION
 * driver (its command 8), mapped through ION_IOC_SHARE. The write-back's one-frame request
 * (ioctl 0x9003, 15 words: width, height, pixel format, buffer address at words 2-5) writes one
 * frame of 1920 x 720, 4 bytes a pixel (B, G, R, A), into that buffer. The buffer is filled with
 * a pattern first, so a frame that never came is seen, and a guard after the frame must stay
 * untouched. Only the one-frame request is ever sent.
 *
 * It sends nothing unless all of these hold (exit 2 otherwise, no device opened):
 *  - the kernel build is one this was tested on (/proc/version's FNV-1a 64-bit hash is in
 *    KNOWN): a request read differently by another build could send the frame elsewhere in
 *    memory;
 *  - no process has a camera video device (/dev/video*) open: the rear camera's picture uses
 *    the same display hardware;
 *  - no process has /dev/wdma open.
 *
 * Usage: eqe_shot --check       the checks only (the kernel's hash is printed)
 *        eqe_shot <file.png>    the checks, then one frame saved as an RGB PNG
 * Exit: 0 saved, 1 error, 2 refused, 3 the frame was not written, 4 the write went past the frame.
 * After 3 or 4 act.sh stops using the write-back on this unit.
 *
 * EQE_SHOT_PROC and EQE_SHOT_DEV (default /proc and /dev) are for the PC test; built with
 * EQE_SHOT_FAKE the device calls go to tests/shot/fake_kernel.c.
 */
#define _GNU_SOURCE
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <stdarg.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/mman.h>
#include <time.h>
#include <unistd.h>

#ifdef EQE_SHOT_FAKE
int fk_open(const char *path, int flags);
int fk_ioctl(int fd, unsigned long cmd, void *arg);
void *fk_mmap(size_t len, int prot, int fd);
int fk_munmap(void *p, size_t len);
int fk_close(int fd);
#define D_OPEN(p, f) fk_open(p, f)
#define D_IOCTL(fd, c, a) fk_ioctl(fd, c, a)
#define D_MMAP(len, prot, fd) fk_mmap(len, prot, fd)
#define D_MUNMAP(p, len) fk_munmap(p, len)
#define D_CLOSE(fd) fk_close(fd)
#define BARRIER() __sync_synchronize()
#else
#define D_OPEN(p, f) open(p, f)
#define D_IOCTL(fd, c, a) ioctl(fd, c, a)
#define D_MMAP(len, prot, fd) mmap(NULL, len, prot, MAP_SHARED, fd, 0)
#define D_MUNMAP(p, len) munmap(p, len)
#define D_CLOSE(fd) close(fd)
#if defined(__arm__)
#define BARRIER() __asm__ __volatile__("dsb" ::: "memory")
#else
#define BARRIER() __sync_synchronize()
#endif
#endif

/* kernel builds the write-back was tested on: FNV-1a 64 of /proc/version */
static const uint64_t KNOWN[] = {
    0x125e06e8ef0a2ab4ull,  /* Ioniq 5, NEEV.USA 260903 (2026-12-04) */
#ifdef EQE_SHOT_EXTRA_KERNEL
    EQE_SHOT_EXTRA_KERNEL,
#endif
};

#define W 1920
#define H 720
#define FMT_ARGB8888 12
#define FRAME ((size_t)W * H * 4)       /* 5,529,600 */
#define GUARD ((size_t)65536)           /* after the frame, must stay untouched */
#define ALLOC (FRAME + GUARD)           /* 5,595,136 = 1366 pages */
#define PATTERN 0xA5A5A5A5u

/* ION (Linux 3.18 staging ION, plus the head unit's physical address command) */
struct ion_allocation_data { uint32_t len, align, heap_id_mask, flags; int32_t handle; };
struct ion_fd_data { int32_t handle, fd; };
struct ion_handle_data { int32_t handle; };
struct ion_phys_data { int32_t handle; uint32_t phys, len; };
#define ION_IOC_ALLOC 0xC0144900u
#define ION_IOC_FREE 0xC0044901u
#define ION_IOC_SHARE 0xC0084904u
#define ION_IOC_PHYS 0xC00C4908u
#define ION_HEAP_CARVEOUT_MASK (1u << 2)

/* the write-back's one-frame request */
#define WDMA_IOC_ONE_FRAME 0x9003u
struct wdma_req { uint32_t v[15]; };
enum { RQ_PANEL_W = 0, RQ_PANEL_H = 1, RQ_W = 2, RQ_H = 3, RQ_FMT = 4, RQ_BASE = 5 };

static const char *procdir = "/proc";
static const char *devdir = "/dev";

static double now(void)
{
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return ts.tv_sec + ts.tv_nsec / 1e9;
}

static void say(const char *fmt, ...) __attribute__((format(printf, 1, 2)));
static void say(const char *fmt, ...)
{
    va_list ap;
    va_start(ap, fmt);
    vprintf(fmt, ap);
    va_end(ap);
    putchar('\n');
    fflush(stdout);
}

/* 0 when /proc/version's hash is in KNOWN */
static int kernel_check(void)
{
    char p[512];
    snprintf(p, sizeof p, "%s/version", procdir);
    FILE *f = fopen(p, "r");
    if (!f) { say("refused: cannot read %s: %s", p, strerror(errno)); return 1; }
    uint64_t h = 0xcbf29ce484222325ull;
    int c;
    while ((c = fgetc(f)) != EOF) { h ^= (unsigned char)c; h *= 0x100000001b3ull; }
    fclose(f);
    for (size_t i = 0; i < sizeof KNOWN / sizeof KNOWN[0]; i++)
        if (KNOWN[i] && KNOWN[i] == h) {
            say("kernel build %016llx: tested with the write-back", (unsigned long long)h);
            return 0;
        }
    say("refused: this kernel build (%016llx) has not been tested with the write-back", (unsigned long long)h);
    return 1;
}

/* the name of process <pid> from its stat, "?" if unknown */
static void comm_of(const char *pid, char *name, size_t n)
{
    char p[512], b[256];
    snprintf(name, n, "?");
    snprintf(p, sizeof p, "%s/%s/stat", procdir, pid);
    FILE *f = fopen(p, "r");
    if (!f) return;
    if (fgets(b, sizeof b, f)) {
        char *l = strchr(b, '('), *r = strrchr(b, ')');
        if (l && r && r > l) {
            size_t k = (size_t)(r - l - 1);
            if (k >= n) k = n - 1;
            memcpy(name, l + 1, k);
            name[k] = 0;
        }
    }
    fclose(f);
}

/* 0 when no process has /dev/video* or /dev/wdma open, else 1 (said why) */
static int busy_check(void)
{
    DIR *d = opendir(procdir);
    int busy = 0;
    if (!d) { say("refused: cannot read %s: %s", procdir, strerror(errno)); return 1; }
    struct dirent *e;
    char vid[128], wdma[128];
    snprintf(vid, sizeof vid, "%s/video", devdir);
    snprintf(wdma, sizeof wdma, "%s/wdma", devdir);
    while ((e = readdir(d))) {
        if (e->d_name[0] < '0' || e->d_name[0] > '9') continue;
        char fdp[1024];
        snprintf(fdp, sizeof fdp, "%s/%s/fd", procdir, e->d_name);
        DIR *fd = opendir(fdp);
        if (!fd) continue;
        struct dirent *f;
        while ((f = readdir(fd))) {
            if (f->d_name[0] == '.') continue;
            char lp[2048], t[256];
            snprintf(lp, sizeof lp, "%s/%s", fdp, f->d_name);
            ssize_t k = readlink(lp, t, sizeof t - 1);
            if (k <= 0) continue;
            t[k] = 0;
            const char *why = NULL;
            if (!strncmp(t, vid, strlen(vid))) why = "has a camera video device open";
            else if (!strcmp(t, wdma)) why = "has the write-back open";
            if (why) {
                char name[64];
                comm_of(e->d_name, name, sizeof name);
                say("refused: pid %s (%s) %s: %s", e->d_name, name, why, t);
                busy = 1;
            }
        }
        closedir(fd);
    }
    closedir(d);
    return busy;
}

static void put32(unsigned char *p, uint32_t v)
{
    p[0] = v >> 24; p[1] = v >> 16; p[2] = v >> 8; p[3] = v;
}

static uint32_t crc_table[256];

static uint32_t crc32_add(uint32_t c, const unsigned char *p, size_t n)
{
    if (!crc_table[1])
        for (uint32_t i = 0; i < 256; i++) {
            uint32_t k = i;
            for (int j = 0; j < 8; j++) k = k & 1 ? 0xEDB88320u ^ (k >> 1) : k >> 1;
            crc_table[i] = k;
        }
    c = ~c;
    while (n--) c = crc_table[(c ^ *p++) & 255] ^ (c >> 8);
    return ~c;
}

static int png_chunk(FILE *f, const char *type, const unsigned char *data, uint32_t n)
{
    unsigned char h[8], t[4];
    put32(h, n);
    memcpy(h + 4, type, 4);
    uint32_t c = crc32_add(0, (const unsigned char *)type, 4);
    if (n) c = crc32_add(c, data, n);
    put32(t, c);
    return fwrite(h, 1, 8, f) == 8 && (!n || fwrite(data, 1, n, f) == n) && fwrite(t, 1, 4, f) == 4;
}

/* the frame as an 8-bit RGB PNG (stored deflate blocks: no compression library on the unit) */
static int write_png(const char *path, const unsigned char *px)
{
    size_t rowlen = 1 + (size_t)W * 3, rawlen = rowlen * H;
    size_t nblk = (rawlen + 65534) / 65535;
    size_t zlen = 2 + rawlen + nblk * 5 + 4;
    unsigned char *raw = malloc(rawlen), *z = malloc(zlen);
    if (!raw || !z) { free(raw); free(z); say("out of memory for the PNG"); return -1; }
    for (int y = 0; y < H; y++) {
        unsigned char *o = raw + y * rowlen;
        const unsigned char *s = px + (size_t)y * W * 4;
        *o++ = 0;
        for (int x = 0; x < W; x++, s += 4) {
            *o++ = s[2];
            *o++ = s[1];
            *o++ = s[0];
        }
    }
    unsigned char *q = z;
    *q++ = 0x78;
    *q++ = 0x01;
    uint32_t a1 = 1, a2 = 0;
    for (size_t off = 0; off < rawlen; off += 65535) {
        size_t k = rawlen - off < 65535 ? rawlen - off : 65535;
        *q++ = off + k == rawlen;
        *q++ = k & 255; *q++ = k >> 8;
        *q++ = ~k & 255; *q++ = (~k >> 8) & 255;
        memcpy(q, raw + off, k);
        q += k;
        for (size_t i = 0; i < k; i++) {
            a1 = (a1 + raw[off + i]) % 65521;
            a2 = (a2 + a1) % 65521;
        }
    }
    put32(q, a2 << 16 | a1);
    q += 4;
    free(raw);
    int ok = 0;
    FILE *f = fopen(path, "wb");
    if (f) {
        static const unsigned char sig[8] = { 137, 'P', 'N', 'G', 13, 10, 26, 10 };
        unsigned char ihdr[13];
        put32(ihdr, W);
        put32(ihdr + 4, H);
        ihdr[8] = 8; ihdr[9] = 2; ihdr[10] = 0; ihdr[11] = 0; ihdr[12] = 0;
        ok = fwrite(sig, 1, 8, f) == 8 && png_chunk(f, "IHDR", ihdr, 13)
            && png_chunk(f, "IDAT", z, (uint32_t)(q - z)) && png_chunk(f, "IEND", NULL, 0);
        ok = (fclose(f) == 0) && ok;
    }
    free(z);
    if (!ok) {
        unlink(path);
        say("cannot write %s (the stick may be full or gone)", path);
    }
    return ok ? 0 : -1;
}

/* words still holding the pattern */
static size_t untouched(const volatile uint32_t *p, size_t words)
{
    size_t n = 0;
    for (size_t i = 0; i < words; i++)
        if (p[i] == PATTERN) n++;
    return n;
}

int main(int argc, char **argv)
{
    int check_only = argc == 2 && !strcmp(argv[1], "--check");
    if (argc != 2) {
        fprintf(stderr, "usage: eqe_shot --check | eqe_shot <file.png>\n");
        return 1;
    }
    if (getenv("EQE_SHOT_PROC")) procdir = getenv("EQE_SHOT_PROC");
    if (getenv("EQE_SHOT_DEV")) devdir = getenv("EQE_SHOT_DEV");
    if (kernel_check() || busy_check()) return 2;
    if (check_only) {
        say("checks passed");
        return 0;
    }
    const char *out = argv[1];

    int rc = 1, ion = -1, wd = -1, sfd = -1;
    int32_t handle = 0;
    unsigned char *buf = MAP_FAILED, *px = NULL;
    double ms = 0;
    unsigned pw = 0, ph_ = 0;       /* the panel size the write-back reports */
    char dp[256];

    snprintf(dp, sizeof dp, "%s/ion", devdir);
    ion = D_OPEN(dp, O_RDONLY);
    if (ion < 0) { say("cannot open %s: %s", dp, strerror(errno)); goto done; }
    struct ion_allocation_data al = { ALLOC, 4096, ION_HEAP_CARVEOUT_MASK, 0, 0 };
    if (D_IOCTL(ion, ION_IOC_ALLOC, &al) < 0) {
        say("ION: no %u bytes from the carveout heap: %s", (unsigned)ALLOC, strerror(errno));
        goto done;
    }
    handle = al.handle;
    struct ion_phys_data ph = { handle, 0, 0 };
    if (D_IOCTL(ion, ION_IOC_PHYS, &ph) < 0) { say("ION: no physical address: %s", strerror(errno)); goto done; }
    if (ph.phys == 0 || (ph.phys & 7) || ph.len < ALLOC || ph.phys >= 0xE0000000u
        || ph.phys + (uint64_t)ALLOC > 0xE0000000ull) {
        say("ION: address 0x%08x, length %u: not usable, nothing sent to the write-back", ph.phys, ph.len);
        goto done;
    }
    struct ion_fd_data sh = { handle, -1 };
    if (D_IOCTL(ion, ION_IOC_SHARE, &sh) < 0 || sh.fd < 0) {
        say("ION: cannot share the buffer: %s", strerror(errno));
        goto done;
    }
    sfd = sh.fd;
    buf = D_MMAP(ALLOC, PROT_READ | PROT_WRITE, sfd);
    if (buf == MAP_FAILED) { say("ION: cannot map the buffer: %s", strerror(errno)); goto done; }
    {
        volatile uint32_t *w = (volatile uint32_t *)buf;
        for (size_t i = 0; i < ALLOC / 4; i++) w[i] = PATTERN;
        BARRIER();
        if (untouched(w, ALLOC / 4) != ALLOC / 4) { say("ION: the buffer does not keep what is written"); goto done; }
    }

    snprintf(dp, sizeof dp, "%s/wdma", devdir);
    wd = D_OPEN(dp, O_RDWR);
    if (wd < 0) { say("cannot open %s: %s", dp, strerror(errno)); goto done; }
    struct wdma_req rq;
    memset(&rq, 0, sizeof rq);
    rq.v[RQ_W] = W;
    rq.v[RQ_H] = H;
    rq.v[RQ_FMT] = FMT_ARGB8888;
    rq.v[RQ_BASE] = ph.phys;
    double t1 = now();
    int r = D_IOCTL(wd, WDMA_IOC_ONE_FRAME, &rq);
    int er = errno;
    ms = (now() - t1) * 1000;
    pw = rq.v[RQ_PANEL_W];
    ph_ = rq.v[RQ_PANEL_H];
    D_CLOSE(wd);
    wd = -1;
    if (r < 0) say("write-back: the request failed: %s", strerror(er));

    usleep(100000);
    BARRIER();
    size_t words = FRAME / 4;
    size_t left = untouched((volatile uint32_t *)buf, words);
    size_t gleft = untouched((volatile uint32_t *)(buf + FRAME), GUARD / 4);
    if (left == words) {
        sleep(1);
        BARRIER();
        left = untouched((volatile uint32_t *)buf, words);
        gleft = untouched((volatile uint32_t *)(buf + FRAME), GUARD / 4);
    }
    if (gleft != GUARD / 4) {
        say("write-back: it wrote past the frame (panel %ux%u): not used again on this unit", pw, ph_);
        rc = 4;
        goto done;
    }
    if (left == words) {
        /* kept a while longer: a frame that comes late still lands in memory of our own */
        say("write-back: no frame came (panel %ux%u): not used again on this unit", pw, ph_);
        sleep(3);
        rc = 3;
        goto done;
    }
    /* one copy out of the buffer; the buffer is given back before the stick is written, so a slow
     * stick never keeps it */
    px = malloc(FRAME);
    if (!px) { say("out of memory"); goto done; }
    memcpy(px, buf, FRAME);

done:
    if (wd >= 0) D_CLOSE(wd);
    if (buf != MAP_FAILED) D_MUNMAP(buf, ALLOC);
    if (sfd >= 0) D_CLOSE(sfd);
    if (handle) {
        struct ion_handle_data fr = { handle };
        if (D_IOCTL(ion, ION_IOC_FREE, &fr) < 0) say("ION: free: %s", strerror(errno));
    }
    if (ion >= 0) D_CLOSE(ion);
    if (px) {
        rc = write_png(out, px) == 0 ? 0 : 1;
        free(px);
        if (rc == 0)
            say("write-back: frame in %.1f ms (panel %ux%u), saved %s", ms, pw, ph_, out);
    }
    return rc;
}
