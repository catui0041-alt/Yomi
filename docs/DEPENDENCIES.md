# الاعتماديات والتراخيص — خط أساس M0

> **تاريخ التدقيق:** 2026-10-24  
> **نطاق الملف:** التبعيات المعلنة مباشرة في `gradle/libs.versions.toml` و
> `app/build.gradle.kts`، وأدوات البناء المثبّتة. لا يشمل كل تبعية متعدية
> بالضرورة؛ التبعيات المتعدية تبقى تحت رخصها الأصلية.

## 1. قواعد الاعتماد

1. لا تُضاف مكتبة قبل فحص رخصتها وتوافقها مع تطبيق مغلق المصدر.
2. كل مكتبة جديدة تحتاج سطرًا في [`NOTICE.md`](../NOTICE.md) وسطرًا في
   [`LICENSING.md`](LICENSING.md).
3. لا يُنسخ كود أو أصول من Mihon أو Komikku أو MaxManager أو أي مشروع آخر.
4. لا تُضاف مكتبة إضافات أو شبكة قبل اختبار الحاجة والترخيص وسياسة الأمان.
5. تُثبَّت الإصدارات في `libs.versions.toml`؛ لا نطاقات مفتوحة.

## 2. التبعيات وقت التشغيل (تُحزَم في APK)

| المكوّن | الإحداثية | الإصدار | الرخصة | لماذا |
|---|---|---|---|---|
| AndroidX Core KTX | `androidx.core:core-ktx` | 1.17.0 | Apache-2.0 | واجهات Android/Kotlin |
| AndroidX Lifecycle Runtime KTX | `androidx.lifecycle:lifecycle-runtime-ktx` | 2.9.4 | Apache-2.0 | دورة حياة Compose |
| AndroidX Activity Compose | `androidx.activity:activity-compose` | 1.11.0 | Apache-2.0 | نقطة الدخول ونتائج SAF |
| Compose BOM | `androidx.compose:compose-bom` | 2025.10.01 | Apache-2.0 | تثبيت إصدارات Compose |
| Compose UI | `androidx.compose.ui:ui` | BOM | Apache-2.0 | واجهة |
| Compose UI Graphics | `androidx.compose.ui:ui-graphics` | BOM | Apache-2.0 | رسم الشعار |
| Compose Foundation | `androidx.compose.foundation:foundation` | BOM | Apache-2.0 | Lazy lists، الإيماءات |
| Compose Material 3 | `androidx.compose.material3:material3` | BOM | Apache-2.0 | مكوّنات Material |
| Material Icons Extended | `androidx.compose.material:material-icons-extended` | BOM | Apache-2.0 | أيقونات الواجهة (R8 يزيل غير المستخدم) |
| Room Runtime | `androidx.room:room-runtime` | 2.7.0 | Apache-2.0 | قاعدة البيانات |
| Room KTX | `androidx.room:room-ktx` | 2.7.0 | Apache-2.0 | Coroutines/Flow |
| Coil Compose | `io.coil-kt:coil-compose` | 2.7.0 | Apache-2.0 | تحميل الصور والأغلفة |
| OkHttp + okhttp-brotli + okhttp-zstd | `com.squareup.okhttp3` | 5.4.0 | Apache-2.0 | شبكة الإضافات المثبّتة؛ التطبيق نفسه لا يرسل طلبًا |
| jsoup | `org.jsoup:jsoup` | 1.22.2 | MIT | إضافات HTML تحلل الصفحات بهذه المكتبة |
| Injekt (`mihonapp` patch) + injekt-core | `com.github.mihonapp:injekt` / `uy.kohesive.injekt:injekt-core` | `91edab2317` / 1.16.1 | MIT | بيئة الحقن التي تطلبها الإضافات |
| AndroidX Preference + AppCompat | `androidx.preference:preference` / `androidx.appcompat:appcompat` | 1.2.1 / 1.7.0 | Apache-2.0 | `ConfigurableSource` وشاشات تفضيلات الإضافة |
| Kotlinx Coroutines Android | `org.jetbrains.kotlinx:kotlinx-coroutines-android` | 1.10.2 | Apache-2.0 | العمل غير المتزامن |
| Kotlinx Serialization JSON | `org.jetbrains.kotlinx:kotlinx-serialization-json` | 1.9.0 | Apache-2.0 | قراءة/كتابة JSON فقط، بلا Compose plugin |
| Kotlin Standard Library | `org.jetbrains.kotlin:kotlin-stdlib` | 2.3.10 (متعدية) | Apache-2.0 | لغة Kotlin |

## 3. أدوات البناء (لا تُوزَّع داخل APK)

| المكوّن | الإصدار | الرخصة | ملاحظات |
|---|---|---|---|
| Gradle | 9.5.1 | Apache-2.0 | wrapper مثبّت |
| Android Gradle Plugin | 9.2.0 | Apache-2.0 | plugin |
| Kotlin Gradle Plugin / Compose Compiler | 2.3.10 | Apache-2.0 | plugin |
| KSP | 2.3.10 | Apache-2.0 | plugin |
| JDK | Temurin 17 في CI | GPLv2 + Classpath Exception | أداة بناء |

## 4. الاختبارات فقط (لا تُوزَّع)

