# Deep links

Все диплинки мессенджера Hydra используют схему `hydra://`.
Старая схема `haligali://` поддерживается для совместимости.

## Стикеры

- Формат: `hydra://stickerpack?d=<base64-json>`
- `d` — base64 (URL-safe, без переносов) JSON-манифеста набора:
  ```json
  { "name": "Имя набора", "v": 1, "items": [ { "type": "image", "url": "...", "key": "...", "mime": "image/jpeg" } ] }
  ```
- При открытии ссылки приложение показывает превью набора и кнопку «Установить».

## Добавление новых диплинков

1. Добавьте константу в `app/src/main/java/com/haligali/messenger/util/DeepLinks.java`.
2. Опишите формат здесь, в `DEEPLINKS.md`.
3. Обновите `StickerStore.findDeepLink` / обработчик, если нужно.
