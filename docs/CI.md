# كيف يعمل CI — شرح مبسّط

الملف: `.github/workflows/build.yml`. يعمل عند كل `push` إلى `main` وعند كل
Pull Request، ويمكن تشغيله يدويًا (`workflow_dispatch`). كل شيء يجري على خوادم
GitHub، لا على الهاتف.

## المهمتان (تعملان بالتوازي)

| المهمة | ماذا تفعل | ما الذي يعنيه فشلها |
|---|---|---|
| **Unit tests (release)** | تشغّل أولًا `:app:testReleaseUnitTest --tests app.yomi.data.MigrationSchemaTest` للتحقق من هجرات Room مقابل المخططات المصدّرة، ثم `:core:domain:test` و`:core:data:testReleaseUnitTest` و`:app:testReleaseUnitTest` على نسخة release، بلا هاتف ولا واجهة. ثم تُصرّف مصادر `androidTest` فقط للتأكد أنها ما زالت تُبنى. | خطأ في المنطق أو الهجرة نفسها، أو انكسار في مصادر اختبارات الواجهة اليدوية. |
| **Signed release APK (R8)** | تبني ملف APK النهائي المصغَّر والموقَّع، وتتحقق من توقيعه بـ`apksigner`، وترفعه مع ملف `mapping.txt`. `release-r8-mapping` يُرفع أيضًا عند فشل خطوة التحقق من التوقيع (`if: always()`). | التطبيق لا يُبنى أو لا يُوقَّع، وهو الأخطر. |

نسخة debug لا تُبنى ولا تُرفع. لا تُشغَّل اختبارات المحاكي تلقائيًا.

## ما أضافته K1–K4 إلى CI

- **تثبيت الأفعال:** كل `uses` في `build.yml` و`compatibility.yml` و
  `.github/actions/android-env/action.yml` مثبتة بـSHA كامل مع تعليق الإصدار
  (`checkout` v4.4.0، `setup-java` v4.9.1، `upload-artifact` v4.6.2،
  `gradle/actions/setup-gradle` v4.4.4، `ReactiveCircus` v2). لا وسوم قابلة
  للتحريك.
- **صلاحيات وتزامن:** `permissions: contents: read` و`concurrency` بمجموعة لكل
  فرع، مع إلغاء تشغيل قديم عند دفع أحدث (`compatibility` أُضيف له ذلك في K3).
- **بوابة الهجرة:** خطوة مستقلة تسبق الاختبارات الكاملة تُشغّل
  `MigrationSchemaTest`؛ `tools/ci_test_report.py --summary "Room migrations"`
  يطبع ملخصها في Summary، وفشل أمر Gradle يُفشل المهمة. الاختبار نفسه يفشل إذا
  أُضيف مخطط Room بلا هجرة مقابلة.
- **ملاحظات الإصدار:** `.github/workflows/release-notes.yml` يعمل عند دفع وسم
  `v*` أو يدويًا (`workflow_dispatch` بحقل `tag` وحقل اختياري `previous_tag`).
  يستدعي `tools/release_notes.py` لتوليد Markdown حتمي من الالتزامات بين
  الوسمين، مع روابط GitHub للالتزامات والتشغيل الحالي، ويرفعه أثرًا
  `release-notes` ويضيفه إلى Summary.

## لماذا أُزيلت Release UI من CI؟

بقرار المالك في 2026-10-25. كانت المهمة تُشغّل اختبارات المحاكي مرتين
(إنجليزي وعربي)، وفشلت في اختبارين قائمين:

- `restoreActionUsesSystemPickerAndKeepsChapterProgress` — منتقي النظام
  (`NullPointerException` / `StaleObjectException`).
- `safFolderAndCbzReadWithIndependentDirectionsAndResume` — سباق بعد إغلاق
  المنتقي (`No compose hierarchies`).

