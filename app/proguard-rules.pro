# Room entities & DAOs
-keepattributes *Annotation*
-keep class com.katu.chronoalarm.data.** { *; }
-keep class com.katu.chronoalarm.sync.CloudSyncJobService { *; }

# Keep Android components referenced from Manifest
-keep class com.katu.chronoalarm.ChronoAlarmApp { *; }
-keep class com.katu.chronoalarm.alarm.** { *; }