| المكوّن | الإصدار | الرخصة | ملاحظات |
|---|---|---|---|
| JUnit 4 | 4.13.2 | Eclipse Public License 1.0 | اختبارات JVM |
| Hamcrest Core | 1.3 (متعدية مع JUnit) | BSD 3-Clause | مطابقات اختبار |
| AndroidX Test Core / Runner | 1.7.0 | Apache-2.0 | تشغيل Activity واختبارات release على محاكي GitHub |
| AndroidX Test JUnit | 1.3.0 | Apache-2.0 | تكامل AndroidJUnit4 |
| Compose UI Test JUnit4 | 1.9.4 (BOM 2025.10.01) | Apache-2.0 | فحص الواجهة والتفاعل |
| UIAutomator | 2.3.0 | Apache-2.0 | التفاعل مع منتقي ملفات Android الحقيقي |
| Error Prone annotations | 2.36.0 | Apache-2.0 | تعريفات يحتاجها تصغير AndroidX Test بـR8 |
| AndroidX Tracing | 1.2.0 | Apache-2.0 | `androidx.tracing.Trace` مطلوب عند إقلاع AndroidJUnitRunner؛ يُحفظ في APK الإصدار بقاعدة keep، والإصدار يطابق `releaseRuntimeClasspath` |
| Keiyoushi Comic Fury / Pepper&Carrot / Webtoons | 1.6.0 / 1.6.0 / 1.6.2 | Apache-2.0 | APKs جرد M2 على GitHub؛ المصدر والبصمة في `compatibility/fixtures.json` |

### 4.1 تشغيل الإضافات (`:extensions`) ومضيف M2 (`:compatibility:host`)

مكتبة `:extensions` **تُحزَم في Yomi** منذ 0.7.0: سطح TachiyomiX 1.6، مساعد
الشبكة ومدير APK. الاعتماديات نفسها مثبتة على إصدارات بناء Keiyoushi، وأي
تحديث لأحدها يحتاج إعادة تشغيل بوابة M2 كاملة. أما `:compatibility:host` فحزمة
APK عيّنة تُثبَّت على محاكي CI فقط لاختبار العينات الحقيقية، وليست جزءًا من
Yomi ولا تُوزّع.

| المكوّن | الإصدار | الرخصة | لماذا |
|---|---|---|---|
| OkHttp + okhttp-brotli + okhttp-zstd | 5.4.0 | Apache-2.0 | الإضافات تُبنى على OkHttp 5 وتستدعي `CompressionInterceptor` |
| jsoup | 1.22.2 | MIT | إضافات HTML تحلل الصفحات بهذه المكتبة |
| Injekt (`mihonapp` patch) + injekt-core | `91edab2317` / 1.16.1 | MIT | بيئة الحقن التي تطلبها الإضافات (`NetworkHelper`، `Json`) |
| AndroidX Preference + AppCompat | 1.2.1 / 1.7.0 | Apache-2.0 | `ConfigurableSource.setupPreferenceScreen` وشاشات تفضيلات الإضافة |

إجراء المحاكي في CI: `ReactiveCircus/android-emulator-runner` مثبت على
`a421e43855164a8197daf9d8d40fe71c6996bb0d` (Apache-2.0).
مراجعة POM والرخص بتاريخ 2026-10-24 موثقة في `LICENSING.md`. منذ 0.7.0
تُحزَم هذه الاعتماديات في APK الموزع عبر `:extensions`؛ عينات Keiyoushi نفسها
لا تُحزَم أبدًا، وصور الاختبار يولدها اختبار Yomi على المحاكي.

## 5. ما هو غير موجود بعد

- متجر إضافات موقّع أو فهرس بعيد؛ التثبيت في 0.7.0 من ملف APK يختاره المستخدم.
- WebView أو JS engine.
- WorkManager أو إشعارات.
- Hilt / Koin أو أي DI framework.
- مكتبة تنقّل Compose.
- مكتبة PDF/CBZ متخصصة؛ استخراج ZIP يستخدم `java.util.zip`.
- Firebase / Analytics / Crashlytics أو أي إرسال تلقائي.

صلاحية `INTERNET` أُضيفت في 0.7.0 لأن الإضافة المثبّتة تجلب فهرسها وصورها؛
Yomi نفسه لا يرسل شيئًا، والرفّ المحلي والدليل يعملان بلا اتصال. لا إذن تخزين:
الوصول عبر SAF كما كان.

## 6. ملاحظات ترخيص مهمة

- **Apache-2.0** تسمح بالتوزيع داخل تطبيق مغلق المصدر مع حفظ الإشعارات
  والترخيص. التفاصيل في [`LICENSING.md`](LICENSING.md).
- **EPL-1.0** الخاصة بـJUnit لا تؤثر على التوزيع لأن JUnit لا يدخل APK.
- **GPLv2 + Classpath Exception** الخاصة بـOpenJDK/Temurin أداة بناء، وليست
  مكتبة مرتبطة بالتطبيق.
- لم يُعدَّل أي ملف من المكتبات المذكورة.
- الشهادة العامة ورقم البصمة في [`SIGNING.md`](SIGNING.md)، وليستا اعتمادية.

## 7. بوابة أي اعتماد جديد

قبل إضافة أي تبعية:

1. تحديد الإصدار بدقة في `libs.versions.toml`.
2. قراءة رخصة المستودع/الـPOM لا الذاكرة.
3. توثيق الرخصة والغرض في `NOTICE.md` و`LICENSING.md` وهذا الملف.
4. بناء على CI وقراءة السجل، لا على الهاتف.
5. إن كانت مكتبة إضافات/شبكة: إكمال ADR الأمان وسياسة الثقة أولًا.

## 8. الحالة

خط الأساس نظيف من ناحية التراخيص المباشرة: كل ما يُحزَم في APK إما
Apache-2.0 أو MIT (jsoup وInjekt). لا توجد تبعية GPL/LGPL/AGPL مرتبطة
بالتطبيق. هذا تقييم للتبعيات المعلنة مباشرة، وليس رأيًا قانونيًا.
