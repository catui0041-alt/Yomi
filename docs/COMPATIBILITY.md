# توافق Mihon — سجل تجربة M2

**الحالة: بوابات التشغيل نجحت للعينات الثلاث على محاكي CI، والمحوّل مفعّل في
Yomi 0.7.0؛ تثبيت الإضافة من شاشة Yomi نفسها لم يُجرَّب على جهاز بعد.**
المرجع الملزم: `PLAN.md §4`. التاريخ: 2026-10-24، آخر تشغيل: 2026-10-25.

## العقد المستهدف

- TachiyomiX API **1.6**؛ وسم `1.6.0` عند
  [`4e1ff5957ae025dc8c9e900cb5d23f9ace5bbadb`](https://github.com/mihonapp/tachiyomix/tree/4e1ff5957ae025dc8c9e900cb5d23f9ace5bbadb).
- مرجع مضيف Mihon الذي روجع:
  [`d001e6f210e6a077a30dd9a1392573a3225bba2f`](https://github.com/mihonapp/mihon/tree/d001e6f210e6a077a30dd9a1392573a3225bba2f).
- المكتبة الرسمية **Stub**: إضافة `compileOnly` لا توفر `NetworkHelper` أو
  تنفيذ نماذج المصادر أو بيئة التهيئة. لا تستخدم Yomi كائناتها في Room أو الواجهة.
- API 1.6 يضيف `getSearchManga` و`getMangaUpdate` و`getPageList` المعلّقة؛
  أسماء `fetch…` القديمة التي تعتمد Rx لا تعادل العقد الجديد.

## العينات المثبتة

ملف القفل القابل للقراءة آليًا: [`compatibility/fixtures.json`](../compatibility/fixtures.json).
الإصدارات والبصمات مأخوذة من بيانات أصول إصدارات GitHub، ويعاد حساب SHA-256
والتحقق من توقيع APK على runner قبل أي تحميل أصناف.

| العينة | الإصدار / API | سبب الاختيار | حدود اختبار المحتوى |
|---|---|---|---|
| Comic Fury، مصدر English | 1.6.0 / 1.6 | HTML وبحث وفصول لرسوم ينشرها أصحابها | عنوان عام غير مقيّد من منصة المؤلفين |
| Pepper&Carrot | 1.6.0 / 1.6 | JSON لبيانات اللغات، تفضيلات، وHTML للفصول | عمل David Revoy المنشور تحت CC-BY 4.0؛ الصور لا تدخل المستودع |
| Webtoons.com، مصدر English | 1.6.2 / 1.6 | Referer ورؤوس وجلسة وAPI قائمة الفصول | فصل مجاني متاح علنًا فقط |

Pepper&Carrot يرفض البحث النصي غير الفارغ في تنفيذ الإضافة؛ اختبار بقية المسار
أو الفلاتر لا يُسجّل بوصفه نجاح بحث نصي. تسجّل النتيجة كما تظهر فعليًا.

**جرد الحزم المتحقق — التشغيل**
[`40130051208`](https://github.com/PanditJi-9/yomi/actions/runs/40130051208)
على `bc36a83`، artifact `extension-inventory` (`inventory.json`):

| العينة | الحزمة | الحجم | SHA-256 | الشهادة | API | `sourceId` |
|---|---|---|---|---|---|---|
| Comic Fury 1.6.0 | `eu.kanade.tachiyomi.extension.all.comicfury` | 44,343 B | `526500f4…a92a` | `9add655a…d4da2` | 1.6 | `6251704791239468278` |
| Pepper&Carrot 1.6.0 | `eu.kanade.tachiyomi.extension.all.peppercarrot` | 86,475 B | `35da79ec…c026` | `9add655a…d4da2` | 1.6 | `279282683217001983` |
| Webtoons 1.6.2 | `eu.kanade.tachiyomi.extension.all.webtoons` | 62,811 B | `8a9842dc…6079` | `9add655a…d4da2` | 1.6 | `2522335540328470744` |

كل العينات: `versionCode` 106000/106000/106002، صنف الدخول
`keiyoushi.source.Generated`، بلا صلاحيات مطلوبة، و`contentWarning` يطابق
`nsfw` المعلن. البصمات الكاملة والبصمة السابقة موجودة في `inventory.json`؛
الشهادة الثلاثية هي شهادة Keiyoushi نفسها، وليست شهادة Yomi.

فهرس Keiyoushi المراجع مثبت عند
`6d666b4f2beba067f8aa0ca98946cc6cb7fc589d`؛ البيانات الحديثة في `index.json`
داخل `extensionList.extensions`، وقناة العملاء الحديثة `index.pb`.
`index.min.json` في نفس المراجعة يحتوي تنبيهي تحديث فقط، وليس كتالوج المصادر.
فهرس M2 لقفل العينات لا يحل محل الفهرس الموقّع المطلوب لمتجر M4.

## ملاحظات ABI وبيئة التشغيل

مراجعة كود الإضافات قراءةً فقط أظهرت أن تسمية API واحدة لا تكفي:

1. العينات تسجل `keiyoushi.source.Generated` كصنف دخول؛ اسم
   `keiyoushi.source.KeiSource` غير موجود في APK المصغّر (R8)، فلا يجوز
   بناء تحميل على اسمه.
2. المرجع الحديث لـKeiSource يقرأ الحقل الخاص `HttpSource.headers$delegate`
   بالانعكاس؛ يجب فحص APK المثبت بدل افتراض تطابقه مع الفرع الحالي.
3. التهيئة الحديثة تفحص وجود interceptors بأسماء أصناف محددة، مع اعتماد
   OkHttp/Brotli/Zstd. نجاح `Class.forName` وحده ليس نجاح تهيئة.
4. التفضيلات وJSON تعتمد على ربط `Application` و`Json` في بيئة Injekt.
5. تبعيات الفرع الحالي للإضافات تختلف عن قائمة الحد الأدنى في TachiyomiX؛
   تُثبت احتياجات كل APK وتجرب قبل ترقية اعتماديات التطبيق.

## التشغيل الفعلي — 2026-10-25

workflow `Mihon compatibility` → الوظيفة `Runtime gates (3 extensions, API 35)`،
التشغيل
[`40156385750`](https://github.com/PanditJi-9/yomi/actions/runs/40156385750)
على `141629e`: `OK (4 tests)`، و`EXIT=0`، والأثر `m2-runtime-evidence` يحمل
`evidence.jsonl` وسجل `logcat`. الأجهزة: محاكي API 35 (x86_64)، وليس هاتف المالك.
أُعيد تشغيل البوابة نفسها على `5ad687d` في
[`40171235965`](https://github.com/PanditJi-9/yomi/actions/runs/40171235965)
ونجحت وظيفتا الجرد والتشغيل، بلا تغيير في أكواد المضيف.

المضيف `:compatibility:host` حزمة عيّنة منفصلة بهوية `app.yomi.compat`: تعيد
تنفيذ سطح TachiyomiX 1.6 (`HttpSource`, `NetworkHelper`, `SManga`, `Filter`,
`Injekt`) بلا أي اعتماد على أصناف Yomi، وتحميل الإضافة عبر `DexClassLoader`
من ملفها المثبَّت. الاختبار يثبت أولًا أن SHA-256 للـAPK يطابق القفل، ثم:

1. `keiyoushi.source.Generated.createSources()`.
2. «شائع» ثم التفاصيل والفصول عبر `getMangaUpdate`.
3. البحث النصي (حيث تدعمه الإضافة).
4. `getPageList` ثم طلب صورة حقيقي عبر `imageRequest` الخاص بالمصدر.
5. تعطيل ← تفعيل ← تحميل بارد من التفضيلات ← إزالة مع بقاء سجل المكتبة.

| البوابة | Comic Fury | Pepper&Carrot | Webtoons |
|---|---|---|---|
| الحجم وSHA-256 وتوقيع APK (جرد) | **PASS** | **PASS** | **PASS** |
| Manifest والهوية وAPI (جرد) | **PASS** | **PASS** | **PASS** |
| ClassLoader والتهيئة والتسجيل | **PASS** (14 مصدرًا) | **PASS** (1) | **PASS** (7) |
| مطابقة `sourceId` لفهرس Keiyoushi | **PASS** | **PASS** | **PASS** |
| البحث والتفاصيل والفصول والصفحات | **PASS** | تفاصيل/فصول/صفحات **PASS**؛ البحث النصي **NOT_APPLICABLE** | **PASS** |
| صورة فعلية ورؤوس HTTP | `200 image/png` 988,598 B، Referer `comicfury.com` | `200 image/jpeg` 76,481 B، Referer `peppercarrot.com` | `200 image/jpeg` 160,456 B، Referer `webtoons.com` |
| تعطيل/تفعيل/تحميل بارد/إزالة مع حفظ المكتبة | **PASS** (Comic Fury) | لم يُكرَّر | لم يُكرَّر |

ملاحظات دقيقة لا تُخفَّض:

- «التحميل البارد» يعني `ExtensionRegistry` جديدًا يقرأ التفضيلات نفسها ويعيد
  بناء المصادر. هو مسار `Application.onCreate` نفسه، لكنه ليس قتل عملية فعليًا؛
  إعادة تشغيل العملية تبقى خطوة تحقق على جهاز.
- Pepper&Carrot يرفض البحث النصي غير الفارغ بتصميم إضافته، فسُجّل
  `NOT_APPLICABLE` ولم يُحسب نجاحًا.
- العينات الثلاث تثبت المسار على API 35 فقط، وبشبكة المحاكي. لا تعني أن أي
  إضافة أخرى ستعمل، ولا أن السلوك ثابت على إصدارات أقدم.
- اكتُشف أثناء التشغيل أن Android 14+ يرفض `DexClassLoader` على ملف dex يمكن
  للتطبيق الكتابة عليه (`Writable dex file ... is not allowed`)؛ الحل المثبت هو
  جعل نسخة الـAPK المثبتة للقراءة فقط قبل التحميل.
- فشل أول تشغيل شبكي كان `UnknownHostException` لأن محلّل أسماء المحاكي يتأخر
  عن إعلان اكتمال الإقلاع؛ السكربت ينتظر جاهزية DNS قبل التشغيل.

تقرير الجرد ما زال يحمل `runtime: NOT_RUN` لأنه يقيس الجرد فقط؛ نتيجة التشغيل
مسجلة هنا وفي أثر `m2-runtime-evidence`، لا في ذلك التقرير.

**قرار المتابعة:** نجحت المسارات الكاملة الثلاثة من ثلاثة، أي أن بوابة `PLAN.md §4.4`
للاستمرار إلى محوّل M3 مفتوحة. هذا قرار هندسي عن العينات المثبتة، وليس إعلان
دعم عام لإضافات Mihon. لا يبدأ متجر إنتاجي قبل بوابة M4.

## تفعيل المحوّل داخل Yomi — 0.7.0

نُقل سطح API المثبت إلى وحدة `:extensions` المحزومة في التطبيق، وأضيف
`MihonSource` كمحوّل وحيد إلى عقد Yomi، وشاشتا **More ← Extensions**
و**Browse ← Sources**. التثبيت من ملف APK يتحقق من الشهادة وSHA-256، ينسخ
الملف للقراءة فقط، ولا يسجل مصدرًا قبل نجاح `DexClassLoader`.

ما أُثبت آليًا في التشغيل
[`40171235966`](https://github.com/PanditJi-9/yomi/actions/runs/40171235966)
على `5ad687d`:

- اختبارات الوحدة **85/85** بلا إخفاق أو تخطٍّ (`EXIT=0`)، منها 8 لتحويل
  المحوّل و4 لترميز سجل الإضافة. اختبار المحوّل الجديد يغطي `getImageUrl()`
  عند فراغ `imageUrl` وإعادة كوكي الجلسة إلى رأس طلب الصورة.
- بناء release موقّع ومصغّر بـR8 نجح، والأسماء التي تحلّها الإضافات نصيًا
  (`eu.kanade.tachiyomi.*`, `app.yomi.extensions.*`, `uy.kohesive.injekt.*`)
  باقية في APK.
- لقطة شاشة من محاكي API 35 تُظهر قسم Extensions وزر التثبيت في More.

ما لم يُثبت بعد: تثبيت إضافة من شاشة Yomi نفسها، وقراءة صورة من مصدر حقيقي
يشترط كوكي جلسة عبر Coil على جهاز. اختبار JVM يثبت بناء الرأس وتمريره،
واختبارات M2 تثبت تحميل الأصناف والشبكة في مضيف منفصل، وليست بديلًا عن ذلك.
متجر موقّع وتحديث تلقائي وعزل تنفيذ تبقى خارج 0.7.0.
