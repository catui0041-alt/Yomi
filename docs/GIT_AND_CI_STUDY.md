# قراءة سجلات Git وGitHub Actions — Yomi وKomikku

> **التاريخ:** 2026-12-25 · **قراءة فقط:** لم يُعدّل الكود في هذه الجلسة قبل كتابة
> الوثائق؛ المصادر: Git المحلي، GitHub API/CLI، سجلات تشغيلات Actions، وثائق
> المستودعين. الأرقام كما ظهرت في السجلات وقت القراءة.
> التفاصيل الموسعة عن Komikku في [`KOMIKKU_STUDY.md`](KOMIKKU_STUDY.md)، وتدقيق
> الشيفرة في [`YOMI_AUDIT.md`](YOMI_AUDIT.md).

---

# الجزء الأول — Yomi

## 1. حالة Git المحلي

| البند | القيمة |
|---|---|
| الفرع الحالي | `main`، يتتبع `cat/main` |
| الرأس | `ce9a1a3 Add the Room v4 schema exported by CI` |
| شجرة العمل | نظيفة (0 تغييرات)، `git fsck` سليم |
| `origin` | `https://github.com/PanditJi-9/yomi.git` عند `3759db6` (الحساب الحالي بلا صلاحية إليه؛ لم يُحذف) |
| `cat` | `https://github.com/catui0041-alt/Yomi.git` عند `ce9a1a3` |
| الفرق عن `origin/main` | متقدم بـ**13** التزامًا |
| وسوم / stash / فروع أخرى | لا يوجد |

**الالتزامات الـ13 فوق `origin/main`:**
- 10 التزامات R1–R8: `c55f7b6` (خطة)، `b2d6074`، `ee0dd93`، `d529750`، `dcb3641`،
  `a694153`، `4961f85`، `e9b22f7`، `2fc6419`، `874f1cd`.
- `5c5ba7a` (التزام أولي في `cat` فيه README فقط)، ثم دمج `0ac7ded`
  (`Merge remote-tracking branch 'cat/main'`، أُبقي README المحلي).
- `ce9a1a3` (إضافة `app/schemas/app.yomi.data.YomiDatabase/4.json` من أثر CI).

المؤلف `nader295 <nadermagdy295@gmail.com>`، التواريخ 2026-12-24 إلى 2026-12-25.
دمج `5c5ba7a` استلزم `--allow-unrelated-histories`، ولم يُعد كتابة التاريخ.

## 2. المستودع البعيد `catui0041-alt/Yomi`

- **عام (`private: false`)**، أُنشئ 2026-10-24، الفرع الافتراضي `main`.
- **تعارض مع القاعدة:** `AGENTS.md` و`README.md` يقولان إن مستودع Yomi البعيد
  **خاص**، بينما هو عام. و`LICENSE` يقول «Proprietary — All rights reserved»،
  فالمصدر ظاهر بلا رخصة مفتوحة. يلزم قرار المالك: إعادته خاصًا (متوافق مع
  `AGENTS.md`) أو تحديث الوثائق وقرار الترخيص.
- **الأسرار:** `gh secret list` فارغ. لا توجد حماية لفرع `main`، ولا Releases ولا
  وسوم.
- **حسابات `gh`:** النشط `catui0041-alt` صالح؛ `naderma676-ops` صالح لكنه ليس نشطًا؛
  ستة حسابات قديمة توكناتها غير صالحة. يُستحسن تنظيفها. التوكنات التي أُرسلت في
  المحادثة سابقًا يجب إبطالها/تدويرها وعدم طباعتها في السجلات.

## 3. تشغيلات GitHub Actions

