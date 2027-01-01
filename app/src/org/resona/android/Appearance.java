// SPDX-License-Identifier: Apache-2.0
package org.resona.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The theme section: the page style (Material 3 or Studio), the color
 * (wallpaper or a preset) and pure black. Shared by both pages; a change
 * reopens Resona in the new look.
 */
public final class Appearance {
    private Appearance() {}

    private static final String[] STYLES = {"material", "studio"};
    private static final String[] STYLE_LABELS = {"Material 3", "Studio"};
    private static final String[] COLOR_LABELS = {"Wallpaper", "Teal", "Blue", "Purple", "Pink",
            "Red", "Orange", "Green", "Mono"};

    /** The controls, for a card on the Material page or a dialog. */
    public static LinearLayout build(Activity a) {
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        String style = Theme.style(a);

        col.addView(label(a, "Style", 0));
        int cur = "studio".equals(style) ? 1 : 0;
        col.addView(new ButtonGroup(a, STYLE_LABELS, cur, true, i -> {
            if (STYLES[i].equals(Theme.style(a))) return;
            Theme.setStyle(a, STYLES[i]);
            col.postDelayed(() -> restart(a), 220);
        }));
        TextView hint = Ui.text(a, "studio".equals(style)
                ? "A hardware rack with knobs, faders and meters. Colors below apply to Material 3."
                : "Material 3 Expressive, in your wallpaper's colors or a preset.", 13, R.color.text_dim);
        hint.setPadding(Ui.dp(a, 4), Ui.dp(a, 8), 0, 0);
        col.addView(hint);

        col.addView(label(a, "Color", 20));
        LinearLayout swatches = new LinearLayout(a);
        swatches.setOrientation(LinearLayout.HORIZONTAL);
        String theme = Theme.current(a);
        for (int i = 0; i < Theme.NAMES.length; i++) {
            final String name = Theme.NAMES[i];
            View s = swatch(a, seed(a, Theme.HUES[i]), name.equals(theme), COLOR_LABELS[i]);
            s.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                if (name.equals(Theme.current(a))) return;
                Theme.set(a, name, Theme.pureBlack(a));
                v.setSelected(true);
                col.postDelayed(() -> restart(a), 220);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(a, 48), Ui.dp(a, 48));
            lp.setMarginEnd(Ui.dp(a, 10));
            swatches.addView(s, lp);
        }
        android.widget.HorizontalScrollView sc = new android.widget.HorizontalScrollView(a);
        sc.setHorizontalScrollBarEnabled(false);
        sc.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sc.addView(swatches);
        col.addView(sc);

        LinearLayout black = new LinearLayout(a);
        black.setGravity(Gravity.CENTER_VERTICAL);
        black.setPadding(Ui.dp(a, 4), Ui.dp(a, 20), 0, 0);
        LinearLayout texts = new LinearLayout(a);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView bt = Ui.text(a, "Pure black", 17, R.color.text);
        bt.setTypeface(Type.title());
        texts.addView(bt);
        TextView bd = Ui.text(a, "A #000 background in dark mode, for OLED screens", 14, R.color.text_dim);
        texts.addView(bd);
        black.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        M3Switch sw = new M3Switch(a);
        sw.setChecked(Theme.pureBlack(a));
        sw.setOnCheckedChangeListener((b, v) -> {
            Theme.set(a, Theme.current(a), v);
            col.postDelayed(() -> restart(a), 260);
        });
        black.addView(sw);
        col.addView(black);
        return col;
    }

    /** The same controls in a dialog (the Studio page). */
    public static void show(Activity a) {
        LinearLayout body = build(a);
        int p = Ui.dp(a, 24);
        body.setPadding(p, Ui.dp(a, 8), p, 0);
        new AlertDialog.Builder(a).setTitle("Appearance").setView(body)
                .setPositiveButton("Done", null).show();
    }

    /** Reopen Resona; its launcher activity picks the page for the style. */
    static void restart(Activity a) {
        Intent i = new Intent(a, ResonaActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        a.startActivity(i);
        a.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    private static TextView label(Activity a, String s, int topDp) {
        TextView t = Ui.text(a, s, 14, R.color.text_dim);
        t.setTypeface(Type.label());
        t.setPadding(Ui.dp(a, 4), Ui.dp(a, topDp), 0, Ui.dp(a, 10));
        return t;
    }

    /** A swatch's color: the wallpaper's accent, gray, or the preset's hue. */
    private static int seed(Activity a, float hue) {
        if (hue == -1) return a.getColor(android.R.color.system_accent1_400);
        if (hue == -2) return 0xff8e8e93;
        return Color.HSVToColor(new float[] {hue, 0.55f, 0.78f});
    }

    /** A round swatch that morphs to a rounded square with a check when picked. */
    private static View swatch(Activity a, int color, boolean on, String name) {
        FrameLayout f = new FrameLayout(a);
        float full = Ui.dp(a, 24);
        Shape s = new Shape(color, full).pressed(Ui.dp(a, Ui.CORNER_S))
                .selected(color, Ui.dp(a, Ui.CORNER_M));
        s.settle(on);
        f.setBackground(Ui.ripple(a, s));
        ImageView check = new ImageView(a);
        check.setImageResource(R.drawable.ic_check);
        check.setColorFilter(Color.WHITE);
        check.setVisibility(on ? View.VISIBLE : View.GONE);
        f.addView(check, new FrameLayout.LayoutParams(Ui.dp(a, 22), Ui.dp(a, 22), Gravity.CENTER));
        f.setSelected(on);
        f.setClickable(true);
        f.setContentDescription(name + (on ? ", selected" : ""));
        return f;
    }
}
