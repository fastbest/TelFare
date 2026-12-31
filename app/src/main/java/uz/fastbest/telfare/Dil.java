package uz.fastbest.telfare;

import android.content.Context;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Basit dil desteği: Türkçe (asıl) ve Rusça. Ayar: "oto" (telefon dili), "tr", "ru". */
public final class Dil {
    private static boolean ru = false;
    private static final Map<String, String> RU = new HashMap<>();

    private Dil() {
    }

    public static void ayarla(Context c) {
        String secim = c.getSharedPreferences("telfare", Context.MODE_PRIVATE).getString("dil", "oto");
        if ("ru".equals(secim)) ru = true;
        else if ("tr".equals(secim)) ru = false;
        else ru = "ru".equals(Locale.getDefault().getLanguage());
    }

    public static String t(String tr) {
        if (!ru) return tr;
        String r = RU.get(tr);
        return r == null ? tr : r;
    }

    private static void k(String tr, String ru) {
        RU.put(tr, ru);
    }

    static {
        // Touchpad
        k("Parmağınızı kaydırın", "Проведите пальцем");
        k("Dokun: sol tık · Çift dokun-tut: sürükle", "Касание: левый клик · Двойное касание-удержание: перетащить");
        k("2 parmak: sağ tık / kaydır / yakınlaştır", "2 пальца: правый клик / прокрутка / масштаб");
        // Ana ekran
        k("Sol", "Левая");
        k("Sağ", "Правая");
        k("Buraya yazın, bilgisayara gider", "Пишите здесь — текст уйдёт на компьютер");
        k("Bağlı değil", "Не подключено");
        // Bağlantı
        k("Nasıl bağlanılsın?", "Как подключиться?");
        k("Wi-Fi ile (TelFare-PC programı gerekir)", "Через Wi-Fi (нужна программа TelFare-PC)");
        k("Bluetooth ile (program gerekmez)", "Через Bluetooth (программа не нужна)");
        k("Bilgisayara bağlan", "Подключение к компьютеру");
        k("Bilgisayarda TelFare-PC programını açın. Telefon ve bilgisayar aynı Wi-Fi'da olmalı.\n\nAranıyor…",
                "Откройте на компьютере программу TelFare-PC. Телефон и компьютер должны быть в одной сети Wi-Fi.\n\nПоиск…");
        k("veya IP yazın (örn. 192.168.1.5)", "или введите IP (напр. 192.168.1.5)");
        k("Bağlan", "Подключить");
        k("Tekrar ara", "Искать снова");
        k("Kapat", "Закрыть");
        k("Tamam", "ОК");
        k("Bulunan bilgisayarlar — dokunun:", "Найденные компьютеры — нажмите:");
        k("Aranıyor…", "Поиск…");
        k("Bilgisayar bulunamadı.\n• TelFare-PC açık mı?\n• Aynı Wi-Fi'da mısınız?\n• Windows güvenlik duvarı izni verildi mi?\nIP'yi aşağıya elle de yazabilirsiniz (PC programı gösterir).",
                "Компьютер не найден.\n• Открыта ли TelFare-PC?\n• Вы в одной сети Wi-Fi?\n• Разрешён ли доступ в брандмауэре Windows?\nIP можно ввести вручную ниже (его показывает программа на ПК).");
        k("Bağlanılıyor: ", "Подключение: ");
        k("Laptop bekleniyor…", "Ожидание ноутбука…");
        k("Parlaklık için Wi-Fi bağlantısı ve TelFare-PC gerekir", "Для яркости нужен Wi-Fi и программа TelFare-PC");
        k("Dosya göndermek için Wi-Fi bağlantısı ve TelFare-PC gerekir", "Для отправки файлов нужен Wi-Fi и программа TelFare-PC");
        k("Laptopa gönderilecek dosya", "Файл для отправки на ноутбук");
        // Bluetooth
        k("Bluetooth fare", "Bluetooth-мышь");
        k("Bluetooth izni verilmedi, sadece Wi-Fi çalışacak", "Разрешение Bluetooth не дано, будет работать только Wi-Fi");
        k("Bluetooth fare için Android 9 veya üstü gerekir. Wi-Fi ile bağlanabilirsiniz.",
                "Для Bluetooth-мыши нужен Android 9 или новее. Можно подключиться через Wi-Fi.");
        k("Bluetooth izni kapalı", "Разрешение Bluetooth выключено");
        k("Ayarlar → Uygulamalar → TelFare → İzinler → \"Yakındaki cihazlar\" iznini açın.",
                "Настройки → Приложения → TelFare → Разрешения → включите «Устройства поблизости».");
        k("Ayarları aç", "Открыть настройки");
        k("\"Yakındaki cihazlar\" iznine İzin ver deyip tekrar deneyin", "Разрешите «Устройства поблизости» и попробуйте снова");
        k("Telefonun Bluetooth'unu açın", "Включите Bluetooth на телефоне");
        k("Durum: ", "Статус: ");
        k("\n\nEşleşmiş bilgisayar yok.", "\n\nНет сопряжённых компьютеров.");
        k("\n\nİlk kez: \"Görünür yap\"a basın, sonra laptopta Ayarlar → Bluetooth → Cihaz ekle → bu telefonu seçin.\n\nEşleşmiş cihazlardan laptopunuzu seçin:",
                "\n\nВпервые: нажмите «Сделать видимым», затем на ноутбуке Параметры → Bluetooth → Добавить устройство → выберите этот телефон.\n\nВыберите ноутбук из сопряжённых устройств:");
        k("Görünür yap", "Сделать видимым");
        k("Bu telefonda Bluetooth bulunamadı.", "На этом телефоне нет Bluetooth.");
        k("Bu telefon Bluetooth fare özelliğini desteklemiyor (üretici kapatmış). Wi-Fi ile kullanın.",
                "Этот телефон не поддерживает режим Bluetooth-мыши (отключено производителем). Используйте Wi-Fi.");
        k("Bluetooth başlatılamadı: ", "Не удалось запустить Bluetooth: ");
        k("Bluetooth fare kaydı yapılamadı. Başka bir uygulama (ör. başka bir fare/klavye uygulaması) kullanıyor olabilir; onu kapatıp TelFare'ı yeniden açın.",
                "Не удалось зарегистрировать Bluetooth-мышь. Возможно, её занимает другое приложение (мышь/клавиатура); закройте его и снова откройте TelFare.");
        k("Bluetooth fare kaydı yapılamadı: ", "Не удалось зарегистрировать Bluetooth-мышь: ");
        k("Bluetooth fare için Android 9 veya üstü gerekir.", "Для Bluetooth-мыши нужен Android 9 или новее.");
        k("Bluetooth başlatılıyor…", "Запуск Bluetooth…");
        k("Telefonun Bluetooth'u kapalı. Açın.", "Bluetooth на телефоне выключен. Включите его.");
        k("Bağlı: ", "Подключено: ");
        k("Hazır ✓ (laptoptan bağlanması bekleniyor)", "Готово ✓ (ожидание подключения ноутбука)");
        k("Bluetooth fare hazırlanıyor…", "Подготовка Bluetooth-мыши…");
        // Dosya
        k("Gönderiliyor", "Отправка");
        k("Gönderilemedi: ", "Не удалось отправить: ");
        k("Gönderildi ✓", "Отправлено ✓");
        k("dosya", "файлов");
        k("İndirilenler/TelFare", "Загрузки/TelFare");
        k("Gönderilen dosya", "Отправлено файлов");
        // Laptop ekranı
        k("Laptop ekranına bağlanılıyor…", "Подключение к экрану ноутбука…");
        k("Laptopta çıkan soruda Evet'e basın", "Нажмите «Да» в вопросе на ноутбуке");
        k("Laptopta yeni TelFare-PC açık değil", "На ноутбуке не запущена новая TelFare-PC");
        k("Bağlantı koptu, yeniden deneniyor…", "Связь прервалась, повторное подключение…");
        k("Laptopta şifre ya da yönetici izni ekranı açık, buradan görünmez", "На ноутбуке открыт экран пароля или прав администратора, отсюда он не виден");
        k("Klavye", "Клавиатура");
        k("Ekranı kapat", "Закрыть экран");
        k("Laptop ekranı", "Экран ноутбука");
        k("Ekranı görmek için önce Wi-Fi ile laptopa bağlanın", "Чтобы видеть экран, сначала подключитесь к ноутбуку по Wi-Fi");
        k("Tam ekran için telefonu yan çevirin", "Поверните телефон для полного экрана");
        k("Laptopta izin verilmedi. 10 dakika sonra ya da TelFare-PC menüsünden izinleri sıfırlayıp yeniden deneyin.",
                "На ноутбуке доступ не разрешён. Повторите через 10 минут или сбросьте разрешения в меню TelFare-PC.");
        // Ayarlar
        k("İmleç hızı: ", "Скорость курсора: ");
        k("Kaydırma yönünü ters çevir", "Обратное направление прокрутки");
        k("Titreşim", "Вибрация");
        k("Kapalı", "Выкл");
        k("Hafif", "Слабая");
        k("Normal", "Обычная");
        k("Dil", "Язык");
        k("Otomatik", "Авто");
    }
}
