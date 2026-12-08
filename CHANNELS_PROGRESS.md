$(cat /tmp/cp.md)
## Обновление 2026-12-08 — исправление повторной загрузки истории чата

- Причина: `AppDatabase` использовал `fallbackToDestructiveMigration()` при неполной цепочке миграций (была только `MIGRATION_2_3`), поэтому при обновлении с v1/v2 Room уничтожал БД — история терялась и MAM грузил её заново.
- Решение: добавлены `MIGRATION_1_2` (медиа-колонки) и зарегистрированы обе миграции `MIGRATION_1_2`, `MIGRATION_2_3`; `fallbackToDestructiveMigration()` сохранён как запасной вариант.
- Исправлены импорты `androidx.room.*` в `AppDatabase.java` (были искалечены при пуше).
- Сборка APK успешна: GitHub Actions run 421 (status success).
- Прямые ссылки APK (run 421):
  - Alice: https://github.com/HakunaMaruna/haligali/releases/download/apk-latest/app-alice-421.apk
  - Bob: https://github.com/HakunaMaruna/haligali/releases/download/apk-latest/app-bob-421.apk

## Обновление 2026-12-08 — описание (caption) под фото из галереи

- Изменение: в `ChatKitChatActivity.pickImages` при выборе ровно одного фото из галереи вызывается `onMediaPicked(single, KIND_IMAGE)` — тот же путь, что и для фото с камеры (popup сжатия/файла + диалог описания). Множественный выбор отправляется без описания как раньше.
- Дополнительно исправлена повреждённая строка `fmtLink` (лишние бэкслэши) — `"<a href=''>"`.
- Удалены leftover apply-*.yml и patch.patch с main.
- Сборка APK успешна: GitHub Actions run 472 (status success).
- Прямые ссылки APK (run 472):
  - Alice: https://github.com/HakunaMaruna/haligali/releases/download/apk-latest/app-alice-472.apk
  - Bob: https://github.com/HakunaMaruna/haligali/releases/download/apk-latest/app-bob-472.apk