| التشغيل | الالتزام | النتيجة |
|---|---|---|
| `51683791265` Build | `0ac7ded` | **فشل** |
| `51683791300` Mihon compatibility | `0ac7ded` | **فشل** (المهمتان) |
| `51684723193` Build | `ce9a1a3` | **فشل** |
| `51692349170` Build | `64eb00a` | **فشل** (الاختبارات ناجحة، التوقيع مفقود) |
| `51693487347` Build | `734e184` | **فشل** (الاختبارات ناجحة، التوقيع مفقود) |
| `51695003953` Build | `08f4468` | **فشل** (الاختبارات ناجحة، التوقيع مفقود) |
| `51695004129` Mihon compatibility | `08f4468` | **فشل** (الجرد ناجح، المضيف غير موقّع) |

### Build — تفصيل النجاح والفشل

**Unit tests (release) — ناجحة في تشغيلات Build الخمسة:**
- `163/163` اختبارًا: 125 app + 31 domain + 7 data، 0 إخفاق/خطأ/تخطٍّ، `EXIT=0`.
- 25 ملف اختبار JVM (`20 app`، `4 domain`، `1 data`).
- مصادر `androidTest` تُترجم (`:app:compileReleaseAndroidTestJavaWithJavac`) ولا
  تُشغَّل؛ اختبارات UI/الهجرة اليدوية ليست بوابة خضراء.
- الآثار: `unit-test-report` و`room-schemas`؛ مخطط `4.json` أُضيف في `ce9a1a3`.

**Signed release APK (R8) — فشل في تشغيلات Build الخمسة:**
- البناء ينجح، ثم تفشل خطوة `Verify signature` بـ
  `java.io.FileNotFoundException: app/build/outputs/apk/release/app-release.apk`.
- السبب: الأسرار الأربعة غائبة (`YOMI_KEYSTORE_BASE64`، `YOMI_KEYSTORE_PASSWORD`،
  `YOMI_KEY_ALIAS`، `YOMI_KEY_PASSWORD`). في `build.yml:97-106` يُفكّ keystore فارغ
  ويُصدَّر `YOMI_KEYSTORE_PATH`؛ لكن `app/build.gradle.kts:40-63` لا ينشئ
  `signingConfig` إلا إذا كانت المتغيرات الأربعة غير فارغة. لذلك ينتج Gradle
  `app-release-unsigned.apk`، وتفشل خطوة `apksigner` على اسم الملف الموقّع.
- الآثار المفقودة بسبب الفشل: `yomi-release-apk` و`release-r8-mapping`.
- شهادة التوقيع العامة في `docs/yomi-release-cert.pem` (SHA-256
  `4B:E8:D1:47:37:11:01:BE:AE:7C:25:02:B1:D5:1A:46:30:CC:83:53:39:F5:30:F6:F6:AB:43:23:24:FA:B3:09`)
  يجب أن تطابق الأسرار المضافة.

**الإصلاح:** أضف الأسرار الأربعة في `catui0041-alt/Yomi` ← Settings ← Secrets and
variables ← Actions (لا ترسلها في المحادثة)، ثم أعد تشغيل Build وتأكد من: `EXIT=0`،
نجاح `apksigner`، وظهور `yomi-release-apk` و`release-r8-mapping`. لا تُعطِّل خطوة
التحقق ولا ترفع APK غير موقّع.

### Mihon compatibility — الجرد نجح، التشغيل ينتظر التوقيع

التشغيل القديم `51683791300` على `0ac7ded` فشل في المهمتين لأن الروابط الثلاثة
القديمة (وسوم `24bc6c2` و`bdcf84f` و`4c8cda7`) كانت تعيد **HTTP 404**.

في `08f4468` حُدِّثت `compatibility/fixtures.json` إلى إصدار Keiyoushi
`0a06b5f-0`: comicfury 1.6.1، peppercarrot 1.6.2، webtoons 1.6.7، مع الأحجام
والبصمات ومراجعة المصدر `0a06b5f3d105b4ccc0f78d8d2b15b42fc4290629` ومراجعة الفهرس
`f0d501749ccd0c5673da0a0376ba45df685e5603`. الشهادة المثبتة `9add655a…d4da2`
لم تتغير.

