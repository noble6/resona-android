// SPDX-License-Identifier: GPL-3.0-or-later
package org.resona.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.Locale;

/**
 * A rotary knob: a knurled cap with a pointer over a ring of ticks, and an
 * amber arc for the value. Drag up or right to turn it up; double tap puts it
 * back where the profile had it. 0..1 like M3Slider, same listener.
 */
public final class Knob extends View {
    public interface Listener {
        void onValue(float value, boolean done);
    }

    private static final float START = 135f, SWEEP = 270f;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mArc = new RectF();
    private final float mD;
    private float mValue, mDefault = -1;
    private String mLabel = "", mUnit = "";
    private float mMin, mMax = 1;
    private Listener mListener;
    private float mLastX, mLastY;
    private boolean mDragging;
    private int mLastTick = -1;
    private long mLastTap;

    public Knob(Context c) {
        super(c);
        mD = c.getResources().getDisplayMetrics().density;
        mText.setTypeface(Gear.label());
        mText.setTextAlign(Paint.Align.CENTER);
        mText.setLetterSpacing(0.15f);
        setClickable(true);
        setFocusable(true);
        setHapticFeedbackEnabled(true);
    }

    public void setListener(Listener l) { mListener = l; }

    /** The shown scale: what 0 and 1 mean, for the readout under the knob. */
    public void setRange(String label, float min, float max, String unit) {
        mLabel = label.toUpperCase(Locale.ROOT);
        mMin = min;
        mMax = max;
        mUnit = unit;
        setContentDescription(label);
        invalidate();
    }

    public void setValue(float v) {
        mValue = Math.max(0f, Math.min(1f, v));
        invalidate();
    }

    public void setDefault(float v) { mDefault = v; }

