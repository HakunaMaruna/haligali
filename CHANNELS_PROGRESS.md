PLACEHOLDER
## Обновление 2026-12-08 — исправление повторной загрузки истории чата

- Причина: `AppDatabase` использовал `fallbackToDestructiveMigration()` при неполной цепочке миграций (была только `MIGRATION_2_3`), поэтому при обновлении с v1/v2 Room уничтожал БД — история терялась и MAM грузил её заново.
- Решение: добавлены `MIGRATION_1_2` (медиа-колонки) и зарегистрированы обе миграции `MIGRATION_1_2`, `MIGRATION_2_3`; `fallbackToDestructiveMigration()` сохранён как запасной вариант.
- Исправлены импорты `androidx.room.*` в `AppDatabase.java` (были искалечены при пуше).
- Сборка APK успешна: GitHub Actions run 421 (status success).
- Прямые ссылки APK (run 421):
  - Alice: https://github.com/HakunaMaruna/haligali/releases/download/apk-latest/app-alice-421.apk
  - Bob: https://github.com/HakunaMaruna/haligali/releases/download/apk-latest/app-bob-421.apk

## Обновление 2026-12-08 — исправление повторной загрузки истории чата

- Причина: `AppDatabase` использовал `fallbackToDestructiveMigration()` при неполной цепочке миграций (была только `MIGRATION_2_3`), поэтому при обновлении с v1/v2 Room уничтожал БД — история терялась и MAM грузил её заново.
- Решение: добавлены `MIGRATION_1_2` (медиа-колонки) и зарегистрированы обе миграции `MIGRATION_1_2`, `MIGRATION_2_3`; `fallbackToDestructiveMigration()` сохранён как запасной вариант.
- Исправлены импорты `androidx.room.*` в `AppDatabase.java` (были искалечены при пуше).
- Сборка APK успешна: GitHub Actions run 421 (status success).
- Прямые ссылки APK (run 421):
  - Alice: https://github.com/HakunaMaruna/haligali/releases/download/apk-latest/app-alice-421.apk
  - Bob: https://github.com/HakunaMaruna/haligali/releases/download/apk-latest/app-bob-421.apk

## Обновление 2026-12-08 — исправление повторной загрузки истории чата

- Причина: `AppDatabase` использовал `fallbackToDestructiveMigration()` при неполной цепочке миграций (была только `MIGRATION_2_3`), поэтому при обновлении с v1/v2 Room уничтожал БД — история терялась и MAM грузил её заново.
- Решение: добавлены `MIGRATION_1_2` (медиа-колонки) и зарегистрированы обе миграции `MIGRATION_1_2`, `MIGRATION_2_3`; `fallbackToDestructiveMigration()` сохранён как запасной вариант.
- Исправлены импорты `androidx.room.*` в `AppDatabase.java` (были искалечены при пуше).
- Сборка APK успешна: GitHub Actions run 421 (status success).
- Прямые ссылки APK (run 421):
  - Alice: https://github.com/HakunaMaruna/haligali/releases/download/apk-latest/app-alice-421.apk
  - Bob: https://github.com/HakunaMaruna/haligali/releases/download/apk-latest/app-bob-421.apk
