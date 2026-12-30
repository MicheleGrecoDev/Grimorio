# Grimorio ProGuard / R8 Rules (Release v1.0.0+)

# Keep Kotlinx Serialization generated serializers (Navigation routes, GitHub Releases DTOs, Local ZIP Backup DTOs)
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}

-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}

-if @kotlinx.serialization.Serializable class **
-keep,allowobfuscation class <1>

-if @kotlinx.serialization.Serializable class **
-keepclassmembers,allowshrinking,allowoptimization class <1>$$serializer {
    *** INSTANCE;
}

# Apache Commons Compress & Native libarchive JNI bindings
-dontwarn org.tukaani.xz.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.dec.**
-dontwarn org.apache.commons.codec.**
-dontwarn org.slf4j.**
-keep class me.zhanghai.android.libarchive.** { *; }
