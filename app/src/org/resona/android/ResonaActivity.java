// SPDX-License-Identifier: GPL-3.0-or-later
package org.resona.android;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;


import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Resona: one switch, a profile, and every effect when you want it. */
public class ResonaActivity extends Activity implements ResonaController.Listener {

    /** One effect card: an on/off key, sliders, and optional choice chips. */
    private static final class Fx {
        final String title, desc, onKey, prefix;
        final List<Object[]> sliders = new ArrayList<>(); // key, label, min, max
        String chipsKey;
        String[] chips;
        boolean headphonesOnly;

        Fx(String title, String desc, String onKey, String prefix) {
            this.title = title;
            this.desc = desc;
            this.onKey = onKey;
            this.prefix = prefix;
        }

        Fx slider(String key, String label, float min, float max) {
            sliders.add(new Object[] {key, label, min, max});
            return this;
        }

        Fx chips(String key, String[] names) {
            chipsKey = key;
            chips = names;
            return this;
        }
    }

    private static final List<Fx> EFFECTS = new ArrayList<>();
    static {
        EFFECTS.add(new Fx("DeepBass", "Harmonics your ear hears as deep bass, so even small speakers sound big",
                "bass_on", "bass_").slider("bass_amt", "Amount", 0, 1).slider("bass_punch", "Punch", 0, 1)
                .chips("bass_type", ResonaPresets.BASS_TYPES));
        EFFECTS.add(new Fx("Clarity", "Restores the air and detail lossy streaming takes away",
                "clar_on", "clar_").slider("clar_amt", "Amount", 0, 1));
        EFFECTS.add(new Fx("Voice Focus", "Lifts dialogue in the centre so it cuts through",
                "voice_on", "voice_").slider("voice_amt", "Amount", 0, 1));
        EFFECTS.add(new Fx("3D Stage", "Wider, deeper stage that keeps the bass centred",
                "stage_on", "stage_").slider("stage_width", "Width", 0, 2)
                .slider("stage_depth", "Depth", 0, 1));
        Fx spatial = new Fx("Spatial", "Virtual speakers in front of you, rendered for your ears",
                "hrtf_on", "hrtf_").slider("hrtf_angle", "Speaker angle", 10, 70)
                .slider("hrtf_amt", "Amount", 0, 1);
        spatial.headphonesOnly = true;
        EFFECTS.add(spatial);
        Fx xfeed = new Fx("Crossfeed", "Natural speaker-like blend, less fatigue on headphones",
                "xfeed_on", "xfeed_").slider("xfeed_amt", "Amount", 0, 1);
        xfeed.headphonesOnly = true;
        EFFECTS.add(xfeed);
        EFFECTS.add(new Fx("Intelligent EQ", "Listens to what plays and steers the tonal balance",
                "ieq_on", "ieq_").slider("ieq_amt", "Amount", 0, 1)
                .chips("ieq_target", ResonaPresets.IEQ_TARGETS));
        EFFECTS.add(new Fx("Ambience", "A small room around the sound", "amb_on", "amb_")
                .slider("amb_mix", "Mix", 0, 1).slider("amb_size", "Size", 0, 1));
        EFFECTS.add(new Fx("Tube Warmth", "The even-harmonic glow of a valve amp", "tube_on", "tube_")
                .slider("tube_drive", "Drive", 0, 1));
        EFFECTS.add(new Fx("Smart Leveler", "No more volume jumps between songs, ads and scenes",
                "lev_on", "lev_").slider("lev_amt", "Amount", 0, 1));
        EFFECTS.add(new Fx("Adaptive Loudness", "Full bass and air even at low volume",
                "loud_on", "loud_").slider("loud_amt", "Amount", 0, 1));
    }

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private ResonaController mCtl;
    private MorphButton mPower;
    private LinearLayout mMainSwitch;
    private M3Switch mMainToggle;
    private Shape mMainSwitchShape;
    private TextView mMainLabel;
    private SpectrumView mSpectrum;
    private EqCurveView mEq;
    private TextView mSubtitle, mMeters;
    private LinearLayout mProfiles, mEqPresets, mHardware;
    private Ui.Group mEffects;
    private boolean mResumed;
    private boolean mBuilding;

