/* A stand-in for the head unit's ION and /dev/wdma, for the PC test of eqe_shot (built with EQE_SHOT_FAKE).
 * FK_MODE: ok (default), nowrite (the write-back writes nothing), overrun (it writes past the
 * frame), allocfail, physfail, badphys (an address eqe_shot must refuse), late (writes only on
 * the second look). FK_LOG: a file for the calls made, checked by run.sh. */
#include <errno.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>

#define W 1920
#define H 720
#define FRAME ((size_t)W * H * 4)
#define FAKE_PHYS 0x8a400000u

static unsigned char *mem;
static size_t memlen;
static int handle_live, ion_open, wdma_open, share_open, mapped, wdma_calls;
static FILE *lg;

static const char *mode(void) { const char *m = getenv("FK_MODE"); return m ? m : "ok"; }

static void L(const char *fmt, ...) __attribute__((format(printf, 1, 2)));
#include <stdarg.h>
static void L(const char *fmt, ...)
{
    if (!lg && getenv("FK_LOG")) lg = fopen(getenv("FK_LOG"), "a");
    if (!lg) return;
    va_list ap;
    va_start(ap, fmt);
    vfprintf(lg, fmt, ap);
    va_end(ap);
    fputc('\n', lg);
    fflush(lg);
}

static void report(void)
{
    L("end: handle_live=%d ion_open=%d wdma_open=%d share_open=%d mapped=%d wdma_calls=%d",
      handle_live, ion_open, wdma_open, share_open, mapped, wdma_calls);
}

int fk_open(const char *path, int flags)
{
    (void)flags;
    static int reg;
    if (!reg) { atexit(report); reg = 1; }
    size_t n = strlen(path);
    if (n >= 4 && !strcmp(path + n - 4, "/ion")) { ion_open++; L("open ion"); return 50; }
    if (n >= 5 && !strcmp(path + n - 5, "/wdma")) { wdma_open++; L("open wdma"); return 60; }
    errno = ENOENT;
    return -1;
}

/* the test picture: each pixel B = x & 255, G = y & 255, R = (x + y) & 255, A = 0xff */
static void draw(unsigned char *p, size_t limit)
{
    for (size_t y = 0; y < H; y++)
        for (size_t x = 0; x < W; x++) {
            size_t o = (y * W + x) * 4;
            if (o + 4 > limit) return;
            p[o] = x & 255; p[o + 1] = y & 255; p[o + 2] = (x + y) & 255; p[o + 3] = 0xff;
        }
}

static int late_pending;

int fk_ioctl(int fd, unsigned long cmd, void *arg)
{
    uint32_t *v = arg;
    if (fd == 50) {
        switch (cmd) {
        case 0xC0144900u: /* ALLOC {len, align, mask, flags, handle} */
            L("ion alloc len=%u align=%u mask=0x%x flags=%u", v[0], v[1], v[2], v[3]);
            if (!strcmp(mode(), "allocfail")) { errno = ENOMEM; return -1; }
            if (v[2] != 4u) { errno = ENODEV; return -1; }
            memlen = v[0];
            mem = aligned_alloc(4096, (memlen + 4095) / 4096 * 4096 + 65536);
            memset(mem, 0x11, memlen + 65536);   /* beyond memlen: must never be written */
            v[4] = 7;
            handle_live = 1;
            return 0;
        case 0xC00C4908u: /* PHYS {handle, phys, len} */
            L("ion phys handle=%u", v[0]);
            if (!strcmp(mode(), "physfail")) { errno = EINVAL; return -1; }
            if (v[0] != 7) { errno = EINVAL; return -1; }
            v[1] = !strcmp(mode(), "badphys") ? 0xE0000000u : FAKE_PHYS;
            v[2] = (uint32_t)memlen;
            return 0;
        case 0xC0084904u: /* SHARE {handle, fd} */
            L("ion share handle=%u", v[0]);
            if (v[0] != 7) { errno = EINVAL; return -1; }
            v[1] = 70;
            share_open = 1;
            return 0;
        case 0xC0044901u: /* FREE {handle} */
            L("ion free handle=%u", v[0]);
            if (v[0] != 7) { errno = EINVAL; return -1; }
            handle_live = 0;
            return 0;
        }
        L("ion unknown 0x%lx", cmd);
        errno = ENOTTY;
        return -1;
    }
    if (fd == 60) {
        wdma_calls++;
        L("wdma ioctl 0x%lx w=%u h=%u fmt=%u base=0x%x rest=%u,%u,%u,%u,%u,%u,%u,%u,%u", cmd, v[2], v[3],
          v[4], v[5], v[0], v[1], v[6], v[7], v[8], v[9], v[10], v[11], v[12]);
        if (cmd != 0x9003u || v[2] != W || v[3] != H || v[4] != 12 || v[5] != FAKE_PHYS) return 0;
        v[0] = W; v[1] = H; v[6] = (FAKE_PHYS + W * H + 7) & ~7u; v[7] = v[6] + W * H / 2;
        if (!strcmp(mode(), "nowrite")) return 0;
        if (!strcmp(mode(), "late")) { late_pending = 1; return 0; }
        draw(mem, memlen);
        if (!strcmp(mode(), "overrun")) mem[FRAME + 100] = 0;
        return 0;
    }
    errno = EBADF;
    return -1;
}

void *fk_mmap(size_t len, int prot, int fd)
{
    (void)prot;
    L("mmap fd=%d len=%zu", fd, len);
    if (fd != 70 || len > memlen) { errno = EINVAL; return MAP_FAILED; }
    mapped = 1;
    return mem;
}

int fk_munmap(void *p, size_t len)
{
    L("munmap len=%zu", len);
    if (p != mem) return -1;
    mapped = 0;
    return 0;
}

int fk_close(int fd)
{
    L("close %d", fd);
    if (fd == 50) ion_open--;
    else if (fd == 60) wdma_open--;
    else if (fd == 70) share_open = 0;
    return 0;
}

/* "late": the frame lands while eqe_shot sleeps before its second look */
#include <unistd.h>
unsigned int sleep(unsigned int s)
{
    if (late_pending) { draw(mem, memlen); late_pending = 0; }
    (void)s;
    return 0;
}
