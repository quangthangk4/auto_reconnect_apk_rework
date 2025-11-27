package com.wifiauto.reconnect;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

public class BootReceiver extends BroadcastReceiver {

    private static final String TAG = "BootReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            Log.d(TAG, "Boot completed, checking if service should start");

            // Kiểm tra xem service có đang được bật trước khi reboot không
            SharedPreferences prefs = context.getSharedPreferences(
                    "WifiAutoReconnect",
                    Context.MODE_PRIVATE
            );

            boolean wasRunning = prefs.getBoolean("service_running", false);

            if (wasRunning) {
                Log.d(TAG, "Service was running before reboot, restarting...");

                Intent serviceIntent = new Intent(context, WifiReconnectService.class);

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(serviceIntent);
                } else {
                    context.startService(serviceIntent);
                }
            }
        }
    }
}