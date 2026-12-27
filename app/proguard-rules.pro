# ProGuard rules for ShantiMobile
# Keep JNI-referenced classes so R8/ProGuard doesn't strip bridge code

-keep class com.shanti.mobile.jni.JniBridge { *; }
-keep class com.shanti.mobile.ShantiInputMethodService { *; }
-keep class com.shanti.mobile.ShantiSettingsActivity { *; }

# Keep native method names
-keepclasseswithmembers class * {
    native <methods>;
}

# Keep IME service
-keep class * extends android.inputmethodservice.InputMethodService { *; }

# Keep attributes needed by JNA and UniFFI reflection
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# JNA core runtime and native dispatch
-keep class com.sun.jna.** { *; }
-keepclassmembers class com.sun.jna.** {
    native <methods>;
    public *;
}
-dontwarn com.sun.jna.**
-dontwarn java.awt.**

# Generated UniFFI Kotlin bindings and JNA FFI structs
-keep class com.shanti.mobile.uniffi.** { *; }
-keepclassmembers class com.shanti.mobile.uniffi.** { *; }
