/* EQ on CarPlay's layer in HMG-API mode (native/cpwatch.c built with CPW_HOOK) on the PC: in the
   place of the CarPlay app, after Dalvik has loaded the app's own libCarPlayAndroid.so (the
   stand-in from native/cpwtest, which brings the stand-in libCarPlayAudio.so and libtinyalsa.so)
   and called its JNI_OnLoad, the mod's hook loads the layer and calls its JNI_OnLoad (System.load).
   Then the audio library plays.
   Usage: test_hook <app's libCarPlayAndroid.so or -> <layer> <seconds of writes>
     with "-": the app's library is not loaded (a hook in the wrong process, or too early) */
#define _GNU_SOURCE
#include <dlfcn.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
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

typedef int (*onload_t)(void *, void *);

static onload_t onload_of(void *h) {
    onload_t f;
    void *p = dlsym(h, "JNI_OnLoad");
    memcpy(&f, &p, sizeof(p));
    return p ? f : NULL;
}

int main(int argc, char **argv) {
    if (argc < 4) return 2;
    const char *app = argv[1], *layer = argv[2];
    double secs = atof(argv[3]);
    void *vm = (void *)0x1234;
    int with_app = strcmp(app, "-") != 0;
    if (with_app) {
        void *h = dlopen(app, RTLD_NOW);
        CHECK(h != NULL, "the app's own libCarPlayAndroid.so loads (Dalvik)");
        if (h == NULL) return 1;
        onload_t f = onload_of(h);
        CHECK(f != NULL && f(vm, NULL) == 0x10006, "and its own JNI_OnLoad runs as always");
    }
    void *l = dlopen(layer, RTLD_NOW);
    CHECK(l != NULL, "the hook loads the layer (System.load)");
    if (l == NULL) {
        printf("       %s\n", dlerror());
        return 1;
    }
    onload_t f = onload_of(l);
    CHECK(f != NULL, "the layer has JNI_OnLoad");
    if (f == NULL) return 1;
    CHECK(f(vm, NULL) == 0x10004, "its JNI_OnLoad returns a valid version (the load never fails the app)");
    CHECK(f(vm, NULL) == 0x10004, "a second call does nothing more and returns the same");
    if (!with_app) {
        usleep(400000);
        return fails ? 1 : 0;
    }
    void *a = dlopen("libCarPlayAudio.so", RTLD_NOW | RTLD_NOLOAD);
    CHECK(a != NULL, "the audio library is loaded");
    if (a == NULL) return 1;
    int (*play)(double);
    void *q = dlsym(a, "cpa_play");
    memcpy(&play, &q, sizeof(q));
    fails += play(secs);
    int (*guard)(void);
    q = dlsym(a, "cpa_guard");
    memcpy(&guard, &q, sizeof(q));
    CHECK(guard != NULL && guard() == 0, "guard revocation during a live stream");
    usleep(600000);
    return fails ? 1 : 0;
}
