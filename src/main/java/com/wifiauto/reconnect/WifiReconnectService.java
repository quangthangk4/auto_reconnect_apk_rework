package com.wifiauto.reconnect;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class WifiReconnectService extends Service {

    private static final String TAG = "WifiReconnectService";
    private static final String CHANNEL_ID = "WifiReconnectChannel";
    private static final int NOTIFICATION_ID = 1;
    private static final String ACTION_RECONNECT = "com.wifiauto.reconnect.ACTION_RECONNECT";

    // 14 phút 30 giây
    private static final long RECONNECT_INTERVAL = (13 * 60) * 1000;

    // Test nhanh: 30 giây
    // private static final long RECONNECT_INTERVAL = 30 * 1000;

    // Cấu hình Awing
    private static final String USERNAME = "awing15-15";
    private static final String PASSWORD = "Awing15-15@2023";
    private static final String AUTH_URL = "http://authen.awingconnect.vn/login";
    private static final String SUCCESS_URL = "http://v1.awingconnect.vn/Success";
    private static final String GATEWAY_IP = "192.168.200.1";

    private AlarmManager alarmManager;
    private PendingIntent reconnectPendingIntent;
    private ExecutorService executorService;
    private SharedPreferences prefs;
    private NotificationManager notificationManager;
    private PowerManager.WakeLock wakeLock;

    @Override
    public void onCreate() {
        super.onCreate();
        Log.d(TAG, "Service onCreate()");

        prefs = getSharedPreferences("WifiAutoReconnect", MODE_PRIVATE);
        executorService = Executors.newSingleThreadExecutor();
        notificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        alarmManager = (AlarmManager) getSystemService(Context.ALARM_SERVICE);

        // Khởi tạo WakeLock
        PowerManager powerManager = (PowerManager) getSystemService(POWER_SERVICE);
        wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "WifiReconnect::WakeLock"
        );

        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.d(TAG, "Service onStartCommand()");

        // Start foreground
        startForeground(NOTIFICATION_ID, createNotification("Đang khởi động..."));

        String action = intent != null ? intent.getAction() : null;

        if (ACTION_RECONNECT.equals(action)) {
            // ✅ Được gọi bởi AlarmManager
            Log.d(TAG, "⏰ Triggered by AlarmManager");
            performReconnect();
            scheduleNextReconnect();
        } else {
            // ✅ Lần đầu khởi động - kết nối ngay
            Log.d(TAG, "🚀 Initial start");
            performReconnect();
            scheduleNextReconnect();
        }

        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        Log.d(TAG, "Service onDestroy()");

        // Cancel alarm
        if (alarmManager != null && reconnectPendingIntent != null) {
            alarmManager.cancel(reconnectPendingIntent);
            Log.d(TAG, "Alarm cancelled");
        }

        executorService.shutdown();

        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
            Log.d(TAG, "WakeLock released");
        }

        updateStatus("Đã dừng", "");
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        Log.d(TAG, "⚠️ App task removed, scheduling service restart");

        Intent restartServiceIntent = new Intent(getApplicationContext(), this.getClass());
        restartServiceIntent.setPackage(getPackageName());

        PendingIntent restartPendingIntent = PendingIntent.getService(
                getApplicationContext(),
                1,
                restartServiceIntent,
                PendingIntent.FLAG_ONE_SHOT | PendingIntent.FLAG_IMMUTABLE
        );

        AlarmManager alarmManager = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
        alarmManager.set(
                AlarmManager.ELAPSED_REALTIME,
                SystemClock.elapsedRealtime() + 1000,
                restartPendingIntent
        );

        super.onTaskRemoved(rootIntent);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "WiFi Auto Reconnect",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Tự động kết nối lại WiFi Awing");
            notificationManager.createNotificationChannel(channel);
        }
    }

    private Notification createNotification(String message) {
        Intent notificationIntent = new Intent(this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                this,
                0,
                notificationIntent,
                PendingIntent.FLAG_IMMUTABLE
        );

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("WiFi Auto Reconnect")
                .setContentText(message)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build();
    }

    private void updateNotification(String message) {
        notificationManager.notify(NOTIFICATION_ID, createNotification(message));
    }

    private void scheduleNextReconnect() {
        // Tạo PendingIntent
        Intent intent = new Intent(this, WifiReconnectService.class);
        intent.setAction(ACTION_RECONNECT);

        reconnectPendingIntent = PendingIntent.getService(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        // Schedule với AlarmManager - bypass Doze Mode
        long triggerTime = SystemClock.elapsedRealtime() + RECONNECT_INTERVAL;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            // ✅ Android 6.0+ - Chạy chính xác ngay cả trong Doze Mode
            alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerTime,
                    reconnectPendingIntent
            );
        } else {
            // Android 5.x
            alarmManager.setExact(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerTime,
                    reconnectPendingIntent
            );
        }

        String nextTime = new SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                .format(new Date(System.currentTimeMillis() + RECONNECT_INTERVAL));

        Log.d(TAG, "⏰ Next reconnect scheduled at " + nextTime);
    }

    private void performReconnect() {
        Log.d(TAG, "🔄 performReconnect() started");

        executorService.execute(new Runnable() {
            @Override
            public void run() {
                // ✅ Acquire WakeLock để giữ CPU wake
                if (wakeLock != null && !wakeLock.isHeld()) {
                    wakeLock.acquire(5 * 60 * 1000L); // 5 phút
                    Log.d(TAG, "🔋 WakeLock acquired");
                }

                try {
                    long totalStartTime = System.currentTimeMillis();

                    // ✅ Wake up network trước
                    long wakeStartTime = System.currentTimeMillis();
                    wakeUpNetwork();
                    long wakeTime = System.currentTimeMillis() - wakeStartTime;
                    Log.d(TAG, "⏰ Network wake time: " + wakeTime + "ms");

                    // Update status
                    updateStatus("Đang kết nối...", getCurrentTimestamp());
                    updateNotification("Đang kết nối lại...");

                    // Logout session cũ
                    long logoutStartTime = System.currentTimeMillis();
                    Log.d(TAG, "🚪 Attempting logout...");
                    logoutSession();
                    long logoutTime = System.currentTimeMillis() - logoutStartTime;
                    Log.d(TAG, "🚪 Logout time: " + logoutTime + "ms");

                    // Login lại
                    long loginStartTime = System.currentTimeMillis();
                    Log.d(TAG, "🔑 Attempting login...");
                    boolean success = loginSession();
                    long loginTime = System.currentTimeMillis() - loginStartTime;
                    Log.d(TAG, "🔑 Login time: " + loginTime + "ms");

                    // Cập nhật UI
                    String timestamp = getCurrentTimestamp();
                    long totalTime = System.currentTimeMillis() - totalStartTime;

                    if (success) {
                        Log.d(TAG, "✅ Kết nối thành công!");
                        Log.d(TAG, "📊 Total time: " + totalTime + "ms (wake: " + wakeTime + "ms, logout: " + logoutTime + "ms, login: " + loginTime + "ms)");
                        updateStatus("Đang hoạt động", timestamp);
                        updateNotification("Kết nối thành công lúc " + timestamp);
                    } else {
                        Log.e(TAG, "❌ Lỗi kết nối!");
                        Log.d(TAG, "📊 Total time: " + totalTime + "ms");
                        updateStatus("Lỗi kết nối", timestamp);
                        updateNotification("Lỗi kết nối lúc " + timestamp);
                    }

                } catch (Exception e) {
                    Log.e(TAG, "❌ Error in performReconnect: ", e);
                    updateStatus("Lỗi: " + e.getMessage(), "");
                    updateNotification("Lỗi: " + e.getMessage());
                } finally {
                    // Release WakeLock
                    if (wakeLock != null && wakeLock.isHeld()) {
                        wakeLock.release();
                        Log.d(TAG, "🔋 WakeLock released");
                    }
                }
            }
        });
    }

    /**
     * Wake up network connection trước khi reconnect
     * Giúp giảm latency khi app sleep lâu
     */
    private void wakeUpNetwork() {
        try {
            Log.d(TAG, "🌐 Waking up network...");

            URL url = new URL("http://" + GATEWAY_IP);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("HEAD"); // Chỉ lấy header, không lấy body
            conn.setConnectTimeout(1000);
            conn.setReadTimeout(1000);
            conn.connect();

            int responseCode = conn.getResponseCode();
            conn.disconnect();

            Log.d(TAG, "🌐 Network wake response: " + responseCode);

            // Chờ network "nóng" lên
            Thread.sleep(100);

        } catch (Exception e) {
            Log.w(TAG, "🌐 Network wake failed (normal): " + e.getMessage());
        }
    }

    private void logoutSession() {
        try {
            String logoutUrl = "http://" + GATEWAY_IP + "/goform/logout";
            Log.d(TAG, "Logout URL: " + logoutUrl);

            URL url = new URL(logoutUrl);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(2000); // ✅ Giảm từ 5s → 2s
            conn.setReadTimeout(2000);    // ✅ Giảm từ 5s → 2s
            conn.connect();

            int responseCode = conn.getResponseCode();
            Log.d(TAG, "Logout response: " + responseCode);
            conn.disconnect();

        } catch (IOException e) {
            Log.e(TAG, "Logout error: ", e);
        }
    }

    private boolean loginSession() {
        try {
            // Tạo POST data
            String postData = "username=" + USERNAME +
                    "&password=" + PASSWORD +
                    "&dst=" + SUCCESS_URL +
                    "&popup=false";

            Log.d(TAG, "Login URL: " + AUTH_URL);

            URL url = new URL(AUTH_URL);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setConnectTimeout(3000); // ✅ Giảm từ 10s → 3s
            conn.setReadTimeout(3000);    // ✅ Giảm từ 10s → 3s
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36");

            // Gửi POST data
            conn.getOutputStream().write(postData.getBytes());

            int responseCode = conn.getResponseCode();
            Log.d(TAG, "Login response: " + responseCode);
            conn.disconnect();

            // ✅ Giảm sleep từ 500ms → 100ms
            Thread.sleep(100);

            boolean internetOk = checkInternet();
            Log.d(TAG, "Internet check: " + internetOk);

            return internetOk;

        } catch (Exception e) {
            Log.e(TAG, "Login error: ", e);
            return false;
        }
    }

    private boolean checkInternet() {
        try {
            Log.d(TAG, "Checking internet...");

            // ✅ Dùng endpoint nhẹ hơn
            URL url = new URL("http://clients3.google.com/generate_204");
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(2000); // ✅ Giảm từ 5s → 2s
            conn.setReadTimeout(2000);    // ✅ Giảm từ 5s → 2s
            conn.setInstanceFollowRedirects(false);
            conn.connect();

            int responseCode = conn.getResponseCode();
            Log.d(TAG, "Internet check response: " + responseCode);
            conn.disconnect();

            // 204 = No Content (có internet)
            return responseCode == 204 || responseCode == 200;

        } catch (IOException e) {
            Log.e(TAG, "Internet check error: ", e);
            return false;
        }
    }

    private String getCurrentTimestamp() {
        return new SimpleDateFormat("HH:mm:ss dd/MM", Locale.getDefault())
                .format(new Date());
    }

    private void updateStatus(String status, String timestamp) {
        Log.d(TAG, "📝 Status: " + status + " at " + timestamp);

        prefs.edit()
                .putString("current_status", status)
                .putString("last_connected", timestamp)
                .apply();

        // Broadcast để MainActivity cập nhật UI
        Intent intent = new Intent("com.wifiauto.reconnect.STATUS_UPDATE");
        intent.putExtra("status", status);
        intent.putExtra("timestamp", timestamp);
        sendBroadcast(intent);
    }
}