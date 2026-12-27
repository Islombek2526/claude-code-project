package uz.ovozliqulf

import org.junit.Assert.*
import org.junit.Test

class CommandsTest {
    private fun t(s: String, c: Cmd?) = assertEquals(s, c, Commands.parse(s))
    @Test fun alarms() {
        t("Ertaga soat yettida meni uygʻot", Cmd.Alarm(7, 0, true)); t("Soatni 7 ga budilnik qil", Cmd.Alarm(7, 0, false))
        t("soat 7:30 ga budilnik", Cmd.Alarm(7, 30, false)); t("yetti yarimda uyg'ot", Cmd.Alarm(7, 30, false))
        t("Эртага соат олтида мени уйғот", Cmd.Alarm(6, 0, true)); t("kechqurun soat 8 ga budilnik qo'y", Cmd.Alarm(20, 0, false))
        t("soat o'n birga budilnik", Cmd.Alarm(11, 0, false)); t("soat yigirma ikki o'ttiz beshga budilnik", Cmd.Alarm(22, 35, false)); t("soat 99 ga budilnik", null)
    }
    @Test fun timers() { t("10 daqiqaga taymer qo'y", Cmd.Timer(600)); t("besh minutdan keyin eslat", Cmd.Timer(300)); t("o'ttiz soniyaga taymer", Cmd.Timer(30)); t("999999999 soatga taymer", null) }
    @Test fun calls() { t("Onamga qoʻngʻiroq qil", Cmd.Call("onam")); t("Aziz akaga telefon qil", Cmd.Call("aziz aka")); t("+998 90 123 45 67 ga qo'ng'iroq qil", Cmd.Call("+998901234567")) }
    @Test fun phone() {
        t("Bluetooth'ni yoq", Cmd.Panel("bluetooth")); t("Wi-Fi ni yoqing", Cmd.Panel("wifi")); t("chiroqni yoq", Cmd.Torch(true)); t("chiroqni o'chir", Cmd.Torch(false))
        t("Telefonimda qancha xotira qoldi?", Cmd.Storage); t("batareya necha foiz", Cmd.Battery); t("ovozni balandlat", Cmd.Volume(true)); t("ovozni pasaytir", Cmd.Volume(false))
        t("soat necha bo'ldi", Cmd.Time); t("bugun qaysi kun", Cmd.Date)
    }
    @Test fun apps() { t("YouTube'ni och", Cmd.OpenApp("youtube")); t("Salom, Ovoz AI, Telegramni oching", Cmd.OpenApp("telegram")); t("Google Play ilovasini och", Cmd.OpenApp("google play")) }
    @Test fun wakeName() { t("Hi Marko, YouTube'ni och", Cmd.OpenApp("youtube")); t("Hay Marko chiroqni yoq", Cmd.Torch(true)); t("Marko soat necha bo'ldi", Cmd.Time); t("Hi Marko", null)
        assertTrue(WakeModel.usable(listOf("h", "ái", "m", "ǎ", "g", "ǒu"))); assertFalse(WakeModel.usable(listOf("h", "ái", "m", "ǎ"))) }
    @Test fun weather() { t("Bugun ob-havo qanday?", Cmd.Weather("", false)); t("Ertaga Samarqandda ob-havo qanday", Cmd.Weather("samarqand", true)) }
    @Test fun toAi() { for (s in listOf("Bu gapni rus tiliga tarjima qil", "Menga savolga javob ber", "Bluetooth nima?", "Oʻzbekiston poytaxti qayer?", "Amir Temur kim boʻlgan", "Eshikni kim ochgan", "qahva uchun suv necha gradus")) t(s, null) }
    @Test fun names() {
        val l = listOf("Aziz aka", "Oyijon", "YouTube", "Telegram", "Xarita")
        assertEquals(2, Commands.best("yutub", l)); assertEquals(3, Commands.best("telegrm", l)); assertEquals(0, Commands.best("aziz", l)); assertEquals(-1, Commands.best("spotify", l))
        assertTrue(Commands.contactQueries("onam").any { Commands.best(it, l) == 1 })
    }
    @Test fun endpoint() {
        val e = Endpointer(); repeat(10) { assertFalse(e.add(100.0)) }; repeat(15) { assertFalse(e.add(3000.0)) }
        var n = 0; while (!e.add(120.0)) n++; assertTrue(e.spoke); assertTrue(n in 8..14)
        val s = Endpointer(); var k = 0; while (!s.add(150.0)) k++; assertFalse(s.spoke); assertTrue(k < 61)
    }
}
