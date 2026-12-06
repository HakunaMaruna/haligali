# Питомец на островке — описание реализации

Ветка: `feature/island-pet` · Встроено в сборки `alice`/`bob` (отдельный `pet` flavor убран)
· Статус: **на проверке, в `main` не смержено**.

## 1. Анализ островка и точка встройки

- Островок — один и тот же `res/layout/island.xml`, включаемый в `activity_chats.xml`,
  `activity_settings.xml`, `activity_shops.xml`, `activity_wall.xml`.
- Корень — `FrameLayout` `@+id/islandRoot` с `clipChildren="false"` и `clipToPadding="false"`;
  само меню — отдельный `LinearLayout` с `@drawable/island_bg`. Управление меню живёт в
  `ui/BottomIsland.java` (`attach`, `updateBadges`, `applySelection`, `applyInsets`).
- **Точка встройки:** питомец добавлен последним ребёнком `islandRoot`:
  `com.haligali.messenger.ui.PetView` (`@+id/islandPet`), 32×30 dp,
  `layout_gravity="top|end"`, `layout_marginEnd="28dp"`, `layout_marginTop="-6dp"`. Питомец
  сидит на верхней кромке правого края плашки — над вкладкой «Настройки», у начала скругления
  (радиус 28 dp), лапы чуть заходят внутрь островка. Верхняя часть тела и реплика остаются над
  плашкой, поэтому бейджи и иконки вкладок не перекрываются.