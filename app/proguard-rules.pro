# FocusGuard Release ProGuard / R8 Rules
# Preserves Android system entry points, Room database generated implementations,
# and clean stack traces without exposing secrets.

-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Android Manifest components
-keep public class com.example.FocusGuardApplication { *; }
-keep public class com.example.MainActivity { *; }
-keep public class com.example.ui.restriction.RestrictionActivity { *; }
-keep public class com.example.service.FocusGuardAccessibilityService { *; }
-keep public class com.example.receiver.BootAndMidnightReceiver { *; }
-keep public class com.example.receiver.PackageInstallReceiver { *; }

# Room Database & Entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-dontwarn androidx.room.paging.**

# Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
