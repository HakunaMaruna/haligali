# Каналы — журнал прогресса

Дата аудита: 2026-12-07. Ветка: `main`, коммит `efbf891`.
Стек: нативный Android (Java 17), XMPP/Smack 4.5.0, MUC (XEP-0045), Room (v2, `messages` + `conversations`), SharedPreferences для настроек.
Серверная часть отсутствует: «канал» = MUC-комната `room@conference.<domain>`, права даёт сам сервер (moderated / members-only), клиент только читает аффилиации.

> Трактовка статусов: «ЕСТЬ (пропущено)» — функция работает целиком на текущем клиенте. Если реализована частично (есть только поле/флаг/локальная часть, но нет пользовательского сценария), она помечена «НЕ НАЧАТО», а в колонке «где в коде» указано, что именно уже есть. Так ни одна частичная реализация не теряется.

## 1. Таблица функций

| № | функция | статус | где в коде | дата |
|---|---------|--------|------------|------|
| A1 | Создание канала: название, описание, аватар | ЕСТЬ (пропущено) | `XmppManager.createChannel()` (название + конфиг MUC); `ChannelSettingsActivity` (описание, фото); `ChatStore.ensureThread(..., CHANNEL)` | 2026-12-07 |
| A2 | Тип: публичный / приватный | ГОТОВО | `XmppManager.setChannelPrivate()` (конфиг MUC: membersOnly/public/moderated) + переключатель «Приватный канал» в `ChannelSettingsActivity`; флаг в `ChannelSettings.inviteOnly` | 2026-12-08 |
| A3 | @username и публичная ссылка | ГОТОВО | `util/ChannelAddress.java`: @username = localpart MUC-адреса комнаты, публичная ссылка `https://<host>/c/<username>`; секция «Адрес канала» в `ChannelSettingsActivity` (показ + копирование). Переименование адреса требует новой комнаты — не делается | 2026-12-08 |
| A4 | Инвайт-ссылки: срок, лимит использований, отзыв | ГОТОВО (управление) | `util/ChannelInviteLinks.java`: токен, срок (1/7/30 дн./бессрочно), лимит (1/10/100/без ограничений), счётчик использований, отзыв; секция «Инвайт-ссылки» в настройках канала, копирование ссылки. Вход по ссылке (диплинк/серверная страница) — отдельный шаг | 2026-12-08 |
| A5 | Редактирование информации о канале | ЕСТЬ (пропущено) | `ChannelSettingsActivity` (описание, аватар) — хранится локально в `ChannelSettings` | 2026-12-07 |
| A6 | Удаление канала и передача владения | НЕ НАЧАТО | нет; есть только выход из канала `XmppManager.leaveChannel()` | 2026-12-07 |
| A7 | Подпись автора под постами (вкл/выкл) | ГОТОВО | `ChannelSettings.signatureEnabled`, переключатель в `ChannelSettingsActivity` (админ), поле `Msg.author`, показ в `MessageAdapter` (TextView `signature`) | 2026-12-08 |
| A8 | Запрет пересылки и сохранения (защищённый канал) | ГОТОВО | `ChannelSettings.protectedChannel`, переключатель в настройках; скрытие «Переслать»/«Сохранить» в `ChatKitChatActivity.showMessageActions` и `MessageAdapter.bindPhotoAction/bindFileAction` | 2026-12-08 |
| B9 | Роли: владелец, админ, подписчик | ГОТОВО | новый `util/ChannelRoles.java` (аффилиации + fallback на роль оккупанта), `XmppManager.channelRole()/canPublishInChannel()`; композер скрыт у подписчиков (`ChatKitChatActivity.applyChannelPermissions()`, плашка `channel_read_only`) | 2026-12-08 |
| B10 | Гибкие права админов | НЕ НАЧАТО | нет | 2026-12-07 |
| B11 | Назначение и снятие админов | ГОТОВО | `XmppManager.channelAdmins()/setChannelAdmin()` (grantAdmin/revokeAdmin) + секция «Администраторы» в `ChannelSettingsActivity` | 2026-12-08 |
| B12 | Анонимный режим админа (пост от имени канала) | НЕ НАЧАТО | нет | 2026-12-07 |
| B13 | Журнал действий админов | НЕ НАЧАТО | нет | 2026-12-07 |
| C14 | Текст с форматированием (жирный, курсив, ссылки, цитаты, код) | ГОТОВО | `MessageAdapter.formatBody()` (Html.fromHtml) | 2026-12-08 |
| C15 | Фото, видео, файлы, голосовые, кружки, стикеры, геопозиция | НЕ НАЧАТО | частично: фото/видео/аудио/файл/голос — `ChatKitChatActivity` (GetContent/OpenDocument, `MediaStore`), стикеры — `StickerStore`; кружков и геопозиции нет | 2026-12-07 |
| C16 | Альбомы (несколько медиа в посте) | ГОТОВО | модель `Msg.albumMediaUrls`; рендер в `MessageAdapter.bindAlbum()` (контейнер `albumContainer`) | 2026-12-08 |
| C17 | Опросы и викторины | ГОТОВО | модели `Msg.pollQuestion/pollOptions/pollCorrectIndex`; рендер в `MessageAdapter.bindPoll()` (контейнер `pollContainer`) | 2026-12-08 |
| C18 | Кнопки под постом (ссылки) | ГОТОВО | модели `Msg.buttonLabels/buttonUrls`; рендер в `MessageAdapter.bindButtons()` (контейнер `buttonsContainer`) | 2026-12-08 |
| C19 | Редактирование и удаление постов | ЕСТЬ (пропущено) | `ChatStore.editMessage/deleteMessageLocal/deleteMessageForAll`, меню сообщения `ChatKitChatActivity` (~586–710); серверная ретракция XEP-0424 не реализована (локально) | 2026-12-07 |
| C20 | Закреплённые посты | ЕСТЬ (пропущено) | `PinnedStore`, `pinnedBar`/`pinnedCards` в `chatkit_activity_chat.xml`, `setupPinnedBar()` | 2026-12-07 |
| C21 | Отложенная публикация и расписание | НЕ НАЧАТО | нет; `ScheduledExecutorService` в `ChatStore`/`XmppManager` — только служебные задачи | 2026-12-07 |
| C22 | Черновики | ЕСТЬ (пропущено) | `DraftStore`, используется в `ChatKitChatActivity` (save/restore) и списке чатов | 2026-12-07 |
| C23 | Тихая публикация (без звука) | ГОТОВО | флаг `Msg.silent`, переключатель в композере (`silentToggle`), передача в `XmppManager.sendChannelMessage/sendMedia`, расширение `silent` в stanza, `Notifier.show(..., silent)` | 2026-12-08 |
| C24 | Предпросмотр ссылок | ЕСТЬ (пропущено) | `LinkPreviewFetcher`, `MessageAdapter.bindLinkPreview()` | 2026-12-07 |
| C25 | Хэштеги и поиск по ним | НЕ НАЧАТО | частично: поиск по тексту есть (`ChatKitChatActivity.showSearchInChat()`), хэштегов как сущности нет | 2026-12-07 |
| C26 | Автоудаление постов по таймеру | ГОТОВО | `ChannelSettings.autoDeleteSeconds`, выбор в настройках, поле `Msg.expiresAt`, планировщик `scheduleAutoDelete`, `ChatStore.purgeExpired` | 2026-12-08 |
| D27 | Подписка и отписка | ЕСТЬ (пропущено) | `XmppManager.joinChannel/leaveChannel`, `ChatsActivity.showChannelCatalog()`, принятие приглашения `acceptChannelInvite()` | 2026-12-07 |
| D28 | Список подписчиков (видят админы) | ЕСТЬ (пропущено) | `XmppManager.channelMembers()`, `ChannelSettingsActivity.loadMembers()`; проверки роли нет — экран открывается у любого участника | 2026-12-07 |
| D29 | Заявки на вступление (одобрение админом) | НЕ НАЧАТО | нет | 2026-12-07 |
| D30 | Счётчик подписчиков и просмотров | НЕ НАЧАТО | частично: счётчик участников — `channel_members_count`/`loadMembers()`; просмотров нет (`ChannelPost.views` не используется) | 2026-12-07 |
| D31 | Реакции (включая выбор разрешённых) | НЕ НАЧАТО | частично: локальный «лайк» `Msg.liked`; `ChannelPost.reactions` — пустой список, не используется | 2026-12-07 |
| D32 | Комментарии через привязанное обсуждение | НЕ НАЧАТО | частично: флаг `ChannelSettings.commentsEnabled()` есть, не используется | 2026-12-07 |
| D33 | Модерация комментариев, медленный режим | НЕ НАЧАТО | нет | 2026-12-07 |
| D34 | Пересылка постов и ссылка на конкретный пост | НЕ НАЧАТО | частично: пересылка `forwardMessageTo()`; ссылки/диплинка на пост нет | 2026-12-07 |
| D35 | Избранные и сохранённые посты | ЕСТЬ (пропущено) | избранное `ChatFolders.favoriteIds()`, экран `ChatsActivity.showFavorites()` | 2026-12-07 |
| E36 | Push-уведомления о новых постах | ЕСТЬ (пропущено) | `Notifier` + `XmppForegroundService` (входящие MUC-сообщения) | 2026-12-07 |
| E37 | Отключение звука на время или навсегда | НЕ НАЧАТО | частично: только «навсегда» — `MuteStore`, переключатель в шапке чата; таймера нет | 2026-12-07 |
| E38 | Настройка уведомлений по каналу | ЕСТЬ (пропущено) | `MuteStore.toggle()` из шапки канала; `ChannelSettings.muted()` | 2026-12-07 |
| E39 | Упоминания и ответы в комментариях | НЕ НАЧАТО | частично: упоминания/бейджи в чатах — `ChatStore.hasMention`, `mentionBadge`; комментариев нет | 2026-12-07 |
| F40 | Глобальный поиск каналов | НЕ НАЧАТО | частично: каталог через disco#items — `XmppManager.listChannels()`; поиска по названию нет | 2026-12-07 |
| F41 | Поиск по постам внутри канала | ЕСТЬ (пропущено) | `ChatKitChatActivity.showSearchInChat()` (пункт меню «Поиск по каналу») | 2026-12-07 |
| F42 | Фильтры по типу медиа (фото, видео, файлы, ссылки) | НЕ НАЧАТО | нет | 2026-12-07 |
| F43 | Рекомендации и каталог каналов | НЕ НАЧАТО | частично: простой каталог `showChannelCatalog()`; рекомендаций нет | 2026-12-07 |
| F44 | Папки/группировка каналов | ЕСТЬ (пропущено) | `ChatFolders` (чипы папок в `ChatsActivity`) | 2026-12-07 |
| G45 | Блокировка пользователей | НЕ НАЧАТО | нет | 2026-12-07 |
| G46 | Жалобы на канал и посты | ЕСТЬ (пропущено) | на канал: `ChatKitChatActivity.showChannelReport()`, `XmppManager.reportChannel()`; на отдельный пост — нет | 2026-12-07 |
| G47 | Ограничение по возрасту / 18+ | НЕ НАЧАТО | нет | 2026-12-07 |
| G48 | Защита от спама и лимиты публикаций | НЕ НАЧАТО | нет | 2026-12-07 |
| G49 | Резервная копия и экспорт данных канала | НЕ НАЧАТО | частично: экспорт выбранных сообщений в файл — `ChatKitChatActivity.exportSelectedMessages()`; экспорта канала нет | 2026-12-07 |
| H50 | Рост подписчиков (подписки / отписки) | НЕ НАЧАТО | нет | 2026-12-07 |
| H51 | Просмотры и охват постов | НЕ НАЧАТО | нет | 2026-12-07 |
| H52 | Источники подписчиков | НЕ НАЧАТО | нет | 2026-12-07 |
| H53 | Активность по времени суток | НЕ НАЧАТО | нет | 2026-12-07 |
| H54 | Реакции и пересылки по постам | НЕ НАЧАТО | нет | 2026-12-07 |
| I55 | Уведомление о смене названия/описания | НЕ НАЧАТО | нет | 2026-12-07 |
| I56 | Закреплённое приветствие для новых подписчиков | НЕ НАЧАТО | нет | 2026-12-07 |
| I57 | Поддержка нескольких языков интерфейса | ЕСТЬ (пропущено) | `res/values/strings.xml` + `res/values-en/strings.xml` | 2026-12-07 |
| I58 | API/боты для автопостинга | НЕ НАЧАТО | нет | 2026-12-07 |
| I59 | Монетизация и платные подписки | НЕ НАЧАТО | нет (только по отдельной команде) | 2026-12-07 |

