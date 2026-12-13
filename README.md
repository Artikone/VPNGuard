# VPN Guard 0.1 — экспериментальный Android-проект

Java 17, Android SDK 35, Gradle 8.9, Android 10+. Приложение не является VPN-клиентом. Использует DevicePolicyManager Always-on VPN с Lockdown и исключениями.

**Важно:** обычная установка APK не активирует защиту. Нужен Device Owner или Profile Owner и совместимый VPN. Не назначайте владельца на основном телефоне и не сбрасывайте телефон. Проверяйте на отдельном чистом эмуляторе. Существующую конфигурацию Always-on VPN приложение может заменить. Сетевой маршрут и доступность туннеля не измеряются. GPS и делегированные запросы не блокируются.

Для тестирования: gradle :app:assembleDebug; adb install -t app/build/outputs/apk/debug/app-debug.apk; adb shell dpm set-device-owner com.vpnguard.app/.GuardAdmin (только на чистом эмуляторе). Выберите VPN и защищаемые приложения. Проверьте отсутствие прямого TCP, UDP, DNS, IPv4, IPv6 трафика при отключении туннеля, переключении сетей и перезагрузке. Для отката сначала отключите защиту в приложении, затем adb shell dpm remove-active-admin com.vpnguard.app/.GuardAdmin и удалите debug APK.

Общий UID защищается совместно. Новые приложения могут блокироваться до обновления исключений. Системные исключения определяются Android. Защита фактического трафика не проверена.

См. [OBTAINIUM.md](OBTAINIUM.md) для публикации.