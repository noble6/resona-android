// SPDX-License-Identifier: GPL-3.0-or-later
package org.resona.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.widget.CompoundButton;

import java.util.Locale;

/**
 * A push key from a mixing desk: a raised cap that sinks while pressed, its
 * label printed on it, and an LED strip along the top that lights when on.
 * A toggle by default; as a radio key a tap only ever turns it on.
 */
public final class LedKey extends CompoundButton {
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mR = new RectF();
    private final float mD;
    private int mLed = Gear.AMBER;
    private boolean mRadio;
    private boolean mDown;

    public LedKey(Context c, String label) {
        super(c);
        mD = c.getResources().getDisplayMetrics().density;
        setButtonDrawable(null);
        setBackground(null);
        // Made without a style, a CompoundButton isn't clickable on its own
        setClickable(true);
        setFocusable(true);
        setText(label.toUpperCase(Locale.ROOT));
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        setTypeface(Gear.label());
        setLetterSpacing(0.14f);
        setAllCaps(false);
        setGravity(Gravity.CENTER);
        setIncludeFontPadding(false);
        setSingleLine(true);
        int h = Math.round(16 * mD), v = Math.round(12 * mD);
        setPadding(h, v + Math.round(5 * mD), h, v);
        setMinHeight(Math.round(48 * mD));
        setMinWidth(Math.round(64 * mD));
        refresh();
    }

    public LedKey led(int color) {
        mLed = color;
        invalidate();
        return this;
    }

    /** A key in a group where one is always on: tapping it never turns it off. */
    public LedKey radio() {
        mRadio = true;
        return this;
    }

    @Override
    public void toggle() {
        if (mRadio && isChecked()) return;
        super.toggle();
    }

    @Override
    public void setChecked(boolean on) {
        super.setChecked(on);
        refresh();
    }

    @Override
    public void setEnabled(boolean on) {
        super.setEnabled(on);
        refresh();
    }

    private void refresh() {
        if (mPaint == null) return; // called from the super constructor
        setTextColor(!isEnabled() ? Gear.ENGRAVE_DIM : isChecked() ? 0xfff4f1ea : Gear.ENGRAVE);
        invalidate();
    }

    @Override
    public boolean performClick() {
        performHapticFeedback(isChecked() && !mRadio ? HapticFeedbackConstants.TOGGLE_OFF
                : HapticFeedbackConstants.TOGGLE_ON);
        return super.performClick();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) mDown = true;
        else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) mDown = false;
        invalidate();
        return super.onTouchEvent(e);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), r = 5 * mD;
        boolean on = isChecked(), en = isEnabled();
        float sink = mDown ? 1.5f * mD : 0f;
        // a single line TextView scrolls its canvas to centre the text: draw the key unscrolled
        c.save();
        c.translate(getScrollX(), getScrollY());

        // the hole the key sits in
        mR.set(0, 0, w, h);
        mPaint.setColor(0xff08090a);
        c.drawRoundRect(mR, r + mD, r + mD, mPaint);

        // the cap, raised; lower and darker while held
        mR.set(2 * mD, 2 * mD + sink, w - 2 * mD, h - 3 * mD + sink);
        int top = on ? 0xff3a3d43 : 0xff33363c, bottom = on ? 0xff202226 : 0xff1c1e22;
        if (mDown) { top = 0xff2b2e33; bottom = 0xff18191c; }
        mPaint.setShader(new LinearGradient(0, mR.top, 0, mR.bottom, top, bottom, Shader.TileMode.CLAMP));
        c.drawRoundRect(mR, r, r, mPaint);
        mPaint.setShader(null);
        if (!mDown) {
            mPaint.setColor(0x80000000);
            c.drawRect(mR.left + r, mR.bottom, mR.right - r, mR.bottom + 1.5f * mD, mPaint);
        }
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(mD);
        mPaint.setColor(0x26ffffff);
        c.drawLine(mR.left + r, mR.top + 0.5f * mD, mR.right - r, mR.top + 0.5f * mD, mPaint);
        mPaint.setStyle(Paint.Style.FILL);

        // LED strip along the top of the cap
        float lw = Math.min(mR.width() - 16 * mD, 36 * mD);
        float lx = (w - lw) / 2f, ly = mR.top + 5 * mD;
        mR.set(lx, ly, lx + lw, ly + 3.5f * mD);
        if (on && en) {
            mPaint.setShadowLayer(7 * mD, 0, 0, (mLed & 0x00ffffff) | 0xaa000000);
            mPaint.setColor(mLed);
        } else {
            mPaint.setColor(on ? (mLed & 0x00ffffff) | 0x55000000 : Gear.LED_OFF);
        }
        c.drawRoundRect(mR, 2 * mD, 2 * mD, mPaint);
        mPaint.clearShadowLayer();
        c.restore();

        c.save();
        c.translate(0, sink);
        super.onDraw(c);
        c.restore();
    }
}
