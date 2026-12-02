package com.pengingatshalat.tv;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Build;
import android.provider.Settings;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;

public class JSBridge {
    private final Context context;
    private MediaPlayer testPlayer;

    public JSBridge(Context context) {
        this.context = context;
    }

    private String normalisasiKategori(String slot) {
        return "subuh".equals(slot) ? "subuh" : "lainnya";
    }

    private String validasiNada(String n) {
        if ("adzan_fajr".equals(n) || "adzan_biasa".equals(n) || "custom".equals(n) || "bawaan".equals(n)) {
            return n;
        }
        return "bawaan";
    }

    @JavascriptInterface
    public void simpanLokasi(double lat, double lng) {
        SharedPreferences.Editor e = prefs().edit();
        e.putLong("lat", Double.doubleToLongBits(lat));
        e.putLong("lng", Double.doubleToLongBits(lng));
        e.apply();
    }

    @JavascriptInterface
    public void simpanPengaturan(String metode, String nadaSubuh, String nadaLainnya, int volume) {
        int volAman = Math.max(0, Math.min(100, volume));
        SharedPreferences.Editor e = prefs().edit();
        e.putString("metode", metode != null ? metode : "kemenag");
        e.putString("nada_subuh", validasiNada(nadaSubuh));
        e.putString("nada_lainnya", validasiNada(nadaLainnya));
        e.putInt("volume", volAman);
        e.apply();
        terapkanVolumeKePlayerAktif(volAman);
    }

    @JavascriptInterface
    public void aturVolume(int volume) {
        int volAman = Math.max(0, Math.min(100, volume));
        prefs().edit().putInt("volume", volAman).apply();
        terapkanVolumeKePlayerAktif(volAman);
    }

    private void terapkanVolumeKePlayerAktif(int volAman) {
        float v = Math.max(0f, Math.min(1f, volAman / 100f));
        if (testPlayer != null) {
            try {
                testPlayer.setVolume(v, v);
            } catch (Exception ignored) { }
        }
    }

    @JavascriptInterface
    public void jadwalkanUlang() {
        AlarmScheduler.scheduleAll(context);
    }

    @JavascriptInterface
    public void simpanAudioBase64(String slot, String dataUrl, String fileName) {
        try {
            if (dataUrl == null || dataUrl.isEmpty()) {
                tampilkanToast("Gagal: data audio kosong untuk " + slot);
                return;
            }
            String kategori = normalisasiKategori(slot);
            int comma = dataUrl.indexOf(',');
            String base64 = comma >= 0 ? dataUrl.substring(comma + 1) : dataUrl;
            byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
            String ext = "mp3";
            if (fileName != null && fileName.contains(".")) {
                String rawExt = fileName.substring(fileName.lastIndexOf('.') + 1).replaceAll("[^a-zA-Z0-9]", "");
                if (!rawExt.isEmpty()) ext = rawExt;
            }
            File out = new File(context.getFilesDir(), "adzan_" + kategori + "." + ext);
            try (FileOutputStream fos = new FileOutputStream(out)) {
                fos.write(bytes);
            }
            SharedPreferences.Editor e = prefs().edit();
            e.putString("audio_path_" + kategori, out.getAbsolutePath());
            e.putString("audio_name_" + kategori, fileName != null ? fileName : out.getName());
            e.putString("nada_" + kategori, "custom");
            e.apply();
            tampilkanToast("Audio tersimpan (" + bytes.length + " bytes): " + out.getName());
        } catch (Exception ex) {
            tampilkanToast("Gagal simpan audio " + slot + ": " + ex.getMessage());
        }
    }

    private void tampilkanToast(String pesan) {
        try {
            android.os.Handler main = new android.os.Handler(context.getMainLooper());
            main.post(() -> Toast.makeText(context, pesan, Toast.LENGTH_LONG).show());
        } catch (Exception ignored) { }
    }

    @JavascriptInterface
    public void hapusAudioNative(String slot) {
        String kategori = normalisasiKategori(slot);
        String path = prefs().getString("audio_path_" + kategori, null);
        if (path != null) {
            try { new File(path).delete(); } catch (Exception ignored) { }
        }
        SharedPreferences.Editor e = prefs().edit();
        e.remove("audio_path_" + kategori);
        e.remove("audio_name_" + kategori);
        e.putString("nada_" + kategori, "bawaan");
        e.apply();
    }

    @JavascriptInterface
    public void mainkanTes(String slot) {
        hentikanTes();
        String kategori = normalisasiKategori(slot);
        String path = prefs().getString("audio_path_" + kategori, null);
        if (path == null) {
            tampilkanToast("Belum ada audio tersimpan untuk " + kategori + " (coba unggah ulang)");
            return;
        }
        File f = new File(path);
        if (!f.exists()) {
            tampilkanToast("File audio hilang dari penyimpanan: " + path);
            return;
        }
        float linearVol = Math.max(0, Math.min(100, prefs().getInt("volume", 80))) / 100f;
        float vol = linearVol * linearVol;
        try {
            testPlayer = new MediaPlayer();
            testPlayer.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            testPlayer.setDataSource(path);
            testPlayer.setVolume(vol, vol);
            testPlayer.setOnCompletionListener(mp -> {
                mp.release();
                if (testPlayer == mp) testPlayer = null;
            });
            testPlayer.prepare();
            testPlayer.start();
        } catch (Exception ex) {
            tampilkanToast("Gagal memutar audio: " + ex.getMessage());
        }
    }

    @JavascriptInterface
    public void hentikanTes() {
        if (testPlayer != null) {
            try { if (testPlayer.isPlaying()) testPlayer.stop(); } catch (Exception ignored) { }
            try { testPlayer.release(); } catch (Exception ignored) { }
            testPlayer = null;
        }
    }

    @JavascriptInterface
    public void tesPopupAdzan(String slot) {
        String targetSlot = slot != null ? slot : "subuh";
        try {
            boolean bisaOverlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                    || Settings.canDrawOverlays(context);
            if (bisaOverlay) {
                Intent serviceIntent = new Intent(context, AlarmOverlayService.class);
                serviceIntent.putExtra("slot", targetSlot);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(serviceIntent);
                } else {
                    context.startService(serviceIntent);
                }
            } else {
                AlarmReceiver.bukaPopupActivityLangsung(context, targetSlot);
            }
        } catch (Exception e) {
            Toast.makeText(context, "Gagal membuka popup: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private SharedPreferences prefs() {
        return context.getSharedPreferences("pengingat_shalat", Context.MODE_PRIVATE);
    }
}
