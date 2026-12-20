/* A stand-in for another package that taps CarPlay's sound in the CarPlay app the way EQ Engine's layer
   does (after 0.8.7; for the CarPlay layer's PC tests). It keeps a copy of every 16-bit sample it is
   given and hands each call on, so a test can see what it saw and that the music still reached TinyALSA.

   Built three ways (run.sh):
     libtap.so   exports pcm_write: an audio library linked with it ahead of libtinyalsa.so gets its
                 pcm_write in place of TinyALSA's when it is loaded (a changed library file, or a library
                 loaded into every app, would do the same on the car)
     libtap2.so  (-DTAP_OPEN) exports pcm_open and pcm_close too
   and, in libtap.so, two functions a test puts into the audio library's import slot itself after EQ
   Engine's layer took it: tap_hook_write hands each call on to what the slot held (EQ Engine's layer),
   tap_direct_write straight to TinyALSA. tap_set_prev also makes pcm_write itself hand on to what it
   is given (the loop test: the package puts its pcm_write in front of EQ Engine again). */
#define _GNU_SOURCE
#include <dlfcn.h>
#include <string.h>

struct pcm;
struct pcm_config;
typedef struct pcm *(*open_fn)(unsigned int, unsigned int, unsigned int, struct pcm_config *);
typedef int (*close_fn)(struct pcm *);
typedef int (*write_fn)(struct pcm *, const void *, unsigned int);

#define TAP_MAX (44100 * 2 * 8)
static short cap[TAP_MAX];
static unsigned int cap_n;
static int writes, opens, closes;
static void *prev;
void tap_set_prev(void *p) { prev = p; }

static void *tiny(const char *name) {
    void *h = dlopen("libtinyalsa.so", RTLD_NOW | RTLD_NOLOAD);
    if (h == NULL) h = dlopen("libtinyalsa.so", RTLD_NOW);
    return h != NULL ? dlsym(h, name) : NULL;
}

static void seen(const void *data, unsigned int count) {
    writes++;
    unsigned int ns = count / 2;
    if (data != NULL && cap_n + ns <= TAP_MAX) {
        memcpy(cap + cap_n, data, ns * 2);
        cap_n += ns;
    }
}

static int to_tinyalsa(struct pcm *pcm, const void *data, unsigned int count) {
    write_fn f;
    void *p = tiny("pcm_write");
    memcpy(&f, &p, sizeof(p));
    return f != NULL ? f(pcm, data, count) : -1;
}

int pcm_write(struct pcm *pcm, const void *data, unsigned int count) {
    seen(data, count);
    if (prev != NULL) {
        write_fn f;
        memcpy(&f, &prev, sizeof(prev));
        return f(pcm, data, count);
    }
    return to_tinyalsa(pcm, data, count);
}

#ifdef TAP_OPEN
struct pcm *pcm_open(unsigned int card, unsigned int device, unsigned int flags, struct pcm_config *config) {
    opens++;
    open_fn f;
    void *p = tiny("pcm_open");
    memcpy(&f, &p, sizeof(p));
    return f != NULL ? f(card, device, flags, config) : NULL;
}

int pcm_close(struct pcm *pcm) {
    closes++;
    close_fn f;
    void *p = tiny("pcm_close");
    memcpy(&f, &p, sizeof(p));
    return f != NULL ? f(pcm) : -1;
}
#else
/* the run-time taps (libtap.so only): put into the import slot by the test after EQ Engine's layer */

int tap_hook_write(struct pcm *pcm, const void *data, unsigned int count) {
    seen(data, count);
    write_fn f;
    memcpy(&f, &prev, sizeof(prev));
    return f != NULL ? f(pcm, data, count) : -1;
}

int tap_direct_write(struct pcm *pcm, const void *data, unsigned int count) {
    seen(data, count);
    return to_tinyalsa(pcm, data, count);
}
#endif

/* for the test */
void tap_reset(void) { cap_n = 0; writes = opens = closes = 0; }
const short *tap_cap(unsigned int *n) { *n = cap_n; return cap; }
int tap_writes(void) { return writes; }
int tap_opens(void) { return opens; }
int tap_closes(void) { return closes; }
