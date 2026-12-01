package com.ninjamaxyt.drophighspeed;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

public class PrepActivity extends AppCompatActivity {

    private TextView tvWifiStatus, tvLocPermStatus, tvGpsStatus;
    private String mode = "SEND";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_prep);

        if (getIntent() != null && getIntent().getStringExtra("MODE") != null) {
            mode = getIntent().getStringExtra("MODE");
        }

        tvWifiStatus = findViewById(R.id.tvWifiStatus);
        tvLocPermStatus = findViewById(R.id.tvLocPermStatus);
        tvGpsStatus = findViewById(R.id.tvGpsStatus);

        Button btnOpenWifi = findViewById(R.id.btnOpenWifi);
        Button btnSetupLoc = findViewById(R.id.btnSetupLoc);
        Button btnOpenGps = findViewById(R.id.btnOpenGps);
        Button btnNext = findViewById(R.id.btnNext);

        btnOpenWifi.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS)));
        btnSetupLoc.setOnClickListener(v -> ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 201));
        btnOpenGps.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)));

        btnNext.setOnClickListener(v -> {
            if ("RECEIVE".equals(mode)) {
                startActivity(new Intent(this, ReceiveActivity.class));
            } else {
                startActivity(new Intent(this, SendActivity.class));
            }
            finish();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        tvWifiStatus.setText(NetworkHelper.getWifiBandInfo(this));

        boolean locGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        tvLocPermStatus.setText(locGranted ? "✅ Ready" : "⚠️ Tap SETUP to allow");

        LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        boolean gpsOn = lm != null && lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
        tvGpsStatus.setText(gpsOn ? "✅ GPS Enabled" : "⚠️ Tap OPEN to turn on GPS");
    }
}
