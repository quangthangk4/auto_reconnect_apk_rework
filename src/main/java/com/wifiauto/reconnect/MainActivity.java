package com.wifiauto.reconnect;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";

    private Button btnConnect;
    private Button btnDisconnect;
    private TextView tvStatus;
    private TextView tvLastConnected;
    private SharedPreferences prefs;

    private BroadcastReceiver statusReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            Log.d(TAG, "Status update received");
            updateUI();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        Log.d(TAG, "MainActivity onCreate()");

        prefs = getSharedPreferences("WifiAutoReconnect", MODE_PRIVATE);

        // Initialize views
        btnConnect = findViewById(R.id.btnConnect);
        btnDisconnect = findViewById(R.id.btnDisconnect);
        tvStatus = findViewById(R.id.tvStatus);
        tvLastConnected = findViewById(R.id.tvLastConnected);

        // Request battery optimization whitelist
        requestBatteryOptimization();

        // Update UI based on service state
        updateUI();

        // Connect button click
        btnConnect.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Log.d(TAG, "Connect button clicked");
                startReconnectService();
            }
        });

        // Disconnect button click
        btnDisconnect.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Log.d(TAG, "Disconnect button clicked");
                stopReconnectService();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        Log.d(TAG, "MainActivity onResume()");

        // Register broadcast receiver
        IntentFilter filter = new IntentFilter("com.wifiauto.reconnect.STATUS_UPDATE");
        // ✅ Fix: Thêm flag RECEIVER_NOT_EXPORTED
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) { // Android 13+
            registerReceiver(statusReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(statusReceiver, filter);
        }

        updateUI();
    }

    @Override
    protected void onPause() {
        super.onPause();
        Log.d(TAG, "MainActivity onPause()");

        // Unregister broadcast receiver
        try {
            unregisterReceiver(statusReceiver);
        } catch (Exception e) {
            Log.e(TAG, "Error unregistering receiver: ", e);
        }
    }

    private void requestBatteryOptimization() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            String packageName = getPackageName();
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);

            if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                Log.d(TAG, "Requesting battery optimization whitelist");

                new AlertDialog.Builder(this)
                        .setTitle("Yêu cầu quyền")
                        .setMessage("Để app chạy ngầm hiệu quả, vui lòng cho phép app bỏ qua tối ưu hóa pin.")
                        .setPositiveButton("Đồng ý", (dialog, which) -> {
                            Intent intent = new Intent();
                            intent.setAction(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                            intent.setData(Uri.parse("package:" + packageName));
                            startActivity(intent);
                        })
                        .setNegativeButton("Bỏ qua", null)
                        .show();
            }
        }
    }

    private void startReconnectService() {
        Log.d(TAG, "Starting reconnect service");

        Intent serviceIntent = new Intent(this, WifiReconnectService.class);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent);
        } else {
            startService(serviceIntent);
        }

        prefs.edit().putBoolean("service_running", true).apply();

        Toast.makeText(this, "Đã bật tự động kết nối", Toast.LENGTH_SHORT).show();

        updateUI();
    }

    private void stopReconnectService() {
        Log.d(TAG, "Stopping reconnect service");

        Intent serviceIntent = new Intent(this, WifiReconnectService.class);
        stopService(serviceIntent);

        prefs.edit().putBoolean("service_running", false).apply();

        Toast.makeText(this, "Đã tắt tự động kết nối", Toast.LENGTH_SHORT).show();

        updateUI();
    }

    private void updateUI() {
        boolean isRunning = prefs.getBoolean("service_running", false);
        String lastConnected = prefs.getString("last_connected", "Chưa có");
        String currentStatus = prefs.getString("current_status", "Chưa kết nối");

        Log.d(TAG, "Updating UI - Running: " + isRunning + ", Status: " + currentStatus);

        if (isRunning) {
            btnConnect.setEnabled(false);
            btnConnect.setAlpha(0.5f);
            btnDisconnect.setEnabled(true);
            btnDisconnect.setAlpha(1.0f);

            tvStatus.setText("Trạng thái: " + currentStatus);

            // Set color based on status
            if (currentStatus.contains("Đang hoạt động")) {
                tvStatus.setTextColor(ContextCompat.getColor(this, android.R.color.holo_green_dark));
            } else if (currentStatus.contains("Lỗi") || currentStatus.contains("Không có WiFi")) {
                tvStatus.setTextColor(ContextCompat.getColor(this, android.R.color.holo_red_dark));
            } else if (currentStatus.contains("Đang kết nối")) {
                tvStatus.setTextColor(ContextCompat.getColor(this, android.R.color.holo_orange_dark));
            } else {
                tvStatus.setTextColor(ContextCompat.getColor(this, android.R.color.holo_blue_dark));
            }
        } else {
            btnConnect.setEnabled(true);
            btnConnect.setAlpha(1.0f);
            btnDisconnect.setEnabled(false);
            btnDisconnect.setAlpha(0.5f);
            tvStatus.setText("Trạng thái: Đã dừng");
            tvStatus.setTextColor(ContextCompat.getColor(this, android.R.color.darker_gray));
        }

        tvLastConnected.setText("Lần kết nối cuối: " + lastConnected);
    }
}