التشغيل `51695004129` على `08f4468`:
- `Pinned extension inventory` **نجح**: `Inventory verified for three APKs`،
  `EXIT=0`، والثلاثة `inventory: PASS` و`certificatePreviouslyPinned: true`.
- `Runtime gates (3 extensions, API 35)` **فشل** في خطوة `Build the compatibility
  host` بـ`java.io.FileNotFoundException: compatibility/host/build/outputs/apk/release/host-release.apk`
  لأن المضيف يُبنى غير موقّع عند غياب الأسرار الأربعة، فلم يُشغَّل المحاكي.

**المتبقي:** أضف أسرار التوقيع الأربعة ثم أعد تشغيل `Mihon compatibility` وتأكد
من نجاح مهمة التشغيل أيضًا. لا تُطفئ البوابة.

## 4. تعارض الوثائق مع الواقع — حالة 2026-12-25

**فجوات أُغلقت في `d2c2f45`:**

- `README.md` كان يقول «المستودع الخاص: PanditJi-9/yomi» و«لم يُتحقق من R1–R8
  على CI»؛ أصبح يشير إلى `catui0041-alt/Yomi` (عام) وإلى التشغيلات الحقيقية،
  مع وسم الروابط القديمة «تاريخية».
- `docs/CI.md` و`docs/SIGNING.md` كانا يذكران أن CI يشغّل `:app:testReleaseUnitTest`
  فقط؛ صارا يذكران `:core:domain:test` و`:core:data:testReleaseUnitTest` و`:app`.
  `SIGNING.md` صار يوضّح أن الأسرار الأربعة كانت **غير مضافة** آنذاك (أُضيفت في
  2026-12-25 مع تدوير الشهادة).
- `docs/REBUILD_PLAN.md` §7 كان يقول «لا سجل CI»؛ صار يسجل `163/163` وجرد
  الامتدادات، ويبقي التوقيع وتجربة الجهاز مفتوحين. `KNOWN_ISSUES.md` حُدّث
  رأسه بتشغيل `51696770372` وربط [`YOMI_AUDIT.md`](YOMI_AUDIT.md).
  `CHANGELOG.md` صار لا يصف R1–R8 بأنها غير متحققة.
- `docs/COMPATIBILITY.md` حُدِّث بجرد العينات الجديد (`51695004129`) وشهادتها،
  مع توضيح أن بوابات التشغيل على الإصدارات الجديدة لم تُعَد.

**فجوات باقية لا تُخفى:**

- `AGENTS.md` و`README.md` يقولان إن المستودع خاص، لكن `catui0041-alt/Yomi` عام
  و`LICENSE` مغلق المصدر؛ القرار للمالك.
- بوابات تشغيل المحاكي للإصدارات الجديدة، وتجربة الجهاز، وتوقيع APK تنتظر الأسرار
  الأربعة أو جهازًا.
- `docs/ARCHITECTURE.md` ما زال مؤرشفًا على 2026-10-24/0.6.0 مع تغييرات M1؛
  لم يُحدَّث ليعكس وحدات `:core:*` بعد R1–R8.

## 5. الخطوات التالية لـYomi (بالترتيب)

1. إضافة أسرار التوقيع الأربعة ← تشغيل Build و`Mihon compatibility` ← قراءة
   السجلين (`EXIT=0`، `apksigner`، آثار `yomi-release-apk` و`release-r8-mapping`
   و`m2-runtime-evidence`).
2. حل تعارض الرؤية/الترخيص: خاص حسب `AGENTS.md` أم تحديث القاعدة و`LICENSE`.
   (المستودع الحالي عام بلا رخصة مفتوحة.)
3. مزامنة ما بقي متقادمًا (مثل `docs/ARCHITECTURE.md` و`README` بعد APK موقّع).
4. اختياري: حماية فرع `main` بعد أخضر CI، وتنظيف حسابات `gh` القديمة، وإبطال
   التوكنات التي ظهرت في المحادثة.

