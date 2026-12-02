/* process_frames as it was in 0.7.3 (one sample at a time through every band), kept as the
 * reference the block version is checked against bit for bit (host_test.c, "bands a block at a
 * time"). Included after eqengine.c. The seat delay's changes are 0x329's here too (they glide; 0.7.3
 * crossfaded them), and since 0x32A there are two sets of filters and a crossfade between them, each
 * run here as 0.7.3 ran its one. */
static inline double biquad(band_t *b, int ch, double x) {
    double y = b->cur.b0 * x + b->z1[ch];
    b->z1[ch] = b->cur.b1 * x - b->cur.a1 * y + b->z2[ch];
    b->z2[ch] = b->cur.b2 * x - b->cur.a2 * y;
    return y;
}

/* one sample through one set of filters */
static void ref_chain(eqe_ctx *c, chain_t *k, band_t *const *act, int nb, double xl, double xr, double *ol, double *or_) {
    /* preamp */
    if (k->pre_cur != k->pre_tgt) {
        k->pre_cur += (k->pre_tgt - k->pre_cur) * c->pre_k;
        if (fabs(k->pre_tgt - k->pre_cur) < 1e-12) k->pre_cur = k->pre_tgt;
    }
    double yl = xl * k->pre_cur, yr = xr * k->pre_cur;
    /* filters */
    for (int n = 0; n < nb; n++) {
        band_t *b = act[n];
        yl = biquad(b, 0, yl);
        yr = biquad(b, 1, yr);
    }
    if (k->ramp_left > 0) {
        for (int n = 0; n < nb; n++) {
            band_t *b = act[n];
            b->cur.b0 += b->inc.b0;
            b->cur.b1 += b->inc.b1;
            b->cur.b2 += b->inc.b2;
            b->cur.a1 += b->inc.a1;
            b->cur.a2 += b->inc.a2;
        }
        if (--k->ramp_left == 0)
            for (int j = 0; j < EQE_NBAND; j++) k->band[j].cur = k->band[j].tgt;
    }
    *ol = yl;
    *or_ = yr;
}

/* One buffer. The per-sample work is only what the settings need (0.6.6):
 * - "transparent" (EQ on but flat, preamp 0 dB, no seat delay, the guard idle): the input goes
 *   through the look-ahead delay as in the bit-exact path, which gives exactly the same samples
 *   as the full path would;
 * - only bands that are not at 0 dB are run;
 * - the guard's bookkeeping is skipped while it is idle and the sample needs no limiting;
 * - a channel without seat delay skips the delay line's reads.
 * sp: the live view's buffer while the app shows it, else NULL. */
