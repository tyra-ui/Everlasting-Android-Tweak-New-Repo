package com.tyra.everlasting.slimtv;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.Equalizer;
import android.media.audiofx.LoudnessEnhancer;
import android.os.Build;
import android.os.IBinder;

public final class AudioEffectService extends Service {
    static final int MAX_GAIN_MILLIBEL = 600;
    private static final int NOTIFICATION_ID = 2081;
    private static final String CHANNEL_ID = "slim_audio_effects";
    private Equalizer equalizer;
    private LoudnessEnhancer loudnessEnhancer;
    private SharedPreferences prefs;

    static void sync(Context context) {
        SharedPreferences settings = context.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE);
        boolean shouldRun = settings.getBoolean("eq_enabled", false) || settings.getBoolean("boost_enabled", false);
        Intent intent = new Intent(context, AudioEffectService.class);
        if (shouldRun) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent);
            else context.startService(intent);
        } else {
            context.stopService(intent);
        }
    }

    @Override public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE);
        createChannel();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
        applyCurrentSettings();
        return START_STICKY;
    }

    private void applyCurrentSettings() {
        boolean eqOn = prefs.getBoolean("eq_enabled", false);
        boolean boostOn = prefs.getBoolean("boost_enabled", false);
        if (eqOn) applyEqualizer();
        else {
            releaseEqualizer();
            saveStatus("eq_status", "Off");
        }
        if (boostOn) applyBoost();
        else {
            releaseBoost();
            saveStatus("boost_status", "Off");
        }
        if (!eqOn && !boostOn) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_REMOVE);
            else stopForeground(true);
            stopSelf();
        }
    }

    private void applyEqualizer() {
        try {
            if (equalizer == null) equalizer = new Equalizer(0, 0); // session 0 requests global output processing
            if (equalizer == null || equalizer.getId() < 0) throw new IllegalStateException("Effect handle unavailable");
            short count = equalizer.getNumberOfBands();
            if (count <= 0) throw new UnsupportedOperationException("No equalizer bands reported");
            short[] range = equalizer.getBandLevelRange();
            if (range == null || range.length < 2 || range[1] <= range[0]) throw new UnsupportedOperationException("Band limits unavailable");
            SharedPreferences.Editor editor = prefs.edit()
                    .putInt("eq_band_count", count)
                    .putInt("eq_level_min", range[0])
                    .putInt("eq_level_max", range[1]);
            for (short i = 0; i < count; i++) {
                int center = equalizer.getCenterFreq(i) / 1000;
                editor.putInt("eq_center_" + i, center);
                int stored = prefs.getInt("eq_band_" + i, 0);
                int level = Math.max(range[0], Math.min(range[1], stored));
                int result = equalizer.setBandLevel(i, (short) level);
                if (result != AudioEffect.SUCCESS) throw new IllegalStateException("TV rejected band " + (i + 1) + " (code " + result + ")");
            }
            editor.apply();
            int result = equalizer.setEnabled(true);
            if (result != AudioEffect.SUCCESS) throw new IllegalStateException("TV rejected enable request (code " + result + ")");
            saveStatus("eq_status", "Enabled on session 0 · audible effect varies by TV");
        } catch (Exception e) {
            releaseEqualizer();
            saveStatus("eq_status", unsupportedReason(e));
        }
    }

    private void applyBoost() {
        try {
            if (loudnessEnhancer == null) loudnessEnhancer = new LoudnessEnhancer(0); // same global session 0
            if (loudnessEnhancer == null || loudnessEnhancer.getId() < 0) throw new IllegalStateException("Effect handle unavailable");
            int gain = Math.max(0, Math.min(MAX_GAIN_MILLIBEL, prefs.getInt("boost_gain", 0)));
            loudnessEnhancer.setTargetGain(gain);
            int result = loudnessEnhancer.setEnabled(true);
            if (result != AudioEffect.SUCCESS) throw new IllegalStateException("TV rejected enable request (code " + result + ")");
            saveStatus("boost_status", String.format(java.util.Locale.US, "Enabled on session 0 · +%.1f dB requested", gain / 100.0));
        } catch (Exception e) {
            releaseBoost();
            saveStatus("boost_status", unsupportedReason(e));
        }
    }

    private String unsupportedReason(Exception error) {
        String detail = error.getMessage();
        if (detail == null || detail.trim().isEmpty()) detail = error.getClass().getSimpleName();
        detail = detail.replace('\n', ' ').replace('\r', ' ');
        if (detail.length() > 96) detail = detail.substring(0, 96) + "…";
        return "Unavailable / rejected: " + detail;
    }

    private void releaseEqualizer() {
        if (equalizer != null) {
            try { equalizer.setEnabled(false); } catch (Exception ignored) { }
            try { equalizer.release(); } catch (Exception ignored) { }
            equalizer = null;
        }
    }

    private void releaseBoost() {
        if (loudnessEnhancer != null) {
            try { loudnessEnhancer.setEnabled(false); } catch (Exception ignored) { }
            try { loudnessEnhancer.release(); } catch (Exception ignored) { }
            loudnessEnhancer = null;
        }
    }

    private void saveStatus(String key, String value) { prefs.edit().putString(key, value).apply(); }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Audio effects", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Shows when the TV audio effects service is active");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        int pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) pendingFlags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pending = PendingIntent.getActivity(this, 0, open, pendingFlags);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return new Notification.Builder(this, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
                    .setContentTitle("Everlasting Slim TV Audio")
                    .setContentText("User-enabled audio effects are active · TV support varies")
                    .setContentIntent(pending)
                    .setOngoing(true)
                    .build();
        }
        return new Notification.Builder(this)
                .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
                .setContentTitle("Everlasting Slim TV Audio")
                .setContentText("User-enabled audio effects are active · TV support varies")
                .setContentIntent(pending)
                .setOngoing(true)
                .build();
    }

    @Override public void onDestroy() {
        releaseEqualizer();
        releaseBoost();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
