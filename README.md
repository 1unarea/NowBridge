# NowBridge Android Projesi (Samsung One UI Now Bar Köprüsü)

Bu paket, NowBridge web stüdyosunda tanımladığınız **3 uygulama kuralıyla** otomatik oluşturulan eksiksiz Android Studio (Kotlin) projesidir.

## 1. Yöntem: Android Studio ile APK Derleme (Önerilen)

1. İndirdiğiniz `NowBridge-Android-Project.zip` dosyasını bir klasöre çıkarın.
2. **Android Studio**'yu açın ve **Open** seçeneğiyle bu klasörü seçin.
3. Gradle senkronizasyonu tamamlandıktan sonra üst menüden **Build > Build Bundle(s) / APK(s) > Build APK(s)** yolunu izleyin.
4. Oluşan APK dosyasını şu konumda bulacaksınız:
   `app/build/outputs/apk/debug/app-debug.apk`
5. APK dosyasını Samsung Galaxy telefonunuza aktarıp yükleyin.

## 2. Yöntem: Android Studio Kurmadan GitHub Actions ile APK Alma

1. GitHub'da yeni bir depo (repository) oluşturun ve bu klasördeki tüm dosyaları (`.github/workflows/build-apk.yml` dahil) yükleyin.
2. GitHub'da **Actions** sekmesine girin, **Build Debug APK** akışının bitmesini bekleyin.
3. Sayfanın altındaki **Artifacts** bölümünden `NowBridge-debug-apk` dosyasını doğrudan telefonunuza indirin.

## Samsung Galaxy Cihazda Kurulum

1. Telefonunuzda **NowBridge** uygulamasını açın.
2. **1. Bildirim İzni Ver** ve **2. Bildirim Erişimini Aç** adımlarını tamamlayın.
3. Galaxy cihazınızda **Ayarlar > Kilit ekranı ve AOD > Now Bar > Canlı bildirimler** seçeneğinin açık olduğundan emin olun.
4. **3. Now Bar Test Bildirimi Gönder** düğmesiyle kilit ekranında canlı kartı test edin.
