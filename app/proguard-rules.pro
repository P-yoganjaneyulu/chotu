# Add project specific ProGuard rules here.

# Shizuku rules - required for Shizuku functionality
-keep class rikka.shizuku.** { *; }

# TensorFlow Lite rules
-keep class org.tensorflow.** { *; }
-dontwarn org.tensorflow.**
-keepclassmembers class org.tensorflow.** { *; }

# TFLite model classes
-keep class com.chotu.hotword.** { *; }
-dontwarn com.chotu.hotword.**

# Keep native methods
-keepclasseswithmembernames class * {
    native <methods>;
}
