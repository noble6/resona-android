// SPDX-License-Identifier: Apache-2.0
package org.resona.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Material 3 Expressive slider: a thick rounded track split by a tall bar
 * handle with a gap on each side. The handle narrows while dragged; a stop
 * dot marks the end of the track. Horizontal drags only, so vertical
 * scrolling of the page still works.
 */
public final class M3Slider extends View {
    public interface Listener {
        void onValue(float value, boolean done);
    }

    private final Paint mActive = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mInactive = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHandle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mStop = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final float mDp;
    private final int mSlop;
    private float mValue, mHandleW, mDownX;
    private boolean mDragging;
    private android.animation.ValueAnimator mAnim;
    private Listener mListener;

    public M3Slider(Context c) {
        super(c);
        mDp = c.getResources().getDisplayMetrics().density;
        mSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        mActive.setColor(Theme.color(c, R.color.accent));
        mHandle.setColor(Theme.color(c, R.color.accent));
        mInactive.setColor(Theme.color(c, R.color.secondary_container));
        mStop.setColor(Theme.color(c, R.color.accent));
        mHandleW = 4 * mDp;
        setFocusable(true);
    }

    public void setListener(Listener l) {
        mListener = l;
    }

    public void setValue(float v) {
        mValue = Math.max(0f, Math.min(1f, v));
        invalidate();
    }

    public float value() {
        return mValue;
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(getDefaultSize(getSuggestedMinimumWidth(), w), (int) (48 * mDp));
    }

    @Override
    protected void onDraw(Canvas c) {
        float pad = 10 * mDp, h = getHeight(), cy = h / 2f;
        float track = 16 * mDp, gap = 6 * mDp, r = track / 2f, inner = 2 * mDp;
        float left = pad, right = getWidth() - pad;
        float x = left + (right - left) * mValue;

        // Active part, up to the gap before the handle
        float aEnd = x - gap - mHandleW / 2;
        if (aEnd > left + 1) {
            mRect.set(left, cy - r, aEnd, cy + r);
            drawRound(c, mRect, r, inner, mActive);
        }
        // Inactive part, after the gap
        float iStart = x + gap + mHandleW / 2;
        if (iStart < right - 1) {
            mRect.set(iStart, cy - r, right, cy + r);
            drawRound(c, mRect, inner, r, mInactive);
            // Stop indicator at the end
            if (right - iStart > track) c.drawCircle(right - r, cy, 2 * mDp, mStop);
        }
        // Handle
        float hh = 44 * mDp;
        mRect.set(x - mHandleW / 2, cy - hh / 2, x + mHandleW / 2, cy + hh / 2);
        c.drawRoundRect(mRect, mHandleW / 2, mHandleW / 2, mHandle);
    }

    /** Round rect with different radii on the left and right ends. */
    private static void drawRound(Canvas c, RectF r, float leftR, float rightR, Paint p) {
        android.graphics.Path path = new android.graphics.Path();
        float lr = Math.min(leftR, r.width() / 2), rr = Math.min(rightR, r.width() / 2);
        path.addRoundRect(r, new float[] {lr, lr, rr, rr, rr, rr, lr, lr},
                android.graphics.Path.Direction.CW);
        c.drawPath(path, p);
    }

    private void handleWidth(float to) {
        if (mAnim != null) mAnim.cancel();
        mAnim = Motion.animate(mHandleW, to, Motion.FAST, a -> {
            mHandleW = (float) a.getAnimatedValue();
            invalidate();
        });
    }

    private void track(float x) {
        float pad = 10 * mDp;
        float v = (x - pad) / (getWidth() - 2 * pad);
        v = Math.max(0f, Math.min(1f, v));
        if (v != mValue) {
            mValue = v;
            invalidate();
            if (mListener != null) mListener.onValue(mValue, false);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = e.getX();
                mDragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!mDragging && Math.abs(e.getX() - mDownX) > mSlop) {
                    mDragging = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    handleWidth(2 * mDp);
                }
                if (mDragging) track(e.getX());
                return true;
            case MotionEvent.ACTION_UP:
                if (!mDragging) track(e.getX()); // tap to set
                finish(true);
                return true;
            case MotionEvent.ACTION_CANCEL:
                // The page took the gesture (vertical scroll)
                finish(mDragging);
                return true;
        }
        return false;
    }

    private void finish(boolean changed) {
        if (mDragging) handleWidth(4 * mDp);
        mDragging = false;
        if (!changed) return;
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        if (mListener != null) mListener.onValue(mValue, true);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(android.widget.SeekBar.class.getName());
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(
                AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0, 100, mValue * 100));
    }
}
