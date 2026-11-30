package com.pengingatshalat.tv;

import android.app.KeyguardManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import androidx.core.app.NotificationCompat;

public class AlarmReceiver extends BroadcastReceiver {

    private static final String CHANNEL_ID = "pengingat_shalat_channel";

    @Override
    public void onReceive(Context context, Intent intent) {
        String slot = intent != null && intent.getStringExtra("slot") != null
                ? intent.getStringExtra("slot")
                : "lainnya";

        kirimNotifikasiFullScreen(context, slot);

        boolean bisaOverlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                || Settings.canDrawOverlays(context);
        boolean layarTerkunci = isLayarTerkunciAtauMati(context);

        if (bisaOverlay && !layarTerkunci) {
            try {
                Intent serviceIntent = new Intent(context, AlarmOverlayService.class);
                serviceIntent.putExtra("slot", slot);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(serviceIntent);
                } else {
                    context.startService(serviceIntent);
                }
            } catch (Exception e) {
                bukaPopupActivityLangsung(context, slot);
            }
        } else {
            bukaPopupActivityLangsung(context, slot);
        }

        AlarmScheduler.scheduleAll(context);
    }

    private boolean isLayarTerkunciAtauMati(Context context) {
        try {
            KeyguardManager km = (KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE);
            if (km != null && km.isKeyguardLocked()) {
                return true;
            }
        } catch (Exception ignored) { }

        try {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT_WATCH) {
                    if (!pm.isInteractive()) return true;
                } else {
                    @SuppressWarnings("deprecation")
                    boolean screenOn = pm.isScreenOn();
                    if (!screenOn) return true;
                }
            }
        } catch (Exception ignored) { }

        return false;
    }

    public static void bukaPopupActivityLangsung(Context context, String slot) {
        try {
            Intent popupIntent = new Intent(context, AlarmPopupActivity.class);
            popupIntent.putExtra("slot", slot);
            popupIntent.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP
            );
            context.startActivity(popupIntent);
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

    private void kirimNotifikasiFullScreen(Context context, String slot) {
        Intent popupIntent = new Intent(context, AlarmPopupActivity.class);
        popupIntent.putExtra("slot", slot);
        popupIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        int reqCode = 2000 + Math.abs(slot.hashCode() % 200);
        PendingIntent fullScreenPending = PendingIntent.getActivity(
                context,
                reqCode,
                popupIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Pengingat Shalat",
                    NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription("Notifikasi layar penuh waktu shalat");
            channel.setBypassDnd(true);
            nm.createNotificationChannel(channel);
        }

        String namaShalat = namaDariKey(slot);
        NotificationCompat.Builder b = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setContentTitle("Waktu " + namaShalat)
                .setContentText("Saatnya menunaikan shalat " + namaShalat + ".")
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setFullScreenIntent(fullScreenPending, true);

        try {
            nm.notify(1001, b.build());
        } catch (SecurityException ignored) { }
    }
}
