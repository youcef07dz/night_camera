<div align="center">

<img src="app/src/main/res/drawable/subframe_icon_fg_1797890946934.jpg" width="92" height="92" alt="SubFrame icon" style="border-radius: 22px;" />

# SubFrame

**Fast Offline Video Player & Automatic Subtitle Generator for Android**  
**مشغّل فيديو سريع بدون إنترنت مع توليد وترجمة الترجمة النصية تلقائياً**

<p>
  <img src="https://img.shields.io/badge/Android-7.0%2B-00E5FF?style=for-the-badge&logo=android&logoColor=000000" alt="Android 7.0+" />
  <img src="https://img.shields.io/badge/Offline%20First-100%25%20Private-0F172A?style=for-the-badge&labelColor=00E5FF" alt="100% Offline" />
  <img src="https://img.shields.io/badge/STT%20Languages-17-1E293B?style=for-the-badge" alt="17 STT Languages" />
  <img src="https://img.shields.io/badge/Translation-24%20Languages-1E293B?style=for-the-badge" alt="24 Translation Languages" />
</p>

<p>
  <a href="#-english"><strong>🇬🇧 English</strong></a>
  &nbsp;&nbsp;•&nbsp;&nbsp;
  <a href="#-العربية"><strong>🇸🇦 العربية</strong></a>
  &nbsp;&nbsp;•&nbsp;&nbsp;
  <a href="#-direct-download"><strong>⬇️ Download APK / تحميل</strong></a>
</p>

<img src="app/src/main/res/drawable/img_empty_cinema_1797890948207.jpg" width="100%" alt="SubFrame Cinema Dark Preview" />

</div>

---

## 🇬🇧 English

**SubFrame** is a lightweight, dark OLED video player for Android (inspired by MX Player) that can **automatically generate subtitles from any video** and **translate them on your phone without internet** — your videos never leave your device.

### ⬇️ Direct Download

> **Not sure which file to pick?**  
> If you bought your phone or tablet in the **last 7–8 years**, just download the **`arm64-v8a`** version below. It is smaller, faster, and works on almost every modern Android device.