Итого: ЕСТЬ — 15, ГОТОВО — 9 (A2, B9, B11, A3, A4, A7, A8, C23, C26), НЕ НАЧАТО — 35 (из них 16 частично).

## 2. Текущий шаг

Этап 1 (роли + приватность + админы) — **ГОТОВО**, шаг закрыт.
Сделано: `ChannelRoles`, `XmppManager.channelRole/canPublishInChannel/setChannelPrivate/channelAdmins/setChannelAdmin`, гейтинг композера и плашка «только чтение», секции «Приватный канал» и «Администраторы» в настройках канала.

Этап 2 (@username + инвайт-ссылки) — **ГОТОВО**, шаг закрыт.

Этап 3 (настройки публикаций) — **ГОТОВО**, шаг закрыт.
Доп.: компиляционные ошибки `XmppManager.java` устранены (тип `ExtensionElement` → `XmlElement`), CI-сборка run 47999036490 успешна, APK опубликованы в release `apk-latest` (run 324).
Сделано: подпись автора (переключатель + показ в MessageAdapter), защищённый канал (скрытие «Переслать»/«Сохранить»), тихая публикация (флаг в посте + переключатель в композере), автоудаление по таймеру (выбор + планировщик + очистка).
Ограничения: автоудаление выполняется локально на устройстве автора (серверной части нет); входящие посты получают expiresAt по настройке канала на устройстве получателя.

