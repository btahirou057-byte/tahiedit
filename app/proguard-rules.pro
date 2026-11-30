# Vosk (offline speech recognition) uses JNA to call native code.
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class org.vosk.** { *; }
-dontwarn java.awt.**
-dontwarn com.sun.jna.**

# Project files are stored as JSON via kotlinx.serialization.
-keepattributes *Annotation*, InnerClasses, Signature
-keep,includedescriptorclasses class com.tahiedit.app.model.**$$serializer { *; }
-keepclassmembers class com.tahiedit.app.model.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}

# Media3 effects/codecs are loaded reflectively in places.
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**
