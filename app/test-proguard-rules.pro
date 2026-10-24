# Error Prone 2.36.0's IncompatibleModifiers annotation has CLASS retention and
# a deprecated member typed as this javac enum. Android does not ship javac;
# neither AndroidX Test nor Yomi reads this compiler-only annotation at runtime.
# https://github.com/google/error-prone/blob/v2.36.0/annotations/src/main/java/com/google/errorprone/annotations/IncompatibleModifiers.java
# Keep this exception in the instrumentation APK, not the application's rules.
-dontwarn javax.lang.model.element.Modifier

# The instrumentation APK is not distributed. Minifying it created a gap: the
# runner referenced androidx.tracing.Trace, but R8 removed the class from both
# the application and the test APK. Keep the test APK unshrunk; the app under
# test remains the signed, R8-shrunk release APK.
-dontshrink
-dontoptimize
-dontobfuscate

# Keep this if test-APK shrinking is ever re-enabled.
-keep class androidx.tracing.** { *; }
