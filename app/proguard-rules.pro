# StreamFlow ProGuard / R8 rules
# Keep WebView JS bridge methods when added in Phase 4.

# Media3 loads the FFmpeg audio renderer reflectively via DefaultRenderersFactory.
-keep class androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer { *; }
-keep class androidx.media3.decoder.ffmpeg.FfmpegLibrary { *; }

# Optional transitive references from jsoup / CloudStream (Rhino ScriptEngine) on Android.
-dontwarn com.google.re2j.**
-dontwarn javax.script.**
