# Klok R8 / ProGuard rules

# Preserve annotations, generic signatures, and Kotlin metadata for reflection/Room/Coroutines
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keepattributes SourceFile,LineNumberTable

# Keep Room database, generated _Impl classes, DAOs, entities, and relation models
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class com.sevenstudio.klok.data.CadenceDatabase* { *; }
-keep class com.sevenstudio.klok.data.*Dao* { *; }
-keep class com.sevenstudio.klok.data.*Entity { *; }
-keep class com.sevenstudio.klok.data.GroupWithAlarmsRelation { *; }

# Keep domain models, enums, payloads, settings, and update DTOs
-keep class com.sevenstudio.klok.model.** { *; }
-keepclassmembers enum com.sevenstudio.klok.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Keep BuildConfig fields referenced across app and update manager
-keep class com.sevenstudio.klok.BuildConfig { *; }

# Keep AndroidManifest entry points, WorkManager workers, Glance widget, and Quick Settings Tile
-keep public class com.sevenstudio.klok.CadenceApplication { *; }
-keep public class com.sevenstudio.klok.MainActivity { *; }
-keep public class com.sevenstudio.klok.AlarmRingingActivity { *; }
-keep public class com.sevenstudio.klok.engine.AlarmTriggerReceiver { *; }
-keep public class com.sevenstudio.klok.engine.UpcomingAlarmReceiver { *; }
-keep public class com.sevenstudio.klok.engine.SunriseAlarmReceiver { *; }
-keep public class com.sevenstudio.klok.engine.WakeUpCheckReceiver { *; }
-keep public class com.sevenstudio.klok.engine.BootCompletedReceiver { *; }
-keep public class com.sevenstudio.klok.engine.AlarmRingingService { *; }
-keep public class com.sevenstudio.klok.system.** { *; }
-keep public class * extends androidx.work.CoroutineWorker { *; }
-keep class * extends androidx.work.ListenableWorker { public <init>(android.content.Context, androidx.work.WorkerParameters); }
-keep class * extends androidx.work.InputMerger { <init>(); }
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }
-keep public class androidx.core.content.FileProvider { *; }
