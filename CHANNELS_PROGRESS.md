
## Обновление 2026-12-08 — подпись (caption) для фото из галереи

- Одиночное фото из галереи (множественный пикер, 1 фото) теперь использует тот же путь, что и фото с камеры: выбор сжатия/файла + диалог подписи (caption).
- В `pickImages` callback при `uris.size() == 1` вызывается `onMediaPicked(single, KIND_IMAGE)`; множественный выбор отправляется без caption как раньше.
- Исправлены строки fmtLink в `ChatKitChatActivity.java` (кавычки href).
- Сборка APK успешна: GitHub Actions run 495 (status success).
- Прямые ссылки APK (run 495):
  - Alice: https://github.com/HakunaMaruna/haligali/releases/download/apk-latest/app-alice-495.apk
  - Bob: https://github.com/HakunaMaruna/haligali/releases/download/apk-latest/app-bob-495.apk