## 6. تحديث بعد K1–K4 — 2026-12-25

هذا القسم يحدّث القراءة أعلاه ولا يمحو سجلها التاريخي:

- **K1:** `46731b6` ثم إصلاحات `d834467` و`6df6521` و`00eae60`؛ التشغيل
  `51712765093` على `00eae60`: **183/183** اختبارًا، `EXIT=0`، وترجمة
  `androidTest`. أُغلقت تحميل الإضافات على main وثقة التثبيت وكاش الأرشيف،
  وأُضيف عزل `CancellationException` من الإضافة وإصلاح اختبار قديم في `bea97b8`.
- **K2:** `c1c4587`؛ التشغيل `51719145324` على `bea97b8`: **214/214** اختبارًا،
  `EXIT=0`. طابور JSON ذرّي، تحقق صور، اكتمال موحّد، وترويسات محدودة.
- **K3:** `f3aead4`؛ التشغيل `51720785465` على `f3aead4`: **218/218** اختبارًا
  (180 app + 31 domain + 7 data) و**3/3** لاختبار هجرة Room، `EXIT=0`، وترجمة
  `androidTest`، ورفع `release-r8-mapping` (3,115,311 بايت) و`room-schemas`.
  التثبيت بـSHA كامل و`permissions`/`concurrency` وخريطة R8 تُرفع حتى عند فشل
  التوقيع.
- **K4:** `760b813`؛ KNOWN_ISSUES بصيغة مفتوحة فقط + `tools/release_notes.py` وسير
  `.github/workflows/release-notes.yml`. التشغيل `51722760919` على `760b813`:
  **218/218** اختبارًا و**3/3** للهجرة، `EXIT=0`، و`release-r8-mapping` مرفوع.
  التشغيل `51722835110` (`release-notes`) نجح ورفع أثر `release-notes` (475 بايت)
  للالتزام `760b813` من `f3aead4`، مع رابط التشغيل في الملاحظات.
- **التوقيع (تدوير الشهادة):** `dfd31c4`؛ أُضيفت الأسرار الأربعة والدُوّرت الشهادة
  (RSA4096، بصمة `FF:2D:D1:85:…:06:04:6F`)؛ CI `51724672919` على `dfd31c4`:
  **218/218** اختبارًا و**3/3** للهجرة و`EXIT=0`، ونجح `Signed release APK (R8)`
  (`apksigner` `ff2dd185…6046f`) ورُفع `yomi-release-apk` (4,250,106 بايت)
  و`release-r8-mapping` و`room-schemas` و`unit-test-report`. أُغلق `KI-01`.
- **توافق Mihon:** `51726412457` على `dfd31c4` نجح بالكامل؛ الجرد و`Runtime gates`
  (3 إضافات، API 35) بكل البوابات PASS و`EXIT=0`، وأُرفع `m2-runtime-evidence`
  (10,189 بايت) و`extension-inventory` (65,697 بايت).
- **ما زال مفتوحًا:** تجربة الجهاز اليدوية (KI-02/KI-03) وأي تثبيت قديم يحتاج
  إزالة قبل APK الجديد؛ لا يُغلق `KI-02` بلا تجربة جهاز موثقة.

---

# الجزء الثاني — Komikku (ملخص سجلات Git وCI)

> التفاصيل الكاملة في [`KOMIKKU_STUDY.md`](KOMIKKU_STUDY.md). هنا الجانب المتعلق
> بالسجلات وCI.

## 1. Git

- المستودع `komikku-app/komikku` (Apache-2.0)، الفرع `master`، آخر التزام مقروء
  `1cda457c9` (2026-12-20).
- **10,860 التزامًا** منذ 2015-09-24 (تاريخ Tachiyomi الموروث)؛ التزامات 2026 حتى
  20 ديسمبر: 456. 89 وسمًا، 53 فرعًا بعيدًا، 148 التزام دمج فقط (squash workflow).
