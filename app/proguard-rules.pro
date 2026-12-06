# Shiro CLI Launcher R8 / ProGuard Hardening Rules

# Preserve ViewBinding classes
-keepclassmembers class * implements androidx.viewbinding.ViewBinding {
    public static *** bind(android.view.View);
    public static *** inflate(android.view.LayoutInflater);
}

# Preserve kotlinx.serialization serializers & DTOs
-keepattributes *Annotation*,InnerClasses
-dontnote kotlinx.serialization.SerializationKt
-keep,includedescriptorclasses class com.coderGtm.yantra.**$$serializer { *; }
-keepclassmembers class com.coderGtm.yantra.** {
    *** Companion;
}
-keepclasseswithmembers class com.coderGtm.yantra.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Preserve ColorPickerView & uCrop
-keep class com.skydoves.colorpickerview.** { *; }
-dontwarn com.skydoves.colorpickerview.**
-keep class com.yalantis.ucrop.** { *; }
-dontwarn com.yalantis.ucrop.**

# Preserve LuaJ VM classes invoked reflectively by JsePlatform
-keep class org.luaj.vm2.** { *; }
-dontwarn org.luaj.vm2.**
-dontwarn javax.swing.**
-dontwarn java.awt.**

# Preserve AccessibilityService entry point
-keep class com.coderGtm.yantra.service.ShiroAccessibilityService { *; }

# Markwon, Security Crypto, Lottie, Konfetti
-dontwarn io.noties.markwon.**
-dontwarn com.google.crypto.tink.**
-keep class com.airbnb.lottie.** { *; }
-dontwarn com.airbnb.lottie.**
-keep class nl.dionsegijn.konfetti.** { *; }
-dontwarn nl.dionsegijn.konfetti.**

# Strip verbose debug logging in release builds for binary size & security
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
}