إزالة المهمة تعني **عدم ادعاء أن الواجهة خضراء**، لا أن الاختبارين أُصلحا.
مصادر `app/src/androidTest` و`tools/ci_m1_ui.sh` محفوظة للتشغيل اليدوي، ومهمة
الاختبارات تترجمها في كل push حتى لا تتعفّن. آخر تشغيل لها هو
[`40164836609`](https://github.com/PanditJi-9/yomi/actions/runs/40164836609)
وكان أحمر في الاختبارين المذكورين.

## كيف أقرأ فشلًا من الهاتف

1. افتح الـrun ثم **Summary**: تحت كل مهمة قسم «Failing tests» بأسماء
   الاختبارات وأول سطر من رسالة كل منها. يكتبه
   `tools/ci_test_report.py --summary`، ولا يغيّر نتيجة المهمة.
2. للتفاصيل: افتح المهمة الفاشلة ثم الخطوة الحمراء.
3. الآثار المتاحة:
   - `unit-test-report` — تقرير HTML لاختبارات الوحدة.
   - `room-schemas` — مخططات Room المصدَّرة، تُراجع وتُلتزم عند تغيير قاعدة
     البيانات.
   - `Yomi-release.apk` — APK الموقّع النهائي (كان اسمه `yomi-release-apk` قبل
     تحديث ظهور الأثر؛ الملخص `Summary` لكل تشغيل يعرض رابط تنزيله وحجمه
     وبصمتَي SHA-256 للملف والشهادة).
   - `release-r8-mapping` — خريطة R8 لفك رموز الأعطال.
   - `release-notes` — ملاحظات الإصدار من الالتزامات، من سير `release-notes.yml`.

## ما الذي يُعتبر نجاحًا

لا يكفي اللون الأخضر. `AGENTS.md` يشترط قراءة السجل: `EXIT=0` وتقرير اختبارات
بلا إخفاقات ولا اختبارات متخطّاة. سكربت `tools/ci_test_report.py` يفرض هذا؛
ويرفض أيضًا تقريرًا فارغًا. في مهمة الإصدار يجب أيضًا أن ينجح `apksigner verify`
وأن تُطبع بصمة SHA-256 ويُرفع APK الموقّع.

**آخر تشغيل مقروء (2026-12-25):** بعد تدوير شهادة التوقيع، Build
[`51724672919`](https://github.com/catui0041-alt/Yomi/actions/runs/51724672919) على
`dfd31c4` نجح بالكامل: `218/218` اختبارًا (180 app + 31 domain + 7 data) و`3/3`
لاختبار هجرة Room و`EXIT=0`، ونجح `Signed release APK (R8)`؛ `apksigner` أعطى
`ff2dd185de8e06111ba991e778a24495a06e309cca17e37c9537a6133906046f`، ورُفع
`yomi-release-apk` (4,250,106 بايت) مع `release-r8-mapping` و`room-schemas`
و`unit-test-report`. ونجح `Mihon compatibility`
[`51726412457`](https://github.com/catui0041-alt/Yomi/actions/runs/51726412457) على
`dfd31c4`: الجرد و`Runtime gates` (3 إضافات، API 35) بكل البوابات PASS و`EXIT=0`،
وأُرفع `m2-runtime-evidence` (10,189 بايت) و`extension-inventory` (65,697 بايت).
سابقًا K4: Build `51722760919` على `760b813` أعاد `218/218` و`3/3` هجرة و`EXIT=0`،
ونجح `release-notes` في `51722835110` ورفع أثر `release-notes` (475 بايت).

تشغيل تحقق تاريخي (0.7.0 على المستودع السابق):
[`40195854437`](https://github.com/PanditJi-9/yomi/actions/runs/40195854437)
على `6387be9` — `109/109` اختبارًا، 0 إخفاق، 0 تخطٍّ، `EXIT=0`، وAPK موقّع
SHA-256 `765743560dc5878ea4459577d87655787079a6b4bdccb518b44482a6ba67c6cc`.
البصمة تخص التشغيل المذكور.


## تشغيل اختبارات الواجهة يدويًا

هذه ليست بوابة CI، ولا تُنفَّذ على هاتف المالك. تحتاج جهازًا/محاكيًا متصلًا
بـ`adb` (أو Codespace بمحاكي)، ومفتاح التوقيع في متغيرات البيئة:

```bash
sh gradlew :app:assembleRelease :app:assembleReleaseAndroidTest \
  --console=plain -PyomiUiTest=true

# مع محاكي/جهاز متصل:
bash tools/ci_m1_ui.sh en
bash tools/ci_m1_ui.sh ar
```

`-PyomiUiTest=true` يبني نسخة release غير مصغّرة بالـR8، لأن APK الاختبار
يحلّ أسماء Room/Compose/التطبيق بالنص. النسخة الموزعة تبقى مصغّرة وموقّعة.

الأدلة تُجمع في `build/ui-evidence/`:

- `Yomi-UI/<locale>-<test>-end.png` — لقطة نهاية كل اختبار، حتى الفاشل.
- `logcat-picker.txt` — سطور DocumentsUI والـProvider والانهيارات فقط.
- `logcat-crash.txt` و`logcat.txt` — السجل الكامل.

### سجل أول فشل (2026-10-25)

سببان مستقلان في كود الاختبار لا في التطبيق: اختبار الاستعادة ظل يبحث عن
`M1 backup.json` ثم نقر على `null`؛ واختبار المجلد اصطدم بتراجع `MainActivity`
لحظة إغلاق المنتقي فرمت Compose «No compose hierarchies». صار الانتظار يعيد
قراءة الشاشة ويتجاهل هذا الاستثناء، وأُضيف اختبار استعادة يمرّر الملف نفسه بلا
منتقي. الاختباران الحقيقيان باقيان، ولم يُثبت مرورهما بعد.

## بنية الملفات

- `.github/workflows/build.yml` — المهمتان (مع خطوة تحقق الهجرة).
- `.github/workflows/release-notes.yml` — توليد ملاحظات الإصدار من الالتزامات.
- `tools/release_notes.py` — مولّد Markdown حتمي من `git log` بروابط الالتزامات
  وتشغيل CI.
- `.github/actions/android-env/action.yml` — الإعداد المشترك (JDK 17، حزم SDK،
  Gradle). تغيير إصدار SDK يُجرى هنا مرة واحدة.
- `.github/workflows/compatibility.yml` — فحص ثلاثة APK مثبّتة لامتدادات
  Mihon وبوابة التشغيل M2؛ يستخدم محاكي API 35. نجح الجرد وبوابة التشغيل في
  `51726412457` على `dfd31c4` بعد إضافة أسرار التوقيع (كل البوابات PASS و`EXIT=0`).
- `tools/ci_m1_ui.sh` — يشغَّل اختبارات الواجهة يدويًا ويجمع الأدلة.
- `tools/ci_test_report.py` — بوابة النتائج وصفحة Summary.
- `.github/actions/android-env/action.yml` — إعداد JDK/SDK المشترك؛ أفعاله
  مثبتة بـSHA كامل.
