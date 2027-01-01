// SPDX-License-Identifier: GPL-3.0-or-later
package org.resona.android;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.widget.TextView;

import java.util.Random;

/**
 * The studio rack look: brushed metal panels with screws, dark glass screens,
 * engraved labels and LEDs. One fixed palette, dark, like the gear it copies.
 */
final class Gear {
    private Gear() {}

    // Metal and glass
    static final int CHASSIS = 0xff0d0e10;
    static final int PANEL = 0xff1d1f23;
    static final int PANEL_HI = 0xff2a2d32;
    static final int PANEL_LO = 0xff141518;
    static final int BEVEL_HI = 0x30ffffff;
    static final int BEVEL_LO = 0x80000000;
    static final int GLASS = 0xff0a0f0d;
    static final int GLASS_EDGE = 0xff050706;

    // Print on the panel, and the screen's phosphor
    static final int ENGRAVE = 0xffb9bcc2;
    static final int ENGRAVE_DIM = 0xff6e727a;
    static final int PHOSPHOR = 0xff7dffc4;
    static final int PHOSPHOR_DIM = 0xff2f6b55;
    static final int GRID = 0xff16261f;

    // Lights
    static final int AMBER = 0xffffb340;
    static final int AMBER_DIM = 0xff4a3416;
    static final int GREEN = 0xff5cff8a;
    static final int RED = 0xffff4d3d;
    static final int LED_OFF = 0xff2b2d31;

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }

    /** Condensed, wide tracked caps, like silkscreen on a front panel. */
    static Typeface label() {
        return Type.get(650, 0, 80);
    }

    /** Readouts on the screens. */
    static Typeface mono() {
        return Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);
    }

    static TextView engraved(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s.toUpperCase(java.util.Locale.ROOT));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(label());
        t.setLetterSpacing(0.18f);
        t.setIncludeFontPadding(false);
        t.setShadowLayer(0.01f, 0, 1.2f * c.getResources().getDisplayMetrics().density, 0xcc000000);
        return t;
    }

    static TextView readout(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(mono());
        t.setIncludeFontPadding(false);
        t.setShadowLayer(6 * c.getResources().getDisplayMetrics().density, 0, 0, color & 0x88ffffff);
        return t;
    }

    private static Bitmap sBrush;

    /** A tile of fine horizontal streaks: brushed aluminium, made once. */
    static synchronized Bitmap brush() {
        if (sBrush != null) return sBrush;
        int w = 512, h = 256;
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint();
        Random r = new Random(6);
        for (int y = 0; y < h; y++) {
            int a = 6 + r.nextInt(14);
            p.setColor(((r.nextBoolean() ? 0xffffff : 0x000000)) | (a << 24));
            float x0 = r.nextInt(w), len = 80 + r.nextInt(w);
            cv.drawLine(x0 - len, y + 0.5f, x0 + len, y + 0.5f, p);
            cv.drawLine(x0 - len + w, y + 0.5f, x0 + len + w, y + 0.5f, p);
            cv.drawLine(x0 - len - w, y + 0.5f, x0 + len - w, y + 0.5f, p);
        }
        sBrush = b;
        return b;
    }

    /** Draws one screw head: a dished disc with a slot at a fixed random angle. */
    static void screw(Canvas c, float cx, float cy, float r, float angle, Paint p) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(cx - r * 0.3f, cy - r * 0.35f, r * 1.4f,
                0xff8a8e95, 0xff2c2e33, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, r, p);
        p.setShader(null);
        p.setColor(0x99000000);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(r * 0.12f);
        c.drawCircle(cx, cy, r, p);
        p.setStrokeWidth(r * 0.28f);
        p.setStrokeCap(Paint.Cap.ROUND);
        float dx = (float) Math.cos(angle) * r * 0.62f, dy = (float) Math.sin(angle) * r * 0.62f;
        p.setColor(0xcc121316);
        c.drawLine(cx - dx, cy - dy, cx + dx, cy + dy, p);
        p.setStyle(Paint.Style.FILL);
    }

    /**
     * A front panel: brushed metal with a bevel, rounded a little, and screws in
     * the corners when asked. Used as a background.
     */
    static final class Panel extends Drawable {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mBrush = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mR = new RectF();
        private final float mRadius, mScrew, mD;
        private final boolean mScrews;
        private final int mTop, mBottom;

        Panel(Context c, boolean screws) {
            this(c, screws, PANEL_HI, PANEL_LO);
        }

        Panel(Context c, boolean screws, int top, int bottom) {
            mD = c.getResources().getDisplayMetrics().density;
            mRadius = 6 * mD;
            mScrew = 5 * mD;
            mScrews = screws;
            mTop = top;
            mBottom = bottom;
            mBrush.setShader(new BitmapShader(brush(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            mR.set(b);
            mPaint.setShader(new LinearGradient(0, b.top, 0, b.bottom, mTop, mBottom,
                    Shader.TileMode.CLAMP));
            c.drawRoundRect(mR, mRadius, mRadius, mPaint);
            mPaint.setShader(null);
            c.drawRoundRect(mR, mRadius, mRadius, mBrush);
            // bevel: light along the top edge, shadow along the bottom
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(mD);
            mPaint.setColor(BEVEL_LO);
            c.drawRoundRect(mR, mRadius, mRadius, mPaint);
            mR.inset(mD, mD);
            mPaint.setShader(new LinearGradient(0, b.top, 0, b.bottom,
                    new int[] {BEVEL_HI, 0x00ffffff, 0x18000000}, new float[] {0, 0.3f, 1},
                    Shader.TileMode.CLAMP));
            c.drawRoundRect(mR, mRadius - mD, mRadius - mD, mPaint);
            mPaint.setShader(null);
            mPaint.setStyle(Paint.Style.FILL);
            if (mScrews && b.width() > 60 * mD && b.height() > 40 * mD) {
                float in = 11 * mD;
                screw(c, b.left + in, b.top + in, mScrew, 0.6f, mPaint);
                screw(c, b.right - in, b.top + in, mScrew, 2.1f, mPaint);
                screw(c, b.left + in, b.bottom - in, mScrew, 1.2f, mPaint);
                screw(c, b.right - in, b.bottom - in, mScrew, 2.8f, mPaint);
            }
        }

        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** A recessed dark glass screen with a faint grid and scanlines. */
    static final class Glass extends Drawable {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mR = new RectF();
        private final float mD;
        private final boolean mGrid;

        Glass(Context c, boolean grid) {
            mD = c.getResources().getDisplayMetrics().density;
            mGrid = grid;
        }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            float rad = 4 * mD;
            mR.set(b);
            // the bezel the glass sits in
            mPaint.setColor(GLASS_EDGE);
            c.drawRoundRect(mR, rad, rad, mPaint);
            mR.inset(2 * mD, 2 * mD);
            mPaint.setShader(new LinearGradient(0, mR.top, 0, mR.bottom, 0xff0e1512, GLASS,
                    Shader.TileMode.CLAMP));
            c.drawRoundRect(mR, rad, rad, mPaint);
            mPaint.setShader(null);
            c.save();
            c.clipRect(mR);
            if (mGrid) {
                mPaint.setColor(GRID);
                mPaint.setStrokeWidth(mD * 0.8f);
                float step = 16 * mD;
                for (float x = mR.left + step; x < mR.right; x += step)
                    c.drawLine(x, mR.top, x, mR.bottom, mPaint);
                for (float y = mR.top + step; y < mR.bottom; y += step)
                    c.drawLine(mR.left, y, mR.right, y, mPaint);
            }
            mPaint.setColor(0x14000000);
            for (float y = mR.top; y < mR.bottom; y += 3 * mD) c.drawRect(mR.left, y, mR.right, y + mD, mPaint);
            // a soft reflection across the top of the glass
            mPaint.setShader(new LinearGradient(0, mR.top, 0, mR.top + mR.height() * 0.45f,
                    0x12ffffff, 0x00ffffff, Shader.TileMode.CLAMP));
            c.drawRect(mR.left, mR.top, mR.right, mR.top + mR.height() * 0.45f, mPaint);
            mPaint.setShader(null);
            c.restore();
            // inner shadow along the top edge: the glass sits below the panel
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(2 * mD);
            mPaint.setShader(new LinearGradient(0, mR.top, 0, mR.bottom, 0xaa000000, 0x22000000,
                    Shader.TileMode.CLAMP));
            c.drawRoundRect(mR, rad, rad, mPaint);
            mPaint.setShader(null);
            mPaint.setStyle(Paint.Style.FILL);
        }

        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** The rack behind the modules: dark chassis with rail holes down both sides. */
    static final class Rack extends Drawable {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float mD;

        Rack(Context c) {
            mD = c.getResources().getDisplayMetrics().density;
        }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            mPaint.setShader(new LinearGradient(0, b.top, 0, b.bottom, 0xff121316, CHASSIS,
                    Shader.TileMode.CLAMP));
            c.drawRect(b, mPaint);
            mPaint.setShader(null);
        }

        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    /** Draws a glowing LED: body, lens highlight, and a halo when lit. */
    static void led(Canvas c, float cx, float cy, float r, int color, boolean on, Paint p) {
        p.setStyle(Paint.Style.FILL);
        if (on) {
            p.setShader(new RadialGradient(cx, cy, r * 3.2f, (color & 0x00ffffff) | 0x66000000,
                    color & 0x00ffffff, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r * 3.2f, p);
            p.setShader(new RadialGradient(cx - r * 0.25f, cy - r * 0.3f, r * 1.2f,
                    0xffffffff, color, Shader.TileMode.CLAMP));
        } else {
            p.setShader(new RadialGradient(cx - r * 0.25f, cy - r * 0.3f, r * 1.2f,
                    0xff4a4d53, LED_OFF, Shader.TileMode.CLAMP));
        }
        c.drawCircle(cx, cy, r, p);
        p.setShader(null);
        p.setColor(0x99000000);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(r * 0.18f);
        c.drawCircle(cx, cy, r, p);
        p.setStyle(Paint.Style.FILL);
    }
}
