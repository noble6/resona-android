// SPDX-License-Identifier: GPL-3.0-or-later
package org.resona.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

/**
 * Live before/after spectrum from the engine's scope: the input as a thin
 * line, Resona's output as a filled curve, on a log frequency axis.
 */
public class SpectrumView extends View {
    private static final int N = 1024;
    private static final int BANDS = 72;
    private static final double FMIN = 40, FMAX = 18000;
    /** Shown range: TOP_DB at the top (a little headroom over full scale), FLOOR_DB at the bottom. */
    private static final float TOP_DB = 3f, FLOOR_DB = -84f;
    private final float[] mWindow = new float[N];
    private final float[] mRe = new float[N], mIm = new float[N];
    private final float[] mIn = new float[BANDS], mOut = new float[BANDS];
    private final Paint mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();
    private final int mAccent;
    private float mRate = 48000;
    private float mHeightDp = 150;

    public SpectrumView(Context c, int accent, int dim) {
        super(c);
        mAccent = accent;
        for (int i = 0; i < N; i++) mWindow[i] = (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * i / (N - 1)));
        mLine.setStyle(Paint.Style.STROKE);
        mLine.setStrokeWidth(c.getResources().getDisplayMetrics().density * 1.2f);
        mLine.setColor(dim);
        mStroke.setStyle(Paint.Style.STROKE);
        mStroke.setStrokeWidth(c.getResources().getDisplayMetrics().density * 2f);
        mStroke.setColor(accent);
        // phosphor: the output curve glows a little on the screen
        mStroke.setShadowLayer(c.getResources().getDisplayMetrics().density * 6, 0, 0,
                (accent & 0x00ffffff) | 0x99000000);
        mFill.setStyle(Paint.Style.FILL);
        for (int b = 0; b < BANDS; b++) mIn[b] = mOut[b] = FLOOR_DB;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        mFill.setShader(new LinearGradient(0, 0, 0, h, (mAccent & 0x00ffffff) | 0x90000000,
                mAccent & 0x00ffffff, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w),
                (int) (getResources().getDisplayMetrics().density * mHeightDp));
    }

    /** Height in dp; 150 unless set. */
    public void setHeightDp(float dp) {
        mHeightDp = dp;
        requestLayout();
    }

    /** scope: SCOPE input samples then SCOPE output samples. */
    public void update(float[] scope) {
        if (scope == null || scope.length < 2 * N) {
            for (int b = 0; b < BANDS; b++) {
                mIn[b] += (FLOOR_DB - mIn[b]) * 0.15f;
                mOut[b] += (FLOOR_DB - mOut[b]) * 0.15f;
            }
        } else {
            analyse(scope, 0, mIn);
            analyse(scope, N, mOut);
        }
        invalidate();
    }

    private final float[] mBin = new float[N / 2 + 1];
    private final float[] mRaw = new float[BANDS];

    private void analyse(float[] s, int off, float[] bands) {
        for (int i = 0; i < N; i++) {
            mRe[i] = s[off + i] * mWindow[i];
            mIm[i] = 0;
        }
        fft(mRe, mIm);
        // dBFS per bin: a full scale sine reads 0 dB (Hann window: |X| = A N / 4)
        for (int k = 0; k <= N / 2; k++) {
            double m = Math.sqrt(mRe[k] * mRe[k] + mIm[k] * mIm[k]) * 4.0 / N;
            mBin[k] = (float) (20 * Math.log10(m + 1e-9));
        }
        double fMin = FMIN, fMax = FMAX, binHz = mRate / N;
        for (int b = 0; b < BANDS; b++) {
            double f0 = fMin * Math.pow(fMax / fMin, (double) b / BANDS);
            double f1 = fMin * Math.pow(fMax / fMin, (double) (b + 1) / BANDS);
            double fc = Math.sqrt(f0 * f1);
            float db;
            if ((f1 - f0) < 2 * binHz) {
                // Narrower than the FFT resolution (the low end): interpolate
                // between the neighbouring bins instead of repeating one bin
                double x = fc / binHz;
                int k = Math.max(1, Math.min(N / 2 - 1, (int) Math.floor(x)));
                double t = Math.max(0, Math.min(1, x - k));
                db = (float) (mBin[k] * (1 - t) + mBin[k + 1] * t);
            } else {
                int k0 = (int) Math.ceil(f0 / binHz), k1 = Math.min(N / 2, (int) Math.floor(f1 / binHz));
                db = -120;
                for (int k = k0; k <= k1; k++) db = Math.max(db, mBin[k]);
            }
            mRaw[b] = db;
        }
        for (int b = 0; b < BANDS; b++) {
            // Light smoothing across bands, then meter ballistics over time
            float l = mRaw[Math.max(0, b - 1)], r = mRaw[Math.min(BANDS - 1, b + 1)];
            float db = 0.25f * l + 0.5f * mRaw[b] + 0.25f * r;
            bands[b] += (db - bands[b]) * (db > bands[b] ? 0.55f : 0.14f);
        }
    }

    private static void fft(float[] re, float[] im) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) {
                float t = re[i]; re[i] = re[j]; re[j] = t;
                t = im[i]; im[i] = im[j]; im[j] = t;
            }
        }
        for (int len = 2; len <= n; len <<= 1) {
            double ang = -2 * Math.PI / len;
            float wr = (float) Math.cos(ang), wi = (float) Math.sin(ang);
            for (int i = 0; i < n; i += len) {
                float cr = 1, ci = 0;
                for (int j = 0; j < len / 2; j++) {
                    int a = i + j, b = a + len / 2;
                    float xr = re[b] * cr - im[b] * ci, xi = re[b] * ci + im[b] * cr;
                    re[b] = re[a] - xr; im[b] = im[a] - xi;
                    re[a] += xr; im[a] += xi;
                    float nr = cr * wr - ci * wi;
                    ci = cr * wi + ci * wr;
                    cr = nr;
                }
            }
        }
    }

    private float y(float db) {
        float t = Math.max(0, Math.min(1, (db - FLOOR_DB) / (TOP_DB - FLOOR_DB)));
        return getHeight() * (1 - t);
    }

    /** Smooth curve through the band points (quadratic segments through the midpoints). */
    private void curve(float[] v, float w) {
        mPath.reset();
        float px = 0, py = y(v[0]);
        mPath.moveTo(px, py);
        for (int b = 1; b < BANDS; b++) {
            float x = w * b / (BANDS - 1), yy = y(v[b]);
            mPath.quadTo(px, py, (px + x) / 2, (py + yy) / 2);
            px = x;
            py = yy;
        }
        mPath.lineTo(px, py);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        curve(mOut, w);
        canvas.drawPath(mPath, mStroke);
        mPath.lineTo(w, h);
        mPath.lineTo(0, h);
        mPath.close();
        canvas.drawPath(mPath, mFill);

        curve(mIn, w);
        canvas.drawPath(mPath, mLine);
    }
}
