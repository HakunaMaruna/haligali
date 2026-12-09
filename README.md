# HaliGali — мессенджер + витрины магазина (XMPP + E2EE)

Демо-APK нативного Android-приложения в стиле **Facebook Messenger** (палитра/компоненты
перенесены из [Facebook-Messenger-UI-Kit](https://github.com/jonasleupe/Facebook-Messenger-UI-Kit),
копия кита лежит в `assets/design/`).

## Что внутри

- **XMPP-транспорт**: [Smack 4.5.0](https://github.com/igniterealtime/Smack), классический
  XMPP (RFC 6120/6121) поверх TCP, TLS-if-possible, SASL, `XMPPTCPConnection`.
- **Вход**: `LoginActivity` (сервер/хост/порт/логин/пароль, SASL).
- **Регистрация**: `RegisterActivity`, in-band **XEP-0077** через `AccountManager`
  (если сервер разрешает регистрацию).
- **Шифрование сообщений end-to-end**:
  - **XEP-0384 OMEMO (Signal protocol)** — основное, `util/OmemoSupport.java` на Smack
    `smack-omemo` + `smack-omemo-signal`. Per-message **forward secrecy**, future secrecy,
    multi-device, публикация ключей через **XEP-0163 PEP** (нужен сервер с PubSub/PEP).
    Демо-вариант использует trust-all callback; **в продакшене верифицировать устройства**
    (fingerprints/BTBV). Own fingerprint: `XmppManager.omemoFingerprint()`.
  - **Fallback** наша `util/Crypto.java`, если контакт не OMEMO-совместим:
    пара **EC P-256**, публичный ключ по XMPP, **ECDH**→SHA-256→**AES-256-GCM**
    (96-bit IV, 128-bit tag), провод `base64(IV||ciphertext)` `HGENC1:`; сервер видит только шифротекст.
  - **Последний fallback** — открытый текст, если нет ключа (для демо; в проде отключить).
- **Мессенджер-UI**: чат-лист, переписка с пузырями, поле ввода в стиле Messenger, индикатор шифрования.
- **Витрины магазина в мессенджере**: `StorefrontActivity` (профиль магазина + товары),
  `ProductActivity`, `CartActivity`. Заказ оформляется как **зашифрованное XMPP-сообщение**
  магазину (`XmppManager.sendOrder`, JSON `type=haligali.order`). Демо-магазин
  `HaliGali Маркет` (`shop@haligali.local`) доступен без бэкенда; любой контакт-`shop*`
  трактуется как магазин. Сторона магазина в продакшене публикует витрину через
  **XEP-0060 PubSub** и/или своё XML-расширение.



## Сборка APK локально

```bash
# JDK 17 + Android SDK (platforms;android-34, build-tools;34.0.0)
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
# sdk.dir также можно указать в local.properties
./gradlew :app:assembleDebug        # -> app/build/outputs/apk/debug/app-debug.apk
```

Готовый демо-APK кладётся в `dist/haligali-demo.apk`.

## Сборка на GitHub (Actions)

`.github/workflows/build-apk.yml` собирает APK на `ubuntu-latest` и выкладывает
артефакт `haligali-demo-apk`. **Компиляция не требует секретов.**

Токен GitHub используется **только** для пуша/создания репозитория, передаётся через
окружение/CLI, **никогда не коммитится**. Любой ключ подписи release-APK и любой
API-ключ XMPP/OMEMO — это **GitHub Actions secrets**, а не файлы в репозитории.

## Дизайн

Оригинальный кит — Sketch-библиотека, не Android-код. Стиль переиспользован нативно:
цвета (`res/values/colors.xml`, Messenger-синий `#0084FF`), компоновка, иконки.
Копия оригинала: `assets/design/`. Кредит дизайна — **Jonas Leupe**, MIT/Free.

## Стек

Java 17 · Android SDK 34 · Gradle 8.7 · AGP 8.5 · Smack 4.5.0 · свой E2EE (`javax.crypto`).