static void process_frames_ref(eqe_ctx *c, const int16_t *src, int16_t *dst, size_t frames, int accumulate, spec_t *sp) {
    int32_t ipl = c->in_peak_l, ipr = c->in_peak_r, bpk = 0;
    uint64_t iss = 0, oss = 0;
    uint32_t clip = 0;
    band_t *act[2][EQE_NBAND];
    int nb[2] = {0, 0};
    if (c->later && c->cf == 0) apply_settings(c, 0);
    if (!c->processing && c->w_tgt > 0.0) {
        c->processing = 1;
        c->dcur[0] = c->dcur[1] = 0;
    }
    chain_t *ck[2] = { &c->chain[c->cx], &c->chain[c->cx ^ 1] };
    int nk = c->cf > 0 ? 2 : 1;
    for (int i = 0; i < nk; i++)
        for (int j = 0; j < EQE_NBAND; j++)
            if (ck[i]->band[j].active) act[i][nb[i]++] = &ck[i]->band[j];
    int transparent = c->processing && c->cf == 0 && nb[0] == 0 && ck[0]->ramp_left == 0 && ck[0]->pre_cur == 1.0 && ck[0]->pre_tgt == 1.0 &&
                      c->w == 1.0 && c->w_tgt == 1.0 && c->dcur[0] == 0 && c->dcur[1] == 0 && c->dtgt[0] == 0 &&
                      c->dtgt[1] == 0 && c->gq_n == 0 && c->box_low == 0 && c->g2 == 1.0;
    for (size_t f = 0; f < frames; f++) {
        int32_t il = src[2 * f], ir = src[2 * f + 1];
        int32_t al = il < 0 ? -il : il, ar = ir < 0 ? -ir : ir;
        if (al > ipl) ipl = al;
        if (ar > ipr) ipr = ar;
        iss += (uint64_t)(il * il) + (uint64_t)(ir * ir);
        if (al >= 32767 || ar >= 32767 || c->rail_sign[0] || c->rail_sign[1])
            clip += rail_count(c, 0, il) + rail_count(c, 1, ir);
        double xl = il * (1.0 / 32768.0), xr = ir * (1.0 / 32768.0);
        int32_t ol, orr;

        if (!c->processing || transparent) {
            /* Bit-exact path: the input, delayed by LA - 1 samples. */
            int w = c->li, rd = (w + 1) & (LA - 1);
            double dl = c->dl[0][rd], dr = c->dl[1][rd];
            c->dl[0][w] = xl;
            c->dl[1][w] = xr;
            c->li = rd;
            ol = (int32_t)(dl * 32768.0);
            orr = (int32_t)(dr * 32768.0);
            /* the seat delay keeps its history, for a later change */
            c->xbuf[0][c->dpos] = xl;
            c->xbuf[1][c->dpos] = xr;
            if (transparent) {
                c->dbuf[0][c->dpos] = xl;
                c->dbuf[1][c->dpos] = xr;
            }
            c->dpos = (c->dpos + 1) & (DMAX - 1);
        } else {
            double yl, yr;
            ref_chain(c, ck[0], act[0], nb[0], xl, xr, &yl, &yr);
            if (c->cf > 0) {
                double pl, pr;
                ref_chain(c, ck[1], act[1], nb[1], xl, xr, &pl, &pr);
                double a = --c->cf * (1.0 / CFADE_LEN);
                yl += (pl - yl) * a;
                yr += (pr - yr) * a;
            }
            /* listening position: per-channel delay, gliding when it changes */
            {
                int wp = c->dpos;
                c->dbuf[0][wp] = yl;
                c->dbuf[1][wp] = yr;
                c->xbuf[0][wp] = xl;
                c->xbuf[1][wp] = xr;
                for (int ch = 0; ch < 2; ch++) {
                    if (c->dcur[ch] == 0 && c->dtgt[ch] == 0) continue; /* tap 0 is the sample itself */
                    if (c->dcur[ch] != c->dtgt[ch]) c->dcur[ch] += c->dtgt[ch] > c->dcur[ch] ? 1 : -1;
                    double a = delay_tap(c->dbuf[ch], wp, c->dcur[ch]);
                    if (ch == 0) yl = a;
                    else yr = a;
                    if (c->w != 1.0 || c->w_tgt != 1.0) {
                        a = delay_tap(c->xbuf[ch], wp, c->dcur[ch]);
                        if (ch == 0) xl = a;
                        else xr = a;
                    }
                }
                c->dpos = (wp + 1) & (DMAX - 1);
            }
            /* EQ on/off crossfade (the dry signal has no preamp) */
            if (c->w != c->w_tgt) {
                if (c->w < c->w_tgt) { c->w += c->w_step; if (c->w > c->w_tgt) c->w = c->w_tgt; }
                else { c->w -= c->w_step; if (c->w < c->w_tgt) c->w = c->w_tgt; }
            }
            double ml = xl + (yl - xl) * c->w, mr = xr + (yr - xr) * c->w;
            /* clip guard (look-ahead peak limiter) */
            int w = c->li, rd = (w + 1) & (LA - 1);
            double dl = c->dl[0][rd], dr = c->dl[1][rd];
            c->dl[0][w] = ml;
            c->dl[1][w] = mr;
            c->li = rd;
            double pk = fabs(ml) > fabs(mr) ? fabs(ml) : fabs(mr);
            int over = c->set.guard_on && pk > GUARD_THR;
            double gl;
            if (!over && c->gq_n == 0 && c->box_low == 0 && c->g2 == 1.0) {
                /* idle: nothing to limit now or anywhere in the look-ahead */
                gl = 1.0;
            } else {
                double m = guard_min_push(c, over ? GUARD_THR / pk : 1.0);
                if (c->box[w] < 1.0) c->box_low--;
                c->boxsum += m - c->box[w];
                c->box[w] = m;
                if (m < 1.0) c->box_low++;
                double g = c->boxsum * (1.0 / LA);
                if (g > 1.0) g = 1.0;
                if (g < c->g2) c->g2 = g;
                else c->g2 += (g - c->g2) * c->krel;
                if (c->g2 > 1.0 || (g == 1.0 && c->g2 > 1.0 - 1e-9)) c->g2 = 1.0;
                gl = c->g2;
                if (gl < 0.99999) c->limited++;
                if (gl < c->min_gain) c->min_gain = gl;
            }
            ol = quantise(c, dl * gl, c->set.guard_on);
            orr = quantise(c, dr * gl, c->set.guard_on);
            /* Back to the bit-exact path once fully off and settled. */
            if (c->w == 0.0 && c->w_tgt == 0.0 && c->dcur[0] == 0 && c->dcur[1] == 0 && c->gq_n == 0 &&
                c->g2 >= 0.99999 && c->boxsum >= LA - 1e-9) {
                c->processing = 0;
                c->g2 = 1.0;
                reset_states(c);
            }
        }
        if (accumulate) {
            ol += dst[2 * f];
            orr += dst[2 * f + 1];
            if (ol > 32767) ol = 32767; else if (ol < -32768) ol = -32768;
            if (orr > 32767) orr = 32767; else if (orr < -32768) orr = -32768;
        }
        int32_t aol = ol < 0 ? -ol : ol, aor = orr < 0 ? -orr : orr;
        if (aol > bpk) bpk = aol;
        if (aor > bpk) bpk = aor;
        oss += (uint64_t)(ol * ol) + (uint64_t)(orr * orr);
        dst[2 * f] = (int16_t)ol;
        dst[2 * f + 1] = (int16_t)orr;
        if (sp) {
            sp->ring[sp->pos] = (float)((ol + orr) * (0.5 / 32768.0));
            sp->pos = (sp->pos + 1) & (SPEC_N - 1);
        }
    }
    if (sp) {
        sp->fresh += (int)frames;
        sp->filled = sp->filled + (int)frames > SPEC_N ? SPEC_N : sp->filled + (int)frames;
    }
    c->in_peak_l = ipl;
    c->in_peak_r = ipr;
    if (bpk > c->out_peak) c->out_peak = bpk;
    c->blk_peak = bpk;
    c->blk_ss = oss;
    c->blk_frames = (uint32_t)frames;
    c->blk_seq++;
    c->in_ss += iss;
    c->out_ss += oss;
    c->ss_frames += frames;
    c->in_clip_sr += clip;
    c->in_clip_total += clip;
    /* keep the filter states out of the denormal range, and the running sum exact */
    for (int i = 0; i < nk; i++)
        for (int j = 0; j < EQE_NBAND; j++) {
            band_t *b = &ck[i]->band[j];
            for (int ch = 0; ch < 2; ch++) {
                if (fabs(b->z1[ch]) < 1e-25) b->z1[ch] = 0.0;
                if (fabs(b->z2[ch]) < 1e-25) b->z2[ch] = 0.0;
            }
            if (b->active && ck[i]->ramp_left == 0 && is_identity(&b->cur) && is_identity(&b->tgt) &&
                b->z1[0] == 0.0 && b->z1[1] == 0.0 && b->z2[0] == 0.0 && b->z2[1] == 0.0)
                b->active = 0;
        }
    double s = 0.0;
    for (int i = 0; i < LA; i++) s += c->box[i];
    c->boxsum = s;
}
