# NowBridge Android Projesi (One UI 9 / One UI 8 / One UI 7 Now Bar Köprüsü)

Bu paket, **3 aktif uygulama kuralıyla** otomatik oluşturulan Android Studio (Kotlin) projesidir.

## Android 17 / One UI 9 ve Android 16 / One UI 8 Kurulumu

NowBridge, Android 16 ve Android 17 (One UI 8 / One UI 9) cihazlarda yerel `android.app.Notification.Builder` + `Notification.ProgressStyle` + `setShortCriticalText` + `EXTRA_REQUEST_PROMOTED_ONGOING` API'sini kullanır (uyarı/alerting bildirim kanalı ile).

Sideload edilen (debug) bir APK'nın Samsung Now Bar'da görünmesi için kurulum sonrası şu 4 adımı uygulayın:

1. Uygulama içinden **1. Bildirim Gönderme İzni**, **2. Bildirim Okuma İzni** ve **3. Canlı Güncelleme İzni** düğmelerini onaylayın.
2. **4. Geliştirici Seçenekleri** düğmesinden **Tüm uygulamalar için canlı bildirimler (Live notifications for all apps)** ayarını açın. Zaten açıksa APK'yı kurduktan sonra **kapatıp tekrar açın** (ve gerekirse cihazı yeniden başlatın) ki SystemUI yeni debug paketini kaydetsin.
3. **Ayarlar > Kilit ekranı ve AOD > Now Bar > Canlı bildirimler** menüsünde **NowBridge** anahtarının açık olduğunu ve kilit ekranı bildirimlerinin **İçeriği göster** ayarında olduğunu doğrulayın.
4. Uygulama ana ekranındaki **Test A: Android 16/17 ProgressStyle (One UI 9 Yerel)** düğmesine dokunun ve ekrandaki `canPostPromoted` ile `hasPromotableCharacteristics` sonuçlarını kontrol edin.

## Yedek Mod & One UI 7 (Android 15)

- Samsung cihazınız sideload debug APK'ya rağmen `ProgressStyle` kartını Now Bar'a yükseltmezse veya One UI 7 (Android 15) kullanıyorsanız, **Test B: MediaSession Now Bar Kartı (Yedek Mod)** düğmesini kullanın.
- Bu mod için **Ayarlar > Kilit ekranı ve AOD > Now Bar > Medya oynatıcı** seçeneği açık olmalıdır.

## APK Derleme Adımları

1. ZIP dosyasını çıkarın ve **Android Studio** ile açın.
2. **Build > Build Bundle(s) / APK(s) > Build APK(s)** ile `app/build/outputs/apk/debug/app-debug.apk` dosyasını üretin.
3. APK'yı telefona kurup **Test A** (ve gerekirse **Test B**) ile tanılama çıktısını kontrol edin.
