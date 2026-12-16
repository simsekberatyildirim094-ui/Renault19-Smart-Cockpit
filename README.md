# Renault 19 Smart Cockpit

Single-APK Android cockpit starter project for OPPO A60 (Android 16).

## Current first-build features
- Landscape dashboard UI with dark background and amber-orange accents.
- Compact current-weather display using device's last known location and Open-Meteo (no API key); refreshes on app start when permission is already granted or when the user taps the weather button.
- Buttons to open YouTube Music and Google Maps (the other app opens separately).
- Turkish speech-recognition button for exact commands: `OPPO MÜZİK`, `OPPO ROTA`, `OPPO ARAMA`.
- Unknown or incomplete speech results do nothing.
- GitHub Actions workflow builds a debug APK.

## Important limitations in this first build
- The map panel is a visual placeholder. The Google Maps app opens separately; embedded live traffic/navigation is not implemented.
- Music buttons open YouTube Music. Direct play/pause/next/previous control is not implemented yet.
- Voice recognition is push-to-talk, not an always-listening wake-word service. This avoids keeping the microphone active continuously in the first build.
- `OPPO ROTA` opens Google Maps; spoken destination selection is a later step.
- No Samsung companion/Bridge app is included. Therefore relaying Samsung notifications, answering its calls remotely, and sending WhatsApp replies from this screen are not implemented. Standard Bluetooth alone does not guarantee those functions.
- This app does not use an OpenAI API, paid API, or ChatGPT subscription.

## Build on GitHub
1. Upload the contents of this folder to the repository root (not the outer folder itself).
2. Open the **Actions** tab.
3. Select **Build Renault 19 Smart Cockpit APK** and run it, or push a commit to `main`.
4. Download the artifact named `Renault19-Smart-Cockpit-APK` from the completed workflow.

## Package
- Application ID: `com.renault19.smartcockpit`
- Minimum Android: 8.0 (API 26)
- Target SDK: 35
- Build: debug APK (not Play Store signed)


## Update 0.1.1 (first maintenance pass)
- Hides Android status and navigation bars while the cockpit is in the foreground; immersive mode is restored when the app regains focus.
- Weather location lookup now requests a fresh GPS/network location for up to 12 seconds, then falls back to the most recent cached location.
- Always-listening wake-word detection is not included in this update. Android microphone foreground-service restrictions and reliable wake-word recognition need a separate implementation and device test.

## 0.2.0 – YouTube Music kokpit paneli
- YouTube Music arama sayfası artık uygulamanın içindeki WebView alanında açılır; arama sonuçları uygulamadan çıkmadan görüntülenir.
- Aktif YouTube Music medya oturumu algılanırsa şarkı adı, sanatçı, albüm kapağı ve önceki/oynat-duraklat/sonraki kontrolleri kokpitte gösterilir.
- Bu medya kontrolleri için Android Ayarlarındaki **Bildirim erişimi** bölümünden Renault 19 Smart Cockpit'e izin verilmelidir.
- Sesli aramada `OPPO MÜZİK Tarkan Kuzu Kuzu` biçimi arama sayfasını açıp sorguyu gönderir.
- Not: YouTube Music'in genel katalog araması için herkese açık resmî bir API'si yoktur. Arama ekranı YouTube Music web arayüzünü kullanır. Oturum açma, oynatma ve medya oturumu davranışı OPPO A60 üzerinde gerçek cihaz testi gerektirir; medya düğmeleri yalnızca YouTube Music aktif medya oturumu sağladığında çalışır.
