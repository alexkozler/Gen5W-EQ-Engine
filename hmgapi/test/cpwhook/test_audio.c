/* Use the same PCM captures and settings writer as the standalone layer tests. */
#include "../../../native/cpwtest/fake_cpaudio.c"

int cpa_guard(void) {
    const char *want = getenv("CPW_TEST_WANT");
    struct pcm_config c = {2, 44100, 1024, 4, 0, 0, 0, 0, 0};
    fails = 0;
    set_easy(1, 600);
    write_ctl(getenv("CPE_TEST_CTL"), 1, 0);
    usleep(150000);
    seg_reset();
    struct pcm *p = pcm_open(0, 2, 0, &c);
    play(p, 20, 1024, 44100);
    CHECK(fabs(gain_db(8192) - 6.0) < 0.15, "watch enabled: +6 dB reaches the device");
    CHECK(unlink(want) == 0, "the guard removes the request without updating the app settings");
    usleep(150000);
    play(p, 12, 1024, 44100);
    CHECK(same_delayed(hin_n / 2 - 2048, LA_DELAY), "current stream fades to dry with its original delay");
    pcm_close(p);
    seg_reset();
    app_buffer = 0;
    p = pcm_open(0, 2, 0, &c);
    play(p, 4, 1024, 44100);
    CHECK(app_buffer == 4 && same_delayed(0, 0), "next stream passes unchanged without delay");
    pcm_close(p);
    return fails;
}
