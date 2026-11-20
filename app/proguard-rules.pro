# Mutqin — native Android
#
# Domain logic lives in :core, a plain JVM module. R8 must not strip it: the
# Hifz plan and alignment code is reached through kotlinx.serialization and
# reflection-free enums, but these rules keep the persisted plan contract safe
# if a @Serializable shape ever changes.

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.mutqin.core.hifz.** {
    *** Companion;
}
-keepclasseswithmembers class com.mutqin.core.hifz.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Enum wire contract: HifzBlockId is persisted by lowercase name.
-keepclassmembers enum com.mutqin.core.hifz.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Speech recognizer callback plumbing.
-keep class * implements android.speech.RecognitionListener { *; }