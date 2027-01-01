// SPDX-License-Identifier: GPL-3.0-or-later
package org.resona.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.Locale;

/**
 * A ten band graphic equalizer: a fader per band in its slot, a dB scale
 * printed across the panel, and a thin amber line joining the caps so the
 * curve still reads at a glance. -15..+15 dB in half dB steps; double tap a
 * fader to flatten it. Same listener as EqCurveView.
 */
public final class FaderBank extends View {
    public interface OnChange {
        void onEq(float[] gains, boolean done);
    }

    private static final String[] FREQ = {"32", "64", "125", "250", "500", "1K", "2K", "4K", "8K", "16K"};
    private static final float MAX = 15f;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mR = new RectF();
    private final Path mPath = new Path();
    private final float mD;
    private final float[] mGain = new float[10];
    private OnChange mListener;
    private int mDrag = -1;
    private long mLastTap;
    private int mLastTapBand = -1;

    public FaderBank(Context c) {
        super(c);
        mD = c.getResources().getDisplayMetrics().density;
        mText.setTypeface(Gear.label());
        mText.setTextAlign(Paint.Align.CENTER);
        mText.setLetterSpacing(0.1f);
        setClickable(true);
        setContentDescription("Equalizer, 10 bands");
    }

    public void setListener(OnChange l) { mListener = l; }

    public void setGains(float[] g) {
        System.arraycopy(g, 0, mGain, 0, 10);
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(getDefaultSize(0, w), resolveSize(Math.round(300 * mD), h));
    }

    private float left() { return 44 * mD; }
    private float right() { return getWidth() - 14 * mD; }
    private float top() { return 30 * mD; }
    private float bottom() { return getHeight() - 30 * mD; }

    private float bx(int b) {
        float step = (right() - left()) / 10f;
        return left() + step * (b + 0.5f);
    }

    private float gy(float g) {
        return top() + (bottom() - top()) * (MAX - g) / (2 * MAX);
    }

    private float yg(float y) {
        return MAX - (y - top()) / (bottom() - top()) * 2 * MAX;
    }

    @Override
    protected void onDraw(Canvas c) {
        float l = left(), r = right(), t = top(), b = bottom();

        // dB scale across the panel
        mText.setTextSize(9 * mD);
        mText.setTextAlign(Paint.Align.RIGHT);
        for (int db = -15; db <= 15; db += 5) {
            float y = gy(db);
            boolean zero = db == 0;
            mPaint.setColor(zero ? 0xff5b5f67 : 0xff34373d);
            mPaint.setStrokeWidth((zero ? 1.4f : 1f) * mD);
            c.drawLine(l - 4 * mD, y, r, y, mPaint);
            mText.setColor(zero ? Gear.ENGRAVE : Gear.ENGRAVE_DIM);
            c.drawText((db > 0 ? "+" : "") + db, l - 10 * mD, y + 3.5f * mD, mText);
        }
        mText.setTextAlign(Paint.Align.CENTER);

        // slots, caps, band labels
        float capW = Math.min(34 * mD, (r - l) / 10f - 10 * mD), capH = 20 * mD;
        for (int i = 0; i < 10; i++) {
            float x = bx(i);
            mR.set(x - 2.5f * mD, t - 6 * mD, x + 2.5f * mD, b + 6 * mD);
            mPaint.setColor(0xff050506);
            c.drawRoundRect(mR, 2.5f * mD, 2.5f * mD, mPaint);
            mPaint.setColor(0x22ffffff);
            c.drawRect(x + 2.5f * mD, t - 6 * mD, x + 3.3f * mD, b + 6 * mD, mPaint);

            mText.setTextSize(10 * mD);
            mText.setColor(Gear.ENGRAVE_DIM);
            c.drawText(FREQ[i], x, getHeight() - 8 * mD, mText);
            mText.setColor(i == mDrag ? Gear.AMBER : Gear.ENGRAVE);
            String v = mGain[i] == 0 ? "0" : String.format(Locale.ROOT, "%+.1f", mGain[i]);
            c.drawText(v, x, 14 * mD, mText);
        }

        // the curve through the caps, under them
        mPath.reset();
        for (int i = 0; i < 10; i++) {
            float x = bx(i), y = gy(mGain[i]);
            if (i == 0) mPath.moveTo(x, y);
            else {
                float px = bx(i - 1), py = gy(mGain[i - 1]);
                mPath.cubicTo((px + x) / 2, py, (px + x) / 2, y, x, y);
            }
        }
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(2 * mD);
        mPaint.setColor(0xccffb340);
        mPaint.setShadowLayer(6 * mD, 0, 0, 0x88ffb340);
        c.drawPath(mPath, mPaint);
        mPaint.clearShadowLayer();
        mPaint.setStyle(Paint.Style.FILL);

        for (int i = 0; i < 10; i++) {
            float x = bx(i), y = gy(mGain[i]);
            mR.set(x - capW / 2, y - capH / 2, x + capW / 2, y + capH / 2);
            mPaint.setColor(0x99000000);
            c.drawRoundRect(mR.left, mR.top + 3 * mD, mR.right, mR.bottom + 3 * mD, 3 * mD, 3 * mD, mPaint);
            boolean hot = i == mDrag;
            mPaint.setShader(new LinearGradient(0, mR.top, 0, mR.bottom,
                    new int[] {0xff5c6068, 0xff2e3136, 0xff45484f}, new float[] {0, 0.55f, 1},
                    Shader.TileMode.CLAMP));
            c.drawRoundRect(mR, 3 * mD, 3 * mD, mPaint);
            mPaint.setShader(null);
            // grip ridges and the index line
            mPaint.setColor(0x40000000);
            for (int k = -2; k <= 2; k++) {
                if (k == 0) continue;
                float ry = y + k * 3.2f * mD;
                c.drawRect(mR.left + 3 * mD, ry, mR.right - 3 * mD, ry + 0.9f * mD, mPaint);
            }
            mPaint.setColor(hot ? Gear.AMBER : 0xffe8e8e8);
            c.drawRect(mR.left + 2 * mD, y - 0.9f * mD, mR.right - 2 * mD, y + 0.9f * mD, mPaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                int best = 0;
                for (int b = 1; b < 10; b++)
                    if (Math.abs(bx(b) - e.getX()) < Math.abs(bx(best) - e.getX())) best = b;
                // only near a cap: anywhere else the page scrolls as usual
                if (Math.abs(gy(mGain[best]) - e.getY()) > 36 * mD) return false;
                long now = e.getEventTime();
                if (best == mLastTapBand && now - mLastTap < 300) {
                    mGain[best] = 0;
                    performHapticFeedback(HapticFeedbackConstants.CONFIRM);
                    if (mListener != null) mListener.onEq(mGain.clone(), true);
                    mLastTapBand = -1;
                    invalidate();
                    return true;
                }
                mLastTap = now;
                mLastTapBand = best;
                mDrag = best;
                getParent().requestDisallowInterceptTouchEvent(true);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                if (mDrag >= 0) {
                    float g = Math.round(Math.max(-MAX, Math.min(MAX, yg(e.getY()))) * 2) / 2f;
                    if (g != mGain[mDrag]) {
                        mGain[mDrag] = g;
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        if (mListener != null) mListener.onEq(mGain.clone(), false);
                    }
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (mDrag >= 0 && mListener != null) mListener.onEq(mGain.clone(), true);
                mDrag = -1;
                invalidate();
                return true;
        }
        return super.onTouchEvent(e);
    }
}
