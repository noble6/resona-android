// SPDX-License-Identifier: GPL-3.0-or-later
package org.resona.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/**
 * A pair of backlit analog VU meters, left and right, reading Resona's
 * output. The needles have VU ballistics (about 300 ms to settle) and a red
 * peak light that holds for a moment when a channel gets near full scale.
 */
public final class VuMeter extends View {
    private static final float[] MARKS = {-20, -10, -7, -5, -3, -1, 0, 1, 2, 3};
    private static final float REF_DBFS = -4f; // 0 VU, on peaks

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mR = new RectF();
    private final Path mPath = new Path();
    private final float mD;
    private final float[] mNeedle = {-20, -20}, mTarget = {-20, -20};
    private final long[] mPeakUntil = new long[2];
    private long mLast;
    private boolean mLit = true;

    public VuMeter(Context c) {
        super(c);
        mD = c.getResources().getDisplayMetrics().density;
        mText.setTypeface(Gear.label());
        mText.setTextAlign(Paint.Align.CENTER);
        setContentDescription("Output level meters");
    }

    /** Linear peaks, 0..1, for the left and right channel; null when silent or off. */
    public void update(float left, float right, boolean lit) {
        mLit = lit;
        float[] p = {left, right};
        long now = SystemClock.uptimeMillis();
        for (int i = 0; i < 2; i++) {
            float db = p[i] > 1e-5f ? (float) (20 * Math.log10(p[i])) - REF_DBFS : -40f;
            mTarget[i] = Math.max(-22f, Math.min(4f, db));
            if (p[i] > 0.93f) mPeakUntil[i] = now + 700;
        }
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(getDefaultSize(0, w), resolveSize(Math.round(150 * mD), h));
    }

    /** Scale position 0..1 for a VU value: -20..+3, stretched near 0 like the real thing. */
    private static float pos(float vu) {
        if (vu <= -20) return 0f;
        if (vu >= 3) return 1f;
        // the classic scale gives 0 VU about 70% of the way across
        if (vu < 0) return 0.70f * (float) Math.pow((vu + 20) / 20f, 1.7);
        return 0.70f + 0.30f * vu / 3f;
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        float dt = mLast == 0 ? 0.016f : Math.min(0.1f, (now - mLast) / 1000f);
        mLast = now;
        boolean moving = false;
        for (int i = 0; i < 2; i++) {
            float k = 1f - (float) Math.exp(-dt / 0.065f); // ~300 ms to 99%
            float n = mNeedle[i] + (mTarget[i] - mNeedle[i]) * k;
            if (Math.abs(n - mNeedle[i]) > 0.01f) moving = true;
            mNeedle[i] = n;
        }
        float gap = 10 * mD, w = (getWidth() - gap) / 2f;
        drawMeter(c, 0, w, 0, now);
        drawMeter(c, w + gap, w, 1, now);
        if (moving || now < Math.max(mPeakUntil[0], mPeakUntil[1])) postInvalidateOnAnimation();
    }

