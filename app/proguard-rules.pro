# Yomi release rules.
#
# Kept deliberately short: Room, Coil and Compose each ship consumer rules, and
# rules copied "just in case" tend to outlive the reason they were added and
# quietly keep code that shrinking should have removed.
#
# Instrumentation tests do NOT run against this minified artifact. The UI job
# builds the same signed release variant with -PyomiUiTest=true, which disables
# minification for that run only. This is why no test-only classes need keeping
# here; the distributed APK keeps exactly what the app needs.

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

# Extension APKs are compiled against these binary names and resolved by the
# system class loader at runtime. Renaming a single member breaks every
# extension silently, so the whole host surface stays verbatim.
-keep class eu.kanade.tachiyomi.** { *; }
-keep interface eu.kanade.tachiyomi.** { *; }
-keep class app.yomi.extensions.** { *; }
-keep class uy.kohesive.injekt.** { *; }
-keep interface uy.kohesive.injekt.** { *; }
# Extensions decode their JSON/Protobuf payloads with serializers generated in
# their own APK. Those serializers call into this runtime reflectively.
-keep class kotlinx.serialization.** { *; }
-dontwarn eu.kanade.tachiyomi.**
-dontwarn uy.kohesive.injekt.**
-dontwarn kotlinx.serialization.**