    public float value() { return mValue; }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(resolveSize(Math.round(96 * mD), w), resolveSize(Math.round(118 * mD), h));
    }

    @Override
    public void setEnabled(boolean on) {
        super.setEnabled(on);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), size = Math.min(w, getHeight() - 30 * mD);
        float cx = w / 2f, cy = size / 2f + 2 * mD;
        float ring = size / 2f - 6 * mD, cap = ring * 0.66f;
        boolean on = isEnabled();

        // ticks around the scale, lit up to the value
        mPaint.setStrokeCap(Paint.Cap.ROUND);
        int ticks = 21;
        for (int i = 0; i < ticks; i++) {
            float f = i / (float) (ticks - 1);
            double a = Math.toRadians(START + SWEEP * f);
            boolean major = i % 5 == 0;
            float r0 = ring - (major ? 5 : 3) * mD, r1 = ring;
            boolean lit = on && f <= mValue + 1e-4f;
            mPaint.setColor(lit ? Gear.AMBER : (major ? Gear.ENGRAVE_DIM : 0xff45484e));
            mPaint.setStrokeWidth((major ? 1.8f : 1.2f) * mD);
            c.drawLine(cx + (float) Math.cos(a) * r0, cy + (float) Math.sin(a) * r0,
                    cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1, mPaint);
        }

        // the cap: shadow, knurled rim, brushed top
        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setShader(new RadialGradient(cx, cy + 3 * mD, cap * 1.25f, 0xaa000000, 0x00000000,
                Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy + 3 * mD, cap * 1.25f, mPaint);
        mPaint.setShader(new LinearGradient(0, cy - cap, 0, cy + cap, 0xff3b3e44, 0xff15161a,
                Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, cap, mPaint);
        mPaint.setShader(null);
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(1.1f * mD);
        for (int i = 0; i < 48; i++) {
            double a = Math.PI * 2 * i / 48;
            mPaint.setColor(i % 2 == 0 ? 0x40ffffff : 0x60000000);
            float r0 = cap - 3.5f * mD;
            c.drawLine(cx + (float) Math.cos(a) * r0, cy + (float) Math.sin(a) * r0,
                    cx + (float) Math.cos(a) * cap, cy + (float) Math.sin(a) * cap, mPaint);
        }
        mPaint.setStyle(Paint.Style.FILL);
        float top = cap - 4.5f * mD;
        mPaint.setShader(new RadialGradient(cx - top * 0.35f, cy - top * 0.45f, top * 1.6f,
                0xff5a5e66, 0xff24262b, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, top, mPaint);
        mPaint.setShader(null);

        // pointer
        double a = Math.toRadians(START + SWEEP * mValue);
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(3 * mD);
        mPaint.setColor(on ? 0xfff2f2f2 : 0xff6a6d73);
        float p0 = top * 0.35f, p1 = top * 0.92f;
        c.drawLine(cx + (float) Math.cos(a) * p0, cy + (float) Math.sin(a) * p0,
                cx + (float) Math.cos(a) * p1, cy + (float) Math.sin(a) * p1, mPaint);

        // value arc outside the ticks
        mArc.set(cx - ring - 4 * mD, cy - ring - 4 * mD, cx + ring + 4 * mD, cy + ring + 4 * mD);
        mPaint.setStrokeWidth(2 * mD);
        mPaint.setColor(0xff2a2c31);
        c.drawArc(mArc, START, SWEEP, false, mPaint);
        if (on && mValue > 0) {
            mPaint.setColor(Gear.AMBER);
            mPaint.setShadowLayer(5 * mD, 0, 0, 0x99ffb340);
            c.drawArc(mArc, START, SWEEP * mValue, false, mPaint);
            mPaint.clearShadowLayer();
        }
        mPaint.setStyle(Paint.Style.FILL);

        // label and readout
        float base = getHeight() - 18 * mD;
        mText.setTextSize(10 * mD);
        mText.setColor(on ? Gear.ENGRAVE : Gear.ENGRAVE_DIM);
        c.drawText(mLabel, cx, base, mText);
        mText.setTextSize(11 * mD);
        mText.setColor(on ? Gear.AMBER : Gear.ENGRAVE_DIM);
        c.drawText(readout(), cx, base + 14 * mD, mText);
    }

    private String readout() {
        float v = mMin + (mMax - mMin) * mValue;
        if ("%".equals(mUnit)) return Math.round(mValue * 100) + "%";
        if ("°".equals(mUnit)) return Math.round(v) + "°";
        return String.format(Locale.ROOT, "%.2f", v);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mLastX = e.getX();
                mLastY = e.getY();
                mDragging = false;
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - mLastX, dy = mLastY - e.getY();
                if (!mDragging && Math.hypot(dx, dy) > 6 * mD) mDragging = true;
                if (mDragging) {
                    // a full turn for about 200dp of travel, up or right
                    float d = (dy + dx * 0.6f) / (200 * mD);
                    mLastX = e.getX();
                    mLastY = e.getY();
                    set(mValue + d, false);
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (!mDragging) {
                    long now = e.getEventTime();
                    if (now - mLastTap < 300 && mDefault >= 0) set(mDefault, false);
                    mLastTap = now;
                }
                mDragging = false;
                if (mListener != null) mListener.onValue(mValue, true);
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                mDragging = false;
                if (mListener != null) mListener.onValue(mValue, true);
                return true;
        }
        return false;
    }

    private void set(float v, boolean done) {
        v = Math.max(0f, Math.min(1f, v));
        if (v == mValue) return;
        mValue = v;
        int tick = Math.round(v * 20);
        if (tick != mLastTick) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            mLastTick = tick;
        }
        invalidate();
        if (mListener != null) mListener.onValue(mValue, done);
    }

    // Accessibility: a slider, adjustable with the volume style actions

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(android.widget.SeekBar.class.getName());
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(
                AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0, 100, mValue * 100));
        if (isEnabled()) {
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        }
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        if (isEnabled() && (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                || action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) {
            set(mValue + (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 0.05f : -0.05f), false);
            if (mListener != null) mListener.onValue(mValue, true);
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }
}
