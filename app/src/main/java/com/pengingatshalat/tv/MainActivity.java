package com.pengingatshalat.tv;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.view.KeyEvent;
import android.webkit.GeolocationPermissions;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private static final int REQ_PERMISSIONS = 1001;
    private static final int REQ_FILE_CHOOSER = 1002;
    private WebView webView;
    private JSBridge jsBridge;
    private ValueCallback<Uri[]> filePathCallback;
    private GeolocationPermissions.Callback pendingGeoCallback;
    private String pendingGeoOrigin;
    private LocationManager locationManager;
    private LocationListener singleLocationListener;
    private boolean sudahMintaIzinSekali = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        webView = new WebView(this);
        webView.setFocusable(true);
        webView.setFocusableInTouchMode(true);
        setContentView(webView);

        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setGeolocationEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);

        jsBridge = new JSBridge(this);
        webView.addJavascriptInterface(jsBridge, "Native");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                kirimLokasiTersimpanKeWeb();
                if (adaIzinLokasi()) {
                    ambilLokasiNative();
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                if (adaIzinLokasi()) {
                    callback.invoke(origin, true, false);
                    ambilLokasiNative();
                } else {
                    pendingGeoOrigin = origin;
                    pendingGeoCallback = callback;
                    mintaIzinLokasi();
                }
            }

            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                filePathCallback = callback;
                Intent intent;
                try {
                    intent = params.createIntent();
                } catch (Exception e) {
                    intent = new Intent(Intent.ACTION_GET_CONTENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("audio/*");
                }
                try {
                    startActivityForResult(intent, REQ_FILE_CHOOSER);
                } catch (ActivityNotFoundException e) {
                    try {
                        Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
                        fallback.addCategory(Intent.CATEGORY_OPENABLE);
                        fallback.setType("*/*");
                        startActivityForResult(fallback, REQ_FILE_CHOOSER);
                    } catch (Exception ignored) {
                        filePathCallback = null;
                        return false;
                    }
                }
                return true;
            }
        });

        webView.loadUrl("file:///android_asset/index.html");
        AlarmScheduler.scheduleAll(this);

        if (!sudahMintaIzinSekali && !adaIzinLokasi()) {
            sudahMintaIzinSekali = true;
            mintaIzinRuntimeAwal();
        }
    }

    public boolean adaIzinLokasi() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    public void mintaIzinLokasi() {
        List<String> needed = new ArrayList<>();
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if (!needed.isEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toArray(new String[0]), REQ_PERMISSIONS);
        }
    }

    public void kirimLokasiTersimpanKeWeb() {
        try {
            SharedPreferences sp = getSharedPreferences("pengingat_shalat", Context.MODE_PRIVATE);
            if (!sp.contains("lat") || !sp.contains("lng")) return;
            double lat = Double.longBitsToDouble(sp.getLong("lat", 0L));
            double lng = Double.longBitsToDouble(sp.getLong("lng", 0L));
            String nama = sp.getString("nama_lokasi", "");
            if (lat == 0.0 && lng == 0.0) return;
            String safeNama = nama == null ? "" : nama.replace("\\", "\\\\").replace("'", "\\'");
            runOnUiThread(() -> {
                if (webView != null) {
                    webView.evaluateJavascript(
                            "if(typeof terimaLokasiNative==='function')terimaLokasiNative(" + lat + "," + lng + ",'" + safeNama + "');",
                            null
                    );
                }
            });
        } catch (Exception ignored) { }
    }

    public void ambilLokasiNative() {
        if (!adaIzinLokasi()) {
            mintaIzinLokasi();
            return;
        }
        if (locationManager == null) {
            locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        }
        if (locationManager == null) return;

        try {
            Location best = null;
            List<String> providers = locationManager.getProviders(true);
            for (String provider : providers) {
                Location l = locationManager.getLastKnownLocation(provider);
                if (l != null && (best == null || l.getAccuracy() < best.getAccuracy())) {
                    best = l;
                }
            }
            if (best != null) {
                kirimKoordinatKeWeb(best.getLatitude(), best.getLongitude());
            }

            if (singleLocationListener == null) {
                singleLocationListener = new LocationListener() {
                    @Override
                    public void onLocationChanged(Location location) {
                        if (location != null) {
                            kirimKoordinatKeWeb(location.getLatitude(), location.getLongitude());
                        }
                        try {
                            locationManager.removeUpdates(this);
                        } catch (Exception ignored) { }
                    }

                    @Override
                    public void onStatusChanged(String provider, int status, Bundle extras) { }

                    @Override
                    public void onProviderEnabled(String provider) { }

                    @Override
                    public void onProviderDisabled(String provider) { }
                };
            }

            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 0L, 0f, singleLocationListener, Looper.getMainLooper());
            } else if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 0L, 0f, singleLocationListener, Looper.getMainLooper());
            }
        } catch (SecurityException ignored) { }
    }

    private void kirimKoordinatKeWeb(final double lat, final double lng) {
        runOnUiThread(() -> {
            if (jsBridge != null) {
                jsBridge.simpanLokasi(lat, lng);
            }
            if (webView != null) {
                webView.evaluateJavascript(
                        "if(typeof terimaLokasiNative==='function')terimaLokasiNative(" + lat + "," + lng + ",'');",
                        null
                );
            }
        });
    }

    private void mintaIzinRuntimeAwal() {
        List<String> needed = new ArrayList<>();
        if (!adaIzinLokasi()) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION);
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        String izinAudio = Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_AUDIO
                : Manifest.permission.READ_EXTERNAL_STORAGE;
        if (ContextCompat.checkSelfPermission(this, izinAudio) != PackageManager.PERMISSION_GRANTED) {
            needed.add(izinAudio);
        }
        if (Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.POST_NOTIFICATIONS);
            }
        }
        if (!needed.isEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toArray(new String[0]), REQ_PERMISSIONS);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERMISSIONS) {
            boolean granted = adaIzinLokasi();
            if (pendingGeoCallback != null && pendingGeoOrigin != null) {
                pendingGeoCallback.invoke(pendingGeoOrigin, granted, false);
                pendingGeoCallback = null;
                pendingGeoOrigin = null;
            }
            if (granted) {
                ambilLokasiNative();
            } else {
                runOnUiThread(() -> {
                    if (webView != null) {
                        webView.evaluateJavascript(
                                "if(typeof lokasiDitolakNative==='function')lokasiDitolakNative();",
                                null
                        );
                    }
                });
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQ_FILE_CHOOSER) {
            if (filePathCallback == null) return;
            Uri[] hasil = null;
            if (resultCode == RESULT_OK && data != null) {
                if (data.getData() != null) {
                    hasil = new Uri[]{data.getData()};
                } else if (data.getClipData() != null && data.getClipData().getItemCount() > 0) {
                    ClipData clip = data.getClipData();
                    hasil = new Uri[clip.getItemCount()];
                    for (int i = 0; i < clip.getItemCount(); i++) {
                        hasil[i] = clip.getItemAt(i).getUri();
                    }
                }
            }
            filePathCallback.onReceiveValue(hasil);
            filePathCallback = null;
        } else {
            super.onActivityResult(requestCode, resultCode, data);
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event != null && event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (event.getAction() == KeyEvent.ACTION_UP) {
                onBackPressed();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onDestroy() {
        if (locationManager != null && singleLocationListener != null) {
            try { locationManager.removeUpdates(singleLocationListener); } catch (Exception ignored) { }
        }
        if (jsBridge != null) {
            jsBridge.hentikanTes();
        }
        if (webView != null) {
            webView.destroy();
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (webView == null) {
            super.onBackPressed();
            return;
        }
        webView.evaluateJavascript(
                "(function(){ try{ return tutupMenuDariRemot(); }catch(e){ return 'exit'; } })()",
                value -> runOnUiThread(() -> {
                    if (value != null && value.contains("exit")) {
                        if (webView.canGoBack()) {
                            webView.goBack();
                        } else {
                            finishAffinity();
                        }
                    }
                })
        );
    }
}
