# Obtainium
Для стабильных обновлений необходим постоянный закрытый ключ подписи. В Settings → Secrets and variables → Actions создайте секрет VPNGUARD_SIGNING. Его значение — одна строка password:base64_PKCS12, alias vpnguard, одинаковый пароль ключа и хранилища. Храните резервную копию вне GitHub. Никогда не публикуйте секрет в файлах репозитория.

Для самостоятельной генерации: keytool -genkeypair -keystore vpnguard.p12 -storetype PKCS12 -alias vpnguard -keyalg RSA -keysize 3072 -validity 10000. Используйте длинный случайный пароль без двоеточий; объедините его с base64 файла через двоеточие.

Actions → Build and publish APK → Run workflow (main). После успешного релиза добавьте https://github.com/Artikone/VPNGuard в Obtainium и включите предварительные релизы. Для обновлений увеличивайте versionCode и versionName, сохраняйте ключ и applicationId. Release APK не testOnly и не предоставляет прав владельца автоматически. Блокировка фактического трафика не проверена.
