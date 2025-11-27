# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.

# Keep service class
-keep class com.wifiauto.reconnect.WifiReconnectService { *; }
-keep class com.wifiauto.reconnect.MainActivity { *; }

# Keep notification classes
-keep class android.app.Notification { *; }
-keep class android.app.NotificationChannel { *; }