    private final Runnable mFrame = new Runnable() {
        @Override
        public void run() {
            if (!mResumed) return;
            new Thread(() -> {
                float[] scope = mCtl.isEnabled() ? mCtl.scope() : null;
                float[] m = mCtl.isEnabled() ? mCtl.meters() : null;
                float guard = m != null ? mCtl.guardDb() : 0f;
                runOnUiThread(() -> frame(scope, m, guard));
            }).start();
            mHandler.postDelayed(this, 33);
        }
    };

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }

    private TextView text(String s, float sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(Theme.color(this, color));
        t.setTypeface(Type.body());
        return t;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Ui.rounded(this, R.color.surface, Ui.CORNER_XL));
        c.setPadding(dp(22), dp(20), dp(22), dp(20));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        c.setLayoutParams(lp);
        return c;
    }

    private TextView section(String s) {
        return Ui.section(this, s);
    }

    /** Themed rounded shape with a ripple; outlineRes 0 = no stroke. */
    private android.graphics.drawable.Drawable shape(int colorRes, float radiusDp, int outlineRes) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Theme.color(this, colorRes));
        g.setCornerRadius(dp(radiusDp));
        if (outlineRes != 0) g.setStroke(dp(1), Theme.color(this, outlineRes));
        return new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(
                        (Theme.color(this, R.color.text) & 0x00ffffff) | 0x22000000), g, null);
    }

    private TextView chip(String label, boolean on, View.OnClickListener l) {
        TextView c = Ui.chip(this, label, on, v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            l.onClick(v);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(6));
        c.setLayoutParams(lp);
        return c;
    }

    private HorizontalScrollView chipRow(LinearLayout row) {
        HorizontalScrollView h = new HorizontalScrollView(this);
        h.setHorizontalScrollBarEnabled(false);
        row.setOrientation(LinearLayout.HORIZONTAL);
        h.addView(row);
        return h;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if ("studio".equals(Theme.style(this))) {
            // the Studio look is its own page
            Intent i = new Intent(this, StudioActivity.class);
            if (getIntent() != null && getIntent().getExtras() != null) i.putExtras(getIntent().getExtras());
            startActivity(i);
            finish();
            overridePendingTransition(0, 0);
            return;
        }
        mCtl = ResonaController.get(this);

        LinearLayout col = Ui.page(this, "Resona", " ");
        mSubtitle = (TextView) col.getTag();

        if (!mCtl.available()) {
            TextView t = text("The Resona effect isn't installed in this build.", 16, R.color.text_dim);
            t.setPadding(0, dp(24), 0, 0);
            col.addView(t);
            return;
        }

        // Expanded windows (840dp and up) get two panes: listening on the
        // left, the effects and the look on the right
        LinearLayout main = col, side = col;
        if (getResources().getConfiguration().screenWidthDp >= 840) {
            LinearLayout panes = new LinearLayout(this);
            panes.setOrientation(LinearLayout.HORIZONTAL);
            panes.setBaselineAligned(false);
            main = new LinearLayout(this);
            main.setOrientation(LinearLayout.VERTICAL);
            side = new LinearLayout(this);
            side.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            lp.setMarginEnd(dp(24));
            panes.addView(main, lp);
            panes.addView(side, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            col.addView(panes, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        // Main switch (Android Settings style): the plain on/off for Resona
        mMainSwitch = new LinearLayout(this);
        mMainSwitch.setOrientation(LinearLayout.HORIZONTAL);
        mMainSwitch.setGravity(Gravity.CENTER_VERTICAL);
        mMainSwitch.setMinimumHeight(dp(80));
        mMainSwitch.setPadding(dp(28), dp(14), dp(20), dp(14));
        mMainSwitchShape = new Shape(Theme.color(this, R.color.surface_high), dp(Ui.CORNER_XL))
                .pressed(dp(Ui.CORNER_M))
                .selected(Theme.color(this, R.color.primary_container), dp(Ui.CORNER_XXL));
        mMainSwitch.setBackground(Ui.ripple(this, mMainSwitchShape));
        mMainLabel = text("Use Resona", 22, R.color.text);
        mMainLabel.setTypeface(Type.headline());
        mMainSwitch.addView(mMainLabel, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        mMainToggle = new M3Switch(this);
        mMainToggle.setClickable(false);
        mMainToggle.setFocusable(false);
        mMainSwitch.addView(mMainToggle);
        mMainSwitch.setClickable(true);
        mMainSwitch.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
            mCtl.setEnabled(!mCtl.isEnabled());
        });
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = dp(12);
        mlp.bottomMargin = dp(8);
        main.addView(mMainSwitch, mlp);

        mPower = new MorphButton(this, Theme.color(this, R.color.accent), Theme.color(this, R.color.surface_high),
                Theme.color(this, R.color.on_accent), Theme.color(this, R.color.text_dim));
        mPower.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
            mCtl.setEnabled(!mCtl.isEnabled());
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.gravity = Gravity.CENTER_HORIZONTAL;
        plp.topMargin = dp(8);
        main.addView(mPower, plp);

        TextView compare = text("Hold to compare", 15, R.color.on_secondary_container);
        compare.setTypeface(Type.label());
        compare.setGravity(Gravity.CENTER);
        compare.setMinHeight(dp(48));
        compare.setBackground(Ui.ripple(this, Ui.morph(this, R.color.secondary_container, 24, 10)));
        compare.setPadding(dp(24), dp(10), dp(24), dp(10));
        compare.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                mCtl.compare(true);
                compare.setText("Original");
            } else if (e.getActionMasked() == MotionEvent.ACTION_UP
                    || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                mCtl.compare(false);
                compare.setText("Hold to compare");
            }
            return true;
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.CENTER_HORIZONTAL;
        clp.topMargin = dp(6);
        main.addView(compare, clp);

        LinearLayout spec = card();
        spec.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        ((LinearLayout.LayoutParams) spec.getLayoutParams()).topMargin = dp(16);
        mSpectrum = new SpectrumView(this, Theme.color(this, R.color.accent), Theme.color(this, R.color.text_dim));
        spec.addView(mSpectrum);
        mMeters = text("", 12, R.color.text_dim);
        mMeters.setPadding(0, dp(8), 0, 0);
        spec.addView(mMeters);
        main.addView(spec);

        main.addView(section("Profile"));
        mProfiles = new LinearLayout(this);
        mProfiles.setPadding(dp(4), 0, dp(4), 0);
        main.addView(mProfiles);

        main.addView(section("Hardware"));
        mHardware = card();
        main.addView(mHardware);

        main.addView(section("Equalizer"));
        LinearLayout eqCard = card();
        mEq = new EqCurveView(this, Theme.color(this, R.color.accent), Theme.color(this, R.color.graph_grid),
                Theme.color(this, R.color.text_dim));
        mEq.setListener((gains, done) -> {
            if (done) mCtl.setEq(gains);
            else for (int b = 0; b < 10; b++) mCtl.set("eq" + b, gains[b]);
        });
        eqCard.addView(mEq);
        mEqPresets = new LinearLayout(this);
        mEqPresets.setPadding(0, dp(16), 0, 0);
        eqCard.addView(mEqPresets);
        main.addView(eqCard);

        side.addView(section("Effects"));
        mEffects = new Ui.Group(this);
        side.addView(mEffects);

        side.addView(section("Appearance"));
        LinearLayout look = card();
        look.addView(Appearance.build(this));
        side.addView(look);

        TextView credits = Ui.tonalButton(this, "About and credits", v -> showCredits());
        side.addView(credits);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mPower == null) return;
        mResumed = true;
        mCtl.addListener(this);
        rebuild();
        mPower.setOn(mCtl.isEnabled(), false);
        updateMainSwitch();
        mHandler.post(mFrame);
    }

    @Override
    protected void onPause() {
        super.onPause();
        mResumed = false;
        mHandler.removeCallbacks(mFrame);
        if (mCtl != null) mCtl.removeListener(this);
    }

    @Override
    public void onResonaChanged() {
        if (mBuilding) return;
        mPower.setOn(mCtl.isEnabled(), true);
        updateMainSwitch();
        requestRebuild();
    }

    private final Runnable mRebuild = this::rebuild;

    /** Rebuild after the current touch: a view must not go away inside its own event. */
    private void requestRebuild() {
        mHandler.removeCallbacks(mRebuild);
        mHandler.post(mRebuild);
    }

    private void updateMainSwitch() {
        boolean on = mCtl.isEnabled();
        mMainToggle.setChecked(on);
        mMainLabel.setText(on ? "Use Resona" : "Resona is off");
        mMainLabel.setTextColor(Theme.color(this, on ? R.color.on_primary_container : R.color.text));
        mMainSwitch.setSelected(on);
        mMainSwitch.setContentDescription(on ? "Resona on" : "Resona off");
    }

    private void frame(float[] scope, float[] m, float guard) {
        mSpectrum.update(scope);
        float out = m == null ? 0 : Math.max(m[2], m[3]);
        mPower.tick(out);
        if (m != null) {
            String g = guard >= 0.1f
                    ? String.format(Locale.getDefault(), "   Guard -%.1f dB", guard) : "";
            mMeters.setText(String.format(Locale.getDefault(),
                    "Leveler %+.1f dB   Limiter %.1f dB   Loudness +%.1f dB", m[4], m[5], m[6]) + g);
        } else {
            mMeters.setText(mCtl.isEnabled() ? "Play something to see the sound" : "Off");
        }
    }

    private String deviceName() {
        switch (mCtl.device()) {
            case HEADPHONES: return "Headphones";
            case EXTERNAL: return "External speakers";
            default: return "Speakers";
        }
    }

    /** Re-reads every value from the controller (profile, device or effect changed). */
    private void rebuild() {
        mBuilding = true;
        String prof = mCtl.profile(), eff = mCtl.effectiveProfile();
        mSubtitle.setText(deviceName() + "  ·  "
                + (ResonaPresets.AUTO.equals(prof) ? "Auto: " + eff : prof));
        ResonaPresets.Profile p = ResonaPresets.PROFILES.get(eff);
        mPower.setLobes(p == null ? 9 : p.petals);

        mProfiles.removeAllViews();
        List<String> names = new ArrayList<>();
        names.add(ResonaPresets.AUTO);
        names.addAll(ResonaPresets.PROFILES.keySet());
        String[] labels = names.toArray(new String[0]);
        ButtonGroup pg = new ButtonGroup(this, labels, names.indexOf(prof), false,
                i -> mCtl.setProfile(labels[i]));
        for (int i = 1; i < labels.length; i++) {
            ResonaPresets.Profile pp = ResonaPresets.PROFILES.get(labels[i]);
            String name = labels[i];
            pg.getChildAt(i).setOnLongClickListener(v -> {
                blurDialog(new AlertDialog.Builder(this).setTitle(name)
                        .setMessage(pp.description).setPositiveButton("OK", null));
                return true;
            });
        }
        mProfiles.addView(pg, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        float[] gains = new float[10];
        for (int b = 0; b < 10; b++) gains[b] = mCtl.get("eq" + b);
        mEq.setGains(gains);
        mEqPresets.removeAllViews();
        String[] eqNames = ResonaPresets.EQ.keySet().toArray(new String[0]);
        int eqSel = -1;
        for (int i = 0; i < eqNames.length; i++)
            if (java.util.Arrays.equals(ResonaPresets.EQ.get(eqNames[i]), gains)) eqSel = i;
        mEqPresets.addView(new ButtonGroup(this, eqNames, eqSel, false,
                i -> mCtl.setEq(ResonaPresets.EQ.get(eqNames[i]))),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));

        buildHardware();

        mEffects.removeAllViews();
        for (Fx fx : EFFECTS) {
            if (fx.headphonesOnly && mCtl.device() != ResonaPresets.Device.HEADPHONES) continue;
            mEffects.addView(effectCard(fx));
        }
        mBuilding = false;
    }

    private LinearLayout row(String label, String value) {
        LinearLayout r = new LinearLayout(this);
        r.setPadding(0, dp(3), 0, dp(3));
        TextView l = text(label, 14, R.color.text_dim);
        r.addView(l, new LinearLayout.LayoutParams(dp(120), ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView v = text(value, 14, R.color.text);
        r.addView(v, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return r;
    }

    private LinearLayout toggle(String title, String desc, boolean on,
            android.widget.CompoundButton.OnCheckedChangeListener l) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(14), 0, 0);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView tt = text(title, 17, R.color.text);
        tt.setTypeface(Type.title());
        texts.addView(tt);
        TextView td = text(desc, 14, R.color.text_dim);
        td.setPadding(0, dp(2), dp(8), 0);
        texts.addView(td);
        r.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        M3Switch sw = new M3Switch(this);
        sw.setChecked(on);
        sw.setOnCheckedChangeListener(l);
        r.addView(sw);
        return r;
    }

    /** The output, what it takes, the codec, and the hardware-specific switches. */
    private void buildHardware() {
        mHardware.removeAllViews();
        android.media.AudioManager am = getSystemService(android.media.AudioManager.class);
        android.media.AudioDeviceInfo out = ResonaHardware.mediaOutput(am);
        for (String[] r : ResonaHardware.describe(this, out)) mHardware.addView(row(r[0], r[1]));
        if (out != null && out.getType() == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) {
            LinearLayout codec = row("Codec", "...");
            mHardware.addView(codec);
            ResonaHardware.bluetoothCodec(this, c -> runOnUiThread(() ->
                    ((TextView) codec.getChildAt(1)).setText(c != null ? c : "unknown")));
        }
        if (mCtl.hasFactoryTuning() && mCtl.device() == ResonaPresets.Device.SPEAKER) {
            mHardware.addView(toggle("Factory speaker tuning",
                    mCtl.isLandscape()
                            ? "The maker's calibration for these speakers, from the stock Dolby tuning"
                            : "Applies in landscape: the maker tuned only that orientation",
                    mCtl.isFactoryTuning(), (b, v) -> mCtl.setFactoryTuning(v)));
        }
        if (mCtl.hasSpeakerGuard() && mCtl.device() == ResonaPresets.Device.SPEAKER) {
            mHardware.addView(toggle("Speaker guard",
                    "Holds back the bands where these speakers buzz or distort, only when it "
                            + "gets loud. Limits from the maker's tuning",
                    mCtl.isSpeakerGuard(), (b, v) -> {
                        mCtl.setSpeakerGuard(v);
                        requestRebuild();
                    }));
            float boost = mCtl.volumeBoostDb();
            if (mCtl.isSpeakerGuard() && boost > 0f) {
                mHardware.addView(toggle("Volume boost",
                        String.format(Locale.getDefault(), "Up to +%.1f dB at the top of the volume "
                                + "range for this profile, like the stock tuning", boost),
                        mCtl.isVolumeBoost(), (b, v) -> mCtl.setVolumeBoost(v)));
            }
        }
        if (mCtl.device() == ResonaPresets.Device.SPEAKER && ClearSpeaker.speaker(this) != null) {
            LinearLayout cs = row("Clear speaker", "");
            TextView state = (TextView) cs.getChildAt(1);
            state.setText(ClearSpeaker.running() ? "Stop" : "Start");
            state.setTextColor(Theme.color(this, R.color.accent));
            cs.setClickable(true);
            cs.setOnClickListener(v -> clearSpeaker(state));
            mHardware.addView(cs);
        }
        if (out != null && ResonaHardware.bestMixer(am, out, false) != null) {
            mHardware.addView(toggle("Hi-Res output",
                    "Run the mixer at " + ResonaHardware.describe(ResonaHardware.bestMixer(am, out, false))
                            + " for this output, Resona included",
                    ResonaHardware.hiResOn(this, out), (b, v) -> {
                        if (!ResonaHardware.setHiRes(this, out, v)) b.setChecked(!v);
                        else requestRebuild();
                    }));
        }
        if (out != null && ResonaHardware.bestMixer(am, out, true) != null) {
            mHardware.addView(toggle("Bit-perfect",
                    "Each song at its own rate and bit depth, untouched. Android bypasses every "
                            + "effect in this mode, Resona included",
                    ResonaHardware.bitPerfectOn(this, out), (b, v) -> {
                        if (!ResonaHardware.setBitPerfect(this, out, v)) b.setChecked(!v);
                        else requestRebuild();
                    }));
        }
    }

    /** A tone that pushes dust and water out of the speaker, after a warning. */
    private void clearSpeaker(TextView state) {
        if (ClearSpeaker.running()) {
            ClearSpeaker.stop();
            return;
        }
        new android.app.AlertDialog.Builder(this)
                .setTitle("Clear speaker")
                .setMessage("Plays a low tone at full volume for " + ClearSpeaker.SECONDS
                        + " seconds to push dust and water out of the speakers. Lay the tablet "
                        + "with the speakers facing down on a cloth and keep it away from your "
                        + "ears. The volume goes back afterwards.")
                .setPositiveButton("Start", (d, w) -> {
                    boolean ok = ClearSpeaker.start(this, left -> state.setText(
                            left > 0 ? left + " s, tap to stop" : "Start"));
                    if (!ok) state.setText("Disconnect headphones first");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private View effectCard(Fx fx) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(22), dp(20), dp(22), dp(20));
        c.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = text(fx.title, 19, R.color.text);
        t.setTypeface(Type.title());
        texts.addView(t);
        TextView d = text(fx.desc, 14, R.color.text_dim);
        d.setPadding(0, dp(3), dp(12), 0);
        texts.addView(d);
        head.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        M3Switch sw = new M3Switch(this);
        boolean on = mCtl.get(fx.onKey) > 0.5f;
        sw.setChecked(on);
        sw.setOnCheckedChangeListener((b, v) -> {
            mCtl.set(fx.onKey, v ? 1f : 0f);
            requestRebuild();
        });
        head.addView(sw);
        c.addView(head);
        if (!on) return c;

        for (Object[] s : fx.sliders) {
            String key = (String) s[0];
            float min = (Float) s[2], max = (Float) s[3];
            TextView label = text((String) s[1], 14, R.color.text_dim);
            label.setTypeface(Type.label());
            label.setPadding(0, dp(14), 0, 0);
            c.addView(label);
            M3Slider bar = new M3Slider(this);
            bar.setValue((mCtl.get(key) - min) / (max - min));
            bar.setListener((v, done) -> {
                mCtl.set(key, min + (max - min) * v);
                if (done) requestRebuild();
            });
            c.addView(bar);
        }
        if (fx.chips != null) {
            int cur = Math.round(mCtl.get(fx.chipsKey));
            ButtonGroup modes = new ButtonGroup(this, fx.chips, cur, true, i -> {
                mCtl.set(fx.chipsKey, i);
                requestRebuild();
            });
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mp.topMargin = dp(16);
            c.addView(modes, mp);
        }
        boolean changed = mCtl.overridden(fx.onKey) || mCtl.overridden(fx.chipsKey == null ? "-" : fx.chipsKey);
        for (Object[] s : fx.sliders) changed |= mCtl.overridden((String) s[0]);
        if (changed) {
            c.addView(Ui.tonalButton(this, "Reset to profile", v -> mCtl.reset(fx.prefix)));
        }
        return c;
    }

    /** Dialogs float over a blurred page. */
    private void blurDialog(AlertDialog.Builder b) {
        AlertDialog d = b.create();
        d.show();
        if (d.getWindow() != null) {
            d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
            WindowManager.LayoutParams lp = d.getWindow().getAttributes();
            lp.setBlurBehindRadius(dp(24));
            d.getWindow().setAttributes(lp);
        }
    }

    private void showCredits() {
        blurDialog(new AlertDialog.Builder(this).setTitle("Resona")
                .setMessage("The Resona sound engine, the same DSP as Resona for Linux, "
                        + "as an open Android audio effect: no proprietary blobs, "
                        + "no extra services.\n\n"
                        + "Resona by noble6 and rajdeep-3305, "
                        + "github.com/noble6/resona, GPL-3.0-or-later.\n\n"
                        + "Thanks to the Lunaris Dolby project (nekoshirro and contributors) "
                        + "for the reference integration of a system sound app.")
                .setPositiveButton("OK", null));
    }
}
