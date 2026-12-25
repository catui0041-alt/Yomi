# توقيع إصدار Yomi

## الهوية

شهادة release العامة محفوظة في [`yomi-release-cert.pem`](yomi-release-cert.pem).

- **Subject**: `CN=Yomi, OU=Release, O=Yomi, L=Local, ST=Local, C=SA`
- **SHA-256 fingerprint**:
  `4B:E8:D1:47:37:11:01:BE:AE:7C:25:02:B1:D5:1A:46:30:CC:83:53:39:F5:30:F6:F6:AB:43:23:24:FA:B3:09`
- **الخوارزمية**: RSA 4096، صلاحية 10000 يوم.

## أين المفتاح؟

المفتاح الخاص **ليس في git** ولا في أي ملف داخل المستودع. `.gitignore` يحجب
`*.jks` و`*.keystore` و`keystore.properties`.

**الحالة المتحققة في 2026-12-25:** الأسرار الأربعة **غير مضافة** إلى المستودع
الحالي `catui0041-alt/Yomi` (`gh secret list` فارغ)؛ لذلك تفشل مهمة الإصدار
الموقّع عند `Verify signature` بغياب `app-release.apk`، وتفشل مهمة المحاكي في
`compatibility.yml` عند بناء المضيف الموقّع. لا يوجد APK موقّع جديد حتى تُضاف.
أضفها من Settings ← Secrets and variables ← Actions (أو `gh secret set`) دون
إرسال قيمها في المحادثة أو السجلات:

الأسماء والقيم المطلوبة في GitHub Actions secrets لهذا المستودع:

| Secret | المحتوى |
|---|---|
| `YOMI_KEYSTORE_BASE64` | ملف keystore كامل بترميز Base64 |
| `YOMI_KEYSTORE_PASSWORD` | كلمة سر الـkeystore |
| `YOMI_KEY_ALIAS` | اسم المفتاح داخل الـkeystore |
| `YOMI_KEY_PASSWORD` | كلمة سر المفتاح |

الـkeystore من نوع PKCS12، لذا كلمتا الـstore والمفتاح متطابقتان بالضرورة؛
غياب أحدهما أو اختلافهما يفشل `packageRelease`.

يُفكّ الـkeystore داخل runner مؤقتًا (`RUNNER_TEMP`)، ويُحذف في خطوة `always()`.
كلمات السر تُمرّر كمتغيرات بيئة لخطوة Gradle فقط، ولا تُطبع في السجل.

## كيف يُبنى الإصدار؟

لا يُبنى على الهاتف. عند كل `push` إلى `main`:

1. وظيفة `Unit tests (release)` تشغّل `:core:domain:test` و`:core:data:testReleaseUnitTest`
   و`:app:testReleaseUnitTest` وترفع تقرير الاختبارات. لا تبني APK debug.
2. وظيفة `Signed release APK (R8)` تفكّ الـkeystore، تشغّل
   `:app:assembleRelease`، ثم تتحقق بـ:

   ```bash
   apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
   ```

   ولا ترفع الأثر `yomi-release-apk` إلا بعد نجاح التحقق.

AGP 9 لا ينشئ اختبارات host لغير build type المختبر افتراضيًا. لذلك
`gradle.properties` يضبط:

```properties
android.onlyEnableUnitTestForTheTestedBuildType=false
```

فتعمل `testReleaseUnitTest` بلا بناء APK debug.

في المستودع الحالي `catui0041-alt/Yomi` لم ينجح بناء موقّع بعد؛ السبب غياب
الأسرار الأربعة أعلاه. التشغيلات التالية تاريخية (على المستودع السابق):

run [`40086932160`](https://github.com/PanditJi-9/yomi/actions/runs/40086932160)
على `63e861e`، أثر بحجم **2,597,341 بايت (2.48 MiB)**، وشهادة V2 SHA-256
`4be8d147371101beae7c2502b1d51a4630cc835339f530f6f6ab432324fab309`.

أحدث تشغيل لخط الأساس: run
[`40089925319`](https://github.com/PanditJi-9/yomi/actions/runs/40089925319)
على `2758a0e`، ناجح، **60/60** اختبارًا، وتوقيع V2 بالبصمة نفسها. أثر
`yomi-release-apk` في هذا التشغيل بحجم **4,263,851 بايت** وSHA-256
`d835b789c415749e439396067c18c1f25f817f2a790ae41f9ed4f33441380e5c`؛
فرق الحجم عن التشغيل السابق غير مفسّر بعد ولا يُستخدم دليلًا على الميزات.

أحدث تشغيل بعد M1: run
[`40092968604`](https://github.com/PanditJi-9/yomi/actions/runs/40092968604)
على `d3d83c9`، ناجح، **62/62** اختبارًا، وتوقيع V2 بالبصمة نفسها. أثر
`yomi-release-apk` بحجم **4,358,451 بايت** وSHA-256
`db0efd7fec3783f446123aef4a8c5ab78f4c078a38718f9a7c2b83617a0f85e6`.
زيادة الحجم متوقعة مبدئيًا بعد إضافة موارد عربية وشاشات، وليست دليلًا على
ميزات جديدة. يبقى عدم تفسير فرق `40086932160`→`40089925319` قائمًا.

لتنزيل الإصدار الموقّع:

```bash
gh run download <run-id> -n yomi-release-apk -D /tmp/yomi-release
apksigner verify --print-certs /tmp/yomi-release/app-release.apk
```

## عند الدوران أو الفقدان

GitHub Secrets لا يمكن قراءتها بعد حفظها. إذا فُقد المفتاح:

1. يُنشأ keystore جديد بنفس الاسم/الخوارزمية (أو أقوى).
2. تُحدَّث الأسرار الأربعة والشهادة `docs/yomi-release-cert.pem` والبصمة هنا.
3. يُوثَّق السبب في `CHANGELOG.md`.
4. توقيع APK الجديد سيتغيّر؛ أي تثبيت فوق نسخة قديمة يحتاج إزالة التطبيق أولًا
   إن اختلف مفتاح التوقيع. هذا قرار مالك المشروع لا يُتخذ صامتًا.