    private void drawMeter(Canvas c, float x, float w, int ch, long now) {
        float h = getHeight();
        // bezel and the backlit face
        mR.set(x, 0, x + w, h);
        mPaint.setColor(0xff070708);
        c.drawRoundRect(mR, 6 * mD, 6 * mD, mPaint);
        mR.inset(4 * mD, 4 * mD);
        int faceTop = mLit ? 0xfff6e7bd : 0xff5d5748, faceBot = mLit ? 0xffd9bf7e : 0xff3d3a31;
        mPaint.setShader(new LinearGradient(0, mR.top, 0, mR.bottom, faceTop, faceBot, Shader.TileMode.CLAMP));
        c.drawRoundRect(mR, 4 * mD, 4 * mD, mPaint);
        mPaint.setShader(null);
        if (mLit) {
            mPaint.setShader(new RadialGradient(mR.centerX(), mR.bottom, mR.width() * 0.75f,
                    0x55fff1c9, 0x00fff1c9, Shader.TileMode.CLAMP));
            c.drawRoundRect(mR, 4 * mD, 4 * mD, mPaint);
            mPaint.setShader(null);
        }

        // scale from -142 to -38 degrees: fit its width (sin 52 = 0.79) and the face height
        float a0 = -142f, a1 = -38f; // degrees, left to right
        float rad = Math.min((mR.width() / 2f - 18 * mD) / 0.79f, mR.height() + 6 * mD - 26 * mD);
        float px = mR.centerX(), py = mR.top + 26 * mD + rad;
        RectF face = new RectF(mR);
        c.save();
        c.clipRect(face);
        int ink = mLit ? 0xff1d1a14 : 0xff2a2824;

        // the scale arc, red past 0 VU
        mR.set(px - rad, py - rad, px + rad, py + rad);
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(1.4f * mD);
        float zero = a0 + (a1 - a0) * pos(0);
        mPaint.setColor(ink);
        c.drawArc(mR, a0, zero - a0, false, mPaint);
        mPaint.setStrokeWidth(4 * mD);
        mPaint.setColor(mLit ? 0xffc8321f : 0xff5a2a22);
        c.drawArc(mR, zero, a1 - zero, false, mPaint);
        mPaint.setStrokeWidth(1.4f * mD);
        mText.setTextSize(9 * mD);
        for (float m : MARKS) {
            double a = Math.toRadians(a0 + (a1 - a0) * pos(m));
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
            boolean red = m > 0;
            mPaint.setColor(red ? (mLit ? 0xffc8321f : 0xff5a2a22) : ink);
            float r0 = rad, r1 = rad + (m == 0 || m == -20 || m == 3 ? 9 : 6) * mD;
            c.drawLine(px + cos * r0, py + sin * r0, px + cos * r1, py + sin * r1, mPaint);
            mText.setColor(mPaint.getColor());
            String s = m > 0 ? "+" + (int) m : String.valueOf((int) m);
            float tr = r1 + 8 * mD;
            c.drawText(s, px + cos * tr, py + sin * tr + 3 * mD, mText);
        }
        mPaint.setStyle(Paint.Style.FILL);

        mText.setTextSize(13 * mD);
        mText.setColor(ink);
        mText.setLetterSpacing(0.2f);
        float label = Math.min(py - rad * 0.42f, face.bottom - 30 * mD);
        c.drawText("VU", px, label, mText);
        mText.setTextSize(9 * mD);
        c.drawText(ch == 0 ? "LEFT" : "RIGHT", px, label + 13 * mD, mText);
        mText.setLetterSpacing(0f);

        // the needle, with its shadow on the face
        double a = Math.toRadians(a0 + (a1 - a0) * pos(mNeedle[ch]));
        float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
        float tip = rad + 6 * mD, base = rad * 0.35f;
        mPaint.setStrokeCap(Paint.Cap.ROUND);
        mPaint.setStrokeWidth(2.2f * mD);
        mPaint.setColor(0x33000000);
        c.drawLine(px + cos * base + 2 * mD, py + sin * base + 3 * mD, px + cos * tip + 2 * mD,
                py + sin * tip + 3 * mD, mPaint);
        mPaint.setStrokeWidth(1.6f * mD);
        mPaint.setColor(0xff14110c);
        c.drawLine(px + cos * base, py + sin * base, px + cos * tip, py + sin * tip, mPaint);
        c.restore();

        // the cover over the pivot, and the peak light
        float y0 = getHeight() - 4 * mD - 12 * mD;
        mPath.reset();
        mR.set(x + 4 * mD, y0, x + w - 4 * mD, getHeight() - 4 * mD);
        mPaint.setShader(new LinearGradient(0, mR.top, 0, mR.bottom, 0xff2a2c31, 0xff141518, Shader.TileMode.CLAMP));
        c.drawRoundRect(mR, 3 * mD, 3 * mD, mPaint);
        mPaint.setShader(null);
        Gear.led(c, x + w - 16 * mD, 16 * mD, 3.5f * mD, Gear.RED, mLit && now < mPeakUntil[ch], mPaint);
        mText.setTextSize(7 * mD);
        mText.setColor(ink);
        c.drawText("PEAK", x + w - 16 * mD, 30 * mD, mText);
    }
}
