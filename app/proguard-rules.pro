# ---------------------------------------------------------------------------
# BT Launcher — R8 rules (used together with proguard-android-optimize.txt)
# ---------------------------------------------------------------------------

# ---- Kotlin / JVM ----
-dontwarn org.jetbrains.annotations.**
-keepattributes *Annotation*, InnerClasses, Signature, ExceptionInInitializerError, MethodParameters

# ---- Coroutines ----
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
-dontwarn kotlinx.coroutines.**

# ---- Room ----
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# ---- Compose ----
-dontwarn androidx.compose.**
-keep class androidx.compose.runtime.** { *; }

# ---- DataStore ----
-keep class androidx.datastore.** { *; }

# ---- AppWidget host views are instantiated reflectively by the framework ----
-keep class android.appwidget.AppWidgetHostView { *; }

# ---- Notification listener + accessibility services are referenced from the manifest ----
-keep class com.btsoftware.launcher.services.BTNotificationService { *; }
-keep class com.btsoftware.launcher.services.BTLauncherAccessibilityService { *; }
-keep class com.btsoftware.launcher.overlay.SidebarOverlayService { *; }

# ---- Profileinstaller baseline profile payload ----
-keep class androidx.profileinstaller.ProfileInstallReceiver { *; }

# ---- Biometric ----
-keep class androidx.biometric.** { *; }

# ---- Keep line numbers for readable crash reports ----
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
