# Add project specific ProGuard rules here.
# Keep source line numbers for readable crash reports without exposing local paths.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve JNI native methods and bridge classes for Oboe, AAudio, FFmpeg, and bundled decoders
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
-keep class com.example.audio.engine.** { *; }
-keep class com.example.audio.decoder.** { *; }

# Preserve Room database entities and generated implementations
-keep class * extends androidx.room.RoomDatabase
-keep class com.example.core.database.** { *; }

# Preserve libVLC JNI callbacks and native classes
-keep class org.videolan.libvlc.** { *; }
-dontwarn org.videolan.libvlc.**

# Preserve Oboe prefab/native symbols
-keep class com.google.oboe.** { *; }
-dontwarn com.google.oboe.**

# Preserve Kotlin coroutines & Compose metadata where needed
-keepclassmembers class * {
    @androidx.annotation.Keep <methods>;
}
