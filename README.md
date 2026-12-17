# Renault 19 Smart Cockpit — v1.0.0

OP60 için yatay ekranda çalışan, tek uygulamalı Renault 19 Smart Cockpit projesi. Samsung Galaxy A27'ye yardımcı/Bridge uygulaması kurulması gerekmez.

## v1.0.0 arayüzü

- Siyah / koyu antrasit zemin ve amber ana renk.
- GPS hız rakamlarında hızla birlikte yumuşak amber → turuncu → koyu kırmızı renk geçişi. Renk değişimi yalnızca rakamlardadır; gösterge halkası amber kalır.
- Sportif, kesik köşeli panel tasarımı.
- Teknik pusula görünümü ve derece göstergesi.
- Dikey, sürekli hareket eden ekolayzır çubukları. Bu animasyon gerçek ses genliğini ölçmez; görsel animasyondur.
- Kesik köşeli önceki / oynat-duraklat / sonraki parça düğmeleri.
- Amber saat ve tarih, hava durumu ve Bluetooth bağlantı durumu.
- Kısa Renault amblemli açılış ekranı.

## Korunan işlevler

- GPS tabanlı hız bilgisi.
- Cihaz sensörlerinden pusula yönü.
- Open-Meteo üzerinden hava durumu.
- YouTube Music medya oturumu üzerinden önceki, oynat/duraklat ve sonraki kontrolleri (Android Bildirim Erişimi izni gerekir).
- Bluetooth ses çıkışı algılama ve bağlantı sabit kaldığında Türkçe sesli karşılama.
- Mevcut OSM / Nominatim / OSRM arama ve rota yardımcı kodları.

## GitHub Actions ile APK oluşturma

1. ZIP'i açın ve içindeki `Renault19-Smart-Cockpit-main` klasörünün **içeriğini** GitHub repository ana dizinine yükleyin.
2. `.github/workflows/main.yml` klasör yapısı bozulmadan repository kökünde kalmalıdır.
3. `main` dalına commit/push yapın.
4. GitHub > Actions bölümünde `Android APK Build` işleminin tamamlanmasını bekleyin.
5. Başarılı çalışmanın Artifacts bölümünden `Renault19-Smart-Cockpit-1.0.0-debug` paketini indirin.
6. İnen artifact ZIP'ini açın; içindeki `app-debug.apk` dosyasını OP60'a kurun.

İş akışı Java 17, Android SDK 35 ve Gradle 8.9 kullanır. Projede yerel Gradle wrapper bulunmaz; GitHub Actions Gradle 8.9'u kurar.

## İlk kurulum

- GPS hız, hava durumu ve konum tabanlı özellikler için konum iznini verin ve cihaz konumunu açın.
- Müzik kontrolü için uygulamadaki `MÜZİK İZNİ VER` bağlantısından Android Bildirim Erişimi iznini etkinleştirin.
- Telefonu OP60 ile Bluetooth üzerinden eşleştirin. Ses çıkışı Bluetooth üzerinden bağlandığında bağlantı algılanır ve karşılama sistemi devreye girer.
- Pusula doğruluğu OP60 sensörlerine ve kalibrasyona bağlıdır.

## Bilinen sınırlar

- Bu sürüm uygulamayı açılışta kısa bir Renault amblem ekranıyla başlatır. Tablet tamamen kapalıyken kontağın uygulama tarafından açılması mümkün değildir; bunun için OP60'ın güç devresi / araç beslemesi ve cihazın üretici özellikleri ayrıca çözülmelidir.
- Bluetooth bağlantısının kesilmesi uygulamanın kapanmasını veya tabletin uykuya geçmesini otomatik olarak sağlamaz. Android arka plan ve güç yönetimi kısıtları nedeniyle bu özellik cihaz üzerinde ayrıca geliştirme ve test gerektirir.
- Rota yardımcıları canlı trafik, otomatik yeniden rota, şerit yönlendirmesi veya sürekli sesli manevra talimatı sunan tam bir navigasyon değildir.
- Hava durumu ve harita servisleri internet bağlantısına ve üçüncü taraf servislerin erişilebilirliğine bağlıdır.

## Güvenlik ve imzalama

GitHub Actions test için **debug APK** üretir. Genel dağıtım için özel imzalı release APK gerekir. Keystore, imza parolası veya kişisel erişim anahtarlarını repository'ye yüklemeyin.