- **2026:** Cuong-Tran 202، AntsyLich 103، renovate 97، Weblate 41، MajorTanya 15.
- **آخر 1,500 التزام:** `fix` 357، `chore` 102، `feat` 78، `refactor` 15 → صيانة
  وإصلاح أكثر من ميزات.
- **GitHub:** 5,220 نجمة، 383 fork، 504 قضايا مفتوحة.

## 2. CI وسير العمل

- **10 ملفات workflows:** CI على master، فحص PR، إصدار من وسم `v*`، preview،
  benchmark، CodeQL، مزامنة Codeberg، تسمية PR، فرز PR، تحديث الموقع.
- **تشغيل master `50590727457` (2026-12-20) ناجح:** `spotlessCheck`،
  `assemblePreview -Pinclude-telemetry -Penable-updater`، `testDebugUnitTest`،
  ثم `verifySqlDelightMigration` (نجح).
- **توقيع SHA كامل** لكل Actions، صلاحيات `contents: read` افتراضيًا،
  `concurrency` للإلغاء، وفحص PR يشمل dependency review وwrapper validation.
- **سلبيات مسجلة:** `Dependabot Updates` فشل 2026-12-23؛ كثير من فحوص PR الأخيرة
  (23–24 ديسمبر) `startup_failure`/`action_required`/`failure`؛ نجاح master لا
  يعني أن PRs خضراء.
- **الإصدارات:** v1.13.5 (2025-12-30) → v1.13.6 (2026-05-19) → v1.14.0/1
  (يوليو 2026) → v1.14.2 (2026-12-05)؛ ملاحظات الإصدار تُولَّد آليًا من GitHub
  Compare بين الوسمين، و`v1.14.2` فيه 5 APKs (عام 79.5MB، arm64 35.4MB...).
- **`ISSUES.md`:** 15 مشكلة معروفة موثقة بخطوات تكرار وإصلاح وحالة upstream؛
  تُحذف مع الإصلاح.
- **`AGENTS.md`:** فرع لكل مهمة، منع الدفع إلى master، Spotless إلزامي، تحقق
  الهجرات، فصل نصوص `i18n-kmk`، cherry-pick log لالتزامات Mihon/TachiyomiSY.
- **انحراف موثّق:** `CHANGELOG.md` آخر عنوان صريح `v0.20.0` رغم إصدارات v1.x؛
  ملاحظات الإصدار تعتمد على الالتزامات لا على العناوين.

## 3. مقارنة بوابات CI

| البوابة | Yomi الحالي | Komikku |
|---|---|---|
| اختبارات وحدة | نعم (163) على release | نعم (debug) |
| تنسيق إلزامي | لا | `spotlessCheck` |
| تحقق هجرات DB | لا (اختبار على androidTest فقط) | `verifySqlDelightMigration` |
| ترجمة instrumentation | نعم | لا (تركيز على unit) |
| توقيع + التحقق APK | فشل لغياب الأسرار | ناجح (secrets موجودة) |
| Actions بـSHA | لا (وسوم `v4`) | نعم |
| ملاحظات إصدار آلية | لا | نعم (compare API) |
| تقسيم APK/ABIs | لا (APK ~4–5MB) | 5 ملفات |
| توافق إضافات | الجرد ناجح للعينات الثلاث؛ تشغيل المحاكي ينتظر الأسرار | امتدادات حية في المتجر |

## 4. حدود القراءة

- سجلات Yomi من GitHub API/CLI المحلي في 2026-12-25؛ لم يُشغَّل CI الآن لإثبات
  تغييرات جديدة.
- سجلات Komikku من استنساخ جزئي مؤقت (حُذف بعد القراءة) وGitHub API/CLI؛ لم
  يُستنسخ المستودع كاملًا ولم يُشغَّل أي بناء.
- لا تُطبع أي أسرار أو قيم توكنات في هذه الوثيقة.
