# تدقيق الرخص واستراتيجية المصدر المغلق

تاريخ التدقيق: **2026-10-24**. كل سطر أدناه تحقّق منه المصدر مباشرة، لا من الذاكرة.

## 1. التبعيات المستخدمة فعليًا

| المكوّن | الرخصة | متوافق مع تطبيق مغلق؟ |
|---|---|---|
| AndroidX (core, activity, lifecycle, room) | Apache-2.0 | نعم |
| Jetpack Compose (ui, foundation, material3) | Apache-2.0 | نعم |
| Material Icons Extended | Apache-2.0 | نعم |
| Kotlin stdlib + kotlinx.coroutines | Apache-2.0 | نعم |
| kotlinx.serialization JSON | Apache-2.0 | نعم (JSON للنسخ الاحتياطي فقط، بلا Compose plugin) |
| Coil 2.7 | Apache-2.0 | نعم |
| JUnit 4 (اختبارات فقط، لا يُوزّع) | EPL-1.0 | لا يخصّ التوزيع |
| SQLite JDBC 3.55.0.0 `org.xerial:sqlite-jdbc` (اختبارات JVM فقط) | Apache-2.0 | نعم؛ لا يدخل APK التطبيق، وتشغيل SQLite في ذاكرة الاختبار |
| SLF4J NOP 2.0.20 `org.slf4j:slf4j-nop` (اختبارات JVM فقط) | MIT | نعم؛ لا يدخل APK التطبيق، يمنع ضجيج سجل sqlite-jdbc |
| AndroidX Test Core / Runner 1.7.0 (اختبارات فقط) | Apache-2.0 | نعم؛ لا يدخل APK التطبيق |
| AndroidX Test JUnit 1.3.0 (اختبارات فقط) | Apache-2.0 | نعم؛ لا يدخل APK التطبيق |
| Compose UI Test JUnit4 1.9.4 (BOM 2025.10.01، اختبارات فقط) | Apache-2.0 | نعم؛ لا يدخل APK التطبيق |
| UIAutomator 2.3.0 (اختبارات فقط) | Apache-2.0 | نعم؛ لتفاعل منتقي SAF على المحاكي |
| Error Prone annotations 2.36.0 (اختبارات فقط) | Apache-2.0 | تعريفات annotations التي يحتاجها R8 لحزمة AndroidX Test |
| AndroidX Tracing 1.2.0 (يبقى في APK الإصدار لبدء اختبارات الواجهة) | Apache-2.0 | فئة `androidx.tracing.Trace` التي يستدعيها AndroidJUnitRunner عند بدء العملية |
| Keiyoushi: Comic Fury 1.6.0، Pepper&Carrot 1.6.0، Webtoons 1.6.2 | Apache-2.0 | APKs اختبار خارجية مثبتة بالبصمة؛ تُنزّل على GitHub فقط ولا تُوزّع مع Yomi |
| OkHttp / okhttp-brotli / okhttp-zstd 5.4.0 | Apache-2.0 | يُحزَم في Yomi عبر `:extensions` لتشغيل شبكة الإضافات المثبّتة |
| jsoup 1.22.2 | MIT | يُحزَم في Yomi عبر `:extensions` |
| Injekt `com.github.mihonapp:injekt:91edab2317` + `injekt-core:1.16.1` | MIT | يُحزَم في Yomi عبر `:extensions`؛ يوفر بيئة حقن الإضافات |
| AndroidX Preference 1.2.1 + AppCompat 1.7.0 | Apache-2.0 | يُحزَم في Yomi عبر `:extensions` |
| ReactiveCircus Android Emulator Runner، مراجعة `a421e43855164a8197daf9d8d40fe71c6996bb0d` | Apache-2.0 | أداة CI، لا تُوزّع |
| AGP / Gradle / KSP | Apache-2.0 | أدوات بناء، لا تُوزّع |

**Apache-2.0 تسمح صراحةً** بالتوزيع داخل برنامج مغلق المصدر. الشروط التي تلزمنا:

1. إبقاء إشعارات حقوق النشر والترخيص (منجَز في `NOTICE.md`).
2. تضمين نسخة من رخصة Apache-2.0 مع التوزيع (منجَز: رابط + نص).
3. بيان أي ملف عدّلناه (لم نعدّل أي ملف من تلك المكتبات).
4. عدم استخدام أسماء/علامات أصحابها للترويج.
5. نقل ملف `NOTICE` إن وُجد في العمل الأصلي.

**ما لا تفرضه**: لا تُلزم بفتح كود Yomi، ولا بترخيصه بالمثل. «مغلق المصدر» هدف
متوافق مع كل ما نستخدمه.

## 2. المشاريع المرجعية (لم يُنسخ منها كود)

