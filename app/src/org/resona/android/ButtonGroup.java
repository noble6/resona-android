// SPDX-License-Identifier: Apache-2.0
package org.resona.android;

import android.content.Context;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/**
 * A Material 3 Expressive button group of toggle buttons, one selected.
 *
 * Standard: separate buttons 12dp apart that wrap onto more rows. A button
 * is fully round at rest and squares off to the medium corner when selected.
 *
 * Connected: one row of buttons 2dp apart sharing the width, fully round on
 * the outside with 8dp inner corners. The selected one goes fully round.
 */
public final class ButtonGroup extends ViewGroup {
    public interface OnPick {
        void onPick(int index);
    }

    private final boolean mConnected;
    private final int mGapX, mGapY, mHeight;
    private final float mDp;

    public ButtonGroup(Context c, String[] labels, int selected, boolean connected, OnPick l) {
        super(c);
        mConnected = connected;
        mDp = c.getResources().getDisplayMetrics().density;
        mGapX = Math.round((connected ? 2 : 12) * mDp);
        mGapY = Math.round(8 * mDp);
        mHeight = Math.round(48 * mDp);
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            addView(button(c, labels[i], i == selected, v -> {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                for (int k = 0; k < getChildCount(); k++) select((TextView) getChildAt(k), k == idx);
                if (l != null) l.onPick(idx);
            }));
        }
        if (connected) shapeConnected();
    }

    private TextView button(Context c, String label, boolean on, View.OnClickListener l) {
        TextView t = new TextView(c);
        t.setText(label);
        t.setTextSize(15);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER);
        int pad = Math.round(20 * mDp);
        t.setPadding(pad, 0, pad, 0);
        float full = mHeight / 2f;
        Shape s = new Shape(Theme.color(c, R.color.secondary_container), full)
                .pressed(Ui.CORNER_S * mDp)
                .selected(Theme.color(c, R.color.accent),
                        (mConnected ? full : Ui.CORNER_M * mDp));
        s.settle(on);
        t.setBackground(Ui.ripple(c, s));
        t.setOnClickListener(l);
        select(t, on);
        return t;
    }

    private void select(TextView t, boolean on) {
        t.setSelected(on);
        t.setTypeface(on ? Type.emphasized() : Type.label());
        t.setTextColor(Theme.color(getContext(), on ? R.color.on_accent : R.color.on_secondary_container));
    }

    /** Outer corners fully round, inner corners 8dp. */
    private void shapeConnected() {
        int n = getChildCount();
        float full = mHeight / 2f, inner = 8 * mDp;
        for (int i = 0; i < n; i++) {
            android.graphics.drawable.RippleDrawable r =
                    (android.graphics.drawable.RippleDrawable) getChildAt(i).getBackground();
            Shape s = (Shape) r.getDrawable(0);
            float l = i == 0 ? full : inner, rt = i == n - 1 ? full : inner;
            s.setRest(l, rt, rt, l);
        }
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int width = MeasureSpec.getSize(wSpec);
        int n = getChildCount();
        int hs = MeasureSpec.makeMeasureSpec(mHeight, MeasureSpec.EXACTLY);
        if (mConnected) {
            int each = n == 0 ? 0 : (width - mGapX * (n - 1)) / n;
            for (int i = 0; i < n; i++)
                getChildAt(i).measure(MeasureSpec.makeMeasureSpec(each, MeasureSpec.EXACTLY), hs);
            setMeasuredDimension(width, mHeight);
            return;
        }
        int x = 0, rows = n == 0 ? 0 : 1;
        for (int i = 0; i < n; i++) {
            View v = getChildAt(i);
            v.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST), hs);
            int w = v.getMeasuredWidth();
            if (x > 0 && x + w > width) {
                rows++;
                x = 0;
            }
            x += w + mGapX;
        }
        setMeasuredDimension(width, rows * mHeight + Math.max(0, rows - 1) * mGapY);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l, x = 0, y = 0;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            int w = v.getMeasuredWidth();
            if (!mConnected && x > 0 && x + w > width) {
                x = 0;
                y += mHeight + mGapY;
            }
            int left = rtl ? width - x - w : x;
            v.layout(left, y, left + w, y + mHeight);
            x += w + mGapX;
        }
    }
}
