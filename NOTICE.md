# Third-party notices

Yomi (the application code in this repository) is proprietary, Copyright (c) 2026.
The components below are used as dependencies and remain under their own
licenses. Their licenses apply to them, not to Yomi.

Every component listed here was checked, and each one permits distribution
inside a closed-source application.

## Bundled in the APK

| Component | License | Notes |
|---|---|---|
| AndroidX Core KTX (`androidx.core:core-ktx`) | Apache-2.0 | |
| AndroidX Activity Compose (`androidx.activity:activity-compose`) | Apache-2.0 | |
| AndroidX Lifecycle Runtime KTX (`androidx.lifecycle:lifecycle-runtime-ktx`) | Apache-2.0 | |
| AndroidX Room runtime / ktx (`androidx.room`) | Apache-2.0 | |
| Jetpack Compose UI, Foundation, Material3 (`androidx.compose.*`) | Apache-2.0 | |
| Material Icons Extended (`androidx.compose.material:material-icons-extended`) | Apache-2.0 | Icon set: Google Material Icons |
| Kotlin standard library (`org.jetbrains.kotlin`) | Apache-2.0 | |
| kotlinx.coroutines (`org.jetbrains.kotlinx`) | Apache-2.0 | |
| kotlinx.serialization JSON (`org.jetbrains.kotlinx:kotlinx-serialization-json`) | Apache-2.0 | JSON parsing/writing for backup files; no compiler plugin |
| Coil (`io.coil-kt:coil-compose`) | Apache-2.0 | Image loading |

## Build-time only (not distributed in the APK)

| Component | License |
|---|---|
| Android Gradle Plugin | Apache-2.0 |
| Gradle (wrapper) | Apache-2.0 |
| Kotlin Gradle Plugin / Compose compiler plugin | Apache-2.0 |
| KSP (`com.google.devtools.ksp`) | Apache-2.0 |

## Test-only (not distributed)

| Component | License |
|---|---|
| JUnit 4 | Eclipse Public License 1.0 |

## Full license texts

- Apache License 2.0: https://www.apache.org/licenses/LICENSE-2.0
- Eclipse Public License 1.0: https://www.eclipse.org/legal/epl-v10.html

## Research references (no code or assets copied)

The following projects were studied for product and design decisions only. No
source code, artwork, strings or other protected assets from them are included
in this repository. Their licenses were verified separately and are documented
in `docs/LICENSING.md`.

- Mihon — Apache-2.0
- Komikku — Apache-2.0
- TachiyomiSY and related forks — Apache-2.0
- MaxManager / `optmize-main` (the owner's own project) — proprietary, studied
  for design tokens and interaction patterns only

If a future version bundles code from any of these projects, its license text
and attribution must be added here before release.
