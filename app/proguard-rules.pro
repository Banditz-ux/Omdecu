# Pertahankan kelas sistem lisensi & komunikasi JSON
-keep class com.example.timestampgallery.LicenseManager { *; }
-keep class com.example.timestampgallery.OverlayConfig { *; }

# Pertahankan komponen CameraX & Google Maps
-keep class androidx.camera.** { *; }
-keep class com.google.android.gms.maps.** { *; }

# Pertahankan AndroidX Security Crypto
-keep class androidx.security.crypto.** { *; }
-dontwarn com.google.crypto.tink.**
