# توقيع إصدار Yomi

## الهوية

شهادة release العامة محفوظة في [`yomi-release-cert.pem`](yomi-release-cert.pem).

- **Subject**: `CN=Yomi, OU=Release, O=Yomi, L=Local, ST=Local, C=SA`
- **SHA-256 fingerprint**:
  `F2:68:0E:12:F7:15:CD:A1:F3:FE:48:5C:3F:A0:CD:7F:CB:15:C3:B6:58:22:EE:78:80:2A:A7:10:6B:A6:90:8C`
- **الخوارزمية**: RSA 4096، صلاحية 10000 يوم.

## أين المفتاح؟

المفتاح الخاص **ليس في git** ولا في أي ملف داخل المستودع. `.gitignore` يحجب
`*.jks` و`*.keystore` و`keystore.properties`. المفتاح وكلماته محفوظة في
GitHub Actions secrets لهذا المستودع:

| Secret | المحتوى |
|---|---|
| `YOMI_KEYSTORE_BASE64` | ملف keystore كامل بترميز Base64 |
| `YOMI_KEYSTORE_PASSWORD` | كلمة سر الـkeystore |
| `YOMI_KEY_ALIAS` | اسم المفتاح داخل الـkeystore |
| `YOMI_KEY_PASSWORD` | كلمة سر المفتاح |

يُفكّ الـkeystore داخل runner مؤقتًا (`RUNNER_TEMP`)، ويُحذف في خطوة `always()`.
كلمات السر تُمرّر كمتغيرات بيئة لخطوة Gradle فقط، ولا تُطبع في السجل.

## كيف يُبنى الإصدار؟

لا يُبنى على الهاتف. عند كل `push` إلى `main`:

1. وظيفة `Unit tests (release)` تشغّل `:app:testReleaseUnitTest` وترفع تقرير
   الاختبارات. لا تبني APK debug.
2. وظيفة `Signed release APK (R8)` تفكّ الـkeystore، تشغّل
   `:app:assembleRelease`، ثم تتحقق بـ:

   ```bash
   apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
   ```

   ولا ترفع الأثر `yomi-release-apk` إلا بعد نجاح التحقق.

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
