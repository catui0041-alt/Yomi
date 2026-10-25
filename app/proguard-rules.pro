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

# The instrumentation suite opens a real Room database and calls
# Room.databaseBuilder directly. Yomi's own init call is inlined by R8, so the
# facade and base class disappear from the release app even though the test APK
# still resolves them by name.
-keep class androidx.room.Room { *; }
-keep class androidx.room.RoomDatabase { *; }
-keep class androidx.room.RoomDatabaseKt { *; }

# Compose's test rule looks this dispatcher policy up by name while waiting for
# idle. The app never references it, so R8 drops it from the release build.
-keep class androidx.compose.ui.platform.InfiniteAnimationPolicy { *; }
-keep class androidx.compose.runtime.MonotonicFrameClock { *; }
-keep class androidx.compose.runtime.MonotonicFrameClock$DefaultImpls { *; }

# The database and migration objects are addressed by the instrumentation suite
# through their Kotlin names (MigrationsKt, entities, settings). R8 inlines the
# app's own calls and strips the file class, so keep this small boundary rather
# than every screen in the application.
-keep class app.yomi.Graph { *; }
-keep class app.yomi.data.** { *; }
