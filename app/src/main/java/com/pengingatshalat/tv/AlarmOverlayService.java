package com.pengingatshalat.tv;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.widget.Button;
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
    private AudioManager audioManager;
    private AudioFocusRequest audioFocusRequest;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable autoFinish;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String slot = intent != null ? intent.getStringExtra("slot") : null;
        if (slot == null) slot = "lainnya";

        bersihkanMediaDanOverlay();
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);

        mulaiForeground();
        tampilkanOverlay(slot);
        mintaAudioFocus();
        mainkanDanTutupOtomatis(slot);
        return START_NOT_STICKY;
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

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private void tampilkanOverlay(String slot) {
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        String nama = PrayerTimes.namaDariKey(slot);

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
        tvSub.setPadding(0, 0, 0, dp(24));

        Button btnTutup = new Button(this);
        btnTutup.setText("Tutup Pengingat");
        btnTutup.setTextSize(16);
        btnTutup.setTextColor(Color.parseColor("#0B1B2B"));
        btnTutup.setAllCaps(false);
        btnTutup.setPadding(dp(32), dp(14), dp(32), dp(14));
        btnTutup.setFocusable(true);
        btnTutup.setFocusableInTouchMode(true);

        GradientDrawable btnNormal = new GradientDrawable();
        btnNormal.setColor(Color.parseColor("#D9A441"));
        btnNormal.setCornerRadius(999f);

        GradientDrawable btnFocused = new GradientDrawable();
        btnFocused.setColor(Color.parseColor("#F4C96B"));
        btnFocused.setCornerRadius(999f);
        btnFocused.setStroke(4, Color.parseColor("#FFFFFF"));

        StateListDrawable btnStates = new StateListDrawable();
        btnStates.addState(new int[]{android.R.attr.state_focused}, btnFocused);
        btnStates.addState(new int[]{android.R.attr.state_pressed}, btnFocused);
        btnStates.addState(new int[]{}, btnNormal);
        btnTutup.setBackground(btnStates);
        btnTutup.setOnClickListener(v -> tutupOverlayDanService());

        card.addView(tvIcon);
        card.addView(tvJudul);
        card.addView(tvSub);
        card.addView(btnTutup);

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
            if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                tutupOverlayDanService();
                return true;
            }
            return false;
        });

        try {
            windowManager.addView(overlayView, params);
            btnTutup.requestFocus();
        } catch (Exception ignored) { }
    }

    private void mintaAudioFocus() {
        if (audioManager == null) return;
        try {
            AudioAttributes attrs = buatAudioAttributes();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                        .setAudioAttributes(attrs)
                        .setWillPauseWhenDucked(true)
                        .build();
                audioManager.requestAudioFocus(audioFocusRequest);
            } else {
                audioManager.requestAudioFocus(null, AudioManager.STREAM_ALARM, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
            }
        } catch (Exception ignored) { }
    }

    private void lepasAudioFocus() {
        if (audioManager == null) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && audioFocusRequest != null) {
                audioManager.abandonAudioFocusRequest(audioFocusRequest);
            } else {
                audioManager.abandonAudioFocus(null);
            }
        } catch (Exception ignored) { }
    }

    private AudioAttributes buatAudioAttributes() {
        return new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build();
    }

    private void bersihkanMediaDanOverlay() {
        handler.removeCallbacksAndMessages(null);
        autoFinish = null;
        if (mediaPlayer != null) {
            try { mediaPlayer.stop(); } catch (Exception ignored) { }
            try { mediaPlayer.release(); } catch (Exception ignored) { }
            mediaPlayer = null;
        }
        if (toneGenerator != null) {
            try { toneGenerator.release(); } catch (Exception ignored) { }
            toneGenerator = null;
        }
        if (windowManager != null && overlayView != null) {
            try { windowManager.removeView(overlayView); } catch (Exception ignored) { }
            overlayView = null;
        }
        lepasAudioFocus();
    }

    private void tutupOverlayDanService() {
        bersihkanMediaDanOverlay();
        stopForeground(true);
        stopSelf();
    }

    private void mainkanDanTutupOtomatis(String slot) {
        SharedPreferences prefs = getSharedPreferences("pengingat_shalat", MODE_PRIVATE);
        String kategoriSlot = "subuh".equals(slot) ? "subuh" : "lainnya";
        String audioPath = prefs.getString("audio_path_" + slot, prefs.getString("audio_path_" + kategoriSlot, null));
        float vol = Math.max(0, Math.min(100, prefs.getInt("volume", 80))) / 100f;

        if (audioPath != null) {
            File f = new File(audioPath);
            if (f.exists()) {
                try {
                    mediaPlayer = new MediaPlayer();
                    mediaPlayer.setAudioAttributes(buatAudioAttributes());
                    mediaPlayer.setDataSource(audioPath);
                    mediaPlayer.setVolume(vol, vol);
                    mediaPlayer.setOnCompletionListener(mp -> tutupOverlayDanService());
                    mediaPlayer.prepare();
                    mediaPlayer.start();
                    return;
                } catch (Exception ignored) {
                    if (mediaPlayer != null) {
                        try { mediaPlayer.release(); } catch (Exception e) { }
                        mediaPlayer = null;
                    }
                }
            }
        }

        String defaultKey = "subuh".equals(slot) ? "nada_subuh" : "nada_lainnya";
        String defaultVal = "subuh".equals(slot) ? "adzan_fajr" : "adzan_biasa";
        String nada = prefs.getString("nada_" + slot, prefs.getString(defaultKey, defaultVal));
        if ("adzan_biasa".equals(nada) || "adzan_fajr".equals(nada)) {
            String namaAset = "adzan_fajr".equals(nada) ? "adzan_fajr.mp3" : "adzan_biasa.mp3";
            try {
                AssetFileDescriptor afd = getAssets().openFd(namaAset);
                mediaPlayer = new MediaPlayer();
                mediaPlayer.setAudioAttributes(buatAudioAttributes());
                mediaPlayer.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
                afd.close();
                mediaPlayer.setVolume(vol, vol);
                mediaPlayer.setOnCompletionListener(mp -> tutupOverlayDanService());
                mediaPlayer.prepare();
                mediaPlayer.start();
                return;
            } catch (Exception ignored) {
                if (mediaPlayer != null) {
                    try { mediaPlayer.release(); } catch (Exception e) { }
                    mediaPlayer = null;
                }
            }
        }

        try {
            int volume = (int) (vol * ToneGenerator.MAX_VOLUME);
            toneGenerator = new ToneGenerator(AudioManager.STREAM_ALARM, volume);
            int durasi = 400;
            int[] jeda = {0, 600, 1200};
            for (int t : jeda) {
                handler.postDelayed(() -> {
                    try {
                        if (toneGenerator != null) {
                            toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP, durasi);
                        }
                    } catch (Exception ignored) { }
                }, t);
            }
            autoFinish = this::tutupOverlayDanService;
            handler.postDelayed(autoFinish, jeda[jeda.length - 1] + durasi + 400);
        } catch (Exception e) {
            autoFinish = this::tutupOverlayDanService;
            handler.postDelayed(autoFinish, 3000);
        }
    }

    @Override
    public void onDestroy() {
        bersihkanMediaDanOverlay();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
