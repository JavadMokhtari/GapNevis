<div dir="rtl">

# راهنمای توسعه‌دهنده

[English](DEVELOPER.md)

## ساخت

به JDK 17 یا بالاتر، Android SDK، نسخه 28.2.13676358 از NDK و rustup نیاز دارید (نسخه ابزارها در `rust/rust-toolchain.toml` ثابت شده است).

<div dir="ltr">

    cargo install cargo-ndk --version 4.1.2 --locked
    ./gradlew assembleDebug      # installs as a separate "debug" app
    ./gradlew assembleRelease    # unsigned

</div>

## آزمون

<div dir="ltr">

    scripts/fetch-test-model.sh
    (cd rust && cargo test --release --locked)
    ./gradlew testDebugUnitTest
    ./gradlew connectedDebugAndroidTest   # arm64 device

</div>

## امضا

اندروید فایل APK بدون امضا را با پیام «App not installed» رد می‌کند. کلید را یک بار بسازید، در دو جا پشتیبان بگیرید و هرگز در مخزن قرار ندهید:

<div dir="ltr">

    keytool -genkeypair -keystore release.jks -alias dictation -keyalg RSA -keysize 4096 -validity 10000
    base64 -w0 release.jks

</div>

در گیت‌هاب، از مسیر Settings ← Secrets and variables ← Actions، مقدارهای `KEYSTORE_BASE64`، `KEYSTORE_PASSWORD`، `KEY_ALIAS` و در صورت تفاوت با گذرواژه مخزن کلید، `KEY_PASSWORD` را اضافه کنید.

خروجی‌های CI:

- `release-apk`: همین را نصب کنید. اگر نام فایل `TEST-SIGNED` داشته باشد، یعنی کلیدی تنظیم نشده است؛ برای آزمایش مناسب است، نه برای انتشار.
- `release-unsigned-NOT-INSTALLABLE`: برای امضا روی رایانه خودتان.
- `debug-apk`: نسخه آزمایشی. هر اجرا کلید تازه‌ای دارد؛ نسخه قبلی را پیش از نصب حذف کنید.

اندروید به‌روزرسانی با کلید متفاوت را هم نمی‌پذیرد؛ در این حالت ابتدا برنامه قبلی را حذف کنید.

برای امضای محلی از `apksigner` در build-tools نسخه **34.0.0** استفاده کنید، چون F-Droid امضای نسخه‌های ۳۵ به بعد را نمی‌تواند بررسی کند.

## تنظیمات برنامه

- **نام برنامه:** کلید `app_name` در `res/values/strings.xml` و `res/values-fa/strings.xml`، و فایل‌های `title.txt` در `fastlane`.
- **شناسه برنامه** (پیش از نخستین انتشار؛ بعداً تغییر نمی‌کند): `applicationId` در `app/build.gradle.kts`. نام فایل `docs/fdroid/*.yml` را هم عوض کنید. `namespace` را تغییر ندهید.
- **نام توسعه‌دهنده و نشانی مخزن:** فایل `res/values/config.xml`.
- **زبان پیش‌فرض، اندازه و رنگ دکمه:** فایل `Settings.kt`.
- **رنگ‌های پیشنهادی:** متغیر `swatches` در `ui/SettingsScreen.kt`.
- **منبع دانلود:** `ModelSource.DEFAULT`.
- **فهرست بسته‌های زبان:** `scripts/gen-catalog.py` و سپس `scripts/verify-catalog.py`.
- **زبان تازه برای رابط:** فایل `res/values-xx/strings.xml` و افزودن آن به فهرست زبان در `SettingsScreen.kt` و `Onboarding.kt`.

## انتشار نسخه جدید

1. `versionCode` و `versionName` را بالا ببرید.
2. فایل `changelogs/<versionCode>.txt` را برای هر دو زبان اضافه کنید (حداکثر ۵۰۰ نویسه).
3. تغییرها را ثبت کنید، برچسب `v<versionName>` بزنید و آن را push کنید. CI نسخه امضاشده را در Releases منتشر می‌کند.

پیش از هر انتشار، فهرست بررسی روی گوشی را در [نسخه انگلیسی](DEVELOPER.md#before-each-release-check-on-a-device) انجام دهید.

## انتشار در فروشگاه

### پیش‌نیاز

نام و شناسه برنامه را انتخاب کنید (شناسه‌های `org.example` پذیرفته نمی‌شوند)، کلید امضا را بسازید، `config.xml` را پر کنید، اثر انگشت گواهی را در READMEها بنویسید و دست‌کم دو تصویر از برنامه در `phoneScreenshots` بگذارید.

### تأیید هویت توسعه‌دهنده گوگل

دستگاه‌های دارای گواهی گوگل به‌تدریج فقط برنامه‌هایی را نصب می‌کنند که توسعه‌دهنده‌ای تأییدشده ثبتشان کرده باشد. اجرای جهانی از ژانویه ۲۰۲۷ با Google Play و شش فروشگاه دیگر آغاز می‌شود و طی چند ماه به همه روش‌های نصب گسترش می‌یابد. برنامه ثبت‌نشده را همچنان می‌توان با ADB یا مسیر پیشرفته (advanced flow) نصب کرد.

- برای انتشار بیرون از Google Play، در [Android Developer Console](https://android.google.com/developerconsole) شناسه برنامه و کلید خود را ثبت کنید.
- حساب «توزیع محدود» رایگان است، مدرک هویتی دولتی نمی‌خواهد و تا ۵۰ دستگاه را پوشش می‌دهد.

### F-Droid

فایل `docs/fdroid/*.yml` را در شاخه‌ای از مخزن fdroiddata قرار دهید، جاهای خالی را پر کنید، `fdroid lint` و `fdroid build` را اجرا کنید و درخواست ادغام بفرستید.

### Google Play

1. با `./gradlew bundleRelease` فایل AAB بسازید و با `jarsigner` امضا کنید.
2. برنامه را در Play Console بسازید و فرم‌های فروشگاه، رده‌بندی محتوا، سیاست حریم خصوصی و Data safety را کامل کنید.
3. کاربرد Accessibility API را اعلام کنید: یافتن کادر متن فعال و درج متن دیکته‌شده.
4. حساب‌های شخصی تازه باید پیش از انتشار عمومی، آزمون بسته با ۱۲ آزمایشگر و به مدت ۱۴ روز برگزار کنند.

گوگل استفاده از سرویس دسترس‌پذیری را سخت‌گیرانه بررسی می‌کند و تأیید برنامه قطعی نیست.

### Advanced Protection در اندروید ۱۷

این حالت دسترسی برنامه‌هایی را که «ابزار دسترس‌پذیری» اعلام نشده‌اند لغو می‌کند؛ دکمه شناور از کار می‌افتد، اما صفحه «تبدیل گفتار» کار می‌کند. گوگل ابزارهای ورودی صوتی را جزو ابزارهای دسترس‌پذیری می‌داند. اگر برنامه واقعاً برای کسانی طراحی و معرفی می‌شود که تایپ برایشان دشوار است، می‌توانید `android:isAccessibilityTool="true"` را در `res/xml/accessibility_service.xml` قرار دهید. Google Play این ادعا را بررسی می‌کند.

</div>
