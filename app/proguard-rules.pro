# Yomi release rules.
#
# Kept deliberately short: Room, Coil and Compose each ship consumer rules, and
# rules copied "just in case" tend to outlive the reason they were added and
# quietly keep code that shrinking should have removed.

# Keep annotations: Room reads them at runtime for generated code.
-keepattributes *Annotation*

# Room's generated implementations are referenced through the abstract class
# name; the database class itself must survive verbatim.
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# Entities are instantiated reflectively by generated adapters.
-keep @androidx.room.Entity class * { *; }

# Coil decodes through interfaces it looks up by name.
-keep class coil.** { *; }
-dontwarn coil.**

# The release instrumentation APK's AndroidJUnitRunner resolves
# androidx.tracing.Trace from the app classpath. The class arrives transitively
# through core-ktx, but R8 removes it as unused; keep it so the release UI
# tests can start. This does not enable tracing in Yomi itself.
-keep class androidx.tracing.** { *; }

# The unshrunk test APK delegates shared runtime libraries to the app. R8
# inlines or removes Kotlin and coroutines entry points that the test harness
# calls directly (kotlin.LazyKt, then BuildersKt and JobKt), so keep both
# libraries intact in the release app.
-keep class kotlin.** { *; }
-keep class kotlinx.coroutines.** { *; }
