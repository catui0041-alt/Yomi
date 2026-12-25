# كيف يعمل CI — شرح مبسّط

الملف: `.github/workflows/build.yml`. يعمل عند كل `push` إلى `main` وعند كل
Pull Request، ويمكن تشغيله يدويًا (`workflow_dispatch`). كل شيء يجري على خوادم
GitHub، لا على الهاتف.

## المهمتان (تعملان بالتوازي)

| المهمة | ماذا تفعل | ما الذي يعنيه فشلها |
|---|---|---|
| **Unit tests (release)** | تشغّل `:core:domain:test` و`:core:data:testReleaseUnitTest` و`:app:testReleaseUnitTest` (اختبارات المنطق النقي: الترتيب، النسخ الاحتياطي، الإعدادات…) على نسخة release، بلا هاتف ولا واجهة. ثم تُصرّف مصادر `androidTest` فقط للتأكد أنها ما زالت تُبنى. | خطأ في المنطق نفسه، أو انكسار في مصادر اختبارات الواجهة اليدوية. |
| **Signed release APK (R8)** | تبني ملف APK النهائي المصغَّر والموقَّع، وتتحقق من توقيعه بـ`apksigner`، وترفعه مع ملف `mapping.txt`. | التطبيق لا يُبنى أو لا يُوقَّع، وهو الأخطر. |

نسخة debug لا تُبنى ولا تُرفع. لا تُشغَّل اختبارات المحاكي تلقائيًا.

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
   - `yomi-release-apk` — APK الموقّع النهائي.
   - `release-r8-mapping` — خريطة R8 لفك رموز الأعطال.

## ما الذي يُعتبر نجاحًا

لا يكفي اللون الأخضر. `AGENTS.md` يشترط قراءة السجل: `EXIT=0` وتقرير اختبارات
بلا إخفاقات ولا اختبارات متخطّاة. سكربت `tools/ci_test_report.py` يفرض هذا؛
ويرفض أيضًا تقريرًا فارغًا. في مهمة الإصدار يجب أيضًا أن ينجح `apksigner verify`
وأن تُطبع بصمة SHA-256 ويُرفع APK الموقّع.

**آخر تشغيل مقروء (2026-12-25):** Build `51696770372` على `61c4e54`:
`163/163` اختبارًا (125 app + 31 domain + 7 data)، 0 إخفاق/خطأ/تخطٍّ، `EXIT=0`،
وترجمة `androidTest` تنجح. مهمة الإصدار الموقّع فشلت عند `Verify signature`
بـ`FileNotFoundException: app-release.apk` لأن أسرار التوقيع الأربعة غير مضافة؛
لا يُرفع APK غير موقّع. تشغيل `Mihon compatibility` `51695004129` على `08f4468`:
جرد الامتدادات الثلاثة نجح (`Inventory verified for three APKs`، `EXIT=0`)، ومهمة
المحاكي فشلت في بناء المضيف الموقّع لنفس سبب الأسرار.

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

- `.github/workflows/build.yml` — المهمتان.
- `.github/actions/android-env/action.yml` — الإعداد المشترك (JDK 17، حزم SDK،
  Gradle). تغيير إصدار SDK يُجرى هنا مرة واحدة.
- `.github/workflows/compatibility.yml` — فحص ثلاثة APK مثبّتة لامتدادات
  Mihon وبوابة التشغيل M2؛ يستخدم محاكي API 35. الجرد ينجح، وبوابة التشغيل
  تنتظر أسرار التوقيع لبناء المضيف الموقّع.
- `tools/ci_m1_ui.sh` — يشغَّل اختبارات الواجهة يدويًا ويجمع الأدلة.
- `tools/ci_test_report.py` — بوابة النتائج وصفحة Summary.
