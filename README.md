# Marko (Ovoz AI)

Oʻzbekcha ovozli yordamchi va Smart Lock (ovozli parol, barmoq izi, grafik kalit, PIN). Android 8.0+.

## Yordamchi
- Internetsiz buyruqlar (`Commands.kt`): budilnik, taymer, qoʻngʻiroq, ilova ochish, chiroq, ovoz balandligi, xotira, batareya, vaqt, sana. Ob-havo va qidiruvga internet kerak.
- Kengaytirilgan buyruqlar (`Phrases.kt`): eslatma, qayd, SMS/Telegram xabari tayyorlash, hisob-kitob, valyuta kursi (cbu.uz), kun xulosasi, xarita, musiqa, tebranish rejimi, telefonni qulflash. “X va Y” bitta gapda bir nechta buyruq.
- Xabar va qoʻngʻiroqni ilova oʻzi yubormaydi: oxirgi tugmani doim foydalanuvchi bosadi.
- Qolgan hamma gap tanlangan AI ga boradi: Qwen, DeepSeek, Gemini, OpenAI yoki OpenAI ga mos boshqa manzil. AI telefon amalini ham soʻrashi mumkin ("BUYRUQ: …"), uni yana `Commands.kt` tekshiradi.
- Nutqni tanish: telefon (Google), Azure Speech yoki Gemini. Gapirish: telefon ovozi yoki Azure (Madina, Sardor).
- API kalitlar kodda yoʻq: foydalanuvchi kiritadi, Android Keystore bilan shifrlanadi.
- “Hi Marko” chaqiruvi (`Wake.kt`): sherpa-onnx kalit soʻz modeli telefonda, internetsiz ishlaydi. Foydalanuvchi 4 marta aytib oʻz talaffuzini oʻrgatadi. Faqat ekran yoniq paytda tinglaydi; telefon qayta yongach bir marta bosish kerak (Android cheklovi). Model va kutubxona birinchi yigʻishda yuklanadi.
- Standart yordamchi: ACTION_ASSIST orqali. VoiceInteractionService ataylab ishlatilmagan, u telefondagi nutq xizmatini ham almashtirib yuborardi.

## Yigʻish
Android Studio’da oching yoki: `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`
Testlar: `./gradlew testDebugUnitTest`; telefonda toʻliq oqim: `app/src/androidTest` (`Drive`, emulyator uchun `-Px86`, ilova maʼlumotlarini TOZALAYDI)

## Tuzilishi
| Fayl | Vazifasi |
|---|---|
| `AssistActivity.kt` | Bosh sahifa: suhbat, mikrofon, tezkor tugma |
| `Commands.kt`, `Actions.kt` | Buyruqni tushunish va bajarish |
| `Phrases.kt`, `Notes.kt` | Kengaytirilgan buyruqlar; eslatma va qaydlar |
| `Ai.kt`, `Speaker.kt` | AI, bulutli nutq, ob-havo, ovozli javob |
| `UzText.kt` | Eshitilgan iborani solishtirish: lotin/kirill, oʻ/gʻ, raqamlar, mayda xatolar |
| `Voice.kt` | uz-UZ nutqni tanish (SpeechRecognizer yoki bulut) |
| `LockService.kt` | Ekran oʻchganda qulflash, qalqon oynasi, qayta yonganda tiklash |
| `LockActivity.kt` | Qulf ekrani |
| `MainActivity.kt` | Sozlamalar va birinchi sozlash |
| `Store.kt` | Saqlash: PIN/kalit/javob PBKDF2 xesh, ibora Keystore bilan shifrlangan |
| `Views.kt` | Mavzular, jonli fon, soat, klaviatura, grafik kalit |

## Cheklovlar
- Faqat 64-bitli (arm64) telefonlar.
- Ibora tekshiriladi, ovoz egasi emas: parolni bilgan boshqa odam ham ocha oladi.
- Ovozni tanish uchun internet va Google ilovasi (yoki Azure/Gemini kaliti) kerak. Internetsiz PIN, kalit yoki barmoq izi ishlaydi.
- Bu ilova tizim qulfining oʻrnini toʻliq bosmaydi: xavfsiz rejimda (safe mode) u ishga tushmaydi, qoʻngʻiroq paytida va
  112 tugmasidan keyin 20 soniyagacha qulf ochiq turadi. Muhim maʼlumotlar uchun tizim qulfini ham yoqing.
- Imzo kaliti (`app/debug.keystore`) repoga qoʻshilmagan. Oʻrnatilgan APK ustiga yangilash uchun oʻsha faylni `app/` ga qoʻying. Google Play uchun alohida kalit kerak.