| APK File | Best For (Plain English) | File Size | Download |
| :--- | :--- | :---: | :---: |
| **`SubFrame-arm64-v8a.apk`** ⭐ **Recommended** | Almost all modern Android phones & tablets (Samsung, Xiaomi, Pixel, OnePlus, Oppo, Realme, etc.) | Smaller & Faster | [**⬇️ Direct Download**](https://github.com/OWNER/REPO/releases/latest/download/SubFrame-arm64-v8a.apk) |
| **`SubFrame-universal.apk`** | **Safe fallback** — works on *every* Android phone, tablet, or emulator if you have no idea what device type you have | Largest | [**⬇️ Direct Download**](https://github.com/OWNER/REPO/releases/latest/download/SubFrame-universal.apk) |
| **`SubFrame-armeabi-v7a.apk`** | Very old or budget 32-bit Android phones (typically made before 2018) | Small | [**⬇️ Direct Download**](https://github.com/OWNER/REPO/releases/latest/download/SubFrame-armeabi-v7a.apk) |
| **`SubFrame-x86_64.apk`** | Android emulators on PC/Mac, Chromebooks, and Intel-based tablets | Medium | [**⬇️ Direct Download**](https://github.com/OWNER/REPO/releases/latest/download/SubFrame-x86_64.apk) |

<p align="center">
  <a href="https://github.com/OWNER/REPO/releases/latest"><strong>📦 View All Versions on GitHub Releases</strong></a>
</p>

> ℹ️ **Note for repository owner:** After pushing to GitHub, replace `OWNER/REPO` in the links above with your `username/repository` name so every download button works with one click.

---

### 🤔 Which APK Should I Choose? (3-Second Guide)

- **Most phones & tablets (2018 or newer):** Pick **`arm64-v8a`** ⭐.
- **Not sure / don't want to guess:** Pick **`universal`** — it works everywhere, just takes a bit more storage.
- **Very old phone and `arm64-v8a` won't install:** Pick **`armeabi-v7a`**.
- **Using a computer emulator or Chromebook:** Pick **`x86_64`**.

### 📲 How to Install (3 Simple Steps)

1. **Tap a download button** above to save the `.apk` file to your phone.
2. **Open the downloaded file** from your notifications bar or **Files / Downloads** app.
3. If Android asks, enable **"Allow from this source" / "Install unknown apps"**, then tap **Install**.

#### ❓ What if it says "App not installed"?
- Most likely you picked the wrong phone type — download **`SubFrame-universal.apk`** instead.
- Also make sure you have enough free storage space and uninstall any older version signed with a different key.

---

### ✨ Features

- **Ultra-fast OLED Video Player** — Pure `#000000` black interface with electric cyan accents, instant 0ms tap controls, screen lock, rotation toggle, aspect-ratio modes (`FIT`, `CROP`, `FILL`, `16:9`, `4:3`), and playback speed control.
- **Intuitive Swipe Gestures** — Swipe left for **brightness**, swipe right for **volume**, swipe horizontally to **seek**, and double-tap either edge to **skip ±10s**.
- **Smart Auto-Scan Library** — Instantly opens your cached video list while scanning for new videos in the background. Switch freely between **Videos** and **Folders**, search instantly, filter (`All`, `CC`, `New`, `Watching`), and sort ascending/descending by **Date, Title, Duration, Size, Type, or Path**.
- **Offline Speech-to-Text (17 Languages)** — **English** is built in and works immediately. Download **Arabic (MSA & Tunisian)**, French, Spanish, German, Italian, Portuguese, Russian, Turkish, Hindi, Chinese, Japanese, Korean, Dutch, Persian, or Ukrainian **manually** whenever you want.
- **Safe Language Backups** — Downloaded speech models are saved to **`Download/SubFrame/<language>`** so you don't lose them if you uninstall or reinstall the app (also supports manual ZIP restore).
- **Offline Subtitle Translation (24 Languages)** — Manually download on-device **ML Kit** language packs (including Arabic, English, French, Spanish, German, Turkish, Urdu, Persian, and more) to translate subtitles with full **RTL support** and zero internet.
- **Full Subtitle Studio** — Live styled subtitles (size, color, background, position), sync timing offset, interactive transcript jumping, and **SRT import, export, and sharing**.

<details>
<summary><strong>🛠️ For Developers (Build Commands & CI)</strong></summary>

<br />

- **Default single APK (used for local preview/emulators):**
  ```bash
  ./gradlew :app:assembleDebug
  ```
- **Single architecture APK:**
  ```bash
  ./gradlew :app:assembleRelease -PtargetAbi=arm64-v8a
  ```
- **Separate split APKs (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `universal`):**
  ```bash
  ./gradlew :app:assembleRelease -PsplitApks=true
  ```

Each split APK receives a distinct `versionCode` offset (`base * 10 + offset`) via AGP's `androidComponents` API without modifying the default single-APK output path.

The GitHub Actions workflow at `.github/workflows/android-arm64-release.yml` automatically builds all four APKs and attaches them to a GitHub Release with stable filenames (`SubFrame-arm64-v8a.apk`, `SubFrame-armeabi-v7a.apk`, `SubFrame-x86_64.apk`, `SubFrame-universal.apk`).

</details>

---

<div dir="rtl" align="right">

<h2 id="-العربية">🇸🇦 العربية</h2>

**SubFrame** هو مشغّل فيديو خفيف وسريع لأجهزة أندرويد بواجهة سوداء مريحة للعين (OLED)، يتيح لك **توليد الترجمة النصية تلقائياً من أي فيديو** و**ترجمتها مباشرة على هاتفك بدون إنترنت** وبخصوصية كاملة — فيديوهاتك لا تغادر جهازك أبداً.

### ⬇️ التحميل المباشر

> **غير متأكد أي ملف تختار؟**  
> إذا كان هاتفك أو جهازك اللوحي حديثاً (تم شراؤه خلال **آخر 7–8 سنوات**)، حمّل نسخة **`arm64-v8a`** مباشرة. هي الأصغر حجماً والأسرع، وتعمل على أغلب أجهزة أندرويد الحديثة.

| ملف التطبيق (APK) | مناسب لـ (بأسلوب بسيط) | الحجم والسرعة | رابط التحميل |
| :--- | :--- | :---: | :---: |
| **`SubFrame-arm64-v8a.apk`** ⭐ **موصى به** | أغلب هواتف وأجهزة أندرويد الحديثة (سامسونج، شاومي، بيكسل، ون بلس، أوبو، ريلمي...) | أصغر وأسرع | [**⬇️ تحميل مباشر**](https://github.com/OWNER/REPO/releases/latest/download/SubFrame-arm64-v8a.apk) |
| **`SubFrame-universal.apk`** | **خيار آمن للجميع** — يعمل على *كل* أجهزة أندرويد إذا لم تكن تعرف نوع جهازك | الأكبر حجماً | [**⬇️ تحميل مباشر**](https://github.com/OWNER/REPO/releases/latest/download/SubFrame-universal.apk) |
| **`SubFrame-armeabi-v7a.apk`** | الهواتف القديمة جداً أو الاقتصادية (غالباً قبل عام 2018) | صغير | [**⬇️ تحميل مباشر**](https://github.com/OWNER/REPO/releases/latest/download/SubFrame-armeabi-v7a.apk) |
| **`SubFrame-x86_64.apk`** | المحاكيات على الكمبيوتر، وأجهزة كروم بوك (Chromebook)، والتابلت بمعالج Intel | متوسط | [**⬇️ تحميل مباشر**](https://github.com/OWNER/REPO/releases/latest/download/SubFrame-x86_64.apk) |

<p align="center">
  <a href="https://github.com/OWNER/REPO/releases/latest"><strong>📦 عرض جميع الإصدارات على GitHub</strong></a>
</p>

> ℹ️ **ملاحظة لصاحب المستودع:** بعد رفع المشروع على GitHub، استبدل `OWNER/REPO` في الروابط أعلاه باسم حسابك والمستودع لتعمل أزرار التحميل المباشر بنقرة واحدة.

---

### 🤔 أي نسخة APK أختار؟ (دليل سريع في 3 ثوانٍ)

- **أغلب الهواتف والتابلت الحديثة (2018 وأحدث):** اختر **`arm64-v8a`** ⭐.
- **لا تعرف نوع جهازك ولا تريد التخمين:** اختر **`universal`** — تعمل على أي جهاز لكن بحجم ملف أكبر قليلاً.
- **هاتف قديم جداً ولم تعمل نسخة `arm64-v8a`:** اختر **`armeabi-v7a`**.
- **تستخدم محاكي أندرويد على الكمبيوتر أو Chromebook:** اختر **`x86_64`**.

### 📲 طريقة التثبيت (3 خطوات بسيطة)

1. **اضغط على زر التحميل** بالأعلى لحفظ ملف `.apk` على جهازك.
2. **افتح الملف بعد اكتمال التحميل** من شريط الإشعارات أو تطبيق **الملفات / التنزيلات**.
3. إذا طلب منك النظام الإذن، فعّل خيار **«السماح من هذا المصدر / تثبيت التطبيقات غير المعروفة»** ثم اضغط **تثبيت**.

#### ❓ ماذا أفعل إذا ظهرت رسالة «التطبيق غير مثبت»؟
- غالباً اخترت نسخة غير متوافقة مع نوع هاتفك — جرّب تحميل نسخة **`SubFrame-universal.apk`**.
- تأكد أيضاً من وجود مساحة تخزين كافية، وإذا كان لديك إصدار قديم موقّع بمفتاح مختلف فاحذفه أولاً ثم ثبّت الجديد.

---

### ✨ أبرز المميزات

- **مشغّل فيديو فائق السرعة بواجهة OLED** — شاشة سوداء بالكامل `#000000` مع استجابة فورية لعناصر التحكم، قفل الشاشة، تدوير العرض، أوضاع أبعاد متعددة (`FIT`, `CROP`, `FILL`, `16:9`, `4:3`)، والتحكم بسرعة التشغيل.
- **إيماءات لمس ذكية** — اسحب يساراً لـ**السطوع**، ويميناً لـ**الصوت**، وأفقياً لـ**التقديم والترجيع**، واضغط مرتين على أي جانب للقفز **±10 ثوانٍ**.
- **فحص تلقائي وذاكرة تخزين مؤقتة** — يعرض قائمة الفيديوهات فوراً من الذاكرة المؤقتة أثناء البحث عن الملفات الجديدة في الخلفية. يمكنك التبديل بين **الفيديوهات** و**المجلدات**، والبحث والتصفية، والترتيب تصاعدياً أو تنازلياً حسب **التاريخ، العنوان، المدة، الحجم، الصيغة، أو المسار**.
- **تحويل الكلام إلى نص بدون إنترنت (17 لغة)** — اللغة **الإنجليزية** مدمجة وجاهزة فوراً، ويمكنك تحميل **العربية (الفصحى واللهجة التونسية)**، الفرنسية، الإسبانية، الألمانية، الإيطالية، البرتغالية، الروسية، التركية، الهندية، الصينية، اليابانية، الكورية، الهولندية، الفارسية، والأوكرانية **يدوياً** متى أردت.
- **حفظ دائم للغات** — تُحفظ حزم اللغات المحمّلة في المجلد **`Download/SubFrame/<lang>`** حتى لا تفقدها عند حذف التطبيق أو إعادة تثبيته، مع دعم الاستعادة من ملف ZIP.
- **ترجمة النصوص بدون إنترنت (24 لغة)** — حمّل حزم الترجمة (ML Kit) يدوياً لترجمة الترجمة النصية مباشرة على الهاتف بما فيها العربية مع **دعم كامل لاتجاه الكتابة من اليمين إلى اليسار (RTL)**.
- **تحكم كامل بالترجمة** — تخصيص الحجم واللون والخلفية والموقع، ضبط تزامن الوقت، القفز من قائمة النص، و**استيراد وتصدير ومشاركة ملفات SRT**.

</div>

---

<div align="center">

<sub>Built with Kotlin, Jetpack Compose, Media3 (ExoPlayer), Vosk & ML Kit • 100% On-Device Privacy</sub>

</div>
