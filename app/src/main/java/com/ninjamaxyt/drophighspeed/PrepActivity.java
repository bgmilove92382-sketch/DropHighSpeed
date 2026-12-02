package com.ninjamaxyt.drophighspeed;

import android.Manifest;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import java.util.ArrayList;
import java.util.List;

public class PrepActivity extends AppCompatActivity {

    private LinearLayout cardHotspotOff;
    private TextView tvHotspotStatus, tvWifiStatus, tvLocPermStatus, tvGpsStatus;
    private Button btnTurnOffHotspot, btnOpenWifi, btnSetupLoc, btnOpenGps, btnNext;
    private String mode = "SEND";
    private boolean hotspotWasShown = false;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable liveChecker = new Runnable() {
        @Override
        public void run() {
            refreshChecks();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_prep);

        if (getIntent() != null && getIntent().getStringExtra("MODE") != null) {
            mode = getIntent().getStringExtra("MODE");
        }

        cardHotspotOff = findViewById(R.id.cardHotspotOff);
        tvHotspotStatus = findViewById(R.id.tvHotspotStatus);
        tvWifiStatus = findViewById(R.id.tvWifiStatus);
        tvLocPermStatus = findViewById(R.id.tvLocPermStatus);
        tvGpsStatus = findViewById(R.id.tvGpsStatus);

        btnTurnOffHotspot = findViewById(R.id.btnTurnOffHotspot);
        btnOpenWifi = findViewById(R.id.btnOpenWifi);
        btnSetupLoc = findViewById(R.id.btnSetupLoc);
        btnOpenGps = findViewById(R.id.btnOpenGps);
        btnNext = findViewById(R.id.btnNext);

        btnTurnOffHotspot.setOnClickListener(v -> openHotspotSettings());

        // Use Android's In-App Floating Wi-Fi Panel (Xender-style quick bottom sheet)
        btnOpenWifi.setOnClickListener(v -> {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startActivity(new Intent(Settings.Panel.ACTION_WIFI));
                } else {
                    startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
                }
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
            }
        });

        btnSetupLoc.setOnClickListener(v -> {
            List<String> perms = new ArrayList<>();
            perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
            if (Build.VERSION.SDK_INT >= 33) {
                perms.add("android.permission.NEARBY_WIFI_DEVICES");
            }
            ActivityCompat.requestPermissions(this, perms.toArray(new String[0]), 201);
        });

        btnOpenGps.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)));

        btnNext.setOnClickListener(v -> {
            if (NetworkHelper.isPersonalHotspotOn(this)) {
                Toast.makeText(this, "Please turn off Personal Hotspot first!", Toast.LENGTH_SHORT).show();
                openHotspotSettings();
                return;
            }
            if (!NetworkHelper.isWifiEnabled(this)) {
                Toast.makeText(this, "Please turn on Wi-Fi first!", Toast.LENGTH_SHORT).show();
                btnOpenWifi.performClick();
                return;
            }
            if ("RECEIVE".equals(mode)) {
                startActivity(new Intent(this, ReceiveActivity.class));
            } else {
                startActivity(new Intent(this, SendActivity.class));
            }
            finish();
        });
    }

    private void openHotspotSettings() {
        try {
            Intent intent = new Intent(Intent.ACTION_MAIN, null);
            intent.addCategory(Intent.CATEGORY_LAUNCHER);
            intent.setComponent(new ComponentName("com.android.settings", "com.android.settings.TetherSettings"));
            startActivity(intent);
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS));
        }
    }

    private void refreshChecks() {
        boolean hotspotOn = NetworkHelper.isPersonalHotspotOn(this);
        if (hotspotOn) {
            hotspotWasShown = true;
            cardHotspotOff.setVisibility(View.VISIBLE);
            tvHotspotStatus.setText("⚠️ Personal Hotspot is ON — Turn it off");
            btnTurnOffHotspot.setText("TURN OFF");
            btnTurnOffHotspot.setBackgroundResource(R.drawable.bg_btn_blue);
        } else if (hotspotWasShown) {
            cardHotspotOff.setVisibility(View.VISIBLE);
            tvHotspotStatus.setText("✅ Hotspot Turned Off");
            btnTurnOffHotspot.setText("✓ DONE");
            btnTurnOffHotspot.setBackgroundResource(R.drawable.bg_btn_cyan);
        }

        boolean wifiOn = NetworkHelper.isWifiEnabled(this);
        if (wifiOn && !hotspotOn) {
            tvWifiStatus.setText("✅ " + NetworkHelper.getWifiBandInfo(this).replace("⚡ ", "").replace("📶 ", "").replace("✅ ", ""));
            btnOpenWifi.setText("✓ READY");
        } else {
            tvWifiStatus.setText("⚠️ Tap OPEN to turn on Wi-Fi");
            btnOpenWifi.setText("OPEN");
        }

        boolean locGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        boolean nearbyGranted = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(this, "android.permission.NEARBY_WIFI_DEVICES") == PackageManager.PERMISSION_GRANTED;
        if (locGranted && nearbyGranted) {
            tvLocPermStatus.setText("✅ Permissions Granted");
            btnSetupLoc.setText("✓ DONE");
        } else {
            tvLocPermStatus.setText("⚠️ Tap SETUP to allow Nearby & Location");
            btnSetupLoc.setText("SETUP");
        }

        LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        boolean gpsOn = lm != null && lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
        if (gpsOn) {
            tvGpsStatus.setText("✅ GPS Enabled");
            btnOpenGps.setText("✓ DONE");
        } else {
            tvGpsStatus.setText("⚠️ Tap OPEN to turn on GPS");
            btnOpenGps.setText("OPEN");
        }

        boolean allReady = !hotspotOn && wifiOn && locGranted && nearbyGranted && gpsOn;
        btnNext.setAlpha(allReady ? 1.0f : 0.45f);
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(liveChecker);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(liveChecker);
    }
}