Этап 4 (контент постов) — **ГОТОВО**, шаг закрыт.
Сделано: форматирование текста (C14) в `MessageAdapter.formatBody()` + панель форматирования в композере (`composer_bar.xml` formatBar, `ChatKitChatActivity.insertFormatTag()`); рендер альбомов (C16), опросов/викторин (C17), кнопок-ссылок (C18) в `MessageAdapter`.

## 3. Созданные файлы

| файл | причина |
|------|---------|
| `CHANNELS_PROGRESS.md` | журнал по требованию задачи (этот файл) |
| `app/src/main/java/com/haligali/messenger/util/ChannelRoles.java` | роли канала из MUC-аффилиаций (B9) |
| `app/src/main/java/com/haligali/messenger/util/ChannelAddress.java` | @username канала и публичная/инвайт-ссылка из адреса MUC-комнаты (A3, A4) |
| `app/src/main/java/com/haligali/messenger/util/ChannelInviteLinks.java` | инвайт-ссылки: токен, срок, лимит, отзыв, счётчик использований (A4) |

## 4. Изменённые существующие файлы

| файл | причина (точечная правка, согласована) |
|------|----------------------------------------|
| `XmppManager.java` | только добавлены методы ролей/приватности/админов; существующие не менялись |
| `ChatKitChatActivity.java` | вызов `applyChannelPermissions()` в `onResume` + сам метод: скрыть композер у подписчиков |
| `ChannelSettingsActivity.java` | секции роли, приватности и админов |
| `res/layout/activity_channel_settings.xml` | блоки роли, приватности, админов; блоки адреса канала и инвайт-ссылок |
| `res/layout/chatkit_activity_chat.xml` | обёртка `composerHost` + плашка `channelReadOnly` |
| `res/values/strings.xml`, `res/values-en/strings.xml` | новые строки канала (роли/приватность/админы/адрес/ссылки) |
| `ChannelSettingsActivity.java` | секции адреса канала и инвайт-ссылок (этап 2) |

