# Obtainium
Для стабильных обновлений требуется постоянный закрытый ключ подписи. Создайте его локально:
```sh
keytool -genkeypair -keystore vpnguard.p12 -storetype PKCS12 -alias vpnguard -keyalg RSA -keysize 3072 -validity 10000
```
Добавьте через Settings → Secrets and variables → Actions секреты ANDROID_KEYSTORE_BASE64 (base64 файла), ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_PASSWORD (тот же пароль), ANDROID_KEY_ALIAS (vpnguard). Никогда не публикуйте ключ или пароли. Храните резервную копию.
Actions → Publish signed APK → Run workflow. После успешного релиза добавьте https://github.com/Artikone/VPNGuard в Obtainium и включите предварительные релизы. Для обновлений увеличивайте versionCode и versionName, сохраняйте ключ и applicationId. Release APK не testOnly и не предоставляет прав владельца автоматически.