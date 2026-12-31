package uz.ovozliqulf

import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar

class PhrasesTest {
    private fun t(s: String, c: Cmd?) = assertEquals(s, c, Commands.parse(s))
    private fun r(text: String, sec: Long = 0, day: Int? = null, week: Int? = null, hour: Int? = null, minute: Int = 0, part: Int = 0) = Cmd.Remind(text, sec, day, week, hour, minute, part)
    @Test fun remind() {
        t("Soat 6 da non olishni eslat", r("Non olish", hour = 6)); t("Hi Marko, ertaga soat 7:30 da doʻxtirga borishni eslat", r("Doʻxtirga borish", day = 1, hour = 7, minute = 30))
        t("20 daqiqadan keyin dori ichishni eslat", r("Dori ichish", 1200)); t("bir yarim soatdan keyin Azizga telefon qilishni eslatib qo'y", r("Azizga telefon qilish", 5400))
        t("yarim soatdan so'ng choyni eslat", r("Choy", 1800)); t("1 soat 20 daqiqadan keyin kirni olishni eslat", r("Kirni olish", 4800))
        t("kechqurun soat sakkiz yarimda 2 ta non olishni eslat", r("2 ta non olish", hour = 8, minute = 30, part = 2)); t("dushanba kuni soat 10 da majlisni eslat", r("Majlis", week = 1, hour = 10))
        t("3 kundan keyin kommunal toʻlovni eslat", r("Kommunal toʻlov", day = 3)); t("Эртага соат олтида нон олишни эслат", r("Нон олиш", day = 1, hour = 6)); t("Eslatma: ertaga soat 5 da majlis", r("Majlis", day = 1, hour = 5))
        assertTrue(Commands.parse("Non olishni eslat") is Cmd.Say); t("besh minutdan keyin eslat", Cmd.Timer(300)); t("Bu qoʻshiq menga bolaligimni eslatadi", null)
    }
    @Test fun times() {
        fun c(d: Int, h: Int, m: Int = 0) = Calendar.getInstance().apply { clear(); set(2026, 11, d, h, m) } // 2026-12-31 payshanba
        fun at(x: Cmd.Remind, now: Calendar, e: Calendar?) = assertEquals("$x", e?.time, Phrases.time(x, now)?.let { java.util.Date(it) })
        at(r("", hour = 6), c(31, 10), c(31, 18)); at(r("", hour = 6), c(31, 5), c(31, 6)); at(r("", hour = 6), c(31, 20), c(32, 6)); at(r("", hour = 6, part = 1), c(31, 10), c(32, 6))
        at(r("", day = 1, hour = 7, minute = 30), c(31, 10), c(32, 7, 30)); at(r("", day = 0, hour = 9, part = 1), c(31, 10), null); at(r("", week = 1, hour = 10), c(31, 10), c(35, 10)); at(r("", week = 4, hour = 9), c(31, 10), c(38, 9))
        at(r("", day = 3), c(31, 10), c(34, 9)); at(r("", hour = 12, part = 3), c(31, 10), c(32, 0)); at(r("", sec = 60), c(31, 10), c(31, 10, 1))
    }
    @Test fun notes() {
        t("Eslab qol: mashina kaliti stol tortmasida", Cmd.Note("Mashina kaliti stol tortmasida")); t("Wi-Fi paroli olma123 deb yozib qo'y", Cmd.Note("Wi-Fi paroli olma123")); t("Xarid roʻyxatiga non va sut qoʻsh", Cmd.Note("Xarid: non va sut"))
        t("Eslatmalarni koʻrsat", Cmd.ShowNotes); t("Nimalarni eslab qolding?", Cmd.ShowNotes); assertTrue(Commands.parse("eslab qol") is Cmd.Say); t("Tez eslab qolish uchun nima qilish kerak", null)
    }
    @Test fun messages() {
        t("Azizga sms yoz: kech qolaman, kutma", Cmd.Message("aziz", "Kech qolaman, kutma", "sms")); t("Aziz akaga men yoʻldaman deb sms yubor", Cmd.Message("aziz aka", "Men yoʻldaman", "sms"))
        t("Onamga telegramdan yetib keldim deb yoz", Cmd.Message("onam", "Yetib keldim", "telegram")); t("Onamga sms yoz", Cmd.Message("onam", "", "sms"))
        t("Menga chiroyli sms yozib ber", null); t("Azizga tugʻilgan kun tabrigi xabarini yoz", null); t("Telegramni och", Cmd.OpenApp("telegram"))
    }
    @Test fun calc() {
        fun a(s: String, v: String) = t(s, Cmd.Say("Javob: $v."))
        a("25 karra 4", "100"); a("yigirma beshni toʻrtga koʻpaytir", "100"); a("100 ni 8 ga boʻl", "12,5"); a("100 dan 30 ni ayir", "70"); a("30 ni 100 dan ayir", "70"); a("200 ning 15 foizi qancha", "30")
        a("1 200 000 ga 300 ming qoʻsh", "1 500 000"); a("12*5+3", "63"); a("2+2*2=", "6"); a("bir ming ikki yuzga oʻttizni qoʻsh", "1 230"); a("5-8", "minus 3"); t("10/0", Cmd.Say("Nolga boʻlib boʻlmaydi."))
        for (s in listOf("2,5 karra 4", "ikki karra ikki nega toʻrt", "2 kishi 3 kunda ishni bitirsa necha kun", "batareya 7:30")) t(s, null)
    }
    @Test fun rates() {
        t("Dollar kursi qancha?", Cmd.Rate("USD", 1, false)); t("100 dollar necha soʻm", Cmd.Rate("USD", 100, false)); t("ikki yuz ming soʻm necha dollar", Cmd.Rate("USD", 200000, true)); t("Valyuta kursi", Cmd.Rate("", 1, false))
        t("iPhone 17 necha dollar", null); t("Dollar tarixi haqida ayt", null)
    }
    @Test fun others() {
        t("Musiqani toʻxtat", Cmd.Media("pause")); t("keyingi qoʻshiq", Cmd.Media("next")); t("Ozodbek Nazarbekov qoʻshigʻini qoʻy", Cmd.Song("Ozodbek Nazarbekov")); t("Bir qoʻshiq aytib ber", null)
        t("Chorsu bozoriga yoʻl koʻrsat", Cmd.Route("Chorsu bozori")); t("Eng yaqin dorixona qayerda", Cmd.Route("dorixona")); t("Toshkentdan Samarqandga qanday boraman", Cmd.Route("Samarqand")); t("Hayotda toʻgʻri yoʻlni qanday topaman", null)
        t("Telefonni ovozsiz qil", Cmd.Ringer(false)); t("Tebranish rejimini oʻchir", Cmd.Ringer(true)); t("Telefonni qulfla", Cmd.Lock); t("Nimalar qila olasan?", Cmd.Help); t("Xayrli tong", Cmd.Brief)
    }
    @Test fun questionsGoToAi() {
        for (s in listOf("Dollar kursi nega oshdi", "Musiqa nima", "Qoʻshiq qanday yoziladi", "Musiqani toʻxtatma", "Xabarlar nima deydi", "Mening ismim Aziz", "Menga ertak aytib ber", "Yoʻl harakati qoidalari qanday", "Eng yaqin yulduz qayerda",
            "Nima uchun osmon koʻk", "Ikki yarim yil necha oy", "Oʻzbekistonda nechta viloyat bor", "Menga 5 ta kitob tavsiya qil", "Telefon qachon ixtiro qilingan", "Qanday qilib tez uxlash mumkin", "Bugun kechqurun nima pishirsam boʻladi", "Smart Lock nima")) t(s, null)
        assertTrue(Commands.parse("10 daqiqadan keyin musiqani toʻxtat") is Cmd.Say); assertTrue(Commands.parse("yarim soatdan keyin chiroqni oʻchir") is Cmd.Say)
    }
    @Test fun several() {
        assertEquals(listOf(Cmd.Torch(true), Cmd.OpenApp("telegram")), Commands.parseAll("Telegramni och va chiroqni yoq")); assertEquals(1, Commands.parseAll("Soat 6 da non va sut olishni eslat").size)
        assertEquals(emptyList<Cmd>(), Commands.parseAll("Navoiy va Bobur kim boʻlgan")); assertEquals(listOf(Cmd.Alarm(7, 0, false), Cmd.Volume(false)), Commands.parseAll("soat 7 ga budilnik qoʻy va ovozni pasaytir"))
    }
}
