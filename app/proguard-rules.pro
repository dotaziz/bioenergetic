# Filament's native code looks its Java classes up by name.
-keep class com.google.android.filament.** { *; }

# The Play download library brings in WorkManager, whose database is created by reflection through its empty constructor.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class * extends androidx.work.ListenableWorker { <init>(android.content.Context, androidx.work.WorkerParameters); }
