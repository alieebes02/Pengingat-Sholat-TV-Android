package com.pengingatshalat.tv;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;

public class JSBridge {

    private final Context context;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private MediaPlayer testPlayer;

    public JSBridge(Context context) {
        this.context = context;
    }

    private SharedPreferences prefs() {
        return context.getSharedPreferences("pengingat_shalat", Context.MODE_PRIVATE);
    }

    @JavascriptInterface
    public void mintaLokasiNative() {
        if (context instanceof MainActivity) {
            ((MainActivity) context).runOnUiThread(() -> ((MainActivity) context).ambilLokasiNative());
        }
    }

    @JavascriptInterface
    public void simpanLokasi(double lat, double lng) {
        simpanLokasi(lat, lng, null);
    }

    @JavascriptInterface
    public void simpanLokasi(double lat, double lng, String namaLokasi) {
        SharedPreferences.Editor ed = prefs().edit()
                .putLong("lat", Double.doubleToRawLongBits(lat))
                .putLong("lng", Double.doubleToRawLongBits(lng));
        if (namaLokasi != null) {
            ed.putString("nama_lokasi", namaLokasi);
        }
        ed.apply();
        AlarmScheduler.scheduleAll(context);
    }

    @JavascriptInterface
    public void simpanPengaturan(String metode, String nadaSubuh, String nadaLainnya, int volume) {
        prefs().edit()
                .putString("metode", metode != null ? metode : "kemenag")
                .putString("nada_subuh", nadaSubuh != null ? nadaSubuh : "bawaan")
                .putString("nada_lainnya", nadaLainnya != null ? nadaLainnya : "bawaan")
                .putInt("volume", Math.max(0, Math.min(100, volume)))
                .apply();
        AlarmScheduler.scheduleAll(context);
    }

    @JavascriptInterface
    public void simpanMetode(String metode) {
        prefs().edit().putString("metode", metode).apply();
        AlarmScheduler.scheduleAll(context);
    }

    @JavascriptInterface
    public void simpanNada(String slot, String nada) {
        prefs().edit().putString("nada_" + slot, nada).apply();
    }

    @JavascriptInterface
    public void simpanVolume(int volume) {
        prefs().edit().putInt("volume", Math.max(0, Math.min(100, volume))).apply();
    }

    @JavascriptInterface
    public void simpanAudioPath(String slot, String path) {
        prefs().edit().putString("audio_path_" + slot, path).apply();
    }

    @JavascriptInterface
    public void simpanAudioBase64(String slot, String dataUrl, String fileName) {
        try {
            String base64Part = dataUrl;
            int commaIdx = dataUrl.indexOf(',');
            if (commaIdx >= 0) {
                base64Part = dataUrl.substring(commaIdx + 1);
            }
            byte[] bytes = Base64.decode(base64Part, Base64.DEFAULT);
            File dir = new File(context.getFilesDir(), "custom_audio");
            if (!dir.exists()) dir.mkdirs();
            File outFile = new File(dir, "adzan_" + slot + ".audio");
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                fos.write(bytes);
                fos.flush();
            }
            prefs().edit()
                    .putString("audio_path_" + slot, outFile.getAbsolutePath())
                    .putString("audio_name_" + slot, fileName != null ? fileName : "audio_kustom")
                    .apply();
        } catch (Exception e) {
            tampilkanToast("Gagal menyimpan audio kustom");
        }
    }

    @JavascriptInterface
    public void hapusAudioNative(String slot) {
        String path = prefs().getString("audio_path_" + slot, null);
        if (path != null) {
            try {
                File f = new File(path);
                if (f.exists()) f.delete();
            } catch (Exception ignored) { }
        }
        prefs().edit()
                .remove("audio_path_" + slot)
                .remove("audio_name_" + slot)
                .apply();
    }

    @JavascriptInterface
    public void mainkanTes(String slot) {
        hentikanTes();
        String path = prefs().getString("audio_path_" + slot, null);
        if (path == null) return;
        File f = new File(path);
        if (!f.exists()) return;
        float vol = Math.max(0, Math.min(100, prefs().getInt("volume", 80))) / 100f;
        try {
            testPlayer = new MediaPlayer();
            testPlayer.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            testPlayer.setDataSource(path);
            testPlayer.setVolume(vol, vol);
            testPlayer.setOnCompletionListener(mp -> hentikanTes());
            testPlayer.prepare();
            testPlayer.start();
        } catch (Exception ignored) {
            hentikanTes();
        }
    }

    @JavascriptInterface
    public void hentikanTes() {
        if (testPlayer != null) {
            try { testPlayer.stop(); } catch (Exception ignored) { }
            try { testPlayer.release(); } catch (Exception ignored) { }
            testPlayer = null;
        }
    }

    @JavascriptInterface
    public void tampilkanPopupAdzan(String slot) {
        tesPopupAdzan(slot);
    }

    @JavascriptInterface
    public void tesPopupAdzan(String slot) {
        try {
            Intent intent = new Intent(context, AlarmPopupActivity.class);
            intent.putExtra("slot", slot != null ? slot : "subuh");
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            context.startActivity(intent);
        } catch (Exception e) {
            tampilkanToast("Gagal membuka popup: " + e.getMessage());
        }
    }

    @JavascriptInterface
    public void jadwalkanUlang() {
        AlarmScheduler.scheduleAll(context);
    }

    @JavascriptInterface
    public void tampilkanToast(String pesan) {
        if (pesan == null || pesan.isEmpty()) return;
        mainHandler.post(() -> Toast.makeText(context, pesan, Toast.LENGTH_SHORT).show());
    }

    @JavascriptInterface
    public void tutupAplikasi() {
        keluarAplikasi();
    }

    @JavascriptInterface
    public void keluarAplikasi() {
        hentikanTes();
        if (context instanceof Activity) {
            ((Activity) context).runOnUiThread(() -> ((Activity) context).finishAffinity());
        }
    }
}
