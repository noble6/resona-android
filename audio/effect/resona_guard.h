/*
 * Speaker guard: a level-aware multiband regulator for built-in speakers.
 * Each band has a limit (dB at full volume) where the speaker starts to
 * distort or buzz; when the band's level, with the system volume added,
 * goes over it, a peaking cut at that band pulls it back (at most range dB).
 * Below the limits it does nothing. Also a "volume max" boost that only
 * applies near the top of the volume range, as stock speaker tunings do.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
#ifndef RESONA_GUARD_H
#define RESONA_GUARD_H
#include <stddef.h>

#define GUARD_MAX_BANDS 20

typedef struct {
    float fc, limit_db, range_db;
} guard_band_t;

typedef struct {
    float boost_db;           /* at full volume, fading out over the top 12 dB */
    unsigned count;
    guard_band_t band[GUARD_MAX_BANDS];
} guard_config_t;

typedef struct {
    float b0, b1, b2, a1, a2;
} guard_bq_t;

typedef struct {
    guard_bq_t det, cut;
    float det_z[2][2], cut_z[2][2];
    float env, gr_db, cur_db, q;
} guard_state_t;

typedef struct {
    float rate;
    guard_config_t cfg;
    guard_state_t st[GUARD_MAX_BANDS];
    float att, rel, gr_att, gr_rel;
    float boost_lin;
    float max_gr_db;          /* largest cut in the last block, for meters */
} resona_guard;

void guard_init(resona_guard *g, float rate);
/* Not realtime safe against guard_process: the caller swaps configs. */
void guard_configure(resona_guard *g, const guard_config_t *cfg);
void guard_reset(resona_guard *g);
/* Gain for the engine input: the volume max boost at this system volume. */
float guard_input_gain(resona_guard *g, float sysvol_db);
/* In place on the engine output, planar stereo. */
void guard_process(resona_guard *g, float *l, float *r, size_t n, float sysvol_db);

#endif
