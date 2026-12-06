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
- Питомец — часть дерева островка: при скрытии/перемещении/изменении insets он следует за ним;
  логика меню, Selection и navigation **не изменена**. Единственная добавка в `BottomIsland` —
  один вызов `PetView.bind(a)` при `featureOn()`.
- В указанном репозитории нет свёртывания/раскрытия островка как отдельного жеста: он
  пересоздаётся вместе с активити. При появлении такой анимации в будущем достаточно анимировать
  `islandRoot` — ребёнок автоматически последует за ним.

## 2. План и затронутые модули

| Слой | Файлы | Что сделано |
|---|---|---|
| Чистая логика | `pet/PetRules.java`, `PetConfig.java`, `PetState.java`, `PetKind.java`, `Food.java`, `PetResult.java` | шкалы, кулдауны, статусы, награды, правила уведомлений; без Android API |
| Хранение | `pet/PetStore.java` | SharedPreferences `island_pet`, JSON-состояние, lazy decay по метке времени |
| События | `pet/PetBus.java`, `App.java` | только события «пришло / отправлено / DND», без текста чатов |
| Уведомления | `pet/PetNotifier.java` | канал IMPORTANCE_LOW, не чаще 2/день, только 9–21 ч, не в DND, без фоновых будильников |
| UI | `ui/PetView.java`, `ui/PetCardDialog.java`, `ui/PetSettingsActivity.java` | питомец, карточка, настройки |
| Интеграция | `res/layout/island.xml`, `activity_settings.xml`, `AndroidManifest.xml`, `ui/BottomIsland.java`, `ui/SettingsActivity.java`, `ui/ChatKitChatActivity.java`, `ui/ChatActivity.java` | точка встройки, пункт настроек, хуки отправки |
| Ресурсы | `values/strings.xml`, `values-en/strings.xml`, `res/drawable/ic_pet_notif.xml` | RU/EN, иконка уведомления |
| Сборка | `app/build.gradle` | `buildConfigField FEATURE_ISLAND_PET=true` по умолчанию (alice/bob); питомец включён по умолчанию, можно выключить в настройках |
| Тесты | `src/test/.../PetRulesTest.java` | логика шкал/кулдаунов и регрессия разметки островка |

## 3. Модель данных

```
PetState {
  kind: MEOWS | SPARK | PUFFY
  name: String
  hunger, mood, energy: 0..100
  lastDecayMs            // метка для оффлайн-затухания
  lastFeedMs, lastPlayMs, lastSleepMs, lastActionMs
  firstSeenMs, lastVisitMs, sleepingUntilMs, lastNotifyDayMs
  daysTogether, accessory, notifiesToday
  notificationsEnabled, cheerBonus
}
```

Смена питомца — явный `changePet()` с подтверждением и полным сбросом прогресса.
Выключение — только `enabled=false`: состояние остаётся в SharedPreferences.

## 4. Экран настроек, компонент и карточка

- `Settings → Питомец на островке` — строка видна **только** при `FEATURE_ISLAND_PET=true`,
  ведёт в `PetSettingsActivity`: переключатель показа, 3 персонажа (radio), имя, кнопка
  «Сменить питомца» с диалогом подтверждения, переключатель уведомлений (с запросом
  `POST_NOTIFICATIONS` на Android 13+) и сводка (дни, награда, время последней заботы).
- `PetView` — `View` 36×34 dp, рисуется векторными фигурами на Canvas; accessibility
  description содержит имя, персонажа, состояние и все три шкалы; фокусируем.
- Тап — `BottomSheetDialog` `PetCardDialog`: три `ProgressBar`, реплика, 4 вида еды и
  кнопки «Поиграть» / «Спать». Тап по другим зонам островка работает как раньше.

## 5. Логика

- Затухание: **1 пункт за 12 минут** (`PetConfig.DECAY_INTERVAL_MS`, т.е. в диапазоне
  10–15 мин), оффлайн считается по `lastDecayMs`, капитализация 14 суток. Все шкалы
  уменьшаются на одно и то же число тиков, clamp 0..100.
- Кормление: 4 вида еды (`🍎 🐟 🍰 🐛`), у любимой +12 настроения, кулдаун 4 мин.
- Игра: +12 настроения, −4 энергии, кулдаун 20 с.
- Сон: +55 энергии, +6 настроения, состояние «спит» 30 мин, кулдаун 1 мин; ночью (23–7)
  и в режиме «Не беспокоить» питомец спит сам.
- Просьбы: пузырёк `🍎 / 💤 / 💔 / ✨` и лёгкое покачивание при низкой шкале.
- Долгое отсутствие (≥24 ч) → грусть и `cheerBonus`: следующая забота даёт двойной бонус.
-Награды: бантик (3 дня), коронка (7), шарфик (14).
- Реакции: `PetBus.incoming/outgoing/dnd` — только событие, без чтения содержимого чата,
  без звука, с временной репликой 2,2 с.
- Уменьшение анимаций: `ValueAnimator.areAnimatorsEnabled()` — при отключённых анимациях
  питомец рисуется статично.

## 6. Ассеты и анимации

Вместо тяжёлых Lottie-файлов — один `View` с векторными фигурами и лёгким `ObjectAnimator`
на `wiggle`/`lift`; idle-покачивание раз в 4,8 с. Размер ассетов — **0 КБ**
(код + пара path), лимит 1 МБ на персонажа соблюдён с большим запасом.

- **Мяумс** — бирюзовое желе, розовые уши и лапки, ленивый; любимая еда `🐟`.
- **Искра** — оранжево-кратный дракончик с рожками и крылышками, энергичный; `🍰`.
- **Пуфик** — лаймовое привидение с фиолетовой шляпкой гриба, застенчивый; `🐛`.

Состояния SVG-подобно переключаются кодом: `idle`, радость (улыбка + `❤`/`✨`),
голод (`🍎` + грустный рот), сон (закрытые глаза + `💤`), грусть (`💔`). Реплики и
любимая еда заданы в `PetKind` и строках RU/EN.

## 7. Тесты и проверка островка

`src/test/java/com/haligali/messenger/pet/PetRulesTest.java` (JUnit 4):
затухание и кап, кламп, favourite-бонус и кулдаун кормления, кулдаун/энергия игры,
восстановление сна, дни/награды/долгое отсутствие, статусы (ночь/DND/голод/грусть),
лимит уведомлений, а также статическая проверка `island.xml`: все старые id меню на месте,
питомец объявлен после меню отдельным слоем, `clipChildren=false`.

Сборка для проверки:

```
./gradlew :app:testPetDebugUnitTest :app:assemblePetDebug
# APK: app/build/outputs/apk/pet/debug/app-pet-debug.apk
```

Обычные сборки `assembleAliceDebug` / `assembleBobDebug` остаются без питомца
(`FEATURE_ISLAND_PET=false`) и могут ставиться рядом с `HG Pet` благодаря разным
`applicationIdSuffix`.
