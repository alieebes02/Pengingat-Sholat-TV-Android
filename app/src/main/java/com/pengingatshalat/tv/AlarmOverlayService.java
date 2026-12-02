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
import android.os.PowerManager;
import android.os.SystemClock;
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
    private PowerManager.WakeLock wakeLock;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable autoFinish;
    private boolean sedangMenutup = false;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        sedangMenutup = false;
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);

        String slot = intent != null && intent.getStringExtra("slot") != null
                ? intent.getStringExtra("slot")
                : "lainnya";

        mulaiForeground();
        bangunkanLayar();
        mintaAudioFocusDanJedaMedia();

        boolean overlayBerhasil = tampilkanOverlay(slot);
        if (!overlayBerhasil) {
            tutupOverlayDanServiceTanpaPopup();
            AlarmReceiver.bukaPopupActivityLangsung(this, slot);
            return START_NOT_STICKY;
        }

        mainkanDanTutupOtomatis(slot);
        return START_NOT_STICKY;
    }

    private void tutupOverlayDanServiceTanpaPopup() {
        sedangMenutup = true;
        if (autoFinish != null) {
            handler.removeCallbacks(autoFinish);
            autoFinish = null;
        }
        handler.removeCallbacksAndMessages(null);
        lepasMediaDanAudio();
        bersihkanOverlaySaja();
        lepasAudioFocus();
        try {
            stopForeground(true);
        } catch (Exception ignored) { }
        stopSelf();
    }

    private void mintaAudioFocusDanJedaMedia() {
        if (audioManager == null) return;
        try {
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build();

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                        .setAudioAttributes(attrs)
                        .setAcceptsDelayedFocusGain(false)
                        .setWillPauseWhenDucked(false)
                        .build();
                audioManager.requestAudioFocus(audioFocusRequest);
            } else {
                audioManager.requestAudioFocus(null, AudioManager.STREAM_ALARM, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
            }
        } catch (Exception ignored) { }

        kirimPerintahMedia(KeyEvent.KEYCODE_MEDIA_PAUSE);
    }

    private void kirimPerintahMedia(int keyCode) {
        if (audioManager == null) return;
        try {
            long eventTime = SystemClock.uptimeMillis();
            KeyEvent downEvent = new KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0);
            KeyEvent upEvent = new KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0);
            audioManager.dispatchMediaKeyEvent(downEvent);
            audioManager.dispatchMediaKeyEvent(upEvent);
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

    private void bangunkanLayar() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) {
                if (wakeLock != null && wakeLock.isHeld()) {
                    try { wakeLock.release(); } catch (Exception ignored) { }
                }
                wakeLock = pm.newWakeLock(
                        PowerManager.SCREEN_BRIGHT_WAKE_LOCK
                                | PowerManager.ACQUIRE_CAUSES_WAKEUP
                                | PowerManager.ON_AFTER_RELEASE,
                        "PengingatShalatTV:AlarmWakeLock"
                );
                wakeLock.acquire(5 * 60 * 1000L);
            }
        } catch (Exception ignored) { }
    }

    private void mulaiForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Overlay Pengingat Shalat",
                    NotificationManager.IMPORTANCE_HIGH
            );
            nm.createNotificationChannel(channel);
        }
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Pengingat Shalat")
                .setContentText("Menampilkan pengingat waktu shalat")
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setPriority(NotificationCompat.PRIORITY_HIGH);
        try {
            startForeground(2001, b.build());
        } catch (Exception ignored) { }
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

    private boolean tampilkanOverlay(String slot) {
        bersihkanOverlaySaja();

        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (windowManager == null) return false;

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

        int overlayType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_SYSTEM_ALERT;

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                        | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
                PixelFormat.TRANSLUCENT
        );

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
            return true;
        } catch (Exception e) {
            overlayView = null;
            return false;
        }
    }

    private void bersihkanOverlaySaja() {
        if (windowManager != null && overlayView != null) {
            try {
                windowManager.removeView(overlayView);
            } catch (Exception ignored) { }
        }
        overlayView = null;
    }

    private void lepasMediaDanAudio() {
        if (mediaPlayer != null) {
            try { if (mediaPlayer.isPlaying()) mediaPlayer.stop(); } catch (Exception ignored) { }
            try { mediaPlayer.release(); } catch (Exception ignored) { }
            mediaPlayer = null;
        }
        if (toneGenerator != null) {
            try { toneGenerator.release(); } catch (Exception ignored) { }
            toneGenerator = null;
        }
    }

    private void tutupOverlayDanService() {
        if (sedangMenutup) return;
        sedangMenutup = true;

        if (autoFinish != null) {
            handler.removeCallbacks(autoFinish);
            autoFinish = null;
        }
        handler.removeCallbacksAndMessages(null);

        lepasMediaDanAudio();
        bersihkanOverlaySaja();
        lepasAudioFocus();

        try {
            stopForeground(true);
        } catch (Exception ignored) { }

        stopSelf();
    }

    private String kategoriNada(String slot) {
        return "subuh".equals(slot) ? "subuh" : "lainnya";
    }

    private AudioAttributes buatAudioAttributes() {
        return new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build();
    }

    private void mainkanDanTutupOtomatis(String slot) {
        SharedPreferences prefs = getSharedPreferences("pengingat_shalat", MODE_PRIVATE);
        String kategori = kategoriNada(slot);
        String nada = prefs.getString("nada_" + kategori, "bawaan");
        String audioPath = prefs.getString("audio_path_" + kategori, null);
        int volPct = Math.max(0, Math.min(100, prefs.getInt("volume", 80)));
        float linearVol = volPct / 100f;
        float vol = volPct <= 0 ? 0f : (linearVol * linearVol);

        if ("custom".equals(nada) && audioPath != null) {
            File f = new File(audioPath);
            if (f.exists()) {
                try {
                    mediaPlayer = new MediaPlayer();
                    mediaPlayer.setAudioAttributes(buatAudioAttributes());
                    mediaPlayer.setDataSource(audioPath);
                    mediaPlayer.setVolume(vol, vol);
                    mediaPlayer.setOnCompletionListener(mp -> tutupOverlayDanService());
                    mediaPlayer.prepare();
                    if (volPct > 0) {
                        mediaPlayer.start();
                    }
                    return;
                } catch (Exception ignored) {
                    if (mediaPlayer != null) {
                        try { mediaPlayer.release(); } catch (Exception e) { }
                        mediaPlayer = null;
                    }
                }
            }
        }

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
                if (volPct > 0) {
                    mediaPlayer.start();
                }
                return;
            } catch (Exception ignored) {
                if (mediaPlayer != null) {
                    try { mediaPlayer.release(); } catch (Exception e) { }
                    mediaPlayer = null;
                }
            }
        }

        try {
            int volume = volPct <= 0 ? 0 : Math.max(1, (int) (vol * ToneGenerator.MAX_VOLUME));
            toneGenerator = new ToneGenerator(AudioManager.STREAM_ALARM, volume);
            int durasi = 400;
            int[] jeda = {0, 600, 1200};
            if (volPct > 0) {
                for (int t : jeda) {
                    handler.postDelayed(() -> {
                        try {
                            if (toneGenerator != null) {
                                toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP, durasi);
                            }
                        } catch (Exception ignored) { }
                    }, t);
                }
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
        sedangMenutup = true;
        handler.removeCallbacksAndMessages(null);
        lepasMediaDanAudio();
        bersihkanOverlaySaja();
        lepasAudioFocus();
        if (wakeLock != null && wakeLock.isHeld()) {
            try { wakeLock.release(); } catch (Exception ignored) { }
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
