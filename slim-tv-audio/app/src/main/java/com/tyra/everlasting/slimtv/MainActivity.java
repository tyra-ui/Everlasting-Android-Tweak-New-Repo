package com.tyra.everlasting.slimtv;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.media.audiofx.Equalizer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import java.util.Locale;

public final class MainActivity extends Activity {
    static final String PREFS = "slim_audio_settings";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private LinearLayout content;
    private TextView status;
    private TextView gainReadout;
    private SeekBar gainBar;
    private Switch eqSwitch;
    private Switch boostSwitch;
    private int bandCount;
    private int levelMin;
    private int levelMax;
    private int[] centerHz = new int[0];
    private boolean building;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        inspectBands();
        createUi();
        AudioEffectService.sync(this);
        renderStatus();
        handler.post(statusPoll);
    }

    @Override protected void onResume() {
        super.onResume();
        AudioEffectService.sync(this);
        handler.post(statusPoll);
    }

    @Override protected void onPause() {
        super.onPause();
        handler.removeCallbacks(statusPoll);
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(statusPoll);
        super.onDestroy();
    }

    private final Runnable statusPoll = new Runnable() {
        @Override public void run() {
            renderStatus();
            handler.postDelayed(this, 1200L);
        }
    };

    private void inspectBands() {
        bandCount = prefs.getInt("eq_band_count", 0);
        levelMin = prefs.getInt("eq_level_min", 0);
        levelMax = prefs.getInt("eq_level_max", 0);
        if (bandCount > 0 && levelMax > levelMin) {
            centerHz = new int[bandCount];
            for (int i = 0; i < bandCount; i++) centerHz[i] = prefs.getInt("eq_center_" + i, 0);
            return;
        }
        Equalizer probe = null;
        try {
            probe = new Equalizer(0, 0);
            if (probe.getEnabled() || probe.getId() >= 0) {
                bandCount = probe.getNumberOfBands();
                short[] range = probe.getBandLevelRange();
                levelMin = range[0];
                levelMax = range[1];
                centerHz = new int[bandCount];
                for (short i = 0; i < bandCount; i++) centerHz[i] = probe.getCenterFreq(i) / 1000;
            }
        } catch (Exception ignored) {
            bandCount = 0;
            centerHz = new int[0];
        } finally {
            if (probe != null) probe.release();
        }
    }

    private void createUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(36), dp(26), dp(36), dp(36));
        content.setFocusable(false);
        scroll.addView(content);
        setContentView(scroll);

        TextView title = text("EVERLASTING · SLIM TV AUDIO", 28, Color.WHITE, true);
        content.addView(title, matchWrap());
        TextView subtitle = text("Only the built-in equalizer and a modest volume boost.", 17, 0xFFB8C2CF, false);
        LinearLayout.LayoutParams subParams = matchWrap();
        subParams.topMargin = dp(7);
        content.addView(subtitle, subParams);

        eqSwitch = new Switch(this);
        eqSwitch.setText("Equalizer");
        eqSwitch.setTextSize(21);
        eqSwitch.setTextColor(Color.WHITE);
        eqSwitch.setPadding(0, dp(18), 0, dp(8));
        eqSwitch.setChecked(prefs.getBoolean("eq_enabled", false));
        eqSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (building) return;
            prefs.edit().putBoolean("eq_enabled", checked).apply();
            AudioEffectService.sync(this);
            renderStatus();
        });
        content.addView(eqSwitch, matchWrap());

        if (bandCount > 0 && levelMax > levelMin) {
            TextView hint = text("Bands and limits reported by this device", 15, 0xFFB8C2CF, false);
            content.addView(hint, matchWrap());
            for (int i = 0; i < bandCount; i++) addBand(i);
        } else {
            TextView unavailable = text("Equalizer bands could not be queried from this TV. The feature will report an explicit failure if enabled.", 16, 0xFFFFC56E, false);
            LinearLayout.LayoutParams p = matchWrap(); p.topMargin = dp(8); content.addView(unavailable, p);
        }

        boostSwitch = new Switch(this);
        boostSwitch.setText("Volume boost");
        boostSwitch.setTextSize(21);
        boostSwitch.setTextColor(Color.WHITE);
        boostSwitch.setPadding(0, dp(22), 0, dp(5));
        boostSwitch.setChecked(prefs.getBoolean("boost_enabled", false));
        boostSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (building) return;
            prefs.edit().putBoolean("boost_enabled", checked).apply();
            AudioEffectService.sync(this);
            renderStatus();
        });
        content.addView(boostSwitch, matchWrap());

        TextView safeNote = text("Gain is capped at +6 dB. Extra gain can distort audio or stress small TV speakers; start low.", 15, 0xFFFFC56E, false);
        LinearLayout.LayoutParams noteParams = matchWrap(); noteParams.topMargin = dp(3); content.addView(safeNote, noteParams);
        LinearLayout gainRow = new LinearLayout(this);
        gainRow.setOrientation(LinearLayout.HORIZONTAL);
        gainRow.setGravity(Gravity.CENTER_VERTICAL);
        gainBar = new SeekBar(this);
        gainBar.setMax(AudioEffectService.MAX_GAIN_MILLIBEL);
        gainBar.setProgress(prefs.getInt("boost_gain", 0));
        gainReadout = text(formatGain(gainBar.getProgress()), 17, Color.WHITE, true);
        gainRow.addView(gainBar, new LinearLayout.LayoutParams(0, dp(54), 1f));
        LinearLayout.LayoutParams readoutParams = new LinearLayout.LayoutParams(dp(90), dp(54));
        readoutParams.leftMargin = dp(14);
        gainRow.addView(gainReadout, readoutParams);
        LinearLayout.LayoutParams gainParams = matchWrap(); gainParams.topMargin = dp(5); content.addView(gainRow, gainParams);
        gainBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                gainReadout.setText(formatGain(value));
                if (fromUser) {
                    prefs.edit().putInt("boost_gain", value).apply();
                    if (prefs.getBoolean("boost_enabled", false)) AudioEffectService.sync(MainActivity.this);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });

        TextView statusTitle = text("DEVICE STATUS", 16, 0xFF75D69C, true);
        LinearLayout.LayoutParams st = matchWrap(); st.topMargin = dp(22); content.addView(statusTitle, st);
        status = text("Checking audio effect support…", 16, 0xFFE1E7EE, false);
        LinearLayout.LayoutParams sp = matchWrap(); sp.topMargin = dp(7); content.addView(status, sp);
        TextView caveat = text("This uses Android global audio session 0. Some TV firmware blocks global effects; support is device-specific, not guaranteed.", 14, 0xFF9EABB9, false);
        LinearLayout.LayoutParams cp = matchWrap(); cp.topMargin = dp(8); content.addView(caveat, cp);

        building = true;
        eqSwitch.setChecked(prefs.getBoolean("eq_enabled", false));
        boostSwitch.setChecked(prefs.getBoolean("boost_enabled", false));
        building = false;
    }

    private void addBand(int index) {
        int center = index < centerHz.length ? centerHz[index] : 0;
        String name = center >= 1000 ? String.format(Locale.US, "Band %d · %.1f kHz", index + 1, center / 1000.0) : String.format(Locale.US, "Band %d · %d Hz", index + 1, center);
        TextView label = text(name, 16, Color.WHITE, true);
        LinearLayout.LayoutParams labelParams = matchWrap(); labelParams.topMargin = dp(12); content.addView(label, labelParams);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        SeekBar slider = new SeekBar(this);
        slider.setMax(levelMax - levelMin);
        int initial = prefs.getInt("eq_band_" + index, 0);
        initial = Math.max(levelMin, Math.min(levelMax, initial));
        slider.setProgress(initial - levelMin);
        TextView value = text(formatDb(initial), 16, 0xFFE1E7EE, false);
        row.addView(slider, new LinearLayout.LayoutParams(0, dp(46), 1f));
        LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(dp(90), dp(46));
        valueParams.leftMargin = dp(14); row.addView(value, valueParams);
        content.addView(row, matchWrap());
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                int level = levelMin + progress;
                value.setText(formatDb(level));
                if (fromUser) {
                    prefs.edit().putInt("eq_band_" + index, level).apply();
                    if (prefs.getBoolean("eq_enabled", false)) AudioEffectService.sync(MainActivity.this);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
    }

    private void renderStatus() {
        if (status == null) return;
        boolean eqOn = prefs.getBoolean("eq_enabled", false);
        boolean boostOn = prefs.getBoolean("boost_enabled", false);
        String eq = prefs.getString("eq_status", eqOn ? "Checking support…" : "Off");
        String boost = prefs.getString("boost_status", boostOn ? "Checking support…" : "Off");
        status.setText("Equalizer — " + eq + "\nVolume boost — " + boost + (eqOn || boostOn ? "\nService runs while either effect is enabled." : "\nBoth effects are off; no background service is needed."));
    }

    private String formatGain(int millibel) { return String.format(Locale.US, "+%.1f dB", millibel / 100.0); }
    private String formatDb(int millibel) { return String.format(Locale.US, "%+.1f dB", millibel / 100.0); }
    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value); view.setTextSize(size); view.setTextColor(color);
        if (bold) view.setTypeface(null, android.graphics.Typeface.BOLD);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }
    private LinearLayout.LayoutParams matchWrap() { return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT); }
    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }
}