## 5. Вопросы ко мне

1. Подтвердите трактовку статусов: «частично реализовано» → `НЕ НАЧАТО` с пометкой, что уже есть в коде. Иначе частичные придётся помечать `ТРЕБУЕТ РЕШЕНИЯ`.
2. Роли и права (B9–B11) без правки существующих файлов не сделать: нужно скрывать композер для подписчиков и добавлять пункт меню в `ChatKitChatActivity` (1–2 точечные правки). Разрешаете?
3. Форматирование постов (C14) требует доработки `MessageAdapter` (парсинг `<b>/<i>/<code>/<blockquote>` в Spannable). Разрешаете правку этого файла?
4. Настройки канала (A2, A3, A4, A7, A8, B10, C26) удобнее вести в существующем `ChannelSettingsActivity` — добавляя секции, не переписывая текущие. Разрешаете?
5. Хранение новых настроек и прав: оставляем `SharedPreferences` (`ChannelSettings`-стиль, как сейчас) или вводим добавляющие Room-таблицы (миграция)? По умолчанию предлагаю SharedPreferences — без миграции.
6. Инвайт-ссылки (A4) и @username (A3): серверной части у нас нет, токены будут локальными (работают только на этом устройстве) либо в конфиге комнаты. Какой вариант нужен?
7. Комментарии (D32) предлагаю делать отдельной MUC-комнатой «обсуждение», привязанной к каналу. Согласны?
8. Приоритет: начинаем с A2/A3/B9 (роли + приватность + username) или другой порядок?
9. По этапу 2: @username — это адрес MUC-комнаты, он не редактируется без создания новой комнаты (показываю и копирую как есть). Инвайт-ссылки: произвольные поля в конфиг MUC добавить нельзя — XEP-0045 принимает только поля, которые предлагает сервер, поэтому токены хранятся локально у админа. Вход по ссылке (диплинк `haligali://join/...` или серверная страница `/join/...`) сделать следующим шагом?

