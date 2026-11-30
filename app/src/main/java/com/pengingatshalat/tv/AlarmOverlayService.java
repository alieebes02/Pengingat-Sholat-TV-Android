package com.pengingatshalat.tv;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.app.NotificationCompat;
import java.io.File;

public class AlarmOverlayService extends Service {

    private static final String CHANNEL_ID = "pengingat_shalat_overlay_channel";

    private WindowManager windowManager;
    private FrameLayout overlayView;
    private MediaPlayer mediaPlayer;
    private ToneGenerator toneGenerator;
    private android.os.PowerManager.WakeLock wakeLock;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable autoFinish;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String slot = intent != null ? intent.getStringExtra("slot") : null;
        if (slot == null) slot = "lainnya";

        bangunkanLayar();
        mulaiForeground();
        tampilkanOverlay(slot);
        mainkanDanTutupOtomatis(slot);
        return START_NOT_STICKY;
    }

    private void bangunkanLayar() {
        try {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) {
                wakeLock = pm.newWakeLock(
                        android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK
                                | android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP
                                | android.os.PowerManager.ON_AFTER_RELEASE,
                        "PengingatShalatTV:AlarmWakeLock");
                wakeLock.acquire(5 * 60 * 1000L);
            }
        } catch (Exception ignored) { }
    }

    private void mulaiForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Overlay Pengingat Shalat",
                    NotificationManager.IMPORTANCE_LOW);
            nm.createNotificationChannel(channel);
        }
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Pengingat Shalat")
                .setContentText("Menampilkan pengingat waktu shalat")
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setPriority(NotificationCompat.PRIORITY_LOW);
        startForeground(2001, b.build());
    }

    private String namaDariKey(String key) {
        switch (key) {
            case "subuh": return "Subuh";
            case "dzuhur": return "Dzuhur";
            case "ashar": return "Ashar";
            case "maghrib": return "Maghrib";
            case "isya": return "Isya";
            default: return "Shalat";
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private void tampilkanOverlay(String slot) {
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        String nama = namaDariKey(slot);

        overlayView = new FrameLayout(this);
        overlayView.setBackgroundColor(Color.parseColor("#CC0B1B2B"));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#142F43"));
        bg.setCornerRadius(40f);
        bg.setStroke(4, Color.parseColor("#D9A441"));
        card.setBackground(bg);
        int pad = dp(48);
        card.setPadding(pad, pad, pad, pad);

        TextView tvIcon = new TextView(this);
        tvIcon.setText("\u263E");
        tvIcon.setTextSize(48);
        tvIcon.setTextColor(Color.parseColor("#D9A441"));
        tvIcon.setGravity(Gravity.CENTER);

        TextView tvJudul = new TextView(this);
        tvJudul.setText("Waktu " + nama);
        tvJudul.setTextSize(32);
        tvJudul.setTextColor(Color.parseColor("#D9A441"));
        tvJudul.setGravity(Gravity.CENTER);
        tvJudul.setPadding(0, dp(16), 0, dp(8));

        TextView tvSub = new TextView(this);
        tvSub.setText("Saatnya menunaikan shalat " + nama + ".");
        tvSub.setTextSize(18);
        tvSub.setTextColor(Color.parseColor("#F2EDE4"));
        tvSub.setGravity(Gravity.CENTER);

        card.addView(tvIcon);
        card.addView(tvJudul);
        card.addView(tvSub);

        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        overlayView.addView(card, cardLp);

        int overlayType = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_SYSTEM_ALERT;

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.TRANSLUCENT);

        overlayView.setFocusable(true);
        overlayView.setFocusableInTouchMode(true);
        overlayView.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode == android.view.KeyEvent.KEYCODE_BACK && event.getAction() == android.view.KeyEvent.ACTION_UP) {
                tutupOverlayDanService();
                return true;
            }
            return false;
        });

        try {
            windowManager.addView(overlayView, params);
            overlayView.requestFocus();
        } catch (Exception ignored) { }
    }

    private void tutupOverlayDanService() {
        if (windowManager != null && overlayView != null) {
            try { windowManager.removeView(overlayView); } catch (Exception ignored) { }
        }
        overlayView = null;
        stopForeground(true);
        stopSelf();
    }

    private String kategoriNada(String slot) {
        return "subuh".equals(slot) ? "subuh" : "lainnya";
    }

    private void mainkanDanTutupOtomatis(String slot) {
        SharedPreferences prefs = getSharedPreferences("pengingat_shalat", MODE_PRIVATE);
        String kategori = kategoriNada(slot);
        String audioPath = prefs.getString("audio_path_" + kategori, null);
        float vol = Math.max(0, Math.min(100, prefs.getInt("volume", 80))) / 100f;

        if (audioPath != null) {
            File f = new File(audioPath);
            if (f.exists()) {
                try {
                    mediaPlayer = new MediaPlayer();
                    mediaPlayer.setDataSource(audioPath);
                    mediaPlayer.setAudioStreamType(AudioManager.STREAM_NOTIFICATION);
                    mediaPlayer.setVolume(vol, vol);
                    mediaPlayer.setOnCompletionListener(mp -> tutupOverlayDanService());
                    mediaPlayer.prepare();
                    mediaPlayer.start();
                    return;
                } catch (Exception ignored) { }
            }
        }

        String nada = prefs.getString("nada_" + kategori, "bawaan");
        if ("adzan_biasa".equals(nada) || "adzan_fajr".equals(nada)) {
            String namaAset = "adzan_fajr".equals(nada) ? "adzan_fajr.mp3" : "adzan_biasa.mp3";
            try {
                AssetFileDescriptor afd = getAssets().openFd(namaAset);
                mediaPlayer = new MediaPlayer();
                mediaPlayer.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
                afd.close();
                mediaPlayer.setAudioStreamType(AudioManager.STREAM_NOTIFICATION);
                mediaPlayer.setVolume(vol, vol);
                mediaPlayer.setOnCompletionListener(mp -> tutupOverlayDanService());
                mediaPlayer.prepare();
                mediaPlayer.start();
                return;
            } catch (Exception ignored) { }
        }

        int volume = (int) (vol * ToneGenerator.MAX_VOLUME);
        toneGenerator = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, volume);
        int durasi = 400;
        int[] jeda = {0, 600, 1200};
        for (int t : jeda) {
            handler.postDelayed(() -> {
                try { toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP, durasi); } catch (Exception ignored) { }
            }, t);
        }
        autoFinish = this::tutupOverlayDanService;
        handler.postDelayed(autoFinish, jeda[jeda.length - 1] + durasi + 400);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (mediaPlayer != null) { try { mediaPlayer.release(); } catch (Exception ignored) { } }
        if (toneGenerator != null) { try { toneGenerator.release(); } catch (Exception ignored) { } }
        if (autoFinish != null) handler.removeCallbacks(autoFinish);
        if (windowManager != null && overlayView != null) {
            try { windowManager.removeView(overlayView); } catch (Exception ignored) { }
        }
        if (wakeLock != null && wakeLock.isHeld()) {
            try { wakeLock.release(); } catch (Exception ignored) { }
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
