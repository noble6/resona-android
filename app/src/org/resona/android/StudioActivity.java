// SPDX-License-Identifier: GPL-3.0-or-later
package org.resona.android;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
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
import android.widget.ScrollView;
import android.widget.TextView;


import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Resona: a studio rack. One power key, a profile, and every effect when you want it. */
public class StudioActivity extends Activity implements ResonaController.Listener {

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
    private LedKey mPower;
    private TextView mSubtitle, mStatus;
    private SpectrumView mSpectrum;
    private VuMeter mVu;
    private FaderBank mEq;
    private TextView mLeveler, mLimiter, mLoudness, mGuard;
    private LinearLayout mProfiles, mEqPresets, mHardware, mEffects;
    private boolean mResumed;
    private boolean mBuilding;
    private int mEffectCols = 2;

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
        t.setTextColor(color);
        t.setTypeface(Type.body());
        return t;
    }

    private LinearLayout.LayoutParams fill() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        return lp;
    }

    /** A rack module: brushed panel, screws, and an engraved title with its LED. */
    private LinearLayout module(String title, boolean screws) {
        LinearLayout m = new LinearLayout(this);
        m.setOrientation(LinearLayout.VERTICAL);
        m.setBackground(new Gear.Panel(this, screws));
        int side = screws ? dp(26) : dp(18);
        m.setPadding(side, dp(16), side, dp(18));
        if (title != null) {
            TextView t = Gear.engraved(this, title, 12, Gear.ENGRAVE);
            t.setPadding(0, 0, 0, dp(12));
            m.addView(t);
        }
        return m;
    }

    private LedKey key(String label, boolean on, boolean radio, View.OnClickListener l) {
        LedKey k = new LedKey(this, label);
        if (radio) k.radio();
        k.setChecked(on);
        k.setOnClickListener(l);
        return k;
    }

    /** Keys in rows of cols, each row filling the width. */
    private void keyGrid(LinearLayout into, List<LedKey> keys, int cols) {
        LinearLayout row = null;
        for (int i = 0; i < keys.size(); i++) {
            if (i % cols == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rl.topMargin = i == 0 ? 0 : dp(8);
                into.addView(row, rl);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (i % cols != cols - 1) lp.setMarginEnd(dp(8));
            row.addView(keys.get(i), lp);
        }
        if (row != null) {
            for (int pad = keys.size() % cols; pad != 0 && pad < cols; pad++) {
                row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
            }
        }
    }

    private ScrollView scroller(LinearLayout col) {
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setClipToPadding(false);
        sv.addView(col);
        return sv;
    }

    private LinearLayout column() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        return c;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        mCtl = ResonaController.get(this);
        getWindow().setBackgroundDrawable(new Gear.Rack(this));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        root.setBackground(new Gear.Rack(this));
        setContentView(root);
        // light bar icons over the dark rack
        getWindow().getInsetsController().setSystemBarsAppearance(0,
                android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);

        float widthDp = getResources().getConfiguration().screenWidthDp;
        boolean wide = widthDp >= 900;
        int gutter = dp(widthDp >= 600 ? 20 : 12);

        // Top: the faceplate with the name, what is playing where, and the power key
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackground(new Gear.Panel(this, true, 0xff2e3136, 0xff1a1c20));
        top.setPadding(dp(32), dp(14), dp(32), dp(14));
        LinearLayout names = column();
        TextView logo = Gear.engraved(this, "Resona", 26, 0xffe9e6df);
        logo.setLetterSpacing(0.32f);
        names.addView(logo);
        mSubtitle = Gear.engraved(this, " ", 10, Gear.ENGRAVE_DIM);
        mSubtitle.setPadding(dp(2), dp(6), 0, 0);
        names.addView(mSubtitle);
        top.addView(names, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        if (!mCtl.available()) {
            TextView t = Gear.engraved(this, "The Resona effect isn't installed in this build.", 13,
                    Gear.ENGRAVE_DIM);
            t.setPadding(gutter, dp(32), gutter, 0);
            root.addView(t);
            return;
        }

        LedKey compare = new LedKey(this, "Hold A/B");
        compare.led(0xff6fc3ff);
        compare.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                mCtl.compare(true);
                compare.setChecked(true);
                compare.setText("BYPASS");
            } else if (e.getActionMasked() == MotionEvent.ACTION_UP
                    || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                mCtl.compare(false);
                compare.setChecked(false);
                compare.setText("HOLD A/B");
            }
            return true;
        });
        compare.setContentDescription("Hold to hear the original");
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cl.setMarginEnd(dp(12));
        top.addView(compare, cl);

        mPower = new LedKey(this, "Power");
        mPower.led(Gear.GREEN);
        mPower.setMinWidth(dp(108));
        mPower.setOnClickListener(v -> mCtl.setEnabled(mPower.isChecked()));
        top.addView(mPower);

        // The screen: spectrum on glass, then the engine's own readouts
        LinearLayout display = module(null, true);
        LinearLayout glass = column();
        glass.setBackground(new Gear.Glass(this, true));
        glass.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout glassHead = new LinearLayout(this);
        glassHead.addView(Gear.readout(this, "SPECTRUM", 11, Gear.PHOSPHOR_DIM),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        mStatus = Gear.readout(this, "", 11, Gear.PHOSPHOR);
        glassHead.addView(mStatus);
        glass.addView(glassHead);
        mSpectrum = new SpectrumView(this, Gear.PHOSPHOR, Gear.PHOSPHOR_DIM);
        mSpectrum.setHeightDp(wide ? 190 : 170);
        LinearLayout.LayoutParams sp = fill();
        sp.topMargin = dp(8);
        sp.bottomMargin = dp(4);
        glass.addView(mSpectrum, sp);
        LinearLayout readouts = new LinearLayout(this);
        readouts.setPadding(0, dp(6), 0, 0);
        mLeveler = readoutCell(readouts, "Leveler");
        mLimiter = readoutCell(readouts, "Limiter");
        mLoudness = readoutCell(readouts, "Loudness");
        mGuard = readoutCell(readouts, "Guard");
        glass.addView(readouts);
        display.addView(glass);

        LinearLayout vuMod = module("Output", false);
        mVu = new VuMeter(this);
        vuMod.addView(mVu);

        LinearLayout profMod = module("Profile", false);
        mProfiles = column();
        profMod.addView(mProfiles);

        LinearLayout eqMod = module("Graphic equalizer", true);
        mEq = new FaderBank(this);
        mEq.setListener((gains, done) -> {
            if (done) mCtl.setEq(gains);
            else for (int b = 0; b < 10; b++) mCtl.set("eq" + b, gains[b]);
        });
        eqMod.addView(mEq);
        mEqPresets = new LinearLayout(this);
        HorizontalScrollView eqRow = new HorizontalScrollView(this);
        eqRow.setHorizontalScrollBarEnabled(false);
        eqRow.addView(mEqPresets);
        eqRow.setPadding(0, dp(12), 0, 0);
        eqMod.addView(eqRow);

        LinearLayout hwMod = module("Hardware", false);
        mHardware = column();
        hwMod.addView(mHardware);

        mEffects = column();

        LinearLayout about = new LinearLayout(this);
        LedKey look = key("Appearance", false, false, v -> {
            ((LedKey) v).setChecked(false);
            Appearance.show(this);
        });
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.setMarginEnd(dp(8));
        about.addView(look, llp);
        about.addView(key("About", false, false, v -> {
            ((LedKey) v).setChecked(false);
            showCredits();
        }));

        if (wide) {
            LinearLayout panes = new LinearLayout(this);
            panes.setOrientation(LinearLayout.HORIZONTAL);
            root.addView(panes, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            LinearLayout left = column(), right = column();
            left.setPadding(gutter, gutter, gutter / 2, gutter);
            right.setPadding(gutter / 2, gutter, gutter, gutter);
            left.addView(display, fill());
            left.addView(vuMod, fill());
            left.addView(profMod, fill());
            left.addView(hwMod, fill());
            left.addView(about, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            right.addView(eqMod, fill());
            right.addView(rackLabel());
            right.addView(mEffects, fill());
            float rightDp = widthDp * 0.56f;
            mEffectCols = rightDp >= 620 ? 2 : 1;
            panes.addView(scroller(left), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 44));
            panes.addView(scroller(right), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 56));
        } else {
            LinearLayout col = column();
            col.setPadding(gutter, gutter, gutter, gutter);
            col.addView(display, fill());
            if (widthDp >= 600) {
                // meters and the profile keys side by side under the screen
                LinearLayout pair = new LinearLayout(this);
                pair.setBaselineAligned(false);
                LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.MATCH_PARENT, 1);
                a.setMarginEnd(dp(12));
                pair.addView(vuMod, a);
                pair.addView(profMod, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
                col.addView(pair, fill());
            } else {
                col.addView(vuMod, fill());
                col.addView(profMod, fill());
            }
            col.addView(eqMod, fill());
            col.addView(hwMod, fill());
            col.addView(rackLabel());
            col.addView(mEffects, fill());
            col.addView(about, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            mEffectCols = widthDp >= 600 ? 2 : 1;
            root.addView(scroller(col), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        }
    }

    private TextView rackLabel() {
        TextView t = Gear.engraved(this, "Effects rack", 12, Gear.ENGRAVE_DIM);
        t.setPadding(dp(4), dp(6), 0, dp(10));
        return t;
    }

    private TextView readoutCell(LinearLayout into, String label) {
        LinearLayout c = column();
        c.addView(Gear.readout(this, label.toUpperCase(Locale.ROOT), 9, Gear.PHOSPHOR_DIM));
        TextView v = Gear.readout(this, "--", 15, Gear.PHOSPHOR);
        v.setPadding(0, dp(4), 0, 0);
        c.addView(v);
        into.addView(c, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return v;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mPower == null) return;
        mResumed = true;
        mCtl.addListener(this);
        rebuild();
        updatePower();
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
        updatePower();
        requestRebuild();
    }

    private void updatePower() {
        boolean on = mCtl.isEnabled();
        mPower.setChecked(on);
        mPower.setContentDescription(on ? "Resona on" : "Resona off");
    }

    private void frame(float[] scope, float[] m, float guard) {
        mSpectrum.update(scope);
        boolean on = mCtl.isEnabled();
        mVu.update(m == null ? 0 : m[2], m == null ? 0 : m[3], on);
        if (m != null) {
            mLeveler.setText(String.format(Locale.ROOT, "%+.1f dB", m[4]));
            mLimiter.setText(String.format(Locale.ROOT, "%.1f dB", m[5]));
            mLoudness.setText(String.format(Locale.ROOT, "%+.1f dB", m[6]));
            mGuard.setText(guard >= 0.1f ? String.format(Locale.ROOT, "-%.1f dB", guard) : "idle");
            mStatus.setText("LIVE");
        } else {
            mLeveler.setText("--");
            mLimiter.setText("--");
            mLoudness.setText("--");
            mGuard.setText("--");
            mStatus.setText(on ? "WAITING FOR AUDIO" : "STANDBY");
        }
    }

    private String deviceName() {
        switch (mCtl.device()) {
            case HEADPHONES: return "Headphones";
            case EXTERNAL: return "External speakers";
            default: return "Speakers";
        }
    }

    private final Runnable mRebuild = this::rebuild;

    /**
     * Rebuilds on the next pass, never in the middle of a touch: the view that
     * changed something is one of those the rebuild replaces.
     */
    private void requestRebuild() {
        mHandler.removeCallbacks(mRebuild);
        mHandler.post(mRebuild);
    }

    /** Re-reads every value from the controller (profile, device or effect changed). */
    private void rebuild() {
        mBuilding = true;
        String prof = mCtl.profile(), eff = mCtl.effectiveProfile();
        mSubtitle.setText((deviceName() + "  /  "
                + (ResonaPresets.AUTO.equals(prof) ? "Auto: " + eff : prof)).toUpperCase(Locale.ROOT));

        mProfiles.removeAllViews();
        List<LedKey> keys = new ArrayList<>();
        keys.add(key(ResonaPresets.AUTO, ResonaPresets.AUTO.equals(prof), true,
                v -> mCtl.setProfile(ResonaPresets.AUTO)));
        for (Map.Entry<String, ResonaPresets.Profile> e : ResonaPresets.PROFILES.entrySet()) {
            String name = e.getKey();
            LedKey k = key(name, name.equals(prof), true, v -> mCtl.setProfile(name));
            k.setOnLongClickListener(v -> {
                blurDialog(new AlertDialog.Builder(this).setTitle(name)
                        .setMessage(e.getValue().description).setPositiveButton("OK", null));
                return true;
            });
            keys.add(k);
        }
        keyGrid(mProfiles, keys, 3);

        float[] gains = new float[10];
        for (int b = 0; b < 10; b++) gains[b] = mCtl.get("eq" + b);
        mEq.setGains(gains);
        mEqPresets.removeAllViews();
        for (Map.Entry<String, float[]> e : ResonaPresets.EQ.entrySet()) {
            boolean match = java.util.Arrays.equals(e.getValue(), gains);
            LedKey k = key(e.getKey(), match, true, v -> mCtl.setEq(e.getValue()));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(8));
            mEqPresets.addView(k, lp);
        }

        buildHardware();

        mEffects.removeAllViews();
        List<View> mods = new ArrayList<>();
        for (Fx fx : EFFECTS) {
            if (fx.headphonesOnly && mCtl.device() != ResonaPresets.Device.HEADPHONES) continue;
            mods.add(effectModule(fx));
        }
        LinearLayout row = null;
        for (int i = 0; i < mods.size(); i++) {
            if (i % mEffectCols == 0) {
                row = new LinearLayout(this);
                row.setBaselineAligned(false);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rl.bottomMargin = dp(12);
                mEffects.addView(row, rl);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.MATCH_PARENT, 1);
            if (i % mEffectCols != mEffectCols - 1) lp.setMarginEnd(dp(12));
            row.addView(mods.get(i), lp);
        }
        if (row != null && mods.size() % mEffectCols != 0) {
            row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, mEffectCols - mods.size() % mEffectCols));
        }
        mBuilding = false;
    }

    private LinearLayout row(String label, String value) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(5), 0, dp(5));
        TextView l = Gear.engraved(this, label, 10, Gear.ENGRAVE_DIM);
        r.addView(l, new LinearLayout.LayoutParams(dp(128), ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView v = text(value, 14, Gear.ENGRAVE);
        r.addView(v, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return r;
    }

    private LinearLayout toggle(String title, String desc, boolean on,
            android.widget.CompoundButton.OnCheckedChangeListener l) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(14), 0, 0);
        LinearLayout texts = column();
        TextView tt = Gear.engraved(this, title, 11, Gear.ENGRAVE);
        texts.addView(tt);
        TextView td = text(desc, 13, Gear.ENGRAVE_DIM);
        td.setPadding(0, dp(5), dp(12), 0);
        texts.addView(td);
        r.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        LedKey sw = new LedKey(this, "On");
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
            LinearLayout cs = new LinearLayout(this);
            cs.setGravity(Gravity.CENTER_VERTICAL);
            cs.setPadding(0, dp(14), 0, 0);
            LinearLayout texts = column();
            texts.addView(Gear.engraved(this, "Clear speaker", 11, Gear.ENGRAVE));
            TextView state = text(ClearSpeaker.running() ? "Running, tap to stop"
                    : "A low tone that pushes out dust and water", 13, Gear.ENGRAVE_DIM);
            state.setPadding(0, dp(5), dp(12), 0);
            texts.addView(state);
            cs.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            LedKey go = new LedKey(this, "Run");
            go.led(0xff6fc3ff);
            go.setChecked(ClearSpeaker.running());
            go.setOnClickListener(v -> {
                go.setChecked(ClearSpeaker.running());
                clearSpeaker(state);
            });
            cs.addView(go);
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
                            left > 0 ? left + " s left, tap Run to stop" : "Done"));
                    if (!ok) state.setText("Disconnect headphones first");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** One rack module: LED and name, an on key, a knob per setting, and keys for the modes. */
    private View effectModule(Fx fx) {
        boolean on = mCtl.get(fx.onKey) > 0.5f;
        LinearLayout c = module(null, true);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LedDot dot = new LedDot(this, on);
        head.addView(dot, new LinearLayout.LayoutParams(dp(18), dp(18)));
        TextView t = Gear.engraved(this, fx.title, 13, on ? 0xfff0ede6 : Gear.ENGRAVE);
        t.setPadding(dp(8), 0, dp(8), 0);
        head.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        LedKey sw = new LedKey(this, on ? "On" : "Off");
        sw.setChecked(on);
        sw.setContentDescription(fx.title);
        sw.setOnCheckedChangeListener((b, v) -> {
            mCtl.set(fx.onKey, v ? 1f : 0f);
            requestRebuild();
        });
        head.addView(sw);
        c.addView(head);

        TextView d = text(fx.desc, 12.5f, Gear.ENGRAVE_DIM);
        d.setPadding(0, dp(8), 0, dp(4));
        c.addView(d);

        LinearLayout knobs = new LinearLayout(this);
        knobs.setGravity(Gravity.CENTER_HORIZONTAL);
        float[] base = ResonaPresets.params(mCtl.effectiveProfile(), mCtl.device());
        for (Object[] s : fx.sliders) {
            String key = (String) s[0];
            float min = (Float) s[2], max = (Float) s[3];
            Knob k = new Knob(this);
            k.setRange((String) s[1], min, max, max > 2 ? "°" : "%");
            k.setValue((mCtl.get(key) - min) / (max - min));
            int idx = ResonaParams.index(key);
            if (base != null && idx >= 0) k.setDefault((base[idx] - min) / (max - min));
            k.setEnabled(on);
            k.setListener((v, done) -> {
                mCtl.set(key, min + (max - min) * v);
                if (done) requestRebuild();
            });
            LinearLayout.LayoutParams kl = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            kl.topMargin = dp(8);
            knobs.addView(k, kl);
        }
        // a lone knob keeps a knob's width instead of stretching across
        if (fx.sliders.size() == 1) knobs.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        c.addView(knobs);

        if (fx.chips != null) {
            List<LedKey> modes = new ArrayList<>();
            int cur = Math.round(mCtl.get(fx.chipsKey));
            for (int i = 0; i < fx.chips.length; i++) {
                final int idx = i;
                LedKey k = key(fx.chips[i], i == cur, true, v -> {
                    mCtl.set(fx.chipsKey, idx);
                    requestRebuild();
                });
                k.setEnabled(on);
                k.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
                k.setLetterSpacing(0.06f);
                k.setMinWidth(0);
                k.setPadding(dp(4), k.getPaddingTop(), dp(4), k.getPaddingBottom());
                modes.add(k);
            }
            LinearLayout grid = column();
            grid.setPadding(0, dp(10), 0, 0);
            keyGrid(grid, modes, modes.size());
            c.addView(grid);
        }
        boolean changed = mCtl.overridden(fx.onKey) || mCtl.overridden(fx.chipsKey == null ? "-" : fx.chipsKey);
        for (Object[] s : fx.sliders) changed |= mCtl.overridden((String) s[0]);
        if (changed) {
            LedKey reset = key("Reset to profile", false, false, v -> mCtl.reset(fx.prefix));
            reset.led(0xff6fc3ff);
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rl.topMargin = dp(12);
            c.addView(reset, rl);
        }
        return c;
    }

    /** The round status LED in a module's corner. */
    private static final class LedDot extends View {
        private final android.graphics.Paint mP = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final boolean mOn;

        LedDot(android.content.Context c, boolean on) {
            super(c);
            mOn = on;
        }

        @Override
        protected void onDraw(android.graphics.Canvas c) {
            Gear.led(c, getWidth() / 2f, getHeight() / 2f, Math.min(getWidth(), getHeight()) * 0.22f,
                    Gear.AMBER, mOn, mP);
        }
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