اعتماديات اختبارات M1 راجعتُ حقول `licenses` في ملفات POM الرسمية بتاريخ
2026-10-24 تحت `https://dl.google.com/dl/android/maven2/`:
`androidx/test/{core,runner}/1.7.0`، `androidx/test/ext/junit/1.3.0`،
`androidx/compose/ui/ui-test-junit4/1.9.4`، و`androidx/test/uiautomator/uiautomator/2.3.0`.
ملف BOM نفسه يربط UI Test بالإصدار 1.9.4. رخصة إجراء المحاكي في
[مستودعه](https://github.com/ReactiveCircus/android-emulator-runner/blob/a421e43855164a8197daf9d8d40fe71c6996bb0d/LICENSE).
الاستخدام اعتماد أدوات اختبار دون نسخ شيفرتها؛ تظل إشعاراتها ورخصها محفوظة.

رخصة اعتماديات مضيف التوافق M2 (أُضيفت 2026-10-25) موثقة من POM الرسمي:
[`okhttp 5.4.0`](https://repo1.maven.org/maven2/com/squareup/okhttp3/okhttp/5.4.0/okhttp-5.4.0.pom) و
[`okhttp-brotli 5.4.0`](https://repo1.maven.org/maven2/com/squareup/okhttp3/okhttp-brotli/5.4.0/okhttp-brotli-5.4.0.pom)
→ Apache-2.0، و[`jsoup 1.22.2`](https://repo1.maven.org/maven2/org/jsoup/jsoup/1.22.2/jsoup-1.22.2.pom)
→ MIT، و[`injekt-core 1.16.1`](https://repo1.maven.org/maven2/uy/kohesive/injekt/injekt-core/1.16.1/injekt-core-1.16.1.pom)
و[`mihonapp/injekt:91edab2317`](https://jitpack.io/com/github/mihonapp/injekt/91edab2317/injekt-91edab2317.pom)
→ MIT. AndroidX Preference/AppCompat تتبعان
[رخصة AndroidX](https://developer.android.com/jetpack/androidx/licenses) (Apache-2.0).
كل ما سبق إما في `:compatibility:host` (حزمة عيّنة للاختبار لا تُوزَّع)، أو منذ
0.7.0 في `:extensions` داخل Yomi نفسه. رخصة كل منها تسمح بالتوزيع داخل تطبيق
مغلق المصدر مع الإشعارات، ولا تتغير رخصة التطبيق نفسه.

رخصة اعتماديتي اختبار Room migrations (أُضيفتا 2026-12-25) مؤكدتان من POM الرسمي:
[`sqlite-jdbc 3.55.0.0`](https://repo1.maven.org/maven2/org/xerial/sqlite-jdbc/3.55.0.0/sqlite-jdbc-3.55.0.0.pom)
→ Apache-2.0 (The Apache Software License, Version 2.0)، و
[`slf4j-nop 2.0.20`](https://repo1.maven.org/maven2/org/slf4j/slf4j-nop/2.0.20/slf4j-nop-2.0.20.pom)
التابع لـ`slf4j-parent` → MIT وفق LICENSE في مستودع SLF4J عند الوسم `v_2.0.20`.
كلتاهما `testImplementation` في `app` فقط ولا تدخل APK التطبيق؛ غرضهما تشغيل
جمل الترحيل على مخططات Room المصدَّرة داخل SQLite في الذاكرة على JVM.

رخصة Error Prone annotations 2.36.0 مؤكدة من
[POM الرسمي](https://repo.maven.apache.org/maven2/com/google/errorprone/error_prone_annotations/2.36.0/error_prone_annotations-2.36.0.pom)
بتاريخ 2026-10-24. الاعتماد لحزمة الاختبار وحدها؛ يعالج التعريفات المفقودة التي
أظهرها تشغيل `40102975079`. تشغيل `40105497783` كشف أيضًا مرجعًا قديمًا إلى
`javax.lang.model.element.Modifier` داخل annotation ذات احتفاظ `CLASS`، وفق
[المصدر الرسمي](https://github.com/google/error-prone/blob/v2.36.0/annotations/src/main/java/com/google/errorprone/annotations/IncompatibleModifiers.java).
هذا enum من مترجم Java لا يدخل Android؛ الاستثناء المحدد له في
`app/test-proguard-rules.pro` يخص APK الاختبار فقط، مع استمرار التصغير وفحص
بقية الأصناف المفقودة.

| المشروع | الرخصة | الدليل |
|---|---|---|
| Mihon | Apache-2.0 | `raw.githubusercontent.com/mihonapp/mihon/main/LICENSE` |
| Komikku | Apache-2.0 | GitHub License API: `komikku-app/komikku` → Apache License 2.0 |
| mihonapp/tachiyomix 1.6.0 | Apache-2.0 في النسخة المحددة | [LICENSE عند `4e1ff5957ae025dc8c9e900cb5d23f9ace5bbadb`](https://github.com/mihonapp/tachiyomix/blob/4e1ff5957ae025dc8c9e900cb5d23f9ace5bbadb/LICENSE) وREADME عند المراجعة نفسها |
| keiyoushi/extensions-source | Apache-2.0 | ملفات LICENSE في المراجعات الثلاث المثبتة أدناه |

**الخلاصة المهمة**: Mihon وKomikku **ليستا GPL** كما يُشاع. كلتاهما Apache-2.0،
أي أن التطبيق المغلق المصدر يمكنه — قانونيًا — استخدام كود منهما بشرط الإشعارات.
لكن هدفنا في هذا المستودع أضيق: **لم ننسخ أي كود أو أصول**، والاستفادة كانت من
الأفكار وتجربة الاستخدام فقط.

### ماذا يعني هذا لنظام الإضافات

- إضافة Mihon هي APK مستقل يستعمل عقد API محددًا؛ هدف M2 هو TachiyomiX 1.6.
- تحميلها من تطبيق مغلق ممكن تقنيًا وقانونيًا عبر محوّل يُترجم واجهتنا إلى
  واجهتها، بشرط عدم نسخ كود تطبيق Mihon نفسه.
- التوافق Mihon-first أولوية M2، مع محوّل مستقل لا يغيّر نماذج Yomi. نجاحه
  يتطلب تشغيلًا فعليًا وتوثيقًا للـAPI والتوقيع والتبعيات؛ انظر `COMPATIBILITY.md`.

### تصحيح مرجع TachiyomiX وتدقيق عينات M2

وصف MPL/Apache القديم في هذا الملف و`PLAN.md §15.3` لا يصف المراجعة 1.6.0
المثبتة أعلاه: ملف LICENSE وREADME فيها يحددان Apache-2.0. هذا استنتاج يخص
تلك المراجعة، ولا يعمم على إصدارات أو ملفات أخرى. المكتبة Stub وليست تنفيذ مضيف.

فُحصت ملفات LICENSE مباشرة بتاريخ 2026-10-24 عند مراجعات مصدر حزم الاختبار:

- [Comic Fury — `24bc6c2db723bf40d62c8b708d83bcd87b46dd17`](https://github.com/keiyoushi/extensions-source/blob/24bc6c2db723bf40d62c8b708d83bcd87b46dd17/LICENSE).
- [Pepper&Carrot — `bdcf84f1c687e1074a1b3099daaf48f3f9d71e22`](https://github.com/keiyoushi/extensions-source/blob/bdcf84f1c687e1074a1b3099daaf48f3f9d71e22/LICENSE).
- [Webtoons — `4c8cda759ae7f9948fecacb5eec2b47b011ccf51`](https://github.com/keiyoushi/extensions-source/blob/4c8cda759ae7f9948fecacb5eec2b47b011ccf51/LICENSE).

الحزم تُستخدم دون تعديل كعينات CI فقط. رخصة كود الإضافة لا ترخص صور الموقع؛
تقتصر التجربة على المحتوى العام المسموح، ولا تدخل الصور المستودع أو APK Yomi.
Pepper&Carrot منشور تحت [CC-BY 4.0 من David Revoy](https://www.peppercarrot.com/en/license/index.html).

## 3. المشروع المرجعي الخاص بالمالك

`/storage/emulated/0/MaxManger/optmize-main` — رأس الملفات فيه تقول
«Proprietary and confidential». دُرست رموز التصميم والتفاعل فقط، ولم يُنقل أي
ملف أو سطر. وهو ملك المالك أصلًا، فلا إشكال، لكن السجل يجب أن يبقى صريحًا.

## 4. ترخيص Yomi

- الكود في هذا المستودع: **Proprietary**، جميع الحقوق محفوظة (`LICENSE`).
- لا يُقبل أي مساهمة خارجية بلا اتفاق مكتوب ينقل الحقوق أو يمنح ترخيصًا دائمًا
  يسمح بالتوزيع المغلق. (سياسة المساهمة، لا نصها القانوني.)
- العلامة «Yomi / يامي»: **يجب** بحث توافر وتسجيل قبل أي نشر تجاري. الاسم شائع
  في منتجات أخرى، والتسجيل هو الحماية الفعلية الوحيدة للهوية.

## 5. قواعد قبل كل إصدار

1. مراجعة تقرير التبعيات من CI/Codespace — لا تبعية جديدة بلا سطر في
   `NOTICE.md`، ولا يُشغَّل Gradle على الهاتف.
2. فحص رخصة أي مكتبة قبل إضافتها (Apache/MIT/BSD = نعم؛ GPL/AGPL = لا في
   الكود المرتبط؛ LGPL = بحذر وبلا تعديل).
3. لا أصول (خطوط، أيقونات، صور) من مشروع آخر بلا رخصة صريحة.
4. تحديث `NOTICE.md` و`LICENSE` إن تغيّر شيء.

## 6. أصول الدليل المدمج

صفحات `app/src/main/assets/guide/01.png … 12.png` والغلاف
`app/src/main/assets/guide_cover.png` **أصلية**، يرسمها
`tools/make_demo_pages.py` من أشكال ونصوص يملكها المشروع. لا صفحات مانجا أو
أغلفة أو شخصيات من أي عمل آخر. مولّد الصور يستخدم خطوط الجهاز وقت التوليد
(Noto Naskh Arabic وLato تحت OFL 1.1، وDejaVu Sans Mono تحت Bitstream Vera)،
ولا يُنسخ أي ملف خط إلى المستودع أو الـAPK؛ الموزَّع هو صور PNG الناتجة فقط.
الإسناد مسجّل في `NOTICE.md`.
