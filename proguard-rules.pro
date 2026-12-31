# Keep names used for JSON persistence, test entry points and native dispatch.
-keep class app.wavecast.** { *; }
-keep class org.vosk.** { *; }
-keep class com.sun.jna.** { *; }
-keep class * extends com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

# JNA includes desktop-only AWT helpers which Android never uses.
-dontwarn java.awt.Component
-dontwarn java.awt.GraphicsEnvironment
-dontwarn java.awt.HeadlessException
-dontwarn java.awt.Window

# AndroidJUnitRunner uses Kotlin APIs across the instrumentation APK boundary.
-keep class kotlin.** { *; }
-keep class kotlinx.coroutines.** { *; }
-keep class androidx.tracing.** { *; }
-keep class androidx.annotation.** { *; }
-keep class com.google.gson.** { *; }
