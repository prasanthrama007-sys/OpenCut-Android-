# OpenCut release shrinking rules

# Vosk speech recognition uses JNA, which binds native code by reflection.
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class org.vosk.** { *; }
-dontwarn java.awt.**
-dontwarn com.sun.jna.**

# Media3 effects and our GL / audio effect classes are created and called by the framework.
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**
-keep class com.opencut.editor.media.** { *; }

# ML Kit
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**

-dontwarn org.json.**
-dontwarn javax.annotation.**
-dontwarn org.checkerframework.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn com.google.j2objc.annotations.**
