/*
 * Host test for the speaker guard (resona_guard.c).
 *   make -C audio/tests guard
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
#include <math.h>
#include <stdio.h>
#include <string.h>

#include "../effect/resona_guard.c"

#define RATE 48000.0f
#define N 48000

static int failures;
#define CHECK(c, ...) do { if (!(c)) { printf("FAIL %s:%d: ", __FILE__, __LINE__); printf(__VA_ARGS__); printf("\n"); failures++; } } while (0)

static float l[N], r[N];

/* Level in dB of the last half second after the guard, for a sine at f, amp dBFS */
static float run_sine(resona_guard *g, float f, float amp_db, float sysvol)
{
    float a = powf(10.0f, amp_db / 20.0f);
    double peak = 0;
    for (int pass = 0; pass < 2; pass++) {
        for (int i = 0; i < N; i++) l[i] = r[i] = a * (float)sin(2 * M_PI * f * (pass * N + i) / RATE);
        for (int off = 0; off < N; off += 960) guard_process(g, l + off, r + off, 960, sysvol);
    }
    for (int i = N / 2; i < N; i++) if (fabs(l[i]) > peak) peak = fabs(l[i]);
    return 20.0f * log10f((float)peak);
}

int main(void)
{
    /* The stock landscape regulator of this tablet's speakers, in part */
    guard_config_t c = {.boost_db = 3.0f, .count = 5, .band = {
        {656, -6.2f, 12}, {844, -8.1f, 12}, {1031, -4.9f, 12}, {4688, -6.7f, 12}, {5813, -6.9f, 12}}};
    static resona_guard g;
    guard_init(&g, RATE);
    guard_configure(&g, &c);

    float out = run_sine(&g, 844, -2.0f, 0.0f);
    CHECK(out < -6.0f && out > -10.5f, "844 Hz at -2 dBFS, full volume: %.2f dB (want near the -8.1 dB limit)", out);
    printf("844 Hz at -2 dBFS, full volume -> %.2f dB, guard %.1f dB\n", out, g.max_gr_db);

    guard_reset(&g);
    out = run_sine(&g, 844, -2.0f, -20.0f);
    CHECK(fabsf(out + 2.0f) < 0.05f, "844 Hz at -2 dBFS, volume -20 dB: %.2f dB (want untouched)", out);

    guard_reset(&g);
    out = run_sine(&g, 100, 0.0f, 0.0f);
    CHECK(fabsf(out) < 0.3f, "100 Hz at 0 dBFS: %.2f dB (outside every band, want untouched)", out);

    guard_reset(&g);
    out = run_sine(&g, 844, -12.0f, 0.0f);
    CHECK(fabsf(out + 12.0f) < 0.3f, "844 Hz at -12 dBFS: %.2f dB (under the limit, want untouched)", out);

    CHECK(fabsf(guard_input_gain(&g, 0.0f) - powf(10.0f, 3.0f / 20.0f)) < 1e-4f, "boost at full volume");
    CHECK(guard_input_gain(&g, -12.0f) == 1.0f && guard_input_gain(&g, -40.0f) == 1.0f, "no boost below -12 dB");

    /* Garbage config is dropped, not used */
    guard_config_t bad = {.boost_db = NAN, .count = 3, .band = {{0, -3, 12}, {NAN, -3, 12}, {30000, -3, 12}}};
    guard_configure(&g, &bad);
    CHECK(g.cfg.count == 0 && g.cfg.boost_db == 0.0f, "bad bands and boost are dropped");

    /* Off: passes through bit for bit */
    guard_config_t off = {0};
    guard_configure(&g, &off);
    for (int i = 0; i < 960; i++) l[i] = r[i] = (float)sin(i * 0.1);
    float ref[960];
    memcpy(ref, l, sizeof ref);
    guard_process(&g, l, r, 960, 0.0f);
    CHECK(!memcmp(ref, l, sizeof ref), "off is a pass-through");

    printf(failures ? "%d FAILED\n" : "all guard tests passed\n", failures);
    return failures != 0;
}
