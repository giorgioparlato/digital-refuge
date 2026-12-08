# digital refuge — R8 keep rules for release builds

# Keep readable line numbers and source file names for crash logs (e.g. Problems log & Logcat).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep JNI bridge for offline whisper.cpp transcription (app/cpp/refuge_whisper.c).
-keep class app.bedtime.voice.Whisper {
    native <methods>;
}

# Keep kotlinx.serialization generated serializers, companion factories, and enum names for
# persisted DataStore JSON and encrypted backups (AppSettings, Schedule, Note, JournalEntry, etc.).
-keepattributes *Annotation*,InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class app.bedtime.**$$serializer { *; }
-keepclassmembers class app.bedtime.** {
    *** Companion;
}
-keepclasseswithmembers class app.bedtime.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers enum app.bedtime.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
