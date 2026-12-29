/*
 * Speaker guard, see resona_guard.h.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
#include "resona_guard.h"

#include <math.h>
#include <string.h>

#define CTRL 32 /* samples between gain and coefficient updates */

static void bq_bandpass(guard_bq_t *f, float rate, float fc, float q)
{
    /* RBJ band-pass, 0 dB peak */
    float w0 = 2.0f * (float)M_PI * fc / rate, al = sinf(w0) / (2.0f * q), a0 = 1.0f + al;
    f->b0 = al / a0;
    f->b1 = 0.0f;
    f->b2 = -al / a0;
    f->a1 = -2.0f * cosf(w0) / a0;
    f->a2 = (1.0f - al) / a0;
}

static void bq_peak(guard_bq_t *f, float rate, float fc, float q, float gain_db)
{
    float a = powf(10.0f, gain_db / 40.0f);
    float w0 = 2.0f * (float)M_PI * fc / rate, al = sinf(w0) / (2.0f * q), c = cosf(w0);
    float a0 = 1.0f + al / a;
    f->b0 = (1.0f + al * a) / a0;
    f->b1 = -2.0f * c / a0;
    f->b2 = (1.0f - al * a) / a0;
    f->a1 = -2.0f * c / a0;
    f->a2 = (1.0f - al / a) / a0;
}

static inline float bq_run(const guard_bq_t *f, float z[2], float x)
{
    float y = f->b0 * x + z[0];
    z[0] = f->b1 * x - f->a1 * y + z[1];
    z[1] = f->b2 * x - f->a2 * y;
    return y;
}

void guard_init(resona_guard *g, float rate)
{
    memset(g, 0, sizeof(*g));
    g->rate = rate;
    /* Envelope: 1 ms attack, 120 ms release; cut: 3 ms in, 200 ms out */
    g->att = 1.0f - expf(-1.0f / (0.001f * rate));
    g->rel = 1.0f - expf(-1.0f / (0.120f * rate));
    g->gr_att = 1.0f - expf(-(float)CTRL / (0.003f * rate));
    g->gr_rel = 1.0f - expf(-(float)CTRL / (0.200f * rate));
    g->boost_lin = 1.0f;
}

void guard_reset(resona_guard *g)
{
    for (unsigned k = 0; k < g->cfg.count; k++) {
        guard_state_t *s = &g->st[k];
        memset(s->det_z, 0, sizeof(s->det_z));
        memset(s->cut_z, 0, sizeof(s->cut_z));
        s->env = 0.0f;
        s->gr_db = s->cur_db = 0.0f;
        bq_peak(&s->cut, g->rate, g->cfg.band[k].fc, s->q, 0.0f);
    }
}

void guard_configure(resona_guard *g, const guard_config_t *cfg)
{
    g->cfg = *cfg;
    if (g->cfg.count > GUARD_MAX_BANDS) g->cfg.count = GUARD_MAX_BANDS;
    unsigned n = 0;
    for (unsigned k = 0; k < g->cfg.count; k++) {
        guard_band_t b = g->cfg.band[k];
        if (!(b.fc > 20.0f && b.fc < 0.45f * g->rate) || !(b.range_db > 0.0f) || !isfinite(b.limit_db))
            continue;
        if (b.range_db > 18.0f) b.range_db = 18.0f;
        g->cfg.band[n++] = b;
    }
    g->cfg.count = n;
    for (unsigned k = 0; k < n; k++) {
        /* Q from the distance to the neighbouring bands (about 2/3 octave
           apart in stock tunings); one band alone gets Q 2 */
        float f = g->cfg.band[k].fc, lo = k ? g->cfg.band[k - 1].fc : f / 1.5f,
              hi = k + 1 < n ? g->cfg.band[k + 1].fc : f * 1.5f;
        float bw = log2f(hi / lo) / 2.0f;
        if (bw < 0.25f) bw = 0.25f;
        if (bw > 1.5f) bw = 1.5f;
        float q = sqrtf(powf(2.0f, bw)) / (powf(2.0f, bw) - 1.0f);
        g->st[k].q = q;
        bq_bandpass(&g->st[k].det, g->rate, f, q);
    }
    if (!isfinite(g->cfg.boost_db) || g->cfg.boost_db < 0.0f) g->cfg.boost_db = 0.0f;
    if (g->cfg.boost_db > 6.0f) g->cfg.boost_db = 6.0f;
    guard_reset(g);
}

float guard_input_gain(resona_guard *g, float sysvol_db)
{
    if (g->cfg.boost_db <= 0.0f) return 1.0f;
    float t = (sysvol_db + 12.0f) / 12.0f;
    if (t < 0.0f) t = 0.0f;
    if (t > 1.0f) t = 1.0f;
    return powf(10.0f, g->cfg.boost_db * t / 20.0f);
}

void guard_process(resona_guard *g, float *l, float *r, size_t n, float sysvol_db)
{
    float max_gr = 0.0f;
    if (!g->cfg.count) {
        __atomic_store(&g->max_gr_db, &max_gr, __ATOMIC_RELAXED);
        return;
    }
    if (!isfinite(sysvol_db)) sysvol_db = 0.0f;
    for (size_t off = 0; off < n; off += CTRL) {
        size_t m = n - off < CTRL ? n - off : CTRL;
        for (unsigned k = 0; k < g->cfg.count; k++) {
            guard_state_t *s = &g->st[k];
            const guard_band_t *b = &g->cfg.band[k];
            /* Detector on the uncut signal: band peak envelope, both channels */
            float env = s->env;
            for (size_t i = 0; i < m; i++) {
                float dl = fabsf(bq_run(&s->det, s->det_z[0], l[off + i]));
                float dr = fabsf(bq_run(&s->det, s->det_z[1], r[off + i]));
                float d = dl > dr ? dl : dr;
                env += (d > env ? g->att : g->rel) * (d - env);
            }
            s->env = env;
            float level = 20.0f * log10f(env + 1e-9f) + sysvol_db;
            float want = level - b->limit_db;
            if (want < 0.0f) want = 0.0f;
            if (want > b->range_db) want = b->range_db;
            s->gr_db += (want > s->gr_db ? g->gr_att : g->gr_rel) * (want - s->gr_db);
            if (fabsf(s->gr_db - s->cur_db) > 0.05f || (s->gr_db < 0.05f && s->cur_db != 0.0f)) {
                s->cur_db = s->gr_db < 0.05f ? 0.0f : s->gr_db;
                bq_peak(&s->cut, g->rate, b->fc, s->q, -s->cur_db);
            }
            if (s->cur_db > max_gr) max_gr = s->cur_db;
            if (s->cur_db == 0.0f) {
                /* Keep the cut filter's state moving so a later cut starts clean */
                for (size_t i = 0; i < m; i++) {
                    bq_run(&s->cut, s->cut_z[0], l[off + i]);
                    bq_run(&s->cut, s->cut_z[1], r[off + i]);
                }
                continue;
            }
            for (size_t i = 0; i < m; i++) {
                l[off + i] = bq_run(&s->cut, s->cut_z[0], l[off + i]);
                r[off + i] = bq_run(&s->cut, s->cut_z[1], r[off + i]);
            }
        }
    }
    __atomic_store(&g->max_gr_db, &max_gr, __ATOMIC_RELAXED);
}
