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
