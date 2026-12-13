# The FFmpeg audio renderer is created by name (reflection) in com.ipvio.stream.SoftAudio, and its JNI side looks classes up by name.
-keep class androidx.media3.decoder.ffmpeg.** { *; }
-keep class androidx.media3.decoder.** { *; }
-dontwarn org.jellyfin.media3.**
