# FFmpeg decoder (loaded by reflection from DefaultRenderersFactory + JNI)
-keep class androidx.media3.decoder.ffmpeg.** { *; }
-keep class androidx.media3.decoder.** { native <methods>; }
-dontwarn org.jellyfin.**
# Keep queue item tags readable for debugging
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
