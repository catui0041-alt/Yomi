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
| AndroidX Test Core / Runner 1.7.0 (اختبارات فقط) | Apache-2.0 | نعم؛ لا يدخل APK التطبيق |
| AndroidX Test JUnit 1.3.0 (اختبارات فقط) | Apache-2.0 | نعم؛ لا يدخل APK التطبيق |
| Compose UI Test JUnit4 1.9.4 (BOM 2025.10.01، اختبارات فقط) | Apache-2.0 | نعم؛ لا يدخل APK التطبيق |
| UIAutomator 2.3.0 (اختبارات فقط) | Apache-2.0 | نعم؛ لتفاعل منتقي SAF على المحاكي |
| Error Prone annotations 2.36.0 (اختبارات فقط) | Apache-2.0 | تعريفات annotations التي يحتاجها R8 لحزمة AndroidX Test |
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
| mihonapp/extensions-lib (يُحوَّل إلى `tachiyomix`) | مجلد `library`: Apache-2.0؛ المستودع ككل MPL-2.0 | `LICENSE-APACHE` في المستودع + README |
| keiyoushi/extensions-source | Apache-2.0 | README المستودع |

**الخلاصة المهمة**: Mihon وKomikku **ليستا GPL** كما يُشاع. كلتاهما Apache-2.0،
أي أن التطبيق المغلق المصدر يمكنه — قانونيًا — استخدام كود منهما بشرط الإشعارات.
لكن هدفنا في هذا المستودع أضيق: **لم ننسخ أي كود أو أصول**، والاستفادة كانت من
الأفكار وتجربة الاستخدام فقط.

### ماذا يعني هذا لنظام الإضافات

- إضافة Mihon هي APK مستقل ينفّذ واجهة من `extensions-lib` (Apache-2.0).
- تحميلها من تطبيق مغلق ممكن تقنيًا وقانونيًا عبر محوّل يُترجم واجهتنا إلى
  واجهتها، بشرط عدم نسخ كود تطبيق Mihon نفسه.
- ما زال العائق العملي: إصدار الـAPI، وتوقيع الإضافات، والسياسة. لذلك يبقى
  «التوافق» مرحلة لاحقة، وليس أساس البنية (انظر `ARCHITECTURE.md §7`).

### MPL-2.0 في مستودع extensions-lib

MPL التزام على مستوى **الملف**: تعديل ملف MPL يجب نشر تعديله، لكن ربطه بتطبيق
أكبر (مغلق) مسموح. عمليًا: نعتمد فقط على الحزمة المنشورة تحت Apache-2.0، ولا
نعدّل ملفات MPL. إن احتجنا لاحقًا نسخ ملف MPL، يُوثَّق هنا قبل الدمج.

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
