# Error Prone 2.36.0's IncompatibleModifiers annotation has CLASS retention and
# a deprecated member typed as this javac enum. Android does not ship javac;
# neither AndroidX Test nor Yomi reads this compiler-only annotation at runtime.
# https://github.com/google/error-prone/blob/v2.36.0/annotations/src/main/java/com/google/errorprone/annotations/IncompatibleModifiers.java
# Keep this exception in the instrumentation APK, not the application's rules.
-dontwarn javax.lang.model.element.Modifier