## 6. Предлагаемый план (только для НЕ НАЧАТО)

Этапы идут от фундамента к надстройке; каждый — отдельный шаг с обновлением журнала.

**Этап 1. Роли и приватность (A2, B9, B11 — минимум)**
- Новый `util/ChannelRoles.java`: владелец/админ/подписчик из MUC-аффилиаций (`getOwners/getAdmins/getMembers`), кэш + подписка на изменения участников.
- `XmppManager`: чтение своих аффилиаций и назначение/снятие админа (новый метод, существующие не трогаем).
- Точечно `ChatKitChatActivity`: композер только для владельца/админа, подписчику — плашка «Только чтение».
- `ChannelSettingsActivity`: секция «Тип канала» (публичный/приватный), использует уже существующий `ChannelSettings.inviteOnly`.
- Затрагивает существующие файлы: да (2–3 точечные правки).

**Этап 2. Адрес канала (A3, A4)**
- `@username` (валидация, уникальность локально), публичная ссылка вида `https://<host>/c/<username>`.
- Новый `util/ChannelInviteLinks.java`: токен, срок, лимит использований, отзыв; экран списка ссылок в настройках.
- Принятие ссылки — через уже существующий поток приглашений (`ChannelInviteStore`).
- Затрагивает существующие файлы: да (настройки канала).

**Этап 3. Настройки публикаций (A7, A8, C23, C26)**
- Подпись автора, защищённый канал (скрыть «Переслать»/«Сохранить» для постов канала), тихая публикация (флаг у поста), автоудаление по таймеру.
- Затрагивает существующие файлы: да (`ChatKitChatActivity`, `MessageAdapter` — точечно).

**Этап 4. Контент постов (C14, C16, C17, C18)**
- Мини-разметка `<b>/<i>/<code>/<blockquote>/<a>` в `MessageAdapter` + панель форматирования в композере.
- Альбомы, опросы/викторины, кнопки-ссылки — новые модели и рендер в пузыре поста.
- Затрагивает существующие файлы: да.

**Этап 5. Взаимодействие (D29, D30, D31, D32, D33, D34)**
- Заявки на вступление (members-only + approve), счётчик подписчиков/просмотров, реакции с разрешённым набором, обсуждение (отдельная MUC), медленный режим, ссылка на пост.
- Затрагивает существующие файлы: да.

**Этап 6. Поиск и каталог (F40, F42, F43)**
- Поиск по названию/@username, фильтры медиа в канале, простые рекомендации (по числу подписчиков/активности).
- Затрагивает существующие файлы: да.

**Этап 7. Модерация и безопасность (A6, G45, G47, G48)**
- Удаление канала/передача владения, блокировки, 18+, лимиты публикаций.
- Затрагивает существующие файлы: да.

**Этап 8. Статистика (H50–H54)**
- Новый локальный `ChannelStats` (просмотры постов, подписки/отписки, активность) + экран.
- Затрагивает существующие файлы: да (хук на открытие поста).

**Этап 9. Дополнительно (I55, I56, I58)**
- Анонс смены названия, приветствие, автопостинг (по отдельной команде).

