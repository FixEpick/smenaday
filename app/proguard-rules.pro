# SmenaDay ProGuard/R8 rules

# --- Kotlin / serialization ---
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keep class kotlin.Metadata { *; }
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}

# --- Room ---
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-keep @androidx.room.Dao class *
-keepclassmembers class * {
    @androidx.room.* <methods>;
}

# --- WorkManager ---
-keep class * extends androidx.work.ListenableWorker { *; }

# --- Glance widgets ---
-keep class * extends androidx.glance.appwidget.GlanceAppWidget { *; }
-keep class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver { *; }

# --- ZXing QR ---
-keep class com.google.zxing.** { *; }

# --- NanoHTTPD (Wi-Fi sync) ---
-keep class fi.iki.elonen.** { *; }

# --- Updater & FileProvider ---
-keep class androidx.core.content.FileProvider { *; }
-keep class com.smenaday.app.core.updater.** { *; }
-keep class com.smenaday.app.core.sync.** { *; }

# --- App DTOs (kotlinx.serialization) ---
-keep class com.smenaday.app.core.export.ProfileTransferDto { *; }
-keep class com.smenaday.app.core.export.ProfileTransferDto$* { *; }

# --- Compose (consumer rules usually suffice; keep preview/runtime entry points) ---
-keep class androidx.compose.runtime.** { *; }

# Don't warn about optional dependencies
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