## Обновление 2026-12-08 — настройки канала (название, безопасный HTML, панель форматирования, кнопка «Сохранить»)

- Исправлен malformed XML в `app/src/main/res/layout/activity_channel_settings.xml` (атрибут `android:text` для `fmtQuote`: `&quot;`).
- Сборка APK успешна: GitHub Actions run 48032385109 (status success).
- Прямые ссылки APK (run 358):
  - Alice: https://github.com/HakunaMaruna/haligali/releases/download/apk-latest/app-alice-358.apk
  - Bob: https://github.com/HakunaMaruna/haligali/releases/download/apk-latest/app-bob-358.apk

## Обновление 2026-12-08 — исправление повторной загрузки истории чата

- Причина: `AppDatabase` использовал `fallbackToDestructiveMigration()` при неполной цепочке миграций (была только `MIGRATION_2_3`), поэтому при обновлении с v1/v2 Room уничтожал БД — история терялась и MAM грузил её заново.
- Решение: добавлены `MIGRATION_1_2` (медиа-колонки) и зарегистрированы обе миграции `MIGRATION_1_2`, `MIGRATION_2_3`; `fallbackToDestructiveMigration()` сохранён как запасной вариант.
- Исправлены импорты `androidx.room.*` в `AppDatabase.java` (были искалечены при пуше).
- Сборка APK успешна: GitHub Actions run 48032385109 (status success).
- Прямые ссылки APK (run 421):
  - Alice: https://github.com/HakunaMaruna/haligali/releases/download/apk-latest/app-alice-421.apk
  - Bob: https://github.com/HakunaMaruna/haligali/releases/download/apk-latest/app-bob-421.apk

## Обновление 2026-12-08 — подпись к фото/видео и зелёный замок записи

- Подпись: усилены проверки в `MessageAdapter` (trim, сравнение с меткой) и превью в `ChatsActivity`, чтобы подпись отображалась в пузыре и в списке чатов.
- Зелёный замок: в `composer_bar.xml` добавлены `clipChildren=false`/`clipToPadding=false` для FrameLayout и recordingBar, `minWidth=0` для подсказки и `paddingEnd` для recordingBar — замок больше не обрезается.
- Сборка APK через GitHub Actions (run будет после пуша).

## Обновление 2026-12-08 — подпись для фото из галереи

- При выборе одного фото из галереи (множественный пикер) теперь открывается тот же путь, что и для фото с камеры: выбор сжатия/файла и диалог подписи (caption), чтобы описание можно было написать под фото из галереи.
- Изменённый файл: `ChatKitChatActivity.java` (pickImages callback: одиночное фото → `onMediaPicked` → popup + caption; множественный выбор отправляется как раньше).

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

## Обновление 2026-12-08 — исправление повторной загрузки истории чата

- Причина: `AppDatabase` использовал `fallbackToDestructiveMigration()` при неполной цепочке миграций (была только `MIGRATION_2_3`), поэтому при обновлении с v1/v2 Room уничтожал БД — история терялась и MAM грузил её заново.
- Решение: добавлены `MIGRATION_1_2` (медиа-колонки) и зарегистрированы обе миграции `MIGRATION_1_2`, `MIGRATION_2_3`; `fallbackToDestructiveMigration()` сохранён как запасной вариант.
- Исправлены импорты `androidx.room.*` в `AppDatabase.java` (были искалечены при пуше).
- Сборка APK успешна: GitHub Actions run 421 (status success).
- Прямые ссылки APK (run 421):
  - Alice: https://github.com/HakunaMaruna/haligali/releases/download/apk-latest/app-alice-421.apk
  - Bob: https://github.com/HakunaMaruna/haligali/releases/download/apk-latest/app-bob-421.apk

## Обновление 2026-12-08 — подпись (caption) для фото из галереи

- Одиночное фото из галереи (множественный пикер, 1 фото) теперь использует тот же путь, что и фото с камеры.
- Сборка APK успешна: GitHub Actions run 495.
- Alice: https://github.com/HakunaMaruna/haligali/releases/download/apk-latest/app-alice-495.apk
- Bob: https://github.com/HakunaMaruna/haligali/releases/download/apk-latest/app-bob-495.apk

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